# Nexora_System 领域模型

> 依据：实施文档 §14（M04 System）、§30（配置与租户规则）
> 状态：设计稿

---

## 1. 聚合划分

本模块划分为 **11 个聚合**，按「平台元数据 / 两级配置 / 租户级扩展」三类组织。

| 类别 | 聚合根 | 标识 | 租户维度 |
|---|---|---|---|
| 平台元数据 | `Menu` | menuId | 无（平台级） |
| 平台元数据 | `ModuleRegistration` | moduleName | 无（平台级） |
| 两级配置 | `SystemConfig` | (tenantId, key) | `0` = 平台默认 |
| 两级配置 | `FeatureFlag` | (tenantId, code) | `0` = 平台默认 |
| 两级配置 | `Theme` | (tenantId, code) | `0` = 平台默认 |
| 两级配置 | `FileConfig` | (tenantId, key) | `0` = 平台默认 |
| 两级配置 | `I18nMessage` | (tenantId, locale, key) | `0` = 平台默认 |
| 两级配置 | `DictionaryType` / `DictionaryItem` | (tenantId, code) / (typeId, code) | `0` = 平台内置 |
| 租户扩展 | `CustomFieldDefinition` | fieldId | 租户级 |
| 租户扩展 | `CustomFieldValue` | (entityType, entityId, fieldId) | 租户级 |
| 租户扩展 | `CustomStatus` / `CustomTag` | (tenantId, entityType, code) | 租户级 |

> **两级配置用「`tenant_id = 0` 表示平台默认」而不是两张表**：同一张表 + 回落查询，
> 比「平台表 + 租户表」两套结构更不容易写歪，也让「租户覆盖平台」的比较与回滚都在一处。
> 代价是每个查询都要带 `tenantId` 条件，必须靠仓储接口的签名强制（见 §9）。

---

## 2. 聚合：Menu（菜单目录，**已迁至本模块**）

### 2.1 为什么迁过来（决策 D1）

菜单是**平台元数据**，不是权限数据。原先 M03 的 `iam_menu` 既存结构又存权限绑定，
导致「图标/展示配置归 M04」这条边界无法落地——两处都存结构就是两个菜单真相。

迁移后职责清晰：

| 数据 | 归属 |
|---|---|
| 菜单编码 / 名称 / 路由 / 图标 / 国际化 key / 父子 / 排序 / 类型 | **M04 `sys_menu`** |
| 菜单绑定的权限点（`permission_code`） | M03（权限点归 IAM） |
| 角色 → 可见菜单（按 `menu_code` 关联） | M03 |

**M03 的 `iam_role_menu` 需从 `menu_id` 改为 `menu_code`**：这样菜单结构变化（重建、换 id）
不会打断已有的角色配置。这是迁移的主要工作量，也是这次迁移的收益之一。

### 2.2 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `MenuId` | 主键 |
| parentId | `MenuId` | 上级菜单，可空 |
| code | `MenuCode` | 编码，全局唯一，**跨模块引用的稳定标识** |
| name | `String` | 名称 |
| type | `MenuType` | DIRECTORY / MENU / BUTTON |
| path | `String` | 前端路由，目录类可空 |
| icon | `String` | 图标名（lucide 名） |
| i18nKey | `String` | 国际化 key，可空 |
| permissionCode | `PermissionCode` | 绑定权限点，可空（目录类无） |
| sortOrder | `int` | 同级排序 |
| visible | `boolean` | 是否在侧栏显示（隐藏但可路由直达的场景） |

### 2.3 不变式

1. `MENU` / `BUTTON` 类型必须有 `permissionCode`；`DIRECTORY` 不需要
2. 不得成环（父子关系构成森林）
3. 编码全局唯一，且**一旦发布不得随意更改**——它是角色配置与前端路由的引用键

---

## 3. 聚合：ModuleRegistration（模块注册与启停）

