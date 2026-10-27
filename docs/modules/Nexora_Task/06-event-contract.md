# Nexora_Task 事件契约

> 依据：实施文档 §4.2（模块间通过领域事件通信）、§56（数据隔离）、§57（Secrets）
> 同层：`01-module-design.md`（§4.9 订阅 0 个的判断）、`02-domain-model.md`（§12 事件清单）、
> `04-api-contract.md`（§13 对外 Facade）、`09-test-plan.md`（§3.9 事件测试）
> 上游：`Nexora_Requirement/06-event-contract.md`（**格式基准**）、`Nexora_Project/06-event-contract.md`
> 状态：设计稿

---

## 1. 与 M07 的关系（**先划清**）

| 维度 | M07 | M08 |
|---|---|---|
| 发布事件 | 12 个 | **13 个** |
| 订阅事件 | **0 个** | **0 个** |
| 审计走端口还是事件 | **端口**（`AuditEventPublisher`） | **端口**（同一判断） |
| 对外契约 | `RequirementQueryFacade`（**无写方法**） | `TaskQueryFacade`（**无写方法**） |
| 被谁订阅 | 几乎没有（M07 诚实记录了这一点） | 预期 M19 Notification |

**M08 与 M07 在事件上的**唯一实质差异**：M08 的订阅方**有明确的预期**
（M19 通知、M13 报表），而 M07 的订阅方当时是空的。
**但 M08 仍然订阅 0 个**（§4）——**这不是对称性的问题，是各自的需求不同**。

---

## 2. **审计走端口，不走事件**（**本节最重要**）

### 2.1 事实

M08 的 23 个审计动作（`01-module-design.md` §10.2）**全部**通过
`CommandSupport.audit(...)` 写入，而它内部走 **`AuditEventPublisher` 端口**
（`com.nexora.core.audit.AuditEventPublisher`），**不是** `ApplicationEventPublisher`。

```java
// 命令服务里（持久化之后）
CommandSupport.audit(auditPublisher, "task", "task.status.cancel", taskId, true, detail);
```

### 2.2 为什么（三条，逐条与 `CommandSupport` 的 Javadoc 同源）

| # | 理由 |
|---|---|
| 1 | **审计是合规要求，不能丢。** 走 `ApplicationEventPublisher` 意味着「订阅方挂了 → 审计丢了」，而订阅方（M05 Audit）是一个独立模块，**它可以被禁用**（`nexora.modules.audit.enabled = false`）。**审计不能因为一个模块被关掉就消失** |
| 2 | **字段填充规则必须全平台一致。** `CommandSupport.audit` 的 Javadoc 原文：「审计事件的字段填充规则（租户上下文、成功位、时间戳）必须全平台一致，否则同一个审计表里会出现两种口径，检索与合规核对都会失真」 |
| 3 | **审计必须在持久化之后、且在同一调用栈内。** `CommandSupport.audit` 的 Javadoc 原文：「调用点必须位于持久化**之后**，否则会出现『审计说改了、实际没改』」。走事件的异步投递会**丢掉「调用点」这个信息** |

### 2.3 一条必须写下的边界

> **「审计」与「领域事件」是两件事，M08 不得把审计做成领域事件。**
>
> | | 审计 | 领域事件 |
> |---|---|---|
> | 通道 | `AuditEventPublisher`（端口） | `ApplicationEventPublisher`（Spring 事件） |
> | 时机 | **同步**，持久化之后、返回之前 | `AFTER_COMMIT` + `@Async` |
> | 丢了会怎样 | **合规缺口**（不可接受） | 订阅方漏一次通知（可接受） |
> | 谁消费 | M05 Audit（**核心模块，不建议禁用**） | M19 Notification、M13 Report |
> | 幂等 | 不需要（一次写一条） | **需要**（见 §5） |

---

## 3. 发布的事件（13 个）

### 3.1 清单

