# Nexora_System API 契约

> 依据：实施文档 §44（API 规范）、§45（返回规范）、§14（M04 业务）、§30（配置与租户规则）
> 前缀：`/api/v1/system`　状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

分页 `data`：`{ "records": [], "page": 1, "pageSize": 20, "total": 100 }`

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 不暴露领域实体（§44） |
| 租户上下文 | **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**——查询参数、请求体、请求头都不行 |
| 两级配置 | 读取返回**含来源标记**（见 §4.2）；写入落到「服务端上下文给出的租户」（`0` = 平台默认，由平台管理员自身的上下文命中） |
| 校验 | 写接口使用 Jakarta Validation |
| 审计 | 配置变更、模块启停、Feature Flag 变更、字段定义变更均审计 |
| 布尔字段 | 装箱类型 + `@NotNull`，避免漏传被静默当作 false |
| 高危操作 | 关闭模块、删除字段定义、删除字典类型需 `confirmed: true` |
| 敏感配置 | 读取返回掩码；写入仅接受 `vault://` 引用（见 §4.4） |

**为什么租户只能来自服务端上下文（决策 D30）**：把 `tenantId` 做成可自由传入的参数，
等于任何持有 `system:config:view` 的租户管理员都能读取、甚至改写**别的租户**的配置与主题
（跨租户越权）。这类越权不会报错，只会静默串数据，事后也难从日志里看出来。
平台默认值（`tenantId = 0`）由平台管理员自身的上下文天然命中，不需要额外参数；
若将来确需「平台管理员查看指定租户」，应另开一个受平台级权限保护、且带审计的接口，
而不是放宽现有接口。

### 1.3 本模块错误码

| 错误码 | HTTP | 说明 |
|---|---|---|
| `SYS_MENU_NOT_FOUND` | 404 | 菜单不存在 |
| `SYS_MENU_CODE_DUPLICATED` | 409 | 菜单编码已存在 |
| `SYS_MENU_CYCLE` | 409 | 父子关系会成环 |
| `SYS_MODULE_NOT_FOUND` | 404 | 模块未注册 |
| `SYS_MODULE_CORE_IMMUTABLE` | 409 | 核心模块不可停用 |
| `SYS_CONFIG_NOT_FOUND` | 404 | 配置项不存在 |
| `SYS_CONFIG_VALUE_INVALID` | 400 | 值与声明类型不匹配 |
| `SYS_CONFIG_NOT_EDITABLE` | 409 | 该配置只允许配置文件注入 |
| `SYS_CONFIG_SENSITIVE_NOT_ALLOWED` | 400 | 敏感配置不允许通过界面写入明文 |
| `SYS_FLAG_NOT_FOUND` | 404 | 开关不存在 |
| `SYS_DICTIONARY_NOT_FOUND` | 404 | 字典类型不存在 |
| `SYS_DICTIONARY_CODE_DUPLICATED` | 409 | 字典编码已存在 |
| `SYS_DICTIONARY_BUILT_IN_IMMUTABLE` | 409 | 内置字典类型不可删除 |
| `SYS_CUSTOM_FIELD_NOT_FOUND` | 404 | 字段定义不存在 |
| `SYS_CUSTOM_FIELD_CODE_DUPLICATED` | 409 | 字段编码已存在 |
| `SYS_CUSTOM_FIELD_VALUE_INVALID` | 400 | 取值与字段类型不匹配 |
| `SYS_CUSTOM_FIELD_IN_USE` | 409 | 字段已有取值，删除会丢数据 |
| `SYS_THEME_NOT_FOUND` | 404 | 主题不存在 |
| `SYS_THEME_VARIABLE_NOT_ALLOWED` | 400 | 主题变量不在白名单内 |
| `SYS_I18N_NOT_FOUND` | 404 | 国际化文案不存在 |
| `UNAUTHORIZED` / `FORBIDDEN` / `CONFIRMATION_REQUIRED` / `MODULE_DISABLED` | 401 / 403 / 428 / 409 | 取自 `Nexora_Core.ErrorCode` |