| 属性 | 说明 |
|---|---|
| moduleName | 模块短名，主键（如 `organization`） |
| artifact | 对外名称（`Nexora_Organization`） |
| displayName | 中文显示名 |
| order | 展示顺序 |
| enabled | 是否启用 |
| builtIn | 是否内置（内置模块不允许删除，但可停用） |

**边界**：本聚合只负责**持久化启停状态**并驱动 `ModuleRegistry`；
各模块自己的守卫（写操作拒绝）仍归各模块——谁被关掉谁负责拒绝。

**不变式**：停用模块是**高危操作**，需二次确认；核心模块（`core`）不可停用。

---

## 4. 两级配置的公共模型（**本模块最核心的抽象**）

`SystemConfig` / `FeatureFlag` / `Theme` / `FileConfig` / `I18nMessage` / `Dictionary*`
都遵循同一套「平台默认 + 租户覆盖」语义，因此抽出一个公共概念：

```java
/**
 * 两级配置的取值来源。
 */
public enum ConfigOrigin {
    /** 命中了租户级配置。 */
    TENANT,
    /** 租户未配置，回落到平台默认。 */
    PLATFORM_DEFAULT;
}

/**
 * 带来源标记的配置取值。
 *
 * <p>带上 {@code origin} 而不是只返回裸值：管理界面必须能区分
 * 「这个值是这个租户自己设的」与「这个值是继承平台默认的」——
 * 否则管理员改完租户配置后，无法判断哪些是覆盖、哪些是继承，
 * 也就无法安全地「恢复默认」。
 */
public record ResolvedConfig<T>(T value, ConfigOrigin origin, Long sourceTenantId) {
}
```

**回落解析只有一处实现**（`ConfigResolver` 领域服务）：

```text
按 (tenantId, key) 查
  ├─ 命中 → ResolvedConfig(value, TENANT, tenantId)
  └─ 未命中 → 按 (0, key) 查
              ├─ 命中 → ResolvedConfig(value, PLATFORM_DEFAULT, 0L)
              └─ 未命中 → Optional.empty()（由调用方决定默认值或报错）
```

> **禁止各配置项自己写回落**：那是「同一规则两套实现」的典型场景，
> 迟早出现「有的配置会回落、有的不会」——而这类 bug 只在特定租户下复现，极难排查。

---

## 5. 聚合：SystemConfig（系统参数）

| 属性 | 类型 | 说明 |
|---|---|---|
| tenantId | `long` | `0` = 平台默认 |
| key | `ConfigKey` | 配置键，`^[a-z][a-z0-9.]{2,127}$`（点分命名空间） |
| value | `String` | 值（统一字符串存储，读取时按类型解析） |
| valueType | `ConfigValueType` | STRING / NUMBER / BOOLEAN / JSON |
| description | `String` | 说明 |
| sensitive | `boolean` | 是否敏感（**敏感值不落库明文**，见 §11） |
| editable | `boolean` | 是否允许在管理界面修改（有些参数只能改配置文件） |

**不变式**

1. `(tenantId, key)` 唯一
2. `value` 必须能被 `valueType` 解析（写入时校验，避免运行期解析失败）
3. `sensitive = true` 时**禁止明文存储**：库中只存密钥管理系统的引用（§57）

---

## 6. 聚合：FeatureFlag

| 属性 | 类型 | 说明 |
|---|---|---|
| tenantId | `long` | `0` = 平台默认 |
| code | `FlagCode` | 开关编码 |
| enabled | `boolean` | 是否开启 |
| description | `String` | 说明 |
| rolloutPercentage | `Integer` | 灰度百分比，可空（第一阶段不做，预留） |

**语义**：租户级 Flag **可以覆盖**平台级。平台关掉（`enabled = false`）表示全局禁用，
**租户不能自行打开**——否则平台关一个功能就没有意义了。

```java
/**
 * 判定开关是否对某租户生效。
 *
 * <p>平台级关闭是「硬关」：租户配置无法覆盖，否则平台关闭功能形同虚设。
 */
public boolean effectiveFor(ResolvedConfig<FeatureFlag> resolved) {
    if (resolved.origin() == ConfigOrigin.PLATFORM_DEFAULT) {
        return resolved.value().enabled();
    }
    // 租户级存在时，仍需平台级未硬关
    return platformEnabled && resolved.value().enabled();
}
```

