# Nexora_Project 事件契约

> 依据：实施文档 §4.2（模块间只允许 Public API / Domain Event / Adapter）、§44（URL 约定）、§16（M06 业务范围）
> 上游：`Nexora_Audit/06-event-contract.md` §1.1（审计的主路径是端口）、§3.3（给 M06+ 的判定流程）、§6.2（需修正的其它模块文档）
> 同层：`Nexora_Project/01-module-design.md` §10（审计清单）、`02-domain-model.md` §11（事件清单）、`05-permission-matrix.md` §10
> 状态：设计稿

---

## 1. 事件机制

### 1.1 基础设施

沿用 M01–M05 的机制：**Spring Modulith 进程内事件**，第一阶段不引入外部消息中间件。

| 项 | 约定 | 依据 |
|---|---|---|
| 注解 | 订阅方用 `@ApplicationModuleListener`（`org.springframework.modulith.events`） | M03 的 `EmployeeResignedListener`、M04 的 `SysCacheInvalidationListener` 均如此 |
| 事务边界 | 事件在业务事务**提交后**投递 | `@ApplicationModuleListener` 内含 `@TransactionalEventListener(phase = AFTER_COMMIT)` |
| 发布位置 | 持久化**之后**（`CommandSupport.publish`），订阅方默认 AFTER_COMMIT，因此事件到达时数据已落库 | `CommandSupport` 的 Javadoc |
| 载荷 | 只含**标识与必要标量**，不含实体对象、不含长文本、不含凭据 | §4.2；§57 |
| 命名 | `{聚合}{过去式动词}Event` | M01–M05 一致 |
| 幂等 | **订阅方必须自行保证幂等** | Spring Modulith 的投递可能重复（重试、多实例、事务边界） |

**本模块的依赖**：`spring-modulith-events-api`（由 `Nexora_App` 的 `spring-modulith-bom` 托管版本，当前 2.0.8）。
仓库中**未找到 `@EnableAsync`**——这影响事件监听器的线程模型，见 §6.1（~~**需查证**~~ **已查证：`@Async` 是 no-op，监听器同线程执行，缺陷路径当前不存在**）。

### 1.2 事件包与可见性（实现前提）

```text
com.nexora.project.domain.event          ← 本模块发布的事件
    package-info.java 标注 @NamedInterface("events")

com.nexora.project.api                   ← 对外 Facade
    package-info.java 标注 @NamedInterface("api")
```

| 规则 | 说明 |
|---|---|
| 其它模块**只能**引用 `com.nexora.project.api` 与 `com.nexora.project.domain.event` | 不得引用 `domain`（除 `event`）/ `application` / `adapter` / `infrastructure` |
| 该约束由架构测试强制 | `ApplicationModules.verify()`（`09-test-plan.md` §4.1） |
| M06 订阅 M02 的事件时，**只能**引用 `com.nexora.organization.domain.event` 与 `com.nexora.organization.api` | 与 M03 的 `EmployeeResignedListener` 做法一致（它同时 import 了 `organization.api.EmployeeSnapshot` 与 `organization.domain.event.EmployeeResignedEvent`） |

> **`@NamedInterface("events")` 是必须的**：Spring Modulith 默认把 `domain` 包视为内部实现，
> 不加命名接口时 M07/M08 无法 import M06 的事件类，`ApplicationModules.verify()` 会报
> 「非导出类型被引用」。M06 发布 12 个事件，**其中大部分当前没有订阅方**（§3.3）——
> 但这不改变它们必须被导出的结论，因为订阅方在 M07/M08/M09 交付时才出现。

### 1.3 本模块的三个事件相关类

| 类 | 位置 | 职责 |
|---|---|---|
| 12 个事件 record | `domain/event/` | 纯数据，无行为 |
| `OrganizationEventListener` | `adapter/input/event/` | 订阅 M02 的 4 个事件（§4） |
| （无发布者类） | — | 发布由 `application/command/*` 里的 `CommandSupport.publish` 完成，**不抽专门的发布器** |

**为什么不抽 `ProjectEventPublisher`**：M01–M05 都没有。发布是「在命令服务的正确位置调一次静态方法」，
抽一层只会让「事件在哪里发的」需要跳两次才能找到。**事件的唯一可信来源是命令服务**。

---

## 2. 关键澄清：审计走端口，不走事件（**本节比其余各节都重要**）

### 2.1 M06 的判定流程（照 M05 的 §3.3 走一遍）

M05 给出的判定流程：

```text
新模块要做审计？
   ├─ 动作发生在命令服务 / 应用服务里？
   │     → 用机制 A：CommandSupport.audit(auditPublisher, ...)   ✅ 默认
   └─ 动作发生在拦截器 / Filter / 异步链路 / Agent 回调里？
         → 该处没有 AuditEventPublisher
         → 用机制 B：发领域事件，M05 订阅
         → **必须先在 06-event-contract.md 登记**
```

**M06 的 16 个审计动作逐个过一遍**（动作清单见 `01-module-design.md` §10）：

| 动作 | 发生位置 | 机制 | 有订阅登记？ |
|---|---|---|---|
| `project.create` | `ProjectCommandService.create` | **A**（端口） | ❌ 无 |
| `project.update` | `ProjectCommandService.update` | **A** | ❌ |
| `project.archive` / `.unarchive` | `ProjectCommandService.archive/unarchive` | **A** | ❌ |
| `project.transfer-lead` | `ProjectCommandService.transferLead` | **A** | ❌ |
| `project.member.add` | `ProjectMemberCommandService.add` | **A** | ❌ |
| `project.member.remove` | `ProjectMemberCommandService.remove` | **A** | ❌ |
| `project.member.role-change` | `ProjectMemberCommandService.changeRole` | **A** | ❌ |
| `project.cycle.save` / `.close` | `ProjectCycleCommandService` | **A** | ❌ |
| `project.milestone.save` / `.delete` / `.complete` | `ProjectMilestoneCommandService` | **A** | ❌ |
| `project.label.save` / `.delete` | `ProjectLabelCommandService` | **A** | ❌ |
| `project.view.save` / `.delete` | `ProjectViewController` → `ProjectViewCommandService` | **A** | ❌ |
| `project.custom-field.update` | `ProjectCustomFieldCommandService` | **A** | ❌ |
| `project.doc-link.save` / `.delete` | `ProjectDocLinkCommandService` | **A** | ❌ |

**结论：16 个动作 100% 落在机制 A**——因为 M06 没有任何「拦截器 / Filter / 异步链路 / Agent 回调」形态的审计来源。
（对比 M05 自己：`PermissionDeniedEvent` 的订阅是机制 B，因为拒绝发生在 `PermissionCheckerImpl`，
那是一个被拦截器调用的组件，拿不到 `AuditEventPublisher`。）

### 2.2 因此 M06 的事件**没有一个是给 M05 的**

| 结论 | 内容 |
|---|---|
| M06 不登记任何「M05 订阅本模块事件」 | §8.1 的订阅关系总览里，`Nexora_Audit (M05)` 一行写「**不订阅**」 |
| M06 的 12 个事件的订阅方只有 M07/M08/M09/M20 | 见 §3.1 |
| **M06 不发「审计事件」** | 不定义 `ProjectAuditEvent` 之类的中间事件。**发事件不等于留痕**——事件的投递在业务失败时不发生，而失败类操作恰恰最需要审计（M05 的 §6.2 已明确这个系统性缺陷） |