---

## 2. 菜单

```
GET    /api/v1/system/menus                扁平列表
GET    /api/v1/system/menus/tree           嵌套树
POST   /api/v1/system/menus
PATCH  /api/v1/system/menus/{menuId}
DELETE /api/v1/system/menus/{menuId}?confirmed=true
```

创建请求：

```json
{
  "parentId": null,
  "code": "organization",
  "name": "组织人员",
  "type": "DIRECTORY",
  "path": null,
  "icon": "Building2",
  "i18nKey": "menu.organization",
  "permissionCode": null,
  "sortOrder": 20,
  "visible": true
}
```

**说明**

- `MENU` / `BUTTON` 必须给 `permissionCode`；`DIRECTORY` 不需要
- `code` 是**跨模块引用的稳定标识**（M03 的 `iam_role_menu` 按它关联），
  修改 `code` 会打断已有角色配置，因此**不提供改码接口**——要改就删了重建
- 删除前校验：有子菜单或有角色引用时拒绝

---

## 3. 模块启停

```
GET  /api/v1/system/modules
POST /api/v1/system/modules/{moduleName}/enable
POST /api/v1/system/modules/{moduleName}/disable
```

停用请求：`{ "reason": "……", "confirmed": true }`

**说明**

- 停用后该模块的写操作返回 `MODULE_DISABLED`（守卫在各模块内，见 `01-module-design.md` §2.2）
- 核心模块（`core`）停用 → `SYS_MODULE_CORE_IMMUTABLE`
- 本接口本身要求 `system:module:manage`，**不要求被操作模块的权限**——
  否则会陷入「要先有权限才能关掉权限模块」的死结

---

## 4. 系统参数

### 4.1 查询

```
GET /api/v1/system/configs?prefix=storage.
```

租户取自服务端上下文（§1.2）；**没有 `tenantId` 查询参数**。

响应（**带来源标记**）：

```json
[
  {
    "key": "storage.upload.max-size",
    "value": "10485760",
    "valueType": "NUMBER",
    "description": "单文件上传上限（字节）",
    "sensitive": false,
    "editable": true,
    "origin": "TENANT",
    "sourceTenantId": 7,
    "platformValue": "5242880"
  }
]
```

### 4.2 为什么响应带 `origin` 与 `platformValue`（关键）

管理界面必须能区分三种状态：

| 状态 | 表现 |
|---|---|
| 租户已覆盖 | `origin = TENANT`，`value` 为租户值，`platformValue` 为平台默认 |
| 继承平台默认 | `origin = PLATFORM_DEFAULT`，`value = platformValue` |
| 完全未配置 | 不在结果中（或 `value` 为 null） |

**没有这两个字段，管理员改完配置就无法判断哪些是覆盖、哪些是继承，
也就无法安全地「恢复默认」**——他只能删掉再猜原来的值是什么。

### 4.3 写入与恢复默认

```
PUT    /api/v1/system/configs/{key}     设置（含租户覆盖）
DELETE /api/v1/system/configs/{key}     删除租户覆盖 → 回落平台默认
```

两者都**不接受 `tenantId` 参数**（§1.2）：写的是「调用方自己这个租户」的覆盖，
删的也是「调用方自己这个租户」的覆盖。

写入请求：`{ "value": "10485760", "valueType": "NUMBER", "description": "……" }`

### 4.4 敏感配置

- 读取时 `value` 返回 `"******"`（掩码），**不返回真实值**
- 写入时 `value` 必须是 `vault://...` 引用，否则 `SYS_CONFIG_SENSITIVE_NOT_ALLOWED`
- `editable = false` 的配置（如数据库连接）写入返回 `SYS_CONFIG_NOT_EDITABLE`

---

## 5. Feature Flag

```
GET /api/v1/system/feature-flags
PUT /api/v1/system/feature-flags/{code}
```

两者都**不接受 `tenantId`**（§1.2）：读的是「调用方自己这个租户」的判定结果，
写的是「调用方自己这个租户」的覆盖值。