| # | 事件 | 包 | 载荷字段 | 触发点 |
|---|---|---|---|---|
| 1 | `TaskCreatedEvent` | `com.nexora.task.domain.event` | `tenantId, taskId, projectId, taskType, code, reporterEmployeeId, occurredAt` | 创建后 |
| 2 | `TaskUpdatedEvent` | 同上 | `tenantId, taskId, projectId, changedFields, occurredAt` | **`ChangeSet` 非空时** |
| 3 | `TaskAssignedEvent` | 同上 | `tenantId, taskId, projectId, assigneeEmployeeId, previousAssigneeEmployeeId, occurredAt` | 负责人变更 |
| 4 | `TaskStatusChangedEvent` | 同上 | `tenantId, taskId, projectId, fromStatus, toStatus, taskType, occurredAt` | **每次**流转 |
| 5 | `TaskCompletedEvent` | 同上 | `tenantId, taskId, projectId, taskType, completedAt, occurredAt` | `→ DONE` |
| 6 | `TaskCancelledEvent` | 同上 | `tenantId, taskId, projectId, occurredAt` | `→ CANCELLED` |
| 7 | `TaskReopenedEvent` | 同上 | `tenantId, taskId, projectId, occurredAt` | `DONE → REOPENED` |
| 8 | `TaskVerifiedEvent` | 同上 | `tenantId, taskId, projectId, verifiedByEmployeeId, occurredAt` | `DONE → VERIFIED` |
| 9 | `TaskMovedEvent` | 同上 | `tenantId, taskId, projectId, previousParentId, newParentId, affectedCount, occurredAt` | 移动层级 |
| 10 | `TaskRequirementLinkedEvent` | 同上 | `tenantId, taskId, projectId, addedRequirementIds, removedRequirementIds, occurredAt` | 关联变更 |
| 11 | `TaskLabelChangedEvent` | 同上 | `tenantId, taskId, projectId, addedLabelIds, removedLabelIds, occurredAt` | 标签变更 |
| 12 | `TaskCommentAddedEvent` | 同上 | `tenantId, taskId, projectId, commentId, authorEmployeeId, occurredAt` | 添加评论 |
| 13 | `TaskWorkLogRecordedEvent` | 同上 | `tenantId, taskId, projectId, employeeId, workDate, hours, occurredAt` | 登记工时 |

**包可见性**：`package-info.java` 标 `@NamedInterface("events")`。
**其它模块只能依赖 `com.nexora.task.api` 与 `com.nexora.task.domain.event`。**

### 3.2 两个最重要的事件

#### 3.2.1 `TaskAssignedEvent`（**最可能被 M19 订阅**）

```java
public record TaskAssignedEvent(
        long tenantId,
        long taskId,
        long projectId,
        Long assigneeEmployeeId,              // 新负责人；null = 取消分配
        Long previousAssigneeEmployeeId,      // 旧负责人；null = 之前无人负责
        Instant occurredAt) { }
```

**为什么带 `previousAssigneeEmployeeId`**：M19 通知要「告诉旧负责人他被换下来了」。
**若不带**，订阅方就要**自己查历史**——而它查不到（事件是异步的，
查的时候数据已经是新的了）。

**将来最可能的订阅方**：**M19 Notification**（「有人把任务分给你了」）。

#### 3.2.2 `TaskStatusChangedEvent`（**通用事件**）

```java
public record TaskStatusChangedEvent(
        long tenantId,
        long taskId,
        long projectId,
        String fromStatus,      // 用 String 不用枚举（§3.4 禁令 3）
        String toStatus,
        String taskType,        // 订阅方要判断「这是不是一个 Bug 的验证」
        Instant occurredAt) { }
```

**为什么它和 5–8 号事件**都发**：订阅方要的粒度不同——
M19 要「状态变了」，M13 要「完成了」。

**代价**：一次流转可能产生**两个**事件（例如 `→ DONE` 同时发
`TaskStatusChangedEvent` + `TaskCompletedEvent`）。
**订阅方可能收到重复语义** → `09-test-plan.md` §3.9 会**断言「一次流转产生的事件数量与种类」**，
让「多发了一个」这件事在测试里可见。

### 3.3 诚实说明：**当前订阅方为零**

与 M07 的 `06-event-contract.md` §3.3 同样诚实：

| 事实 | 说明 |
|---|---|
| **当前没有任何模块订阅 M08 的事件** | M19（通知）、M13（报表）都未交付 |
| 因此这些事件**目前只被发布、不被消费** | 它们的存在价值是「**契约已定，订阅方一到就能接**」 |
| **不因此删掉它们** | 删掉会让 M19 交付时**没有契约可依**，只能回头改 M08（跨模块改文件） |
| **也不因此「顺便实现通知」** | 通知是 M19 的职责（`01-module-design.md` §11.2） |

