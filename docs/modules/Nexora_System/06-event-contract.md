# Nexora_System 事件契约

> 依据：实施文档 §4.2（模块通信方式）、§30（配置与租户规则）
> 状态：设计稿

---

## 1. 事件机制

沿用 M01–M03 的机制：Spring Modulith 进程内事件，订阅方通过
`@ApplicationModuleListener` 接收，事件在业务事务提交后发布。

| 规则 | 说明 |
|---|---|
| 事务边界 | 事件在业务事务提交后发布 |
| 载荷 | 只含标识与必要标量，不含实体对象 |
| 敏感值禁令 | **禁止携带系统参数的值**（可能是第三方 Key） |
| 幂等 | 订阅方必须自行保证幂等 |
| 命名 | `{聚合}{过去式动词}Event` |

### 1.1 跨模块事件可见性

| 发布方 | 事件包 | 导出方式 |
|---|---|---|
| M04 System | `com.nexora.system.domain.event` | `@NamedInterface("events")`（编码时一并加） |

> M01 与 M02 都已踩过「未导出就无法订阅、且 `ApplicationModules.verify()` 直接让构建失败」
> 这个坑。M04 在首次编码时就把事件包声明好，不重复第三次。

---

## 2. 本模块发布的事件

### 2.1 配置与开关

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `ConfigChangedEvent` | 系统参数变更 | tenantId, key, origin, occurredAt | **本模块**（失效缓存）、M05 审计 |
| `FeatureFlagChangedEvent` | 开关变更 | tenantId, code, enabled, occurredAt | **本模块**（失效缓存）、M05 |
| `ThemeChangedEvent` | 主题变更 | tenantId, themeCode | 本模块（失效缓存）、前端（重新拉主题） |
| `I18nChangedEvent` | 国际化文案变更 | tenantId, locale | 本模块（失效缓存） |

**载荷刻意不含配置值**：系统参数里可能有敏感值（第三方 Key）。
事件会被日志与审计记录，带上值就等于泄露（§57）。
需要值的一方走 `SystemConfigFacade` 读取——那里有掩码与权限校验。

**`origin` 必须进载荷**：订阅方（如缓存失效逻辑）需要知道被改的是租户覆盖还是平台默认。
改平台默认要失效**所有租户**的相关缓存，只失效一个租户会留下脏数据。

### 2.2 菜单与模块

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `MenuCatalogChangedEvent` | 菜单增删改 | menuId, code, action | **M03**（校验角色菜单引用）、M05 |
| `ModuleToggledEvent` | 模块启停 | moduleName, enabled | **M00**（刷新 `ModuleRegistry`）、M05 |

**`MenuCatalogChangedEvent` 是 M03 与 M04 之间的关键协作**：

```
M04 删除/改码一个菜单
   → MenuCatalogChangedEvent(menuId, code, action)
   → M03 订阅：检查 iam_role_menu 是否仍引用该 code
              → 有引用则告警（不自动删，避免静默改变他人权限）
```

**不自动清理角色引用**：自动删会让「某个角色突然少了一个菜单」，
而管理员并不知道是谁改的。告警让人来判断更安全。

**`ModuleToggledEvent` 驱动 `ModuleRegistry`**：M04 只写库与发事件，
真正让「模块被禁用」生效的是 M00 刷新注册表。职责分离（`01-module-design.md` §2.2）。

### 2.3 字典与自定义字段

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `DictionaryChangedEvent` | 字典或字典项变更 | tenantId, typeCode | 本模块（失效缓存）、M05 |
| `CustomFieldDefinitionChangedEvent` | 字段定义增删改 | tenantId, entityType, fieldId, code, action | M05（**删定义会丢取值，需留痕**） |
| `CustomStatusChangedEvent` / `CustomTagChangedEvent` | 状态/标签变更 | tenantId, entityType, code | M05 |

**`CustomFieldDefinitionChangedEvent` 的 `action` 字段是必须的**：
「新增字段」与「删除字段」的风险完全不同——后者会连带删除所有取值。
M05 需要据此区分告警级别，管理界面也需要据此提示影响行数。

---

## 3. 本模块订阅的事件