### 2.3 为什么这条澄清必须写在 M06 的文档里

M05 的 §6.2 已经列出需要修正的文档：

| 文档 | 现状 | 需改为 |
|---|---|---|
| `Nexora_IAM/06-event-contract.md` §4 | `Nexora_Audit (M05)` → 「订阅本模块全部事件」 | `PermissionDeniedEvent`（仅此一个） |
| `Nexora_System/06-event-contract.md` §4 | 同上 | **不订阅** |
| `Nexora_Organization/06-event-contract.md` §3 | 「`Nexora_Audit` (M05) \| **全部事件** \| 落审计」 | **不订阅** |
| `Nexora_Tenant/06-event-contract.md` §4 | 同上（若存在） | **不订阅** |

**M06 是第一个「从零开始、照着 M05 的指导设计」的模块**，因此 M06 的文档是这条规则的**第一个正面样本**：

> 后续模块（M07–M09、M10+）的作者会同时看到 M03/M04/M02 的**错误表述**（若未修正）
> 和 M05/M06 的**正确表述**。**修正 M02/M03/M04 的文档不是「顺手做的清理」，而是
> 「防止后续 10 个模块重复同一个缺陷」的必要动作。**

**不修正的后果（具体化）**：M07 的作者照着 `Nexora_Organization/06-event-contract.md` §3
的「M05 订阅全部事件」写文档，于是 M07 只发事件、不调 `CommandSupport.audit`。
结果：M07 的**失败类操作审计全为空**（事件在事务回滚时不投递），
而成功类操作的审计条数与 M06 的口径不一致（一个走事件、一个走端口）。
**这个缺陷在开发环境不可见**（量小、几乎不失败），只在生产的事故复盘时暴露。

### 2.4 本模块的审计实现约束（摘要，完整清单见 `01-module-design.md` §10）

| # | 约束 |
|---|---|
| 1 | 调用点必须在**持久化之后**（否则会出现「审计说改了、实际没改」——事务回滚） |
| 2 | `resourceType` 固定传 `"project"`（`CommandSupport.audit` 的第一个业务参数） |
| 3 | `action` 形如 `project.member.remove`（`模块.实体.动作`） |
| 4 | `detail` **禁止**写入自定义字段的**值**（可能是租户的任意文本，M05 的脱敏只认键值形态） |
| 5 | `detail` **必须**含 `asRole`（`GOVERNOR` / `OWNER` / `MEMBER` / …），见 `05-permission-matrix.md` §9.3 |
| 6 | **不得**在 M06 里发 `PermissionDeniedEvent`（M03 的唯一埋点在 `PermissionCheckerImpl.require`），见 `05-permission-matrix.md` §10.2 |

---

## 3. M06 发布的事件

### 3.1 清单（12 个）

| # | 事件 | 触发 | 载荷 | 订阅方（当前 / 预期） |
|---|---|---|---|---|
| 1 | `ProjectCreatedEvent` | 项目创建成功 | `tenantId`, `projectId`, `organizationId`, `code`, `leadEmployeeId`, `occurredAt` | 无 / M07/M08/M09 |
| 2 | `ProjectUpdatedEvent` | 基本信息变更 | `tenantId`, `projectId`, `changedFields`, `occurredAt` | 无 / M07/M08 |
| 3 | `ProjectArchivedEvent` | 归档 | `tenantId`, `projectId`, `occurredAt` | 无 / **M07/M08/M09**、M20 |
| 4 | `ProjectUnarchivedEvent` | 恢复归档 | `tenantId`, `projectId`, `occurredAt` | 无 / M07/M08/M09 |
| 5 | `ProjectLeadChangedEvent` | 负责人变更 | `tenantId`, `projectId`, `oldLeadEmployeeId`, `newLeadEmployeeId`, `occurredAt` | 无 / M20 |
| 6 | `ProjectMemberAddedEvent` | 成员加入 | `tenantId`, `projectId`, `employeeId`, `role`, `occurredAt` | 无 / M20 |
| 7 | `ProjectMemberRemovedEvent` | 成员移除 / 离职回收 | `tenantId`, `projectId`, `employeeId`, `reason`, `occurredAt` | 无 / M20 |
| 8 | `ProjectMemberRoleChangedEvent` | 项目角色变更 | `tenantId`, `projectId`, `employeeId`, `oldRole`, `newRole`, `occurredAt` | 无 / M20 |
| 9 | `ProjectCycleStatusChangedEvent` | 迭代状态变更 | `tenantId`, `projectId`, `cycleId`, `status`, `occurredAt` | 无 / M08 |
| 10 | `ProjectMilestoneCompletedEvent` | 里程碑完成 | `tenantId`, `projectId`, `milestoneId`, `occurredAt` | 无 / M08、M20 |
| 11 | `ProjectLabelChangedEvent` | 标签增删改 | `tenantId`, `projectId`, `labelId`, `action`, `occurredAt` | 无 / M08 |
| 12 | `ProjectViewChangedEvent` | 视图增删改 | `tenantId`, `projectId`, `viewId`, `action`, `occurredAt` | 无 / （第一阶段无） |

**与 `02-domain-model.md` §11.1 完全一致**。`ProjectRole`（项目角色）在事件里以**字符串**传递
（`04-api-contract.md` D61：松耦合，M06 加角色值不会让 M20 编译失败）。

### 3.2 两个最重要的事件

#### `ProjectArchivedEvent`（**本模块唯一被跨模块一致性依赖的事件**）

```text
M06 归档项目 P12
   → ProjectArchivedEvent(tenantId, projectId = 12)
      → M07 需求：把 P12 下的需求全部转只读
      → M08 任务/缺陷：把 P12 下的任务全部转只读
      → M09 测试用例：同上
      → M20 通知：通知项目成员「项目已归档」
```

| 项 | 内容 |
|---|---|
| 为什么重要 | 它是 M07/M08/M09「项目归档后内容只读」这条规则的**唯一触发源**。M06 的守卫（`ProjectLifecyclePolicy`）**管不到别的模块的表** |
| 若事件丢失 | M07/M08 的数据在项目归档后**仍可写**——而 M06 无法察觉（跨模块） |
| 因此的硬要求 | ① 必须在**事务提交后**投递（AFTER_COMMIT），否则会出现「M07 转只读了但 M06 的归档事务回滚」；② 订阅方**必须幂等**（重复收到只是重复设只读，无害）；③ **M07/M08 的订阅方不得依赖事件里的其它信息**——载荷刻意只有 `tenantId` + `projectId`，需要项目名时自己经 `ProjectQueryFacade` 取 |
| 反向的缺口（**必须承认**） | **M06 无法保证 M07/M08 一定收到**（进程内事件，无持久化、无重试）。第二阶段的缓解方案见决策 D96 |

#### `ProjectMemberRemovedEvent`（`reason` 字段是刻意的）

| `reason` 取值 | 来源 | 审计差异 |
|---|---|---|
| `MANUAL` | 人工移除（`DELETE /projects/{id}/members/{mid}`） | **有审计**（`project.member.remove`，高危，二次确认） |
| `RESIGNED` | M02 的 `EmployeeResignedEvent` 触发的回收 | **无审计**（系统派生动作，起因已在 M02 的 `EmployeeResignedEvent` 审计里）——见 §4.5 |