> 这条「平台硬关」规则必须显式实现并测试：把 `enabled` 简单按「租户优先」合并，
> 会让平台失去紧急关停能力。

---

## 7. 聚合：DictionaryType / DictionaryItem

| 聚合 | 属性 |
|---|---|
| `DictionaryType` | tenantId, code, name, description, builtIn |
| `DictionaryItem` | id, tenantId, typeId, code, label, value, sortOrder, enabled |

**不变式**：`(tenantId, typeCode)` 与 `(typeId, itemCode)` 各自唯一；
`builtIn` 字典类型不可删除（可增删自己的项）。

**用途**：各模块的枚举展示统一走字典，避免每个模块各自硬编码下拉项。

---

## 8. 聚合：CustomFieldDefinition / CustomFieldValue（租户级扩展机制）

### 8.1 定义

| 属性 | 说明 |
|---|---|
| id / tenantId | — |
| entityType | 挂载的业务对象类型（如 `project`、`server`），由业务模块约定 |
| code / label | 字段编码与展示名 |
| fieldType | 见下表 |
| required | 是否必填 |
| defaultValue | 默认值，可空 |
| options | `select` / `multi_select` 的选项（JSON） |
| validation | 校验规则（正则、范围，JSON），可空 |
| sortOrder / enabled | — |

**支持的字段类型**（实施文档 §14）：

```text
string / text / number / decimal / boolean / date / datetime
select / multi_select / user / department / project / server
```

### 8.2 取值

| 属性 | 说明 |
|---|---|
| tenantId | — |
| entityType / entityId | 业务对象标识 |
| fieldId | 字段定义 |
| value | 统一字符串存储（按 `fieldType` 解析） |

**边界（关键）**：M04 **只提供机制，不校验业务语义**。
「`user` 类型的字段值必须是本租户的用户」这类校验需要跨模块查询，
放在 M04 会让它依赖 M01/M02/M03，彻底破坏模块边界。
取值语义由**使用方业务模块**负责。

**不变式**

1. `(tenantId, entityType, code)` 唯一
2. `value` 必须能被 `fieldType` 解析
3. `required = true` 的字段，业务模块写入时必须提供值（由业务模块校验）

---

## 9. 仓储接口（**租户维度必须体现在签名上**）

```java
public interface SystemConfigRepository {
    SystemConfig save(SystemConfig config);
    Optional<SystemConfig> find(long tenantId, ConfigKey key);
    List<SystemConfig> findAll(long tenantId);
    void delete(long tenantId, ConfigKey key);
}

public interface FeatureFlagRepository {
    FeatureFlag save(FeatureFlag flag);
    Optional<FeatureFlag> find(long tenantId, FlagCode code);
    List<FeatureFlag> findAll(long tenantId);
}

public interface MenuRepository {
    Menu save(Menu menu);
    Optional<Menu> findById(long menuId);
    Optional<Menu> findByCode(MenuCode code);
    List<Menu> findAll();
    boolean existsByCode(MenuCode code);
    void delete(long menuId);
}

public interface ModuleRegistrationRepository {
    ModuleRegistration save(ModuleRegistration registration);
    Optional<ModuleRegistration> find(String moduleName);
    List<ModuleRegistration> findAll();
}
```

**约定**：两级配置的仓储方法**必须显式带 `tenantId`**，且不提供「不带 tenantId 查全部」
的重载——否则调用方很容易写出「忘了带租户」的查询，表现为跨租户读到别人的配置。
平台级元数据（`Menu` / `ModuleRegistration`）不带，因为它们本就是全局的。

---

## 10. 领域服务