**本模块不订阅任何事件。**

M04 是平台配置的权威来源，配置数据不来自其它模块；租户标识来自 `TenantContext`
运行期上下文，不是编译期依赖。因此 M04 的依赖只有 `Nexora_Core`。

> 这是刻意的：**配置模块不应该依赖业务模块**。一旦 M04 依赖 M01/M02，
> 就会出现「配置服务要先等租户服务起来」的启动顺序问题，而且配置的适用范围
> 会被业务模型牵着走。

---

## 4. 订阅关系总览

| 订阅方模块 | 订阅的事件 | 用途 |
|---|---|---|
| `Nexora_Audit` (M05) | 本模块全部事件 | 落审计 |
| `Nexora_IAM` (M03) | `MenuCatalogChangedEvent` | 校验角色菜单引用，有引用则告警 |
| `Nexora_Core` (M00) | `ModuleToggledEvent` | 刷新 `ModuleRegistry` |
| 前端 | `ThemeChangedEvent`（经 SSE/WebSocket 推送，后续） | 主题实时生效 |

**当前阶段**：M03 与 M00 的订阅在各自模块侧接入；本阶段需保证事件已发布且载荷完整，
并用 `@ApplicationModuleTest` 验证。

---


> **⚠️ 已修正的一处错误描述（原稿与实现不符）**
>
> 上表原先写「M05 订阅本模块全部事件」，**这与实现不符，且照做会出错**。
>
> 实际实现是：本模块通过 **`AuditEventPublisher` 端口**（`com.nexora.core.audit`）
> 在业务动作发生时**主动发一条 `AuditEvent`**，M05 消费该端口写入审计表
> （`CommandSupport.audit(...)`）。**M05 并不订阅本模块的领域事件。**
>
> 若真去订阅这些领域事件，一次业务动作会**落两条审计**：一条来自端口，
> 一条来自事件订阅。而重复的审计记录比缺失更糟——它会让「操作次数」这类统计
> 直接翻倍，且没有任何迹象表明数据是错的。
>
> 因此上表里 `M05 审计` 的字样应理解为「**该动作已被审计覆盖**」，
> 而不是「M05 订阅了这个事件」。真正订阅 M05 的只有需要跨模块联动的场景，
> 见 `Nexora_Audit/06-event-contract.md` §3。

## 5. 缓存失效与事件的关系（**必须说清**）

本模块的配置读的是 Redis 缓存（`01-module-design.md` §8），因此事件是**缓存一致性的唯一手段**：

| 事件 | 失效范围 |
|---|---|
| `ConfigChangedEvent(origin = TENANT)` | `nexora:sys:config:{tenantId}:{key}` |
| `ConfigChangedEvent(origin = PLATFORM_DEFAULT)` | **所有租户**的该 key 缓存 |
| `FeatureFlagChangedEvent` | 同上 |
| `DictionaryChangedEvent` | `nexora:sys:dict:{tenantId}:{typeCode}` |
| `ThemeChangedEvent` | `nexora:sys:theme:{tenantId}` |

**平台默认值变更必须失效所有租户**：这是最容易漏的一条。
只失效 `tenantId = 0` 的缓存，会让所有「继承平台默认」的租户继续读到旧值——
而他们恰恰是最多的一群。

> 实现上建议：租户级缓存键里**不冗余存平台默认值**，读缓存未命中时再走
> `ConfigResolver` 的回落查询。这样平台默认变更只需失效一个键（平台那一个），
> 天然避免「要遍历所有租户」的问题。**这条实现方式需要在编码时确认。**

---

## 6. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D34 | 配置事件是否携带值 | 不携带（可能含敏感值） | 携带（会泄露） |
| D35 | 菜单变更是否自动清理 M03 的角色引用 | 不自动，只告警 | 自动清理（静默改他人权限） |
| D36 | 平台默认变更如何失效缓存 | 缓存不冗余平台默认值，回落时现查 | 遍历所有租户失效 |
| D37 | M04 是否订阅其它模块事件 | 不订阅 | 订阅（会引入启动顺序依赖） |
| D38 | 主题变更是否推送到前端 | 后续用 SSE 推送 | 前端轮询 |