> **同一事件、两种原因、审计待遇不同**，这是刻意的：审计回答「**谁**在什么时候做了什么」。
> 人工移除有「谁」，离职回收没有「谁」（或只有 `system`）——它的「谁」是「那个离职的员工自己」，
> 而这件事已经由 M02 的审计覆盖。**在 M06 再记一条，只会让审计里出现两条因果相同的记录**（M05 §3.2 的重复落库风险）。

### 3.3 诚实说明：M06 发 12 个事件，当前几乎没有订阅方

| 事实 | 说明 |
|---|---|
| 当前订阅方数量 | **0**（M07/M08/M09/M20 均未交付） |
| 为什么仍然要发 | ① M07/M08/M09 交付时**不能倒逼 M06 改代码**——补发事件意味着改命令服务、重跑回归；② 事件是 M06 对外的**稳定契约**，交付后补发是破坏性变更（订阅方要重新对齐） |
| 为什么不怕「发了没人收」的代价 | 进程内事件的成本是「构造一个 record + 一次 `ApplicationEventPublisher.publishEvent`」，**没有 IO、没有序列化**。相比「M07 交付时才发现要改 M06」的代价，可以忽略 |
| **但有一个真实代价** | 12 个事件类 + 12 段载荷 Javadoc 需要维护，且**没有测试能验证载荷是否够用**（订阅方未存在）。缓解：§9.3 的「事件载荷评审清单」 |

**可裁剪候选（决策 D95）**：`ProjectViewChangedEvent` 是唯一一个「预期订阅方在第一阶段完全没有」的事件
（M08 的视图渲染不需要知道别的项目改了视图——视图是**个人的配置**）。**记为可裁剪候选**，
但本稿仍发，理由同上：删除事件比新增事件更容易（删除只需确认无订阅方）。

### 3.4 载荷设计的四条禁令

| 禁令 | 理由 | 违反的后果 |
|---|---|---|
| **不含实体对象** | §4.2 | 订阅方会依赖实体字段，M06 改表结构就编译失败——事件失去「稳定契约」的意义 |
| **不含 `description` / `goal` 等长文本** | 事件会进日志（`LoggingAuditEventPublisher` 与 Modulith 的调试日志） | 长文本让日志膨胀；且项目描述可能含内部信息，进日志等于外泄面扩大 |
| **不含自定义字段取值** | 取值由 M04 权威持有（`entityType = project`） | 事件里带一份 = 两套真相。需要取值的一方走 M04 的 `CustomFieldFacade`（与 M04 的 `ConfigChangedEvent` 不带配置值同一思路） |
| **不含凭据 / URL 里的敏感参数** | §57 | `ProjectDocLink` 的 `url` **不进事件**（见下） |

**`ProjectDocLink` 为什么没有事件**：文档链接的 `url` 可能含**预签名参数**（如对象存储的临时令牌）。
事件会被日志记录，写入即泄露。**且它没有订阅方需求**（M07/M08 不需要知道项目的文档链接变了）。
**记为决策 D94**：若将来需要，事件只带 `docLinkId`，不带 `url`。

---

## 4. M06 订阅的事件（4 个，全部来自 M02）

### 4.1 清单

| # | 事件 | 载荷 | M06 的处理 | 幂等策略 |
|---|---|---|---|---|
| 1 | `EmployeeResignedEvent` | `tenantId`, `organizationId`, `employeeId`, `resignedAt`, `reason`, `occurredAt` | 把该员工在**所有项目**里的成员置 `INACTIVE`（`leftReason = RESIGNED`）；若某项目因此失去最后一个 `ACTIVE OWNER` → 记 `WARN` + 指标（**不拒绝**） | 按 `(tenantId, employeeId, member_status = ACTIVE)` 批量更新，已是 `INACTIVE` 则自然跳过（**天然幂等**） |
| 2 | `EmployeeDepartmentChangedEvent` | `tenantId`, `organizationId`, `employeeId`, `departmentId`, `action` | 刷新该员工在**所有项目**里的 `department_id` / `department_path` 快照 | 按 `(tenantId, employeeId)` 覆盖写（**幂等**，后写覆盖前写） |
| 3 | `DepartmentMovedEvent` | `tenantId`, `organizationId`, `departmentId`, `oldParentId`, `newParentId`, `occurredAt` | 按旧前缀 → 新前缀刷新所有相关成员的 `department_path` 快照 | 前缀替换（**幂等**：同一事件重复投递，第二次找不到旧前缀，影响 0 行）；**需要先查 M02 取新路径** |
| 4 | `OrganizationDisabledEvent` | — | ⚠️ **不订阅（O-60 结案，2026-10-31）**：M06 **没有**企业名缓存，因此没有可失效的东西；「停用 = 不再允许新开通，**不冻结存量数据**」 | 不适用 |

> **M02 的事件契约明确要求 M06 订阅前两个**（`Nexora_Organization/06-event-contract.md` §2.4 与 §2.5）：
> 「`EmployeeResignedEvent` … 订阅方：M03 IAM（停用账号）、M05 Audit、**M06 Project（回收项目成员）**、M20 Notification」。
> 因此这两个订阅是**既有约定**，不是本稿新加的。
>
> **但 M02 的 §2.2 漏了 M06**：`DepartmentMovedEvent` 的订阅方只写了「M05 Audit、M03 IAM」，
> 而 M06 必须订阅它（否则 `department_path` 前缀失效 → 可见性错位）。
> **这是需要修正 M02 文档的第二处**（第一处是 §3 的「M05 订阅全部事件」）——见 §8.2。

### 4.2 逐个事件的处理细节

#### 4.2.1 `EmployeeResignedEvent`

```text
① 按 (tenantId, employeeId, member_status = 'ACTIVE') 查出所有成员行
② 逐行置 INACTIVE，leftReason = 'RESIGNED'，leftAt = event.resignedAt()
③ 对每个受影响的项目，检查是否还有 ACTIVE 的 OWNER
     否 → log.warn("项目 {} 失去最后一个负责人（员工 {} 离职）", projectId, employeeId)
          + 指标 project.ownerless（按 tenantId 聚合）
④ 发布 ProjectMemberRemovedEvent(reason = RESIGNED)  ← 每个项目一条
```

| 关键决策 | 内容 |
|---|---|
| **不拒绝**（与人工移除不同） | 离职是**既成事实**，无法「拒绝」。因此不变式 2 的准确表述是「**不允许通过项目成员操作把负责人减到 0**」，而不是「负责人数量恒 ≥ 1」（`02-domain-model.md` §3.5） |
| **不自动转移负责人** | 自动转给创建者可能转给已离职者（`02-domain-model.md` D34 已排除）。**正确做法是告警 + 人工接管**，而接管路径由「治理者」规则提供（`05-permission-matrix.md` §6.5） |
| `leftAt` 用 `event.resignedAt()` 而非 `now()` | 离职时间由 M02 权威给出。用 `now()` 会让「事件延迟投递」时记录错误的离职时间 |
| **审计** | **不发**（见 §4.5） |
| 员工**不在任何项目**时 | 静默返回（`update` 影响 0 行）。**不是错误**——大部分员工不参与项目 |

#### 4.2.2 `EmployeeDepartmentChangedEvent`

```text
① 按 (tenantId, employeeId) 查出所有成员行（**含 INACTIVE 的**，见下）
② 对每一行，重新解析该员工在当前部门的快照
     → 调 M02 的 OrganizationQueryFacade.findEmployee(tenantId, employeeId)
     → 取 EmployeeSnapshot 里的部门归属（**已查证：含 `primaryDepartmentId`，不含 `path`**）
③ 覆盖写 department_id / department_path
```

