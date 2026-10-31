# Nexora_IAM 事件契约

> 依据：实施文档 §4.2（模块之间只允许 Public API / Domain Event / Adapter 通信）、§57（凭据禁止进事件）
> 状态：设计稿

---

## 1. 事件机制

沿用 M01/M02 的机制：Spring Modulith 进程内事件，订阅方通过 `@ApplicationModuleListener`
接收，事件在业务事务提交后发布。第一阶段不引入外部消息中间件。

| 规则 | 说明 |
|---|---|
| 事务边界 | 事件在业务事务提交后发布 |
| 载荷 | 只含标识与必要标量，不含实体对象 |
| **凭据禁令** | **禁止携带密码、密码散列、令牌、会话 id**（§57） |
| 幂等 | 订阅方必须自行保证幂等 |
| 命名 | `{聚合}{过去式动词}Event` |

### 1.1 跨模块事件可见性（实现前提）

Spring Modulith 默认 `Type.CLOSED`，模块内部包对外不可见。因此**发布方必须显式导出事件包**：

| 发布方 | 事件包 | 导出方式 | 现状 |
|---|---|---|---|
| M01 Tenant | `com.nexora.tenant.domain.event` | `@NamedInterface("events")` | ✅ 已导出（M02 接入时补的） |
| M02 Organization | `com.nexora.organization.domain.event` | `@NamedInterface("events")` | ⚠️ **需补**（本模块接入时） |

> 这是 M02 接入 M01 事件时踩过的同一个坑：**不导出就无法订阅**，
> 且 `ApplicationModules.verify()` 会直接让构建失败。M03 编码时需一并给 M02 补上，
> 并同步放宽 M02 的 ArchUnit 规则。

---

## 2. 本模块发布的事件

### 2.1 用户事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `UserCreatedEvent` | 账号创建 | tenantId, userId, username | M02（回填 `employee.user_id`）、M05 Audit |
| `UserDisabledEvent` | 禁用 | tenantId, userId, reason | M02、M05 Audit |
| `UserEnabledEvent` | 启用 | tenantId, userId | M05 Audit |
| `UserPasswordChangedEvent` | 改密 / 重置 | tenantId, userId, operatorId | M05 Audit |
| `UserUnlockedEvent` | 解锁 | tenantId, userId | M05 Audit |

> `UserPasswordChangedEvent` **只带标识与操作人，不带任何密码材料**。

### 2.2 认证事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `UserLoggedInEvent` | 登录成功 | tenantId, userId, username, occurredAt | M05 Audit |
| `UserLoginFailedEvent` | 登录失败 | tenantId, username, reason, occurredAt | M05 Audit（登录失败告警） |
| `UserLoggedOutEvent` | 登出 | tenantId, userId | M05 Audit |

**登录失败事件的载荷用 `username` 而非 `userId`**：失败时可能根本没有对应账号
（用户名不存在），用 userId 会丢失「有人试图猜账号」这一信息。

### 2.3 角色与授权事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `RoleCreatedEvent` / `RoleUpdatedEvent` | 角色变更 | tenantId, roleId, code | M05 Audit |
| `RoleDeletedEvent` | 角色删除 | tenantId, roleId, code | M05 Audit |
| `RoleAssignedEvent` | 授予角色 | tenantId, userId, roleId, scopeId | M05 Audit |
| `RoleRevokedEvent` | 撤销角色 | tenantId, userId, roleId, scopeId | M05 Audit |
| `RolePermissionChangedEvent` | 角色权限点变更 | tenantId, roleId | M05 Audit |
| `RoleInheritanceChangedEvent` | 继承关系变更 | tenantId, childRoleId, parentRoleId | M05 Audit |
| `DataScopeChangedEvent` | 数据范围变更 | tenantId, userId, scopeId | M02 / M06（失效数据范围缓存） |

### 2.4 权限拒绝事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `PermissionDeniedEvent` | 权限判定失败 | tenantId, userId, permission, occurredAt | M05 Audit |

**这是本模块最高频的事件**（每个被拒绝的请求一条）。载荷刻意最小化，
避免把请求体写进事件（可能含敏感数据）。

---

## 3. 本模块订阅的事件

| 来源 | 事件 | 用途 |
|---|---|---|
| M01 Tenant | `TenantCreatedEvent` | 为该租户建立首个 `TENANT_OWNER` 角色分配（绑定事件里的 `ownerUserId`） |
| M02 Organization | `EmployeeResignedEvent` | 停用对应账号（经 `employee.user_id`；未绑定账号则跳过） |