| 服务 | 职责 |
|---|---|
| `ConfigResolver` | **两级配置的统一回落解析**（§4），全模块唯一实现 |
| `ConfigValueValidator` | 按 `valueType` / `fieldType` 校验取值可解析 |
| `MenuTreeAssembler` | 菜单树组装 + 成环校验 |
| `CustomFieldValidator` | 按 `fieldType` 校验取值格式（**不校验业务语义**） |
| `ModuleTogglePolicy` | 模块停用的前置校验（核心模块不可停用、依赖检查） |

---

## 11. 敏感配置的存储（安全）

系统参数里会出现第三方 API Key、SMTP 密码这类值。依据 §57：

| 规则 | 说明 |
|---|---|
| 不明文落库 | `sensitive = true` 的值只存密钥管理系统（后续模块）的**引用**，如 `vault://smtp-password` |
| 不回显 | 管理界面读取敏感配置时返回掩码（`******`），不返回真实值 |
| 不进日志/审计/事件 | 与 M03 的密码同等对待 |
| 写入需二次确认 | 变更敏感配置需 `confirmed = true` |

> 本阶段若密钥管理尚未交付，则**敏感配置项一律标记为「不可在界面编辑」**，
> 由配置文件或环境变量注入——宁可少一个入口，也不要把 Key 明文写进数据库。

---

## 12. 领域事件

| 事件 | 触发 | 订阅方 |
|---|---|---|
| `ConfigChangedEvent` | 系统参数变更 | 本模块（失效缓存）、M05 审计 |
| `FeatureFlagChangedEvent` | 开关变更 | 本模块（失效缓存）、M05 |
| `MenuCatalogChangedEvent` | 菜单目录变更 | M03（菜单引用校验）、M05 |
| `ModuleToggledEvent` | 模块启停 | M00（刷新 `ModuleRegistry`）、M05 |
| `DictionaryChangedEvent` | 字典变更 | 本模块（失效缓存）、M05 |
| `CustomFieldDefinitionChangedEvent` | 字段定义变更 | M05（取值可能失效，需告警） |

**`CustomFieldDefinitionChangedEvent` 的必要性**：删除一个字段定义会**丢失该字段的所有取值**
（或留下孤儿数据）。发事件让 M05 留痕、并在管理界面给出「影响 N 条数据」的提示，
是这类「删定义丢数据」操作的唯一护栏。

---

## 13. 值对象

| 值对象 | 约束 |
|---|---|
| `ConfigKey` | `^[a-z][a-z0-9.-]{2,127}$`，点分命名空间（如 `storage.upload.max-size`） |
| `FlagCode` | `^[a-z][a-z0-9._-]{2,63}$` |
| `MenuCode` | `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$`（与 M03 一致） |
| `DictionaryCode` | `^[A-Z][A-Z0-9_]{1,63}$` |
| `FieldCode` | `^[a-z][a-z0-9_]{1,63}$` |
| `Locale` | BCP 47 子集：`zh-CN` / `en-US` |
| `ConfigValueType` | STRING / NUMBER / BOOLEAN / JSON |
| `FieldType` | 实施文档 §14 列的 12 种 |
| `MenuType` | DIRECTORY / MENU / BUTTON |

---

## 14. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D11 | M03 `iam_role_menu` 是否改为按 `menu_code` 关联 | 是（本次迁移的核心收益） | 保留 menu_id（迁移无意义） |
| D12 | 平台关闭的 Feature Flag 是否允许租户打开 | 不允许（平台硬关） | 允许 |
| D13 | 配置值是否统一字符串存储 | 是（按类型解析） | 按类型分列存储 |
| D14 | 自定义字段 `required` 由谁校验 | 业务模块 | M04 校验（需跨模块，否决） |
| D15 | 敏感配置的密钥管理未交付前如何处理 | 标记为不可编辑，走配置注入 | 明文入库（否决） |
| D16 | 菜单 `visible=false` 是否仍可路由直达 | 可以（隐藏 ≠ 禁止） | 隐藏即禁止 |
| D17 | 自定义状态第一阶段是否做流转引擎 | 不做，只存定义 | 做 |
