# Nexora_Organization 事件契约

> 依据：实施文档 §4.2（模块之间只允许 Public API / Domain Event / Adapter 通信）
> 状态：设计稿

---

## 1. 事件机制

沿用 M01 的机制：Spring Modulith 进程内事件，订阅方通过 `@ApplicationModuleListener`
接收，事件在业务事务提交后发布。第一阶段不引入外部消息中间件。

| 规则 | 说明 |
|---|---|
| 事务边界 | 事件在业务事务提交后发布 |
| 载荷 | 只含标识与必要标量，不含实体对象 |
| 幂等 | 订阅方必须自行保证幂等 |
| 命名 | `{聚合}{过去式动词}Event` |

---

## 2. 事件清单

### 2.1 企业事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `OrganizationCreatedEvent` | 企业创建 | tenantId, organizationId, code, name | M05 Audit |
| `OrganizationUpdatedEvent` | 信息变更 | tenantId, organizationId | M05 Audit |
| `OrganizationDisabledEvent` | 停用 | tenantId, organizationId, reason | M05 Audit、M06 Project（该企业下项目标记不可用） |
| `OrganizationEnabledEvent` | 启用 | tenantId, organizationId, reason | M05 Audit |

### 2.2 部门事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `DepartmentCreatedEvent` | 创建 | tenantId, organizationId, departmentId, parentId | M05 Audit |
| `DepartmentMovedEvent` | 移动 | tenantId, organizationId, departmentId, oldParentId, newParentId | M05 Audit、M03 IAM（部门级数据范围需重建） |
| `DepartmentDisabledEvent` | 停用 | tenantId, organizationId, departmentId, reason | M05 Audit、M03 IAM |
| `DepartmentLeaderChangedEvent` | 负责人变更 | tenantId, organizationId, departmentId, oldLeaderId, newLeaderId | M05 Audit、M20 Notification |

> `DepartmentMovedEvent` 是**影响面最大**的事件：部门级数据范围依赖 `path` 前缀，
> 移动后子树内所有成员的可视范围都会变化，M03 IAM 必须重建相关缓存。

### 2.3 团队与岗位事件

| 事件 | 触发 | 载荷 |
|---|---|---|
| `TeamCreatedEvent` / `TeamDisabledEvent` | 团队变更 | tenantId, organizationId, teamId |
| `PositionCreatedEvent` / `PositionDisabledEvent` | 岗位变更 | tenantId, organizationId, positionId |

订阅方：M05 Audit。

### 2.4 员工事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `EmployeeCreatedEvent` | 档案创建（PENDING） | tenantId, organizationId, employeeId, employeeNo | M05 Audit |
| `EmployeeOnboardedEvent` | 转在职 | tenantId, organizationId, employeeId, hiredAt | M05 Audit、M20 Notification |
| `EmployeeResignedEvent` | 离职 | tenantId, organizationId, employeeId, resignedAt, reason | M03 IAM（停用账号）、M05 Audit、M06 Project（回收项目成员）、M20 Notification |
| `EmployeeDisabledEvent` | 禁用 | tenantId, organizationId, employeeId, reason | M03 IAM、M05 Audit |
| `EmployeeProfileUpdatedEvent` | 信息变更 | tenantId, organizationId, employeeId | M05 Audit |
| `EmployeePositionChangedEvent` | 岗位变更 | tenantId, organizationId, employeeId, oldPositionId, newPositionId | M05 Audit |

**`EmployeeResignedEvent` 是连锁反应最多的事件**：
停用账号、回收项目成员、通知相关人员。若某一步失败，需要人工介入补齐——
这是有意的：离职的连锁动作不应被静默吞掉。

### 2.5 归属关系事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `EmployeeDepartmentChangedEvent` | 部门归属增删改 | tenantId, organizationId, employeeId, departmentId, action | M03 IAM（数据范围变化）、M05 Audit |
| `EmployeeTeamChangedEvent` | 团队归属增删 | tenantId, organizationId, employeeId, teamId, action | M05 Audit |

`action` 取值：`ADD` / `REMOVE` / `SET_PRIMARY`。

### 2.6 邀请事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `InvitationSentEvent` | 发出邀请 | tenantId, organizationId, invitationId, email | M20 Notification（发送邮件） |
| `InvitationAcceptedEvent` | 接受邀请 | tenantId, organizationId, invitationId, employeeId, userId | M03 IAM（绑定账号）、M05 Audit |
| `InvitationRevokedEvent` | 撤销 | tenantId, organizationId, invitationId | M05 Audit |

**禁止在事件中携带邀请令牌**（§57）：令牌等同凭据，
事件会被日志与审计记录，写入即泄露。通知模块通过 `invitationId` 自行取用。

---

## 3. 订阅关系总览

| 订阅方模块 | 订阅的事件 | 用途 |
|---|---|---|
| `Nexora_Audit` (M05) | 全部事件 | 落审计 |
| `Nexora_IAM` (M03) | 员工离职/禁用、部门移动/停用、归属变更、邀请接受 | 账号生命周期与数据范围 |
| `Nexora_Project` (M06) | 员工离职、企业停用 | 回收项目成员身份 |
| `Nexora_Notification` (M20) | 员工入职/离职、部门负责人变更、邀请 | 发送通知 |
| `Nexora_Organization` (本模块) | `TenantCreatedEvent`（来自 M01） | 自动创建同名企业 |

**当前阶段**：除本模块订阅 M01 的 `TenantCreatedEvent` 外，
其余订阅方在各自模块交付时接入。本阶段需保证事件已发布且载荷完整，
并用 `@ApplicationModuleTest` 验证。

---

## 4. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D33 | 租户创建是否自动建企业 | 是，订阅 TenantCreatedEvent | 不建，由用户手动创建 |
| D34 | 部门移动是否发独立事件 | 是 | 复用 DepartmentUpdatedEvent |
| D35 | 离职连锁动作失败是否补偿 | 不自动补偿，记录并告警 | 引入 Saga |
| D36 | 邀请令牌是否进事件 | 不进（§57） | 进，便于通知模块直接用 |