写入请求：`{ "enabled": true, "description": "……" }`

响应额外带**最终判定结果**：

```json
{
  "code": "ai.assistant",
  "enabled": true,
  "origin": "TENANT",
  "platformEnabled": false,
  "effective": false,
  "description": "AI 助手"
}
```

**`effective` 是本接口的重点**：平台硬关时即使租户配置为 `true`，`effective` 也是 `false`。
把「配置值」与「最终是否生效」分开返回，管理界面才能明确告诉管理员
「你开了，但平台关了，所以不生效」——否则他会反复改配置并怀疑系统有 bug。

`enabled` 为 `null` 表示该租户未配置，此时看 `platformEnabled` 与 `origin`。
`description` 是开关的说明，取值规则与 `enabled` 同源：**租户级优先，未配置时回落平台级**。

---

## 6. 字典

```
GET    /api/v1/system/dictionaries
POST   /api/v1/system/dictionaries
GET    /api/v1/system/dictionaries/{typeId}/items
POST   /api/v1/system/dictionaries/{typeId}/items
PATCH  /api/v1/system/dictionary-items/{itemId}?typeId={typeId}
DELETE /api/v1/system/dictionary-items/{itemId}?typeId={typeId}
DELETE /api/v1/system/dictionaries/{typeId}?confirmed=true
```

- 项级操作（`PATCH` / `DELETE`）**必须同时给出所属类型 `typeId`**：仓储没有
  「按项标识直查」的方法，只能按类型列出后定位；顺带还能确认这个项确实属于
  该类型与本租户，避免拿着别的租户的 `itemId` 来改或删
- 内置字典类型（`builtIn = true`）不可删除 → `SYS_DICTIONARY_BUILT_IN_IMMUTABLE`
- 删除字典类型会连带删除其所有项（外键 CASCADE），需二次确认

---

## 7. 自定义字段

```
GET    /api/v1/system/custom-fields?entityType=project
POST   /api/v1/system/custom-fields
PATCH  /api/v1/system/custom-fields/{fieldId}
DELETE /api/v1/system/custom-fields/{fieldId}?confirmed=true
GET    /api/v1/system/custom-field-values?entityType=project&entityId=100
PUT    /api/v1/system/custom-field-values
```

创建请求：

```json
{
  "entityType": "project",
  "code": "budget",
  "label": "预算",
  "fieldType": "decimal",
  "required": false,
  "options": null,
  "validation": { "min": 0, "max": 100000000 },
  "sortOrder": 10
}
```

**删除字段定义前必须先查影响行数**：

```
GET /api/v1/system/custom-fields/{fieldId}/impact
→ { "valueCount": 128, "entityTypes": ["project"] }
```

界面据此提示「将删除 128 条取值」并要求二次确认。**没有这个接口，
管理员就是在不知情的情况下丢数据。**

**取值语义不由本模块校验**：`user` / `department` 类型的值是否是本租户的有效对象，
由使用方业务模块负责（见 `02-domain-model.md` §8.2）。

---

## 8. 自定义状态与标签

```
GET  /api/v1/system/custom-statuses?entityType=requirement
POST /api/v1/system/custom-statuses
GET  /api/v1/system/custom-tags?entityType=requirement
POST /api/v1/system/custom-tags
```

第一阶段只提供定义管理，**不做状态流转引擎**（决策 D17）。

---

## 9. 主题、国际化、文件配置

**已交付的接口（本章唯一可依赖的部分）**：

```
GET /api/v1/system/themes
PUT /api/v1/system/themes/{themeCode}
```

> ✅ **2026-10-31 拍板（O-5）：国际化与文件配置的 4 个端点<u>从未交付</u>，已从契约正文移出**
> （见 §9.2）。本节曾把 6 个端点并列列出、只在下方写一句「尚未交付」——
> ⚠️ **那种写法等于「契约里写着、实现里没有」**：调用方扫一遍端点清单就会以为能用，
> 而报错发生在运行时（404）。现在**只有真实存在的端点留在正文**。