| 关键决策 | 内容 |
|---|---|
| `action` 的三个取值如何处理 | `ADD` / `REMOVE` / `SET_PRIMARY` 都**统一处理**：无论哪种变更，都以「当前的主部门」为准重算快照。**不按 `action` 分支**——否则三种变更三种逻辑，必然漏一种 |
| 为什么**含 INACTIVE 成员** | 已离职成员的 `department_path` 也需要保持正确吗？**不需要**——但**保留更新是无害的**（覆盖写），而**刻意跳过会增加分支**。本稿选择「统一更新」，理由是「少一个分支比少一次写入重要」（`project_member` 的行数少，写入成本可忽略） |
| `organizationId` 的用途 | 事件的 `organizationId` 是**员工所属企业**。若与成员行的项目企业不一致，说明员工跨企业调动——**这属于异常**，记 `WARN` 但仍更新快照（快照是事实，不是权限） |
| **审计** | **不发**（数据维护动作，不是业务动作） |

> **已查证（Q4，2026-09-18）**：`EmployeeSnapshot` **含部门 id**（`primaryDepartmentId`，`EmployeeSnapshot.java:26,43`），
> **不含 `path`**（Javadoc `:9-11` 明示「刻意不返回部门 / 团队关系集合」）。
> `path` 只存在于 `DepartmentSnapshot.path`（`DepartmentSnapshot.java:14,27`），须经
> `OrganizationQueryFacade.listDepartments` / `listSubtree`（`OrganizationQueryFacade.java:61,71`）获取。
> **建议实现**：用 `listDepartments(tenantId, organizationId)` **一次性**建 `departmentId → path` 映射
> （随 `DepartmentMovedEvent` 失效），**不要**逐员工调用（N+1）。详见 `10-open-questions.md` Q4 与 §3 **E4**。
> ~~这是 M06 编码前的阻塞项~~ **阻塞点已消除（方案已定），但必须在编码时按上述方式实现。**

#### 4.2.3 `DepartmentMovedEvent`（**最容易写错的一个**）

```text
事件只给 departmentId 与 old/new parentId，**不给路径**
   → M06 需要：
      a) 查 M02 取该部门的**新 path**（如 OrganizationQueryFacade.findDepartment(...)）
      b) 用「旧 path 前缀」匹配所有成员行
         → 旧 path 从哪里来？**M06 自己的快照列**（department_path LIKE '/1/5/%'）
            ⚠️ 但如果 M06 不知道旧 path，怎么拼前缀？
      c) 把匹配到的行的 department_path 前缀替换为新 path
```

**问题：M06 不知道旧 path。** 三种解法：

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿）** | 按 `department_id` 匹配**直接成员**，再按 `department_path LIKE '%/<deptId>/%'` 匹配**子树成员** | ① `LIKE '%/<id>/%'` **无法走索引**（前导通配符）→ 全表扫描 `project_member`；② 但 `department_path` 里含 `<deptId>/` 的行数通常很少，且可以用 `department_id = deptId` 先缩范围 |
| B | M06 额外落一列 `department_root_id`（成员所在**根部门**的 id），按它匹配 | 需要加列 + 维护；且「根部门」的定义在跨企业时不稳定 |
| C | 让 M02 在事件里带上 `oldPath` 与 `newPath` | **最干净**，但要改 M02 的事件载荷（M02 的 `DepartmentMovedEvent` 当前只有 `oldParentId`/`newParentId`）——**记为待反馈 M02 的改进项** |

**本稿选 A**，并在 `09-test-plan.md` §3.3 用 `EXPLAIN` 断言查询计划（若无索引可用，
需接受全表扫描并**在 `project_member` 的行数上设护栏**——成员上限 500/项目、项目数数百 →
单租户 `project_member` 行数在 10⁴–10⁵ 量级，全表扫描可接受）。

> **方案 C 是长期正确的做法**（M02 是路径的权威，让权威方给出路径比让消费方猜更可靠）。
> **记为决策 D92**，并在 §8.2 的「需要 M02 改动」里登记。

**`DepartmentMovedEvent` 的另一个陷阱：新旧路径的子树**

```text
部门 5 从 /1/ 移到 /3/ 下：
  旧 path: /1/5/     新 path: /3/5/
  子树成员的旧 path: /1/5/9/   新 path: /3/5/9/
  
  错误的做法：只把 '/1/5/' 替换成 '/3/5/'
     → '/1/5/9/' 变成 '/3/5/9/'  ✅ 正确
     → 但若用字符串替换 '/1/5' → '/3/5'（无尾斜杠）
        → '/1/50/' 变成 '/3/50/'  ❌ **误改！**
```

**规范**：替换的匹配串与替换串**都必须以 `/` 结尾**，且用 SQL 的 `overlay` / `regexp_replace` 时
必须锚定前缀（`^/1/5/`）。**这条与 `05-permission-matrix.md` §7.4 坑一是同一个坑的两处表现**。

#### 4.2.4 `OrganizationDisabledEvent`（⚠️ **不订阅**）

```text
① **不订阅**（O-60，2026-10-31）：本模块没有企业名缓存，没有可失效的东西
② **不改任何项目数据**（已有项目保持可读，只是不能再在其下新建项目）
```

| 关键决策 | 内容 |
|---|---|
| 为什么不改项目状态 | 企业停用是**组织侧**的动作。项目**仍属于**该企业（归属是事实），只是该企业不再可用。若把项目一并标记为不可用，企业**重新启用**时要恢复——而恢复的判据（哪些项目是「因停用而标记的」）需要额外的状态位，复杂度远超收益 |
| 新建项目的拦截 | `ProjectCommandService.create` 调 `OrganizationQueryFacade.findOrganization` 后校验状态，已停用返回 `PROJECT_ORGANIZATION_DISABLED`（409）。**这是「实时校验」，不是「靠事件标记」** |
| 为什么文档曾写「订阅它」 | 原稿假设有一个企业名缓存 `nexora:project:org:{...}`。**实现从未建过这个缓存**（全仓无该键），订阅也就无从谈起 —— 文档承诺与实现不一致，以「不订阅」结案 |
| 列表页怎么显示企业名 | 实时调 M02 的门面（无缓存）⇒ **停用后立即显示为「已停用」**，不存在「缓存陈旧」的问题 |
| **审计** | **不发**（缓存操作） |

> **`OrganizationEnabledEvent` 为什么不订阅**：本稿**不缓存「已停用」这个状态**——
> 缓存里只存企业名（`name`），可用性由实时查询判断。因此启用时**无需失效任何东西**。
> 若将来把可用性也放进缓存，则必须同时订阅启用事件（**这是一个需要写进代码注释的联动约束**）。

### 4.3 明确不订阅的事件