### 3.0 ⚠️ 本模块**不订阅**部门事件（2026-10-31 更正）

本表此前列了 `DepartmentMovedEvent` / `DepartmentDisabledEvent`，用途写「失效部门级数据范围缓存」。
**这句话是空的**：本模块**没有任何缓存**（`EffectivePermissionResolver`、`DataScopeResolver`
与 `DepartmentSubtreePort` 的适配器**每次都实时查 M02 门面**），订阅了也没有东西可失效 ——
正是 `OPEN-DECISIONS.md` **O-7** 说的「空转」。

| 项 | 事实 |
|---|---|
| 缓存 | **无**（全 M03 主源码零 `@Cacheable` / Caffeine / `CacheManager`） |
| 部门事件订阅 | **无**（去注释后零引用） |
| 实测 | `organization_deep_smoke.py` D3：把部门 B 挂回 A 后，A 的子树**立刻**又含 B/C —— 无陈旧缓存（`docs/INTEGRATION-CHECK-M02.md` §8.2） |
| 守卫 | `DepartmentScopeCacheGuardTest`：**缓存与订阅必须同向** —— 只加缓存不加订阅（权限静默陈旧）、只加订阅不加缓存（死订阅）都会红 |

> ⚠️ **若将来给解析链路加缓存**，必须**同时**补这两个订阅并回写本节，
> 否则用户被移出部门后仍按旧子树可见，**且不会有任何报错**。

### 3.1 租户创建时建立租户管理员

```
M01 创建租户 → TenantCreatedEvent(tenantId, code, name, ownerUserId)
   → M03 订阅：为 ownerUserId 建立 TENANT_OWNER 分配
```

**注意**：`ownerUserId` 来自 M01 的创建请求，是**用户标识**而非账号。
M01 创建租户时尚无登录态，该标识在本模块通常还没有对应账号。

> **实现修正（编码阶段发现，与原稿设计不同）**：原稿写「建立角色分配但允许 userId
> 暂不存在」，但 `iam_user_role.user_id` 上有外键 `fk_iam_user_role_user`
> （`03-database-design.md` §3.5），**无账号时分配根本写不进去**。
> 因此实现改为：查不到账号时**跳过分配并记 INFO 日志**，待账号建立后由
> 运维脚本或管理界面补齐（`TenantProvisioningService.provisionTenantOwner`
> 可被直接调用，已按幂等实现）。
>
> 这样处理比「去掉外键」更稳妥：外键挡住的是「孤儿分配」——一条指向不存在用户的
> 授权记录会让权限展开与审计都失去依据。

### 3.2 员工离职停用账号

```
M02 标记离职 → EmployeeResignedEvent(tenantId, organizationId, employeeId, resignedAt, reason)
   → M03 订阅：查 employee.user_id → 停用账号 → 发 UserDisabledEvent
```

**幂等**：账号已禁用时重复处理直接返回，不报错（事件可能重复投递）。

---

## 4. 订阅关系总览

| 订阅方模块 | 订阅的事件 | 用途 |
|---|---|---|
| `Nexora_Audit` (M05) | 本模块全部事件 | 落审计 |
| `Nexora_Organization` (M02) | `UserCreatedEvent`、`UserDisabledEvent` | 回填 `employee.user_id`；同步账号状态 |
| `Nexora_Project` (M06) | `UserDisabledEvent` | 回收项目成员身份 |
| `Nexora_IAM` (本模块) | M01 `TenantCreatedEvent`；M02 `EmployeeResignedEvent` | 见 §3。⚠️ **不订阅** `DepartmentMovedEvent` / `DepartmentDisabledEvent`（§3.0，O-7） |

**当前阶段**：除本模块订阅 M01/M02 的事件外，其余订阅方在各自模块交付时接入。
本阶段需保证事件已发布且载荷完整，并用 `@ApplicationModuleTest` 验证。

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

## 5. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D36 | 租户创建时是否自动建账号 | 不建，只建角色分配 | 自动建账号（凭证从哪来存疑） |
| D37 | 登录失败事件是否含来源 IP | 含（排障必需） | 不含 |
| D38 | `PermissionDeniedEvent` 是否限流 | 是（高频，需限流后聚合） | 不限流 |
| D39 | 角色变更是否发细粒度事件 | 发（便于审计追溯） | 只发一个 RoleUpdatedEvent |
| D40 | 是否给 M02 补 `@NamedInterface("events")` | 是（本模块接入时一并做） | 改用 Facade 轮询 |