### 9.1 主题

主题是两级配置：`tenantId = 0` 为平台默认主题，租户可覆盖成自己的品牌主题。
`GET` 返回「平台默认主题 ∪ 租户覆盖」，**同码时租户优先**；租户取自服务端上下文（§1.2）。

响应：

```json
[
  {
    "themeCode": "default",
    "name": "默认主题",
    "variables": { "primaryColor": "#111827", "borderRadius": "6px" },
    "isDefault": true
  }
]
```

`PUT` 请求体：`{ "name": "品牌主题", "variables": { "primaryColor": "#2563EB" } }`

- `name` 可省略（省略即沿用原名）；`variables` **必填**——漏传时宁可报错，
  也不接受被静默当成「清空所有变量」
- `variables` 为空对象或某个键的值为空串，都表示「该变量沿用设计基线」
- **只能覆盖已存在的主题编码**：契约不提供新建主题的接口，未知编码返回
  `SYS_THEME_NOT_FOUND`。主题是「平台定义的展示契约」，开放新建会让编码失去约束
- 不支持删除主题：删掉会让租户的主题页变成空列表，而平台默认主题仍然存在，
  语义上「删除」只是「恢复继承」——需要时再补接口

**主题变量只允许白名单内的键**，越界返回 `SYS_THEME_VARIABLE_NOT_ALLOWED`：

| 白名单键 | 含义 |
|---|---|
| `primaryColor` | 主色 |
| `textColorBase` | 正文颜色 |
| `textColor2` | 次要文字颜色 |
| `borderColor` | 边框颜色 |
| `borderRadius` | 圆角 |

**不支持任意 CSS —— 那是注入风险**：这些取值会被前端直接写进内联样式，
放行任意键就等于让持有 `system:config:manage` 的人改写任意元素的观感
（隐藏告警、伪装按钮），而这类问题在代码评审里看不出来。
白名单的权威定义在后端 `ThemeVariables.ALLOWED_KEYS`，
必须与前端 `types.ts` 的 `THEME_VARIABLE_KEYS` 保持一致。

### 9.2 ⚠️ 未交付（后续阶段）：国际化与文件配置

**以下 4 个端点<u>不存在</u>，不要调用**（`O-5` 拍板：**不做，写明**）：

```
GET /api/v1/system/i18n?locale=zh-CN     ← 无 Controller
PUT /api/v1/system/i18n                  ← 无 Controller
GET /api/v1/system/file-configs          ← 无 Controller
PUT /api/v1/system/file-configs/{key}    ← 无 Controller
```

**现状**：`Nexora_System` 的 `adapter/input/web/` 下有 **11 个控制器**，
其中**没有** `I18nController` / `FileConfigController` ——
全模块**没有任何一处**把 `/i18n` 或 `/file-configs` 映射成路由
（`grep -rn '"/i18n"\|"/file-configs"\|system/i18n' backend/modules/Nexora_System/src/main/java` **零命中**；
⚠️ 宽泛的 `grep "i18n"` 会命中菜单的 `i18nKey` 字段，那是**菜单项的国际化 key**，不是这个端点）。
表与实体**是有的**（`sys_i18n`、`sys_file_config`），所以这不是「设计没想」，而是「停在持久层」。

**为什么不补齐（①）**：

| 判据 | 事实 |
|---|---|
| 前端**零调用方** | 全仓没有页面用 i18n / file-config ⇒ 补了就是**死代码**，而且没人验过它 |
| 会牵出一串新决策 | i18n 至少要定「默认语言存哪、切换如何生效、与前端打包的文案表谁优先」；file-config 要定「上限、允许的后缀、与 M19 存储的分工」——这些都是**新的产品决策**，不是补两个 Controller |
| 「有表无接口」本身不构成欠账 | 表是**预留**，不是**承诺**；承诺是契约写的，所以改契约即可 |

**将来要做时的最小切法**：先只做 `GET /system/i18n`（读）+ `PUT`（写整包），
不碰「按 key 分片」与「灰度生效」；`file-configs` 与 M19 的存储能力对齐后再定。