| 不订阅 | 原因 |
|---|---|
| M03 的任何业务事件（`RoleAssignedEvent`、`RolePermissionChangedEvent` 等） | **权限与数据范围必须实时读**（`01-module-design.md` §8）。缓存或订阅都会引入「权限变更后旧范围仍生效」的窗口——而权限变更必须立刻生效 |
| M04 的 `CustomFieldDefinitionChangedEvent` | 字段定义**不缓存**（走 M04 自己的缓存与失效链路），订阅是空转 |
| M04 的 `ConfigChangedEvent` | 本模块的配置读取走 M04 的两级配置服务（含缓存），M06 不自行缓存配置 |
| M04 的 `MenuCatalogChangedEvent` | 菜单由 M03 的 `VisibleMenuAssembler` 按需组装，M06 不缓存菜单 |
| M02 的 `EmployeeDisabledEvent` | **禁用是临时的**（如停职调查）。禁用期间账号登录不了（M03 已处理），但**成员身份应保留**——否则恢复时会丢掉所有项目角色（`02-domain-model.md` §3.5） |
| M02 的 `EmployeeOnboardedEvent` | 入职不自动加项目（没有任何「该加哪个项目」的判据） |
| M02 的 `OrganizationEnabledEvent` | 见 §4.2.4 |
| M01 的 `TenantCreatedEvent` | M06 不预置任何项目数据（`01-module-design.md` §9） |
| M05 的任何事件（`HighRiskOperationRecordedEvent` 等） | 依赖方向反了（M05 在 M06 之上）；且 M06 不需要知道审计 |
| **M07 / M08 / M09 的事件** | 依赖方向禁止（`01-module-design.md` §1）。**M06 不得订阅下游模块** |

### 4.4 订阅方**不得**调用本模块的命令服务

```text
OrganizationEventListener（AFTER_COMMIT，可能在异步线程）
   → 若调用 ProjectMemberCommandService.markMemberLeft(...)
      → 命令服务内部调 CommandSupport.audit(...)
         → CommandSupport.audit 读 TenantContext.get()  ← **ThreadLocal**
            → 异步线程里为 null
               → AuditTenant.normalize(null) → id = 0（**平台级**）
                  → 审计记录落到 tenant_id = 0
                     → **租户管理员在审计页看不到这条记录**
                        → 不报错、不告警（只多一个 TENANT_UNRESOLVED 归一标记）
```

**这是本稿识别出的一个具体缺陷路径。** 相关代码事实：

| 事实 | 位置 |
|---|---|
| `CommandSupport.audit` 内部取 `TenantContext.get()`，**不提供显式 `tenantId` 参数** | `Nexora_Core/.../application/CommandSupport.java:105` |
| `TenantContext` 是 `ThreadLocal`，注释明确「通过 `set(String)` 由认证链路写入，业务代码只读」 | `Nexora_Core/.../tenant/TenantContext.java:16,26` |
| `AuditTenant.normalize(null)` → `new AuditTenant(0, false)`（平台级，`resolved = false`） | `Nexora_Audit/.../domain/model/AuditTenant.java:48-51` |
| 若异步执行，`TenantContext` 为空；~~是否异步取决于 `@EnableAsync` 是否生效~~ **已查证：`@EnableAsync` 全仓缺失 → `@Async` no-op → 同线程执行 → `TenantContext` 非空 → 该缺陷路径当前不存在** | 见 §6.1（**已查证**） |

**M06 的处理（决策 D89）**：

| 处理 | 内容 |
|---|---|
| 订阅方**只操作仓储**，不调用命令服务 | 与 `02-domain-model.md` §11.3 一致。因此订阅方**不产生审计**，也就没有租户归属问题 |
| 订阅方**不发事件**吗？ | **要发**——`ProjectMemberRemovedEvent` / `ProjectMemberRoleChangedEvent` 由订阅方直接调 `ApplicationEventPublisher`（不走命令服务）。事件载荷**显式带 `tenantId`**（来自 M02 的事件），因此订阅方拿不到 ThreadLocal 也没关系 |
| 若评审要求订阅方也留审计 | **正确做法是修 Core**：给 `CommandSupport.audit` 增加显式租户的重载（`audit(publisher, tenantId, resourceType, action, resourceId, highRisk, detail)`）。**在 M06 里 `TenantContext.set(...)` 是错的**——那会违反 `TenantContext` 的「业务代码只读」约定，且在异步线程池里需要 `finally` 清理，漏清理会**串租户** |

**这条缺陷**对 M03 也成立：`EmployeeResignedListener` 调用了 `userCommandService.disableUser(...)`，
若监听器是异步的，那条「离职停用账号」的审计会落到平台级。~~**记为需查证 Q5**~~ **已查证 Q5（2026-09-18）：`@EnableAsync` 全仓缺失 → `@Async` no-op → 监听器同线程执行 → `TenantContext` 非空 → 该审计缺陷当前不存在**——
若确认异步，这是一个**既有的、影响 M03 与 M06 的**缺陷，应统一修 Core。

### 4.5 订阅方产生的审计：三条规则

| 场景 | 是否审计 | 理由 |
|---|---|---|
| 离职回收项目成员（`reason = RESIGNED`） | **否** | 起因（员工离职）已在 M02 的 `EmployeeResignedEvent` 审计里。M06 再记一条会产生「因果相同的两条记录」 |
| 部门变更刷新快照 | **否** | 数据维护动作（把缓存列刷新到与事实一致），不是业务动作。审计记录数据维护动作会淹没真实业务动作 |
| 企业停用失效缓存 | **否** | 缓存操作 |
| **`project.ownerless` 告警**（项目失去最后一个负责人） | **否**（但必须记 `WARN` 日志 + 指标） | 它是**告警**不是操作。告警的通道是日志与指标，不是审计表 |

> **这三条规则的统一原则**：**审计记录「人的决定」，不记录「系统的派生结果」。**
> 派生结果需要可观测性时，用日志 + 指标——那是可观测性的工具，审计是合规与追责的工具。
> 混用会让审计表变成「什么都有一点、什么都查不清」的日志表。

---

## 5. 幂等

### 5.1 逐事件幂等策略

| 事件 | 幂等键 | 策略 | 重复投递的后果 |
|---|---|---|---|
| `EmployeeResignedEvent` | `(tenantId, employeeId, member_status = 'ACTIVE')` | `UPDATE ... WHERE member_status = 'ACTIVE'`——第二次影响 0 行 | 无（0 行更新） |
| `EmployeeDepartmentChangedEvent` | `(tenantId, employeeId, projectId)` | 覆盖写（后写覆盖前写，值相同） | 无（写同样的值） |
| `DepartmentMovedEvent` | `(tenantId, departmentId, oldPath)` | 前缀替换；第二次找不到旧前缀 | 无（0 行更新） |
| `OrganizationDisabledEvent` | `(tenantId, organizationId)` | 删缓存键 | 无（删不存在的键是 no-op） |

### 5.2 为什么 M06 的订阅**天然幂等**（不是靠去重表）

| 论点 | 内容 |
|---|---|
| 三条订阅都是**「把状态设为某个值」而不是「把状态加一」** | 赋值是幂等的，自增不是。**这是选择「覆盖写」而不是「增量改」的直接收益** |
| **不引入去重表** | 去重表需要 `(eventId, consumer)` 唯一约束 + 清理策略，且引入「处理成功但去重表写入失败」的新故障模式。**M06 的四个订阅都不需要它** |
| 例外：`ProjectMemberRemovedEvent` 的发布 | 若事件重复投递，M06 会**重复发布** `ProjectMemberRemovedEvent`。但**发布是幂等的**（M20 收到两条「成员被移除」通知，后果是重复通知，不是数据错误） |
| **明确不做「已处理事件」记录** | 与 M05 对 `PermissionDeniedEvent` 刻意不去重同一思路（M05 §5.1）：**重复的代价小于误去重的代价** |