**三条与 M07 逐字同源的对价**：

1. **事件字段用 `String` 不用枚举**（§3.4 禁令 3）→ 订阅方不会因为 M08 加了取值而编译失败
2. **载荷只含值类型** → 订阅方不需要理解 M08 的领域模型
3. **事件名与语义写在文档里**（本节）→ 订阅方不需要读 M08 的代码

### 3.4 载荷的四条禁令（**照抄 M07 的 §3.4**）

| # | 禁令 | 理由 |
|---|---|---|
| 1 | **不携带长文本** | 描述正文（20000）、评论正文（4000）、`cancelledReason` / `reopenReason`（1000）。**理由：事件会被序列化进日志与可能的消息表；长文本让事件变重，且理由里可能含个人评价** |
| 2 | **不携带敏感值** | `storageKey`、自定义字段值、任何凭据（§57） |
| 3 | **字段用 `String` 不用枚举** | 「M19 因为 M08 加了一个 `task_type` 取值而编译失败」是不必要的耦合（与 M06 的 `projectRoleOf` 返回 `String`、M07 的 `RequirementSnapshot` 同一决策，M06-D61） |
| 4 | **只含值类型** | `String` / 基本类型 / `Instant` / `List<Long>`。**不含实体**（引用实体会让订阅方拿到一个已脱离会话的对象） |

**四个「看起来应该带但刻意不带」的字段**：

| 字段 | 为什么不带 |
|---|---|
| `title` | **它算长文本吗？** 256 字符不算。但**它不是订阅方的必需信息**——订阅方需要标题时应当**回查**（那会经过权限与可见性判定）。**事件的定位是「通知发生了什么」，不是「传输数据」** |
| `assigneeEmployeeId`（在 `TaskStatusChangedEvent` 里） | 订阅方需要它时查 `TaskAssignedEvent` 或回查。**把「当前负责人」塞进状态事件会让事件变成「快照」**——而快照会与真实数据漂移 |
| `cancelledReason` | 禁令 1（可能含个人评价） |
| `actualHours` | **派生值**（`02-domain-model.md` §6.4）。事件里放派生值等于放了一个会漂移的数字 |

### 3.5 事件的发布时机（**必须写在持久化之后**）

```java
// 命令服务的固定形状
Task saved = repository.update(task, expectedVersion);   // 1. 持久化
CommandSupport.publish(publisher, events);               // 2. 发事件
CommandSupport.audit(auditor, "task", action, taskId, highRisk, detail);  // 3. 写审计
```

`CommandSupport.publish` 的 Javadoc 原文：

> 调用点必须位于持久化**之后**；订阅方默认 AFTER_COMMIT，因此事件到达时数据已落库。

**反过来的后果**：事件先发、持久化失败 → 订阅方处理了一个**不存在**的任务。

### 3.6 订阅方的接收方式（**平台约定，M08 只是发布方**）

```java
@ApplicationModuleListener      // = @TransactionalEventListener(AFTER_COMMIT) + @Async + @Transactional(REQUIRES_NEW)
public void on(TaskAssignedEvent event) { ... }
```

| 特性 | 含义 | 对 M08 的影响 |
|---|---|---|
| `AFTER_COMMIT` | 事件在**发布方的事务提交后**才投递 | M08 的持久化已生效 → 订阅方回查能得到新数据 |
| `@Async` | **异步**（另一个线程） | 订阅方**不在** M08 的事务里 |
| `REQUIRES_NEW` | 订阅方有**自己的**事务 | 订阅方失败**不会**回滚 M08 的数据 |

**三条 M08 必须知道的后果**：

| # | 后果 | 对价 |
|---|---|---|
| 1 | **`TenantContext` 在异步线程里可能为空**（ThreadLocal 不跨线程） | 事件的**载荷里带 `tenantId`**（全部 13 个事件都有）——订阅方用它，**不读 `TenantContext`** |
| 2 | **事件可能在模块被禁用期间丢失** | §6.3 |
| 3 | **订阅方异常不会回滚 M08** | 这正是想要的（一次通知失败不该让任务流转失败） |

---

