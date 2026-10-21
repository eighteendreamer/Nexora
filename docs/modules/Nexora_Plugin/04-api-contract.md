# Nexora_Plugin（M23）　04　API 契约

> 承接 `01`/`02`/`03`。前缀 **`/api/v1/plugins/*`**；信封与分页照全平台既有形状。
> ⚠️ 本模块**没有无会话端点**（不接收上传、没有 webhook）。

---

## 一、通用约定

| 约定 | 落点 |
|---|---|
| 二次确认（428） | **5 处**：登记 / 改登记 / 启用 / 停用 / 删除 |
| 幂等 | **0 处**（`pluginId` 唯一索引是「重复登记」的闸门，不是幂等键） |
| 乐观锁 | `PATCH` / 启用 / 停用 / 删除 都带 `version`（⚠️ 这里的 `version` 是 `lockVersion`） |
| ⚠️ `permissions` | **声明式**：接口原样存取，**不做**强制（`01` D2304） |
| ⚠️ `enabled` | **治理意义**：不影响任何运行时（`01` D2308） |

---

## 二、端点清单（**9 条**）

### 2.1 扩展点目录（1 条 —— 只读）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/plugins/extension-points` | `plugin:view` | | 7 个内置扩展点 + 各自已登记的插件数 |

⚠️ **没有** POST/PATCH/DELETE：加一个扩展点 = 有模块**声明**了它 = 改代码（`02` §一）。

### 2.2 插件登记（8 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 2 | GET | `/plugins?extensionPoint=&enabled=` | `plugin:view` | | 分页列表 |
| 3 | GET | `/plugins/{id}` | `plugin:view` | | 详情（含校验结果） |
| 4 | POST | `/plugins` | `plugin:manage` | **是** | 登记（201）；⚠️ 登记后**默认停用且未校验** |
| 5 | PATCH | `/plugins/{id}` | `plugin:manage` | **是** | 改元数据（⚠️ 改了就要重新校验，见 §3.2） |
| 6 | POST | `/plugins/{id}/validate` | `plugin:manage` | | 校验（**不确认**：只读检查 + 写一行结果） |
| 7 | POST | `/plugins/{id}/enable` | `plugin:manage` | **是** | 启用；⚠️ 未校验 → **428** |
| 8 | POST | `/plugins/{id}/disable` | `plugin:manage` | **是** | 停用；⚠️ 被依赖 → **409** |
| 9 | DELETE | `/plugins/{id}` | `plugin:manage` | **是** | 删除登记；⚠️ 被依赖 → **409** |

---

## 三、关键形状

### 3.1 `POST /plugins`

```json
{ "pluginId": "stripe-adapter", "name": "Stripe 适配器", "version": "1.2.0",
  "author": "nexora", "apiVersion": "1", "extensionPoint": "payment.provider",
  "implementationClass": "com.nexora.plugin.stripe.StripeAdapter",
  "dependencies": [], "permissions": ["billing:payment"], "confirmed": true }
```

响应（201）：

```json
{ "id": 3, "pluginId": "stripe-adapter", "name": "Stripe 适配器", "version": "1.2.0",
  "author": "nexora", "apiVersion": "1", "extensionPoint": "payment.provider",
  "implementationClass": "com.nexora.plugin.stripe.StripeAdapter",
  "dependencies": [], "permissions": ["billing:payment"],
  "enabled": false, "validatedAt": null, "validationMessage": null, "lockVersion": 0 }
```

⚠️ **登记后 `enabled=false` 且 `validatedAt=null`** —— 必须走一次 `validate` 才能启用（§3.3）。

### 3.2 ⚠️ `PATCH` 会**清掉**校验结果

改 `implementationClass` / `apiVersion` / `extensionPoint` 任何一个，都会让「之前校验通过」失效。
→ 服务端把 `validatedAt` / `validationMessage` 置空（**不是**保留旧的），并**自动停用**（`enabled=false`）。
⚠️ 若保留旧的校验结果，就会出现「改了实现类，但仍显示已校验」——
那是最糟的一种：**看起来验过了**。

### 3.3 `POST /plugins/{id}/validate`

响应（200）：

```json
{ "passed": false, "message": "实现类不存在：com.nexora.plugin.stripe.StripeAdapter" }
```

校验项（顺序固定，**第一个失败就返回**）：

| 顺序 | 检查 | 失败码 |
|---|---|---|
| 1 | 扩展点存在 | `PLUGIN_EXTENSION_POINT_NOT_FOUND`（404，在**登记时**就拦） |
| 2 | 实现类可加载（`Class.forName(name, false, cl)` —— ⚠️ **不初始化**） | 校验结果里的原因 |
| 3 | 依赖都已登记 | 同上 |
| 4 | 依赖都已启用 | 同上 |

⚠️ **更正（2026-10-20，实现期）**：本稿原写「5 步」，第一步是「`apiVersion` 在支持集合」——
但 `apiVersion` 在**构造期**就由枚举解析过了（非法值根本构造不出聚合）→
在校验器里再判一次是**死代码**。→ 实际 **4 步**，且校验失败**不抛异常**：
结果放在 `passed=false` + `message` 里（校验是**动作**，不是错误）。

⚠️ 通过 → 写 `validatedAt=now`、`validationMessage=null`；不通过 → `validatedAt=null` + 原因。
⚠️ **不通过也返回 200**（校验是一个**动作**，结果在 body 里）—— 只有「校验这个动作本身做不了」
（如 id 不存在）才 404。

### 3.4 `POST /plugins/{id}/enable`

- 未校验（`validatedAt = null`）→ **428 `PLUGIN_NOT_VALIDATED`**（`02` §5.1）；
- 已校验 → `enabled=true`。

⚠️ **428 而不是 409**：前置条件没做，与「缺二次确认」同一类语义。

### 3.5 `POST /plugins/{id}/disable` / `DELETE /plugins/{id}`

先查「有谁依赖我」：`SELECT … WHERE dependencies ? 'my-id'`（jsonb 包含判断）。
- 有且**该依赖方处于启用状态** → **409 `PLUGIN_ILLEGAL_STATE`**（原因里列出依赖方）；
- 没有 → 允许。

⚠️ 只拦「启用的依赖方」：一个**已停用**的插件依赖我，不构成阻塞（它本来就没在用）。
→ 这条边界要写进 `09` 的用例（正反各一）。

---

## 四、错误码 HTTP 映射（**11 个**）

| 码 | HTTP |
|---|---|
| `PLUGIN_NOT_FOUND` / `PLUGIN_EXTENSION_POINT_NOT_FOUND` | 404 |
| `PLUGIN_ID_DUPLICATE` / `PLUGIN_ILLEGAL_STATE` / `PLUGIN_VERSION_CONFLICT` | 409 |
| `PLUGIN_NOT_VALIDATED` | **428** |
| `PLUGIN_INVALID_METADATA`（⚠️ 实现期补）/ `PLUGIN_API_VERSION_UNSUPPORTED` / `PLUGIN_IMPLEMENTATION_NOT_FOUND` / `PLUGIN_DEPENDENCY_MISSING` / `PLUGIN_DEPENDENCY_DISABLED` | 400 |

---

## 五、下一步

`05-permission-matrix.md`：2 个点（`view` / `manage`）+ **M03 第 12 次四处注册**。