> **一条需要注意的边界**：若 M02 的事件投递**跨事务**（事件在 M02 的事务提交后、
> M06 的处理事务提交前，M06 进程崩溃），M06 的更新会丢失且**不会重投**。
> 进程内事件**没有持久化与重试**——这是第一阶段接受的限制（见决策 D96）。

---

## 6. 顺序与一致性

### 6.1 AFTER_COMMIT 的语义与后果（**已查证**）

| 项 | 内容 |
|---|---|
| 已知 | 订阅方用 `@ApplicationModuleListener`，它内含 `@TransactionalEventListener(phase = AFTER_COMMIT)` |
| 已知 | 仓库中**未找到 `@EnableAsync`**；~~也**未引入 `spring-modulith-starter-core`**（只有 `spring-modulith-events-api`）~~ → **更正（2026-09-18 查证）：`spring-modulith-starter-core` 已在 `Nexora_Core/pom.xml:47` 引入**，另 `spring-modulith-events-api` 在 `backend/pom.xml:278`。见 `10-open-questions.md` §3 **E2** |
| **已查证（Q5）** | 官方 Javadoc 确认 `@ApplicationModuleListener` **确实** meta-annotate 了 `@Async` + `@Transactional(REQUIRES_NEW)` + `@TransactionalEventListener`；而 Spring Framework 规定 `@Async` 需 `@EnableAsync` 才生效，本仓**全仓 0 处 `@EnableAsync`**（启动类 `NexoraApplication.java:18` 只有 `@SpringBootApplication`）→ **`@Async` 是 no-op** → 订阅方在**原请求线程**执行（AFTER_COMMIT 但同线程）→ `TenantContext` **仍在** → **§4.4 的缺陷路径当前不存在**。<br>来源：`10-open-questions.md` Q5（含官方 URL 与仓库行号） |
| 验证方式 | ~~在 `OrganizationEventListener` 里打日志输出 `Thread.currentThread().getName()` 与 `TenantContext.get()`，跑一次集成测试观察~~ → **建议保留该测试**：它把「当前结论」固化为可重复证据，并在有人加 `@EnableAsync` 时立刻变红 |
| **无论哪种结果，M06 的设计都不变** | §4.4 的「订阅方不调命令服务、直接操作仓储、事件显式带 `tenantId`」**在两种情况下都正确**。这正是本稿采用该设计的原因——**它不依赖这个未确认的事实** |
| **新增约束（建议）** | 在 M06 监听器代码注释里写明「**不得**加 `@EnableAsync`」——否则缺陷立即出现（`CommandSupport.audit` 只取 `TenantContext` ThreadLocal，`CommandSupport.java:105`） |

**AFTER_COMMIT 的两个确定性后果**

| 后果 | 说明 | M06 的应对 |
|---|---|---|
| 事件到达时数据已落库 | 订阅方读到的是已提交的状态 | ✅ 无需额外处理 |
| **业务事务回滚时事件不投递** | 这是 AFTER_COMMIT 的定义 | M06 的发布点都在持久化之后、事务提交前——**若事务回滚，事件不发，数据也没改**，两者一致。**这正是「审计不走事件」的根本原因**（失败操作必须留痕，而失败操作恰恰不会发事件） |

**一个真实的顺序陷阱**：`@TransactionalEventListener(AFTER_COMMIT)` 默认 `fallbackExecution = false`——
**若 M02 在事务外发布事件，M06 的订阅方不会被调用**（静默）。

| 风险 | M06 的应对 |
|---|---|
| M02 的某个命令服务忘了加 `@Transactional` → 事件不投递 → M06 的快照不刷新 | **M06 无法在运行时检测**。缓解：① `09-test-plan.md` §6 用 `@ApplicationModuleTest` 验证「发布后订阅方被调用」；② **`project_member.department_path` 的对账任务**（见决策 D97）能发现快照长期未刷新 |

### 6.2 模块启停期间的事件丢失（**这是一个真实缺口**）

```text
nexora.modules.project.enabled = false
   → M06 的 OrganizationEventListener Bean 不存在
      → M02 的 EmployeeResignedEvent / EmployeeDepartmentChangedEvent / DepartmentMovedEvent
        **无人消费**
         → 期间离职的员工，其成员身份**永久保留 ACTIVE**
         → 期间变更/移动的部门，快照**永久过期**
   → 重新启用后：
      ❌ 没有补偿机制（事件已丢失，进程内事件不持久化）
```

| 后果 | 严重性 |
|---|---|
| 离职员工的成员身份保留 | **中**。他已经登录不了（M03 已停用账号），所以不构成越权；但他仍出现在成员列表、仍占成员数、**若他是负责人则项目无人负责** |
| 部门快照过期 | **高**。`department_path` 过期会让可见性**扩大或缩小**——扩大即越权（新部门的成员看到不该看的项目） |

**M06 的应对（决策 D97）**：启用时的**对账（reconcile）**

| 项 | 内容 |
|---|---|
| 触发 | ① 模块启用时的 `ApplicationReadyEvent`（一次性）；② 手动触发的运维接口（**本阶段不做**） |
| 对账内容 | ① 把所有 `member_status = ACTIVE` 且对应员工已离职（`OrganizationQueryFacade.isActiveEmployee` 为 false）的成员置 `INACTIVE`；② 刷新所有 `ACTIVE` 成员的 `department_id` / `department_path` |
| 成本 | 单租户 `project_member` 行数 10⁴–10⁵；每行一次 `findEmployee` → **需要批量接口**（记为 M02 改进项，见 §8.2） |
| **本阶段的选择** | **不做自动对账**（依赖 M02 的批量接口，未交付）。**改为**：启用时打 `WARN` 日志提示「模块曾被禁用，快照可能过期」，并把「手工对账」写进运维手册 |
| 为什么不用定时任务兜底 | 定时任务会把「事件投递失败」这个**需要被看见**的问题变成「过一会儿自己好了」——掩盖缺陷。**明确记 WARN 比自动修复更重要** |

> **这是本稿的一处主动收缩**（第 4 处，前 3 处见 `01-module-design.md` §15）：
> **模块禁用期间的数据一致性不做自动修复**，理由是「依赖未交付的批量接口」+「自动修复会掩盖问题」。
> 恢复条件：M02 提供批量员工查询接口后。

### 6.3 处理失败怎么办（**不重试**）

| 项 | 选择 | 理由 |
|---|---|---|
| 重试 | **不重试** | 进程内事件没有持久化，Modulith 的重试需要 `spring-modulith-events-jpa`（事件持久化到库）——**本阶段未引入** |
| 失败处理 | 记 `ERROR` 日志 + 指标 `project.event_handle_failed`，**并让异常向外抛**（让 Modulith 记录投递失败） | 吞掉异常会让「快照没刷新」变成静默缺陷 |
| 人工补齐 | 运维手册记录「如何手工刷新快照」的 SQL / 脚本 | 与 §6.2 的对账同一入口 |
| **为什么不引入事件持久化** | 它需要一张 `event_publication` 表 + 定期清理 + 「已发布但未消费」的监控。**M06 的四个订阅都不影响核心业务正确性**（最坏是快照过期 + 告警），不值得为它引入一整套基础设施 | 

---

## 7. 防环检查

### 7.1 M06 的环路分析