## 4. 订阅：**M06/M07 的 6 个候选全不订阅**；⚠️ **M14 的 2 个是例外**（**这是判断，不是遗漏**）

> ⚠️ **2026-10-27 补记（标题措辞过宽，已按实测收窄）**：原标题写「订阅：**0 个**」，
> 而**实测代码里有 1 个订阅方** —— `com.nexora.task.infrastructure.StorageObjectEventListener`
> 订阅 **M19/M14** 的 `StorageObjectVerifiedEvent` / `StorageObjectFailedEvent`
> （commit `31b81d8` 加入；**关掉客户端「自证清白」的口子**：原先客户端能报 `READY` 而实际没上传）。
> ⇒ **本节下方那三条理由针对的是 M06/M07 的 6 个候选**（M14 当时尚未交付、不在表内）。
> **准确表述**：「**不订阅 M06/M07 的那 6 个**；**M14 的 2 个是例外**」。
> ⚠️ 与 `01-module-design.md` §4.9 同步补记 —— `MEMORY.md` 1.7「决策完成必须回写清单」。

### 4.1 六个「预期订阅方含 M08」的事件，M08 全都不订阅

| 事件 | 来源 | 声明 | M08 订阅吗 |
|---|---|---|---|
| `ProjectLabelChangedEvent` | M06 | 「预期订阅方：**M08（标签引用校验）**」 | **否** |
| `ProjectCycleStatusChangedEvent` | M06 | 「预期订阅方 **M08（迭代看板刷新）**」 | **否** |
| `ProjectMilestoneCompletedEvent` | M06 | 预期 M08（展示层刷新） | **否** |
| `ProjectArchivedEvent` / `ProjectUnarchivedEvent` | M06 | 预期 M07/M08/M09 | **否** |
| `ProjectCreatedEvent` / `ProjectUpdatedEvent` | M06 | 预期含 M08 | **否** |
| `RequirementApprovedEvent` | M07 | §8.2「建议 M08 订阅」 | **否** |

### 4.2 三条理由（**逐条对应上表**）

#### 理由 1：标签引用校验是「写时校验」，不是「订阅事件后校验」

写任务时调 `ProjectQueryFacade.labelsOf` 确认标签还在
（M06 的 Javadoc 原文就是「**供 M08 校验标签引用**」）。

**订阅事件只能**事后**发现「标签被删了」**，而那时任务上已经挂着无效引用——**已经晚了**。

**正确的做法**：

```text
写时：labelsOf 校验（拒绝挂一个不存在的标签）
读时：容错（label_id 解析不到 → 返回 { id, deleted: true }，04-api-contract.md §8.3）
```

**M06 的 `ProjectLabelChangedEvent` 因此没有 M08 订阅方。**
**这是「M06 设计了一个 M08 用不上的能力」**——本稿如实记录，
**而不是为了「不浪费这个事件」而订阅它然后做点无用的事**（订阅一个事件然后什么都不做，
比不订阅更糟）。

#### 理由 2：M08 **不做缓存**

| 数据 | 怎么拿 |
|---|---|
| 项目可写性 | 每次写操作前调 `isProjectWritable`（**实时**） |
| 迭代 | 看板请求时调 `cyclesOf`（**实时**） |
| 项目标签 | 写关联 / 渲染详情时调 `labelsOf`（**实时**） |
| 需求快照 | 详情请求时调 `RequirementQueryFacade`（**实时**） |

**没有需要失效的东西** → 不需要订阅任何事件。
（`01-module-design.md` §8.2 原文：「『不做缓存』是一个决策，不是一个遗漏」）

**M07 也没有订阅 `ProjectArchivedEvent`**（M07 的 `06-event-contract.md` §4：订阅 0 个）
→ M08 与它保持一致。

#### 理由 3：`RequirementApprovedEvent` 不订阅，因为「需求 → 任务的自动转换」**不做**

M07 的 `08-reference-projects.md` §3.5 第 6 条已经判定不做，理由：
「§17 只要求『需求关联任务』，**不要求『生成任务』**；跨模块写入违反模块边界」。

**但 M07 的 `06-event-contract.md` §8.2 与它自相矛盾**：

> M07 `06-event-contract.md` §8.2：「M08 / M09 交付时的 `06-event-contract.md` 明确它们
> 订阅 M07 的哪些事件（**建议：M08 订阅 `RequirementApprovedEvent`**）」

