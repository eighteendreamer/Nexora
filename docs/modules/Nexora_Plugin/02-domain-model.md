# Nexora_Plugin（M23）　02　领域模型

> 承接 `01` 的 D2301–D2310。**2 个聚合 / 0 个状态机**（⚠️ 见 §三 为什么没有状态机）。

---

## 一、聚合总览

| # | 聚合 | 表 | 说明 |
|---|---|---|---|
| 1 | `PluginExtensionPoint` | `platform.plugin_extension_point` | 扩展点目录（7 个内置，**只读**） |
| 2 | `PluginRegistration` | `platform.plugin_registration` | 插件登记（元数据 + 校验结果 + 启停） |

⚠️ `PluginExtensionPoint` 是**只读目录**：v1 不允许通过接口新增扩展点（加一个扩展点 = 改代码，
因为「扩展点」意味着有模块**声明**了它）。→ 接口上**没有** create / update / delete（形状保证）。

---

## 二、值对象

| 值对象 | 不变式（**构造器里拒**） |
|---|---|
| `PluginId` | `^[a-z][a-z0-9-]{1,63}$`（⚠️ 与库层 CHECK 同源） |
| `PluginName` | 非空、≤ 100 |
| `PluginVersion` | 非空、≤ 32、**形状** `^\d+(\.\d+){0,3}([-+][A-Za-z0-9.]+)?$`（半语义化版本；⚠️ 不解析大小，v1 不做版本比较） |
| `PluginAuthor` | 非空、≤ 100 |
| `PluginApiVersion` | 枚举，v1 只有 `V1`（对外 `"1"`） |
| `ImplementationClass` | 非空、≤ 255、**全限定名形状** `^[a-zA-Z_$][\w$]*(\.[a-zA-Z_$][\w$]*)+$` |
| `PluginPermission` | 非空、≤ 96、形状 `^[a-z][a-z0-9-]*(:[a-z0-9-]+)+$`（与平台的 `资源:动作` 同构） |
| `ExtensionPointCode` | `^[a-z][a-z0-9-]*\.[a-z][a-z0-9-]*$`（`payment.provider` 形态） |

⚠️ `PluginPermission` 的形状**刻意**与平台的权限点同构 —— 这样审核时可以直接对照
`IamPermissionCatalog`（虽然 v1 **不强制**它，D2304）。

---

## 三、⚠️ 为什么**没有状态机**

`PluginRegistration` 有两个布尔维度：`enabled`（启停）与 `validated`（是否校验通过）。
**都不是状态机**：

| 维度 | 为什么不是状态机 |
|---|---|
| `enabled` | 两态可来回（启 → 停 → 启），没有「终态」，也没有需要拒绝的转换 |
| `validated` | 它是**校验结果**（`validatedAt` 时间戳 + 可空 `validationMessage`），不是状态 —— 每次 `validate` 都会重写它 |

⚠️ 给「可来回的布尔」硬造一个状态机，会得到一个「`ENABLED → ENABLED` 要不要拒」的假问题
（`MEMORY.md` 5.10 的反面：自转换只在**有终态**的机器里才是问题）。

---

## 四、聚合细节

### 4.1 `PluginExtensionPoint`

| 字段 | 约束 |
|---|---|
| `code` | `ExtensionPointCode`，唯一 |
| `name` | 非空 ≤ 100 |
| `description` | 非空 ≤ 500 |
| `builtin` | 恒 `true`（v1 只有内置；⚠️ 保留这个列是为了将来能区分「用户新增的扩展点」，但 v1 没有那条路径） |

### 4.2 `PluginRegistration`

| 字段 | 约束 |
|---|---|
| `pluginId` | `PluginId`，唯一 |
| `name` | `PluginName` |
| `version` | `PluginVersion` |
| `author` | `PluginAuthor` |
| `apiVersion` | `PluginApiVersion` |
| `dependencies` | jsonb 字符串数组（可为空数组，⚠️ 不能为 `null`） |
| `permissions` | jsonb 字符串数组（同上；⚠️ **声明式**，D2304） |
| `extensionPointCode` | 必须存在于目录 |
| `implementationClass` | `ImplementationClass` |
| `enabled` | 布尔 |
| `validatedAt` | 可空（未校验 / 校验通过的时间） |
| `validationMessage` | 可空（**校验不通过的原因**） |
| `version`（乐观锁） | ⚠️ 与「插件版本」**重名** → 列名叫 `lock_version`，字段叫 `lockVersion`（`03` §二 说明） |