```text
M02 EmployeeResignedEvent
   → M06 OrganizationEventListener 置成员 INACTIVE + 发 ProjectMemberRemovedEvent(reason = RESIGNED)
      → M20 通知（发通知）
         → 通知动作是否产生 M06 的事件？否 → 环断开
```

| 潜在环 | 检查结果 |
|---|---|
| M02 → M06 → M02 | ❌ 无环：M06 处理离职时**不写 M02**（M02 的 api 包**只有读**，没有写接口；且依赖方向是 M06 → M02，反向不允许） |
| M06 → M20 → M06 | ❌ 无环：通知动作不改项目 |
| M06 → M07/M08/M09 → M06 | ❌ 无环：M07/M08/M09 只订阅 M06 的事件，M06 **不订阅**它们 |
| M06 → M07 → M06（**同一事件被自己订阅**） | ❌ 无环：M06 的 `OrganizationEventListener` 只处理 M02 的事件类型；M06 自己的事件类型**没有** M06 内部的订阅方 |
| M06 → M04（自定义字段写入）→ M04 事件 → M06 | ❌ 无环：M06 **不订阅** M04 的任何事件（§4.3） |

### 7.2 一条需要显式写下的规则

> **M06 的事件订阅方（`OrganizationEventListener`）不得调用 M06 自己的命令服务。**

| 理由 | 说明 |
|---|---|
| ① 会形成「事件 → 命令 → 事件」的潜在环 | 虽然当前事件类型不同、环会断开，但**这是靠类型不同而成立的**——将来有人加一个「M06 订阅自己的事件」就会成环，而这类环在开发环境（量小）不暴露 |
| ② 审计的租户归属会错 | §4.4 的缺陷路径 |
| ③ 订阅方不在用户请求上下文里 | 命令服务会尝试解析操作人（`CurrentOperatorResolver`）与租户（`TenantContext`），两者在异步线程里都不可靠 |
| ④ 命令服务含**权限点校验之外的业务前置** | 例如「成员数上限」「项目未归档」——这些在系统派生场景下不该拦截（离职回收必须成功，即使项目已归档） |

**这条约束由架构测试守住**：断言 `com.nexora.project.adapter.input.event` 包下的类
**不依赖** `com.nexora.project.application.command`（`09-test-plan.md` §4.2）。

> **与 M03 的差异（必须承认）**：M03 的 `EmployeeResignedListener` **确实调用了**自己的
> `UserCommandService.disableUser(...)`。M06 选择不这样做，差异的理由是：
> ① M03 的那个动作需要审计（「谁停用了账号」是必须留痕的），而 M06 的三个订阅都不需要审计（§4.5）；
> ② M03 的动作有幂等保护（`user.getStatus() == DISABLED` 时直接返回），M06 的订阅靠 SQL 条件幂等；
> ③ **但 M03 的做法有 §4.4 的租户归属风险**——若确认异步，那是一个既有缺陷（Q5）。

---

## 8. 订阅关系总览

### 8.1 M06 的发布与订阅

**M06 发布（12 个）**

| 事件 | 订阅方 | 说明 |
|---|---|---|
| `ProjectArchivedEvent` / `ProjectUnarchivedEvent` | **M07 / M08 / M09** | 项目内容转只读 / 恢复可写（§3.2） |
| `ProjectCreatedEvent` / `ProjectUpdatedEvent` | M07 / M08 / M09 | 初始化项目上下文 / 缓存失效 |
| `ProjectLeadChangedEvent` / `ProjectMemberAddedEvent` / `ProjectMemberRemovedEvent` / `ProjectMemberRoleChangedEvent` | M20 通知 | 成员变动通知 |
| `ProjectCycleStatusChangedEvent` / `ProjectMilestoneCompletedEvent` / `ProjectLabelChangedEvent` | M08 | 展示层刷新 |
| `ProjectViewChangedEvent` | （第一阶段无） | 可裁剪候选（§3.3） |
| **`Nexora_Audit` (M05)** | **不订阅** | **审计走端口**（§2） |

**M06 订阅（4 个，全部来自 M02）**

| 来源 | 事件 | 用途 |
|---|---|---|
| M02 | `EmployeeResignedEvent` | 回收项目成员（**M02 契约已要求**） |
| M02 | `EmployeeDepartmentChangedEvent` | 刷新部门快照（**M02 契约已要求**） |
| M02 | `DepartmentMovedEvent` | 刷新 `department_path` 前缀（**M02 契约漏了 M06，需补**） |
| M02 | `OrganizationDisabledEvent` | 失效企业名缓存（M02 契约的用途描述是「该企业下项目标记不可用」——**与 M06 的实际处理不同**，见 §8.2） |

### 8.2 需要同步修改的其它模块文档（**必做**）

| # | 文档 | 位置 | 现状 | 改为 |
|---|---|---|---|---|
| 1 | `Nexora_Organization/06-event-contract.md` | §3 订阅关系总览 | `Nexora_Audit` (M05) \| **全部事件** \| 落审计 | **不订阅**（审计走 `CommandSupport.audit` 端口，见 `Nexora_Audit/06-event-contract.md` §1.1） |
| 2 | `Nexora_Organization/06-event-contract.md` | §2.2 部门事件表 | `DepartmentMovedEvent` 订阅方 = M05 Audit、M03 IAM | 追加 **M06 Project**（`department_path` 前缀刷新，否则可见性错位） |
| 3 | `Nexora_Organization/06-event-contract.md` | §2.5 归属关系事件表 | `EmployeeDepartmentChangedEvent` 订阅方 = M03 IAM、M05 Audit | 追加 **M06 Project**（部门快照刷新） |
| 4 | `Nexora_Organization/06-event-contract.md` | §2.1 企业事件表 | `OrganizationDisabledEvent` 订阅方 = M05 Audit、M06 Project（**该企业下项目标记不可用**） | M06 的实际处理是**失效企业名缓存**，**不改项目状态**（§4.2.4）。用途描述需修正 |
| 5 | `Nexora_Organization/06-event-contract.md` | §2.4 员工事件表 | `EmployeeResignedEvent` 订阅方含 M06 ✅（已正确） | **无需改**（这是 M02 唯一一处已正确登记 M06 的地方） |
| 6 | `Nexora_System/06-event-contract.md` | §4 订阅关系总览 | `Nexora_Audit` (M05) 订阅本模块全部事件 | **不订阅**（M05 §6.2 已列出） |
| 7 | `Nexora_IAM/06-event-contract.md` | §4 订阅关系总览 | 同上 | `PermissionDeniedEvent`（**仅此一个**）（M05 §6.2 已列出） |
| 8 | `Nexora_Tenant/06-event-contract.md` | §4（若存在） | 同上 | **不订阅** |

**同时建议在各模块的事件契约里补一条通用说明**（M05 §6.2 已给出措辞）：

> M05 的审计落库**不经本模块的事件**，而是经 `CommandSupport.audit(...)` 端口。
> 本模块的事件订阅方**不含 M05**——若新增事件需要被审计，
> 请在命令服务里调用 `CommandSupport.audit`，而不是指望 M05 订阅。

### 8.3 需要反馈给 M02 的改进项（**记录，不在本阶段实施**）

