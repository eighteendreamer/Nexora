# Nexora_Tenant 事件契约

> 依据：实施文档 §4.2（模块之间只允许 Public API / Domain Event / Adapter 通信）
> 状态：设计稿

---

## 1. 事件机制

### 1.1 技术选型

使用 **Spring Modulith 的事件机制**（`spring-modulith-events`）：
领域事件先以 `ApplicationEventPublisher` 在进程内发布，
订阅方通过 `@ApplicationModuleListener` 接收。

第一阶段是模块化单体，**不引入外部消息中间件**（§47、§72：不为了微服务而微服务）。
当某个模块未来拆分为独立服务时，再通过 Spring Modulith 的事件外部化能力
（`@Externalized`）投递到消息中间件，**订阅方代码无需改写**——这正是选择该机制的原因。

### 1.2 发布规则

| 规则 | 说明 |
|---|---|
| 事务边界 | 事件在**业务事务提交后**发布（`@ApplicationModuleListener` 默认 `AFTER_COMMIT`） |
| 载荷 | 只含标识与必要标量，**不含实体对象**，避免订阅方依赖本模块内部模型 |
| 版本 | 事件类放在 `domain/event`，新增字段只能追加，不可改名或改语义 |
| 幂等 | 订阅方必须自行保证幂等（同一事件可能重复投递） |

### 1.3 事件命名

统一 `{聚合}{过去式动词}Event`，使用**过去式**表达「已发生的事实」。

---

## 2. 事件清单

### 2.1 `TenantCreatedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 租户创建成功（默认配置与开关写入后） |
| 载荷 | `tenantId`、`code`、`name`、`ownerUserId`、`occurredAt` |
| 订阅方 | M04 System（初始化菜单可见性）、M05 Audit（审计）、M21 Billing（建订阅，P3） |
| 幂等键 | `tenantId` |

```java
public record TenantCreatedEvent(
        long tenantId, String code, String name, String ownerUserId, Instant occurredAt) {}
```

### 2.2 `TenantActivatedEvent`

| 项 | 内容 |
|---|---|
| 触发 | `DISABLED → ACTIVE` |
| 载荷 | `tenantId`、`reason`、`occurredAt` |
| 订阅方 | M05 Audit、M12 Monitor（恢复该租户监控采集） |
| 幂等键 | `tenantId + occurredAt` |

### 2.3 `TenantDisabledEvent`

| 项 | 内容 |
|---|---|
| 触发 | `ACTIVE → DISABLED` |
| 载荷 | `tenantId`、`reason`、`occurredAt` |
| 订阅方 | M05 Audit、M10 Server（断开该租户 Agent 连接）、M12 Monitor（停止采集）、M14 CI/CD（停止调度） |
| 幂等键 | `tenantId + occurredAt` |

> 这是**影响面最大**的事件。禁用租户后必须让该租户的所有后台活动停止，
> 否则会出现「已禁用租户仍在跑 CI 任务」这类状态不一致。

### 2.4 `TenantArchivedEvent`

| 项 | 内容 |
|---|---|
| 触发 | `ACTIVE｜DISABLED → ARCHIVED` |
| 载荷 | `tenantId`、`reason`、`occurredAt` |
| 订阅方 | M05 Audit、M19 Storage（标记该租户对象进入待清理）、M21 Billing（终止订阅） |
| 幂等键 | `tenantId`（终态，只会发一次） |

**注意**：本事件**不触发数据物理删除**。归档只标记状态，
数据清理是独立的、需人工审批的运维流程（§58）。

### 2.5 `TenantRenamedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 租户名称变更 |
| 载荷 | `tenantId`、`oldName`、`newName`、`occurredAt` |
| 订阅方 | M05 Audit |
| 幂等键 | `tenantId + occurredAt` |

### 2.6 `TenantSettingChangedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 配置写入或删除 |
| 载荷 | `tenantId`、`key`、`oldValue`、`newValue`、`occurredAt` |
| 订阅方 | M05 Audit、本模块（缓存失效） |
| 幂等键 | `tenantId + key + occurredAt` |

**约束**：`oldValue` / `newValue` 可能为空（新增/删除）。
**禁止在事件中携带 Secrets**（§57）——本表本就不允许存 Secrets，
此处再加一道约定，防止未来误用。

### 2.7 `TenantFeatureChangedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 开关写入 |
| 载荷 | `tenantId`、`featureKey`、`enabled`、`occurredAt` |
| 订阅方 | M05 Audit、本模块（`FeatureFlagService` 缓存失效） |
| 幂等键 | `tenantId + featureKey + occurredAt` |

### 2.8 `TenantMemberAddedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 成员加入（新增或从 `REMOVED` 恢复） |
| 载荷 | `tenantId`、`userId`、`memberType`、`occurredAt` |
| 订阅方 | M05 Audit、M20 Notification（发送加入通知） |
| 幂等键 | `tenantId + userId + occurredAt` |

### 2.9 `TenantMemberRemovedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 成员被移除 |
| 载荷 | `tenantId`、`userId`、`reason`、`occurredAt` |
| 订阅方 | M05 Audit、M03 IAM（回收该用户在租户内的角色）、M20 Notification |
| 幂等键 | `tenantId + userId + occurredAt` |

---

## 3. 订阅关系总览

| 订阅方模块 | 订阅的事件 | 用途 |
|---|---|---|
| `Nexora_System` (M04) | `TenantCreatedEvent` | 初始化租户菜单与模块可见性 |
| `Nexora_IAM` (M03) | `TenantMemberRemovedEvent` | 回收租户内角色绑定 |
| `Nexora_Audit` (M05) | 全部事件 | 落审计 |
| `Nexora_Server` (M10) | `TenantDisabledEvent`、`TenantArchivedEvent` | 断开 Agent 连接 |
| `Nexora_Monitor` (M12) | `TenantDisabledEvent`、`TenantActivatedEvent` | 启停监控采集 |
| `Nexora_CICD` (M14) | `TenantDisabledEvent` | 停止流水线调度 |
| `Nexora_Storage` (M19) | `TenantArchivedEvent` | 标记对象待清理 |
| `Nexora_Notification` (M20) | 成员增删事件 | 发送通知 |
| `Nexora_Billing` (M21) | `TenantCreatedEvent`、`TenantArchivedEvent` | 订阅生命周期（P3） |

**当前阶段**：只有 `Nexora_Audit` 之外的本模块自身逻辑可落地，
其余订阅方在各自模块交付时接入。本阶段需保证事件**已发布且载荷完整**，
并为其编写测试（用 `@ApplicationModuleTest` 验证事件被发出）。

---

## 4. 事件与命令的区别

本模块明确区分：

| 类型 | 命名 | 语义 | 可否拒绝 |
|---|---|---|---|
| 命令（Command） | `CreateTenantCommand` | 请求做某事 | 可以失败 |
| 事件（Event） | `TenantCreatedEvent` | 某事已发生 | 不可拒绝，订阅方只能补偿 |

禁止用事件冒充命令（例如发 `CreateTenantEvent` 让订阅方去建租户）——
这会把业务规则的归属搞乱。

---

## 5. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D25 | 事件机制 | Spring Modulith 进程内事件 | 直接上 Kafka |
| D26 | 事件载荷是否含实体快照 | 只含标识与标量 | 含完整快照 |
| D27 | 归档是否触发数据清理 | 否，独立审批流程 | 是，级联清理 |
| D28 | 事件是否持久化 | 第一阶段不持久化 | 用 Modulith 事件发布登记表 |