⚠️ **`dependencies` / `permissions` 不能为 `null`**：空数组表示「没有」，
`null` 表示「没填」—— 而这两者在审核时含义不同。→ 领域层归一成空数组。

---

## 五、错误码（**11 个**）

| # | 码 | HTTP | 触发 |
|---|---|---|---|
| 1 | `PLUGIN_NOT_FOUND` | 404 | 登记不存在 |
| 2 | `PLUGIN_EXTENSION_POINT_NOT_FOUND` | 404 | 扩展点不存在 |
| 3 | `PLUGIN_ID_DUPLICATE` | 409 | pluginId 重复 |
| 4 | `PLUGIN_API_VERSION_UNSUPPORTED` | 400 | `apiVersion` 不在支持集合 |
| 5 | `PLUGIN_IMPLEMENTATION_NOT_FOUND` | 400 | `Class.forName` 失败 |
| 6 | `PLUGIN_DEPENDENCY_MISSING` | 400 | 依赖未登记 |
| 7 | `PLUGIN_DEPENDENCY_DISABLED` | 400 | 依赖已登记但停用 |
| 8 | `PLUGIN_NOT_VALIDATED` | **428** | 未校验就启用（⚠️ 用 428 与「缺确认」同族？见下） |
| 9 | `PLUGIN_ILLEGAL_STATE` | 409 | 停用时被别的插件依赖 |
| 10 | `PLUGIN_VERSION_CONFLICT` | 409 | 乐观锁冲突 |
| 11 | `PLUGIN_INVALID_METADATA` | 400 | ⚠️ **实现期补**：值对象（id/名称/版本/作者/实现类/权限/扩展点 code）形状非法。原 10 个里**没有**它，而值对象构造器必须抛一个码 —— 借 `API_VERSION_UNSUPPORTED` 会误导（「版本不支持」≠「字段写错了」） |

### 5.1 ⚠️ 第 8 条为什么是 **428**

「未校验就启用」= **前置条件没满足**，与「缺二次确认」（428）是同一类语义：
「你还没做那件必须先做的事」。⚠️ 用 400 会让人以为「参数写错了」，
用 409 会让人以为「状态冲突」—— 都不对。

### 5.2 ⚠️ 第 9 条：**停用**也要检查

停用一个被别人依赖的插件 → 那些依赖它的插件会变成「依赖未启用」。
→ 停用前先查「有谁依赖我」，有则 409（`PLUGIN_ILLEGAL_STATE`）。
⚠️ 这是本模块**唯一**一个跨行的不变式（D2306 的镜像面）。

### 5.3 不做成错误码的两件事

1. **扩展点下没有插件** → `200 + 空列表`（`MEMORY.md` 4.5）；
2. **插件已停用但被引用** → 那是查询结果的字段（`enabled=false`），不是错误。

---

## 六、与库层 CHECK 的逐条对应

| 领域层不变式 | 库层约束 |
|---|---|
| `PluginId` 正则 | `ck_plugin_registration_id` |
| `PluginVersion` 形状 | `ck_plugin_registration_version` |
| `PluginApiVersion` ∈ {1} | `ck_plugin_registration_api_version` |
| `ImplementationClass` 形状 | `ck_plugin_registration_impl` |
| `permissions` 是数组 | `ck_plugin_registration_permissions`（`jsonb_typeof='array'`） |
| `dependencies` 是数组 | `ck_plugin_registration_dependencies` |
| 校验不通过必须有原因 | `ck_plugin_registration_validation`（`validated_at IS NULL OR validation_message IS NULL`）|
| 扩展点 code 形状 | `ck_plugin_ext_code` |
| 平台级 | `ck_plugin_registration_platform`（`tenant_id = 0`） |

⚠️ **「扩展点必须存在」不能做成库层外键吗？** —— 可以，而且**应该**：
`plugin_registration.extension_point_code` 加外键指向 `plugin_extension_point.code`。
⚠️ 但 `dependencies` 里的 pluginId **无法**做外键（jsonb 数组内元素）→ 靠领域层 + 校验（`03` §二）。

---

## 七、下一步

`03-database-design.md`：`platform` schema / `V2300` / 2 张表 / 8 条闸门 / **真插一条**。