**本稿采纳 §3.5（更保守、更符合模块边界），并明确记录这处矛盾。**

| 若订阅 `RequirementApprovedEvent` 会怎样 | 判断 |
|---|---|
| M08 在需求批准时**自动建一个任务** | **违反模块边界**：M07 的 Facade **没有写方法**（其 Javadoc 原文：「跨模块写需求会让『谁有权改』散到别的模块里」），而**反向同理**——M08 不该因为 M07 的事件而**在自己的模块里造数据**。谁来负责？谁选的负责人？ |
| M08 在需求批准时**发一条通知** | 那是 **M19** 的职责 |
| M08 在需求批准时**刷新缓存** | M08 没有缓存（理由 2） |
| M08 在需求批准时**校验已有任务的关联** | 关联的校验在**写关联时**（理由 1 的同一逻辑） |

**四条路都走不通** → **不订阅**。

### 4.3 一句话总结

> **M08 订阅 0 个事件，因为 M08 的跨模块数据全部是「读时实时查询 + 写时校验」，
> 没有任何「需要被通知才知道」的状态。**

**登记为 D21 待评审**（`01-module-design.md` §14）。

---

## 5. 幂等

### 5.1 发布方的责任：**一次业务操作 → 一次事件发布**

| 场景 | 事件数 |
|---|---|
| 创建任务 | 1（`TaskCreatedEvent`） |
| 状态流转 `TODO → IN_PROGRESS` | 1（`TaskStatusChangedEvent`） |
| 状态流转 `REVIEW → DONE` | **2**（`TaskStatusChangedEvent` + `TaskCompletedEvent`） |
| 状态流转 `DONE → VERIFIED`（Bug） | **2**（`TaskStatusChangedEvent` + `TaskVerifiedEvent`） |
| 移动层级（影响 3 个节点） | **1**（`TaskMovedEvent`，带 `affectedCount = 3`） |
| 整体替换关联需求（加 1 减 1） | 1（`TaskRequirementLinkedEvent`，带 `added` / `removed`） |
| 整体替换关联需求（**内容不变**） | **0**（`added` 与 `removed` 都为空 → 不发） |
| `PATCH` 但内容不变 | **0**（`ChangeSet` 为空 → `TaskUpdatedEvent` 不发） |

> **「内容不变不发事件」是一条重要规则**：它避免了「用户点了保存但什么都没改」
> 产生一条无意义的事件（并触发 M19 发一条无意义的通知）。

### 5.2 订阅方的责任：**必须幂等**

**M08 无法替订阅方保证幂等**（`AFTER_COMMIT` + `@Async` 的投递语义下，
**至少一次**是平台约定）。因此 M08 在契约里**明确要求**：

```text
订阅方必须用「事件里带的业务标识」做幂等：
  · 用 taskId + occurredAt 做去重键（或 taskId + toStatus）
  · 不要依赖「这个事件只会来一次」
```

**M08 为订阅方准备的三样东西**：

| # | 准备 | 说明 |
|---|---|---|
| 1 | **`occurredAt`**（全部 13 个事件都有） | 订阅方可以用它做去重键的一部分 |
| 2 | **业务标识**（`taskId` + 具体变更内容） | 例如 `TaskAssignedEvent` 带 `assigneeEmployeeId` 与 `previousAssigneeEmployeeId` → 订阅方可以判断「这条我已经处理过了」 |
| 3 | **不发「无变化」的事件**（§5.1 的两行 0） | 减少无意义的重复 |

### 5.3 一个必须写下的边界：**M08 不重试**

| 场景 | M08 的行为 |
|---|---|
| 订阅方抛异常 | M08 **不知道**（异步、独立事务）→ **不重试** |
| 事件投递失败 | Spring 的事件机制**不保证**投递成功（内存事件总线）→ **不重试** |

**为什么不做「事件表 + 重试」**：

| 方案 | 代价 |
|---|---|
| **内存事件总线（现状）** | 模块重启期间的事件**丢失** |
| 事件表（outbox）+ 重试 | 需要一张新表 + 一个调度器 + 一套重试策略 → **这是平台级能力**，不是 M08 的 |