| # | 改进项 | 收益 | 优先级 |
|---|---|---|---|
| 1 | `DepartmentMovedEvent` 载荷增加 `oldPath` / `newPath` | M06 无需用 `LIKE '%/<id>/%'` 反查（无法走索引），也不用猜前缀（§4.2.3 方案 C） | **中** |
| 2 | 新增批量接口 `listEmployees(tenantId, Collection<Long> employeeIds)` | M06 刷新快照与对账时避免 N+1（`01-module-design.md` §8 已记「员工快照不缓存，建议 M02 补批量接口」） | **中** |
| 3 | `EmployeeSnapshot` 明确是否含部门 id 与 `path`（Q4） | §4.2.2 的刷新逻辑依赖它 | **高**（M06 编码阻塞项） |
| 4 | 事件契约补「M05 不订阅」的说明 | 防止后续模块照抄（§2.3） | **高** |

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D89 | 事件订阅方是否调用本模块命令服务 | **不调用**（只操作仓储 + 直接发事件），避免「审计租户归属错误」（§4.4）与「事件 → 命令 → 事件」的潜在环 | 调用（复用领域逻辑与审计，与 M03 的 `EmployeeResignedListener` 一致——但会把审计落到平台级，需先修 Core） |
| D90 | 是否为 M05 登记任何订阅 | **不登记**（16 个审计动作 100% 走 `CommandSupport.audit` 端口） | 登记（会重复落库） |
| D91 | 订阅方产生的动作是否审计 | **否**（离职回收 / 快照刷新 / 缓存失效都不审计），只记日志 + 指标；理由：审计记录「人的决定」，不记录「系统的派生结果」 | 审计（审计表变成「什么都有一点」的日志表） |
| D92 | `DepartmentMovedEvent` 的路径刷新方式 | **按 `department_id` + `department_path LIKE '%/<id>/%'` 反查**（接受无索引扫描，行数可控） | 让 M02 在事件里带 `oldPath`/`newPath`（**更干净，但需改 M02**——记为改进项 §8.3 #1） |
| D93 | `ProjectUpdatedEvent` 的 `changedFields` 形态 | **字段名集合**（如 `["name","description"]`） | 变更前后的值（会把项目描述写进事件，违反 §3.4 禁令）／不发该事件（订阅方无法做细粒度失效） |
| D94 | `ProjectDocLink` 是否发事件 | **不发**（`url` 可能含预签名参数，进日志即泄露；且无订阅方需求） | 发（只带 `docLinkId`） |
| D95 | `ProjectViewChangedEvent` 是否保留 | **保留**（删除事件比新增事件更容易；且 M08 可能需要） | 裁剪（第一阶段无订阅方） |
| D96 | 是否为「M07/M08 未收到 `ProjectArchivedEvent`」做兜底 | **不做**（进程内事件无持久化、无重试，第一阶段接受）。M07/M08 交付时若需要，再引入 `spring-modulith-events-jpa` | 引入事件持久化（需要 `event_publication` 表 + 清理 + 监控，为 4 个订阅引入一整套基础设施） |
| D97 | 模块禁用期间的事件丢失如何恢复 | **不做自动对账**（依赖 M02 的批量接口，未交付）；启用时记 `WARN` 提示「快照可能过期」+ 运维手册手工对账 | 启用时自动对账（会掩盖「事件投递失败」这个需要被看见的问题）／定时任务兜底（同上） |
| D98 | 订阅处理失败是否重试 | **不重试**，记 `ERROR` + 指标 + 让异常外抛 | 重试（需要事件持久化） |
| D99 | `EmployeeDepartmentChangedEvent` 是否按 `action` 分支处理 | **不分支**（`ADD`/`REMOVE`/`SET_PRIMARY` 统一按「当前主部门」重算快照） | 按 `action` 分支（三种变更三种逻辑，必然漏一种） |
| D100 | 是否订阅 `EmployeeDisabledEvent` | **不订阅**（禁用是临时的，成员身份应保留，否则恢复时丢掉项目角色） | 订阅（把成员也置为不可用——但恢复时无法区分「因禁用」还是「因移除」） |
| D101 | 是否订阅 `OrganizationEnabledEvent` | **不订阅**（缓存里只存企业名，可用性实时查，启用时无需失效） | 订阅（若将来把可用性也放进缓存，**必须**同时订阅） |
| D102 | 事件类是否用 `record` | **是**（纯数据、不可变、与 M01–M05 一致） | 普通类（无收益） |
| D103 | 事件是否携带 `organizationId` | **携带**（订阅方需要判断「这个事件是否与我有关」；且 M02 的事件本身就有） | 不携带（订阅方要多查一次） |
| D104 | 事件是否需要版本化 | **不需要**（第一阶段进程内事件，发布方与订阅方同步升级） | 需要（引入 `eventVersion` 字段——跨进程/跨版本部署时才需要） |

---

## 10. 需查证事项（**不要当成已知事实使用**）

> **已查证（2026-09-18）**：本节四项结论见 `10-open-questions.md`。
> 摘要：**Q4** = `EmployeeSnapshot` **含部门 id（`primaryDepartmentId`）、不含 `path`**（`path` 须经 `listDepartments` 取，建议一次建映射）；
> **Q5** = `@Async` **是 no-op**（全仓无 `@EnableAsync`）→ 监听器同线程执行 → §4.4 的缺陷**当前不存在**，但设计取法（D89）**依然正确**；
> **Q6** = M02 的事件**在 `@Transactional` 方法内发布** → 订阅方**会**被调用（非静默失效）；
> **Q7** = `OrganizationSnapshot` **返回** `status` 与 `active`（建议用 `active`）。

| # | 事项 | 为什么重要 | 验证方式 |
|---|---|---|---|
| **Q4** | `EmployeeSnapshot` 是否含部门 id 与 `department.path`？<br>**已查证：含 id（`primaryDepartmentId`），不含 `path`** | §4.2.2 的部门快照刷新**依赖它**。若不含，M06 无法计算 `department_path`，**编码阻塞** | 读 `com.nexora.organization.api.EmployeeSnapshot` 的字段定义与实现 |
| **Q5** | `@ApplicationModuleListener` 的 `@Async` 是否生效（~~仓库中未找到 `@EnableAsync`，也未引入 `spring-modulith-starter-core`~~）？<br>**已查证：`@Async` 是 no-op（无 `@EnableAsync`）→ 同线程 → 无该缺陷** | ① 决定 §4.4 的「审计租户归属」缺陷是否存在；② 决定 M03 的 `EmployeeResignedListener` 是否也有同样缺陷 | 在 `OrganizationEventListener` 里输出 `Thread.currentThread().getName()` 与 `TenantContext.get()`，跑集成测试观察；或读 `spring-modulith-events-api` 的 `@ApplicationModuleListener` 定义 + `Nexora_App` 的自动配置 |
| **Q6** | M02 的 `EmployeeResignedEvent` / `DepartmentMovedEvent` 是否在**事务内**发布？<br>**已查证：在事务内发布 → 订阅方会生效** | `@TransactionalEventListener(AFTER_COMMIT)` 的 `fallbackExecution` 默认为 `false`——**事务外发布时订阅方不会被调用**（静默）。若是事务外，M06 的四个订阅全部失效 | 读 M02 的 `EmployeeCommandService` / `DepartmentCommandService` 的 `@Transactional` 标注与发布位置 |
| **Q7** | `OrganizationQueryFacade.findOrganization` 是否返回企业的**可用状态**？<br>**已查证：返回 `status` + `active`（建议用 `active`）** | §4.2.4 的「新建项目时校验企业未停用」依赖它。若只返回名称，需要改 M02 | 读 `com.nexora.organization.api.OrganizationSnapshot` 的字段定义 |