**登记**：`09-test-plan.md` **§7.1「未交付的端点」**（该文件 §九 是「待评审确认」，不适合放未交付项）。

---

## 10. 对外 Facade（非 HTTP）

定义在 `com.nexora.system.api`：

```java
public interface SystemConfigFacade {
    Optional<ResolvedConfig<String>> findString(long tenantId, String key);
    Optional<ResolvedConfig<Integer>> findInt(long tenantId, String key);
    Optional<ResolvedConfig<Boolean>> findBoolean(long tenantId, String key);
    int getIntOrDefault(long tenantId, String key, int defaultValue);
}

public interface FeatureFlagFacade {
    boolean isEnabled(long tenantId, String code);
    Map<String, Boolean> effectiveFlags(long tenantId);
}

public interface DictionaryFacade {
    List<DictionaryItemSnapshot> items(long tenantId, String typeCode);
    Optional<String> labelOf(long tenantId, String typeCode, String itemCode);
}

public interface CustomFieldFacade {
    List<CustomFieldDefinitionSnapshot> definitions(long tenantId, String entityType);
    Map<Long, String> values(long tenantId, String entityType, long entityId);
}

public interface MenuCatalogFacade {
    List<MenuSnapshot> tree();
    Optional<MenuSnapshot> findByCode(String code);
}
```

**所有配置读取必须走 Facade**：这是「回落逻辑只有一处」的落地手段
（`02-domain-model.md` §4）。若允许各模块直接查表，回落语义迟早各写一套。

**Facade 一律返回 `ResolvedConfig`**（带来源），不返回裸值——调用方需要知道
自己拿到的是租户配置还是平台默认。

---

## 11. 接口与权限对照

| 接口 | 权限 |
|---|---|
| `GET /menus*` | `system:menu:view` |
| `POST/PATCH/DELETE /menus*` | `system:menu:manage` |
| `GET /modules` | `system:module:view` |
| `POST /modules/{name}/enable|disable` | `system:module:manage`（高危） |
| `GET /configs`、`GET /feature-flags` | `system:config:view` |
| `PUT/DELETE /configs*`、`PUT /feature-flags/*` | `system:config:manage` |
| `GET /dictionaries*` | `system:dictionary:view` |
| `POST/PATCH/DELETE /dictionaries*`、`/dictionary-items/*` | `system:dictionary:manage` |
| `GET /custom-fields*`、`/custom-field-values*` | `system:custom-field:view` |
| `POST/PATCH/DELETE /custom-fields*`、`PUT /custom-field-values` | `system:custom-field:manage` |
| `GET /themes` | `system:config:view` |
| `PUT /themes/*` | `system:config:manage` |
| ~~`GET /i18n`、`GET /file-configs`~~ | ⚠️ **未交付**（§9.2，O-5）—— 权限点本身已在目录里，但没有端点用它 |
| ~~`PUT /i18n`、`PUT /file-configs/*`~~ | ⚠️ **未交付**（§9.2，O-5） |

---

## 12. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D24 | 配置读取是否返回来源标记 | 是（`origin` + `platformValue`） | 只返回值 |
| D25 | Feature Flag 是否返回 `effective` | 是 | 只返回配置值 |
| D26 | 是否提供字段删除的影响行数接口 | 是 | 不提供（管理员不知情） |
| D27 | 敏感配置是否允许界面写入 | 仅接受 `vault://` 引用 | 允许明文（否决） |
| D28 | 模块启停接口是否要求被操作模块的权限 | 不要求（避免死结） | 要求 |
| D29 | 菜单是否提供改码接口 | 不提供 | 提供（会打断角色配置） |
| D30 | 配置类接口是否接受客户端指定 `tenantId` | **不接受**，一律取服务端上下文 | 接受（跨租户越权，否决） |
| D31 | 主题是否支持任意 CSS | 不支持，只开放白名单变量（§9.1） | 支持（注入风险） |