**登记为 D74 待评审**（若 M19 的通知必须**不丢**，则需要平台级的 outbox，
而不是 M08 单独做）。**M07 也没有做**（M07 的 `06-event-contract.md` §6 同一判断）。

---

## 6. 顺序与一致性

### 6.1 同一业务操作内的多个事件：**发布顺序 = 代码里的顺序**

```java
// TaskTransitionService
List<Object> events = new ArrayList<>();
events.add(new TaskStatusChangedEvent(...));   // 通用事件在前
if (to == DONE) events.add(new TaskCompletedEvent(...));   // 语义事件在后
CommandSupport.publish(publisher, events);
```

**约定：通用事件（`TaskStatusChangedEvent`）在语义事件之前。**
**但订阅方不得依赖顺序**——`@Async` 的投递顺序不保证（两个事件可能被两个线程处理）。

> **因此：订阅方需要「先状态后语义」的保证时，应当只用语义事件**
> （`TaskCompletedEvent` 里已经能推出「状态是 `DONE`」）。

### 6.2 `AFTER_COMMIT` 的语义（**必须理解**）

```text
时间线：
  T1  M08 开启事务
  T2  持久化（UPDATE project.task）
  T3  发布事件（此时事务**尚未提交**）
  T4  写审计（同一事务）
  T5  M08 提交事务          ← 此刻事件才被投递（AFTER_COMMIT）
  T6  订阅方（另一个线程、另一个事务）收到事件
```

| 时刻 | 订阅方看得到什么 |
|---|---|
| T3（发布时） | **看不到**（事务未提交；且订阅方是异步的，还没被唤醒） |
| T6（收到时） | **看得到**（T5 已提交） |

**因此：事件载荷里的数据必须与「订阅方回查时能看到的数据」一致。**
若不一致，订阅方会困惑。

**一个具体的陷阱**：

```text
TaskStatusChangedEvent 带 toStatus = "DONE"
→ 订阅方回查任务，看到 status = "DONE" ✅ 一致
```

但若 M08 在**发布事件之后**又改了数据（例如审计里改了某个字段），就不一致了。
**纪律：发布事件之后不得再修改本任务的数据。**

### 6.3 模块启停期间的事件丢失

| 场景 | 结果 |
|---|---|
| **M08 被禁用** | 写操作返回 `MODULE_DISABLED` → **不产生事件**（合理） |
| **M19（订阅方）被禁用** | M08 照常发事件，**但没人消费** → 通知丢失 |
| **应用重启** | 内存事件总线里未投递的事件**丢失** |

**这是平台级事实，M08 无法解决**（§5.3）。
**M08 的对价**：**事件不是「业务数据」，而是「通知信号」**——
丢了通知，业务数据仍然完整（任务确实流转了）。
**真正不能丢的东西（审计）走端口，不走事件**（§2）。

### 6.4 事务边界

| 操作 | 事务范围 |
|---|---|
| 创建任务 | 编码生成 + 两步插入 + 关联/标签写入 + 变更记录 + 审计 → **一个事务** |
| 状态流转 | 更新任务 + 变更记录 + 审计 → **一个事务**（事件在提交后投递） |
| 移动层级 | 自身更新 + 子树批量更新 + 变更记录 + 审计 → **一个事务** |
| 整体替换关联 | 删旧 + 插新 + 变更记录 + 审计 → **一个事务** |

**没有跨模块事务**：M08 调 M06/M07 的 Facade 是**同步调用**，
但它们**不共享事务**（M06 的 Facade 里是它自己的查询）。
**后果**：M08 校验「需求可写」之后、写入之前，需求可能变成只读
（TOCTOU）。**这是接受的**——它是**校验**而不是**约束**，
且窗口极小（同一个进程内、毫秒级）。
**对价**：若真出现，后果是「关联了一条刚被取消的需求」，而不是数据损坏。

---

## 7. 防环

### 7.1 当前不存在环（因为订阅 0 个）

```text
M08 → （发布 13 个事件） → 无人订阅
M08 → （订阅 0 个） → 无人被订阅
```

**因此不存在「M08 发事件 → 订阅方发事件 → M08 又收到」的环。**

### 7.2 未来若 M19 订阅，环的风险在哪

```text
M08 发 TaskAssignedEvent → M19 发通知（不回调 M08）  ✅ 无环
```

**真正的风险**：若 M19 的「通知」实现成「在任务上加一条评论」，
而 M19 **又调 M08 的写接口**（而不是订阅事件）——

```text
M08 发 TaskAssignedEvent → M19 调 M08 的 POST /tasks/{id}/comments
  → M08 发 TaskCommentAddedEvent → M19 又收到 → …
```

**M08 的防环措施（三条）**：

| # | 措施 | 说明 |
|---|---|---|
| 1 | **`TaskQueryFacade` 没有写方法** | M19 **无法**通过 Facade 写任务（与 M07 同源）。它只能用 HTTP 接口（那会经过完整的权限判定，且**用真实用户身份**，不会形成系统级的环） |
| 2 | **事件载荷里带 `tenantId`，不带「来源」标记** | 不需要「事件来源」字段——因为**跨模块写只能通过 HTTP**（措施 1） |
| 3 | **文档明确「订阅方不得反向调用 M08 的写接口」** | 本节即是 |

### 7.3 一条给 M19 的明确建议（**写在契约里，而不是口头**）

```text
M19 Notification 订阅 M08 的事件时：
  ✅ 收到事件 → 生成通知记录 → 推送
  ❌ 收到事件 → 调用 M08 的写接口（会产生新的事件 → 环）
若 M19 需要「在任务上留一条痕迹」，那应当是 M19 自己的通知记录，
   而不是 M08 的任务评论。
```

---

## 8. 订阅关系总览

### 8.1 M08 的发布 → 预期订阅方

| 事件 | 预期订阅方 | 状态 |
|---|---|---|
| `TaskCreatedEvent` | M19（通知项目成员）、M13（统计） | **未交付** |
| `TaskUpdatedEvent` | M19（通知关注者） | 未交付 |
| `TaskAssignedEvent` | **M19（最明确的一个）** | 未交付 |
| `TaskStatusChangedEvent` | M19、M13 | 未交付 |
| `TaskCompletedEvent` | M13（燃尽图 / 速率）、M19 | 未交付 |
| `TaskCancelledEvent` | M19 | 未交付 |
| `TaskReopenedEvent` | M19（「有人重开了你的任务」） | 未交付 |
| `TaskVerifiedEvent` | M19 | 未交付 |
| `TaskMovedEvent` | M19 | 未交付 |
| `TaskRequirementLinkedEvent` | M13 | 未交付 |
| `TaskLabelChangedEvent` | — | 未交付 |
| `TaskCommentAddedEvent` | M19（「有人回复了你的任务」） | 未交付 |
| `TaskWorkLogRecordedEvent` | **M13（工时汇总的增量触发）** | 未交付 |

### 8.2 M08 的订阅 → 发布方

**无。**

### 8.3 给 M09 / M13 / M19 交付时的要求

```text
M09 / M13 / M19 交付时，它们的 06-event-contract.md 必须明确：
  ① 它们订阅 M08 的哪些事件（本表 §8.1 是建议，不是承诺）
  ② 它们的幂等键是什么（§5.2）
  ③ 它们不反向调用 M08 的写接口（§7.3）
```

**并明确回答一处 M07 遗留的矛盾**（§4.2 理由 3）：
**M07 的 §8.2 建议 M08 订阅 `RequirementApprovedEvent`，M08 不订阅**——
这个矛盾在 M08 这一侧已经关闭（本稿 §4.2 给出了四条理由）。
**若 M09 或后续模块认为「需求批准 → 自动建任务」是必需能力，
它应当作为一个**独立的自动化规则**（M13 或一个专门的规则引擎），
而不是 M08 的订阅逻辑。**

---

## 9. 待评审确认

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D74** | 事件**不做 outbox、不重试**（内存事件总线，重启丢事件） | 接受（§5.3）；若 M19 要求不丢，走平台级方案 |
| **D75** | 13 个事件是否过多（其中 4 个是「通用 + 语义」的双发） | 接受（§3.2.2）；`09-test-plan.md` §3.9 会断言数量 |
| **D76** | `TaskUpdatedEvent` 的 `changedFields` 用 `List<String>` 还是 `String`（逗号分隔） | **`List<String>`**（值类型，符合禁令 4） |
| **D77** | 事件**不带 `title`**（订阅方需要时回查） | 接受（§3.4） |
| **D78** | 「内容不变不发事件」 | 接受（§5.1） |
| **D79** | 订阅方不得依赖同一操作内多个事件的**顺序** | 接受（§6.1） |
| **D80** | M08 订阅 0 个事件（与 M06/M07 的预期不同） | 接受（§4） |
| **D81** | `TaskWorkLogRecordedEvent` 是否也发「工时修改 / 删除」事件 | **不发**。修改/删除是低频且 M13 会定期重算；只发「新增」（若 M13 需要增量，它可以订阅新增 + 定期全量对账） |
| **D82** | 事件是否要加 `taskCode` | **不加**。`taskId` 足够定位；`code` 是给人看的，回查时能拿到 |

---

## 10. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-24**） |
|---|---|---|
| **Q1** | `CommandSupport.publish` 的签名与约定？ | ✅ **已核对**。`publish(ApplicationEventPublisher publisher, List<Object> events)`，Javadoc 原文：「调用点必须位于持久化**之后**；订阅方默认 AFTER_COMMIT，因此事件到达时数据已落库」 |
| **Q2** | `CommandSupport.audit` 走的是端口还是事件？ | ✅ **已核对**。它接收 `AuditEventPublisher`（`com.nexora.core.audit`），**不是** `ApplicationEventPublisher` |
| **Q3** | `AuditEventPublisher` 是端口（interface）吗？ | ✅ **已核对**。`com.nexora.core.audit.AuditEventPublisher`，`CommandSupport.audit` 调它的 `publish(AuditEvent)` |
| **Q4** | `@ApplicationModuleListener` 的语义？ | ✅ **已核对**（`backend/pom.xml` 第 267–280 行的注释）：由 `spring-modulith-events-api` 提供（版本由 `spring-modulith-bom` 托管），「此前项目只引入了 starter-core，未包含事件模块，故首个订阅方（M02）接入时补齐」。**= `AFTER_COMMIT` + `@Async` + `REQUIRES_NEW`** |
| **Q5** | M06 的 `ProjectLabelChangedEvent` 是否真的声明 M08 为预期订阅方？ | ✅ **已核对**。Javadoc：「**预期订阅方：M08（标签引用校验）**」，`action` ∈ `CREATED`/`UPDATED`/`DELETED` |
| **Q6** | M06 的 `ProjectCycleStatusChangedEvent` 的 `status` 取值？ | ✅ **已核对**。用 `String`，取值 `PLANNED`/`ACTIVE`/`COMPLETED` |
| **Q7** | M07 的 `06-event-contract.md` §8.2 是否真的建议 M08 订阅 `RequirementApprovedEvent`？ | ✅ **已核对**。原文：「**M08 / M09 交付时的 `06-event-contract.md` 明确它们订阅 M07 的哪些事件（建议：M08 订阅 `RequirementApprovedEvent`）**」 |
| **Q8** | M07 的 `08-reference-projects.md` §3.5 第 6 条是否真的判定「需求 → 任务的自动转换」不做？ | ✅ **已核对**。原文：「**§17 只要求『需求关联任务』，不要求『生成任务』**」——与 §8.2 的建议**矛盾** |
| **Q9** | M07 订阅了几个事件？ | ✅ **已核对**。**0 个**（M07 的 `06-event-contract.md` §4） |
| **Q10** | `TaskQueryFacade` 是否有写方法？ | ✅ **已核对**（`04-api-contract.md` §13.1 本稿的设计）：**没有**。与 M07 的 `RequirementQueryFacade` 同源（其 Javadoc 原文：「本门面没有写方法……需要联动时走**订阅事件**」） |
| **Q11** | 事件的 `record` 是否必须是 `public`？ | ⚠️ **需在编码前确认**。M07 的 12 个事件在 `com.nexora.requirement.domain.event`，且 `package-info.java` 标 `@NamedInterface("events")` → 推测是 `public record`。**编码前打开一个 M07 的事件文件确认**（登记为编码前检查项） |
| **Q12** | 项目里有没有「事件表」或 outbox 的既有实现？ | ⚠️ **需在编码前确认**。若 M02–M07 都没做，M08 也不做（§5.3）。**从 `CommandSupport.publish` 直接用 `ApplicationEventPublisher` 看，没有 outbox** |
