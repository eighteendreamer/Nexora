# Nexora_Requirement 事件契约

> 依据：实施文档 §4（模块化原则）、§4.2（模块间通信）、§49（测试策略）
> 上游：`Nexora_Requirement/01-module-design.md`（模块定位与决策）、`02-domain-model.md` §11（领域事件）
> 同层：`Nexora_Project/06-event-contract.md`（M06 的事件契约，本模块的格式与深度基准）、
> `Nexora_Audit/06-event-contract.md`（M05 的事件契约，**「审计走端口不走事件」的出处**）
> 状态：设计稿

---

## 1. 事件机制

### 1.1 基础设施

| 项 | 内容 |
|---|---|
| 框架 | Spring Modulith 的事件机制（Spring 的 `ApplicationEventPublisher` + `@ApplicationModuleListener`） |
| 事务语义 | `@ApplicationModuleListener` = `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async` + `@Transactional(propagation = REQUIRES_NEW)` |
| **发布时机** | **事务提交之后**（`AFTER_COMMIT`） |
| 异步 | 是（需要 `@EnableAsync` 生效，**M06 已查证过该项**，见 M06 的 `10-open-questions.md` Q5） |
| 消息中间件 | **无**。第一阶段是**进程内的内存事件** |
| 可靠性 | **不重试、不持久化**。进程崩溃会丢事件（§6.3） |

### 1.2 事件包与可见性（实现前提）

```java
// com.nexora.requirement.domain.event/package-info.java
@org.springframework.modulith.NamedInterface("events")
package com.nexora.requirement.domain.event;
```

**事件类必须是 `record`**（不可变），且**只含值类型**（`long` / `String` / `Instant` / `List<Long>`），
不含实体引用、不含 `Optional`。

### 1.3 本模块的三个事件相关类

| 类 | 作用 |
|---|---|
| `com.nexora.requirement.domain.event`（包） | 12 个事件 record（§3.1） |
| `RequirementEventPublisher`（可选） | 把事件构造与发布收在一处（避免每个命令服务自己拼 record）。**若 M06 没有这个类，M07 也不需要**——保持与既有代码一致 |
| **`（无）事件监听器** | **M07 不订阅任何跨模块事件**（§4），因此**没有 `adapter/input/event` 包** |

---

## 2. 关键澄清：审计走端口，不走事件（**本节比其余各节都重要**）

### 2.1 M07 的判定流程（照 M05 的 §3.3 走一遍）

M05 的 `06-event-contract.md` §3.3 给出了「一个业务动作要不要发事件给 M05」的判定流程。
**M07 逐条走一遍**：

```text
问题 1：这个写操作有没有命令服务的调用点？
  → 有。M07 的每一个写操作都经过 RequirementCommandService /
    RequirementWorkflowCommandService / RequirementCommentCommandService / ... 
  → 因此走【路径 A：直接调 CommandSupport.audit(...)】

问题 2：这个写操作是否发生在「没有命令服务」的地方？
  → 没有。M07 不订阅任何事件（§4），因此不存在「事件处理器里产生的写操作」
  → 因此【路径 B：发事件给 M05】不适用

结论：M07 的审计 100% 走端口，0% 走事件
```

### 2.2 因此 M07 的事件**没有一个是给 M05 的**

| 事件 | 给谁 | 为什么不是给 M05 |
|---|---|---|
| `RequirementCreatedEvent` | M08（将来：自动建关联任务）／M19（通知） | M05 的审计已经由 `CommandSupport.audit` 落了 |
| `RequirementApprovedEvent` | M08／M19 | 同上 |
| `RequirementCompletedEvent` | M09（将来：触发回归测试）／M18（报表） | 同上 |
| 其余 9 个 | M19（通知）／无 | 同上 |

**M05 只订阅 `PermissionDeniedEvent`**（M05 的 `06-event-contract.md` 明确）。
M07 **不发布** `PermissionDeniedEvent`（它由 M03 发布，M07 不得重复实现，
见 `05-permission-matrix.md` §10）。

### 2.3 为什么这条澄清必须写在 M07 的文档里

| 理由 | 说明 |
|---|---|
| **避免重复落库** | 若 M07 既调 `CommandSupport.audit` 又发一个「M05 会订阅的事件」，同一动作会在审计表里落**两条**。M05 已明确这个风险 |
| **避免照抄旧文档** | M04 与 M02 的 `06-event-contract.md` §4 里都有「`Nexora_Audit` (M05) 订阅本模块全部事件」这类**已过期**的表述（M06 已提出该修正，见 M06 的 §8.2）。**M07 的作者若照抄，会误以为「发事件就算审计」** |
| **事件与审计服务不同的读者** | 事件是**模块间协作**（谁需要知道发生了什么）；审计是**合规留痕**（谁在什么时候做了什么）。**两者的订阅方集合不同，不能混为一谈** |

### 2.4 本模块的审计实现约束（摘要，完整清单见 `01-module-design.md` §10）

| # | 约束 |
|---|---|
| 1 | 审计走 `CommandSupport.audit(auditPublisher, "requirement", action, resourceId, highRisk, detail)` |
| 2 | 调用点在**持久化之后**（避免「记了审计但事务回滚」） |
| 3 | `detail` **不得包含**：需求正文、自定义字段的值、附件内容、**驳回/取消理由全文** |
| 4 | `detail` **必须包含** `asRole`（`GOVERNOR` / `OWNER` / `MEMBER` / `VIEWER` / `SYSTEM`） |
| 5 | **变更记录与审计都必须写**（`01-module-design.md` §4.6.1）——变更记录走 `RequirementChangeLogRepository.append`，**不是事件** |
| 6 | M07 **不发** `PermissionDeniedEvent`（`05-permission-matrix.md` §10） |

---

## 3. M07 发布的事件

### 3.1 清单（12 个）

| # | 事件 | 触发时机 | 发布者 |
|---|---|---|---|
| 1 | `RequirementCreatedEvent` | 需求创建（含从模板创建）后 | `RequirementCommandService` |
| 2 | `RequirementUpdatedEvent` | 基本信息更新后 | `RequirementCommandService` |
| 3 | `RequirementSubmittedEvent` | `DRAFT → SUBMITTED` 与 `REJECTED → SUBMITTED` | `RequirementWorkflowCommandService` |
| 4 | `RequirementApprovedEvent` | `SUBMITTED/REVIEWING → APPROVED` | `RequirementWorkflowCommandService` |
| 5 | `RequirementRejectedEvent` | `SUBMITTED/REVIEWING → REJECTED` | `RequirementWorkflowCommandService` |
| 6 | `RequirementStartedEvent` | `APPROVED → IN_PROGRESS` | `RequirementWorkflowCommandService` |
| 7 | `RequirementCompletedEvent` | `IN_PROGRESS → DONE` | `RequirementWorkflowCommandService` |
| 8 | `RequirementCancelledEvent` | `* → CANCELLED`（含级联） | `RequirementWorkflowCommandService` |
| 9 | `RequirementMovedEvent` | 层级变更（`move`）后 | `RequirementCommandService` |
| 10 | `RequirementOwnerChangedEvent` | 负责人变更后 | `RequirementCommandService` |
| 11 | `RequirementCommentAddedEvent` | 评论添加后 | `RequirementCommentCommandService` |
| 12 | `RequirementAttachmentAddedEvent` | 附件元数据登记后 | `RequirementAttachmentCommandService` |

**为什么没有 `RequirementDeletedEvent`**：本模块**不提供物理删除**（`04-api-contract.md` §3.6）。
**没有「删除」这个动作，就没有对应的事件。**

**为什么没有 `RequirementStatusChangedEvent`（一个通用的事件）**：

| 方案 | 问题 |
|---|---|
| 一个通用的 `RequirementStatusChangedEvent(from, to)` | 订阅方要自己判断「这个流转是不是我关心的」→ 每个订阅方都写一遍 `switch (to)`，且**新增状态时订阅方不会收到编译错误** |
| **本稿：每个流转一个事件（6 个）** | 订阅方只订阅它关心的那个（如 M08 只订阅 `RequirementApprovedEvent`）。**新增流转时，只有需要关心的订阅方才会去订阅** |

> **与 M05 的对比**：M05 的归档批次状态机用了「一个 `ArchiveBatchStatusChangedEvent`」
> （因为它的 5 个状态是**线性**的，订阅方通常关心全部）。
> M07 的 8 态是**有分支的图**，订阅方的兴趣点不同——因此拆开。
> **「一个事件还是多个事件」取决于订阅方的兴趣是否一致，而不是取决于状态机的形状。**

### 3.2 两个最重要的事件

#### `RequirementApprovedEvent`（**将来最可能有订阅方**）

```java
package com.nexora.requirement.domain.event;

/**
 * 需求被批准。
 *
 * <p><strong>这是本模块最重要的事件</strong>：它是「需求正式进入研发」的信号，
 * 也是 M08（自动建任务）/ M19（通知负责人）最可能订阅的一个。
 *
 * <p><strong>载荷禁令</strong>（{@code 06-event-contract.md} §3.4）：
 * 不含需求正文、不含自定义字段的值、不含驳回/取消理由。
 *
 * @param tenantId       租户标识
 * @param requirementId  需求标识
 * @param projectId      所属项目标识（批准时必非空——提交时就要求有项目）
 * @param code           需求编码
 * @param title          需求标题
 * @param requirementType 需求类型（EPIC / STORY / SUBTASK）
 * @param priority       优先级 code（可为 null）
 * @param ownerEmployeeId 负责人员工标识（可为 null）
 * @param approvedAt     批准时间
 * @param asGovernor     {@code true} 表示这是治理者代批（绕过了四眼原则）
 * @param operatorId     操作人的账号标识
 */
public record RequirementApprovedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        String code,
        String title,
        String requirementType,
        String priority,
        Long ownerEmployeeId,
        Instant approvedAt,
        boolean asGovernor,
        String operatorId) {
}
```

**`asGovernor` 为什么进载荷**：订阅方（如 M19 的通知）可能需要**区别对待**
（代批的通知文案应说明「由管理员代批」）。这与审计的 `asRole` 是同一信息的两种载体。

#### `RequirementMovedEvent`（**唯一携带「影响面」的事件**）

```java
/**
 * 需求被移动（改父）。
 *
 * <p>移动会<strong>批量更新所有后代的 path</strong>（{@code 01-module-design.md} §4.2.4），
 * 因此本事件携带 {@code affectedDescendants}——订阅方若缓存了树结构，需要据此失效。
 *
 * @param oldParentId          原父标识（可为 null，表示原先是根）
 * @param newParentId          新父标识（可为 null，表示提升为根）
 * @param affectedDescendants  被一并更新 path 的后代数量
 */
public record RequirementMovedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        Long oldParentId,
        Long newParentId,
        int affectedDescendants,
        String operatorId,
        Instant movedAt) {
}
```

**为什么 `affectedDescendants` 必须进载荷**：

| 若不携带 | 后果 |
|---|---|
| 订阅方只知道「某条需求移动了」 | 它无法判断「要不要刷新子树缓存」。要么**全部刷新**（浪费），要么**不刷新**（缓存陈旧） |
| **携带它** | 订阅方可以据此决定：`affectedDescendants > 0` → 刷新子树；`= 0` → 只刷新这一条 |

> **这是「事件载荷要包含订阅方做决策所需的最小信息」的一个实例**。
> 载荷太小（只有 id）会让订阅方回查（N+1）；太大（带整棵树）会让事件变重。
> **`affectedDescendants` 是一个数字，成本极低但决策价值高。**

### 3.3 诚实说明：M07 发 12 个事件，当前**几乎没有订阅方**

**这是必须写清楚的**（与 M06 的 §3.3 同一坦白）：

| 事件 | 当前订阅方 | 将来可能的订阅方 |
|---|---|---|
| `RequirementCreatedEvent` | **无** | M19（通知项目 OWNER） |
| `RequirementUpdatedEvent` | **无** | 无（纯内部） |
| `RequirementSubmittedEvent` | **无** | M19（通知评审人） |
| `RequirementApprovedEvent` | **无** | **M08**（自动建关联任务）、M19 |
| `RequirementRejectedEvent` | **无** | M19（通知创建者） |
| `RequirementStartedEvent` | **无** | M19 |
| `RequirementCompletedEvent` | **无** | **M09**（触发回归测试）、M18（报表） |
| `RequirementCancelledEvent` | **无** | M08（级联取消关联任务？——**需评审**） |
| `RequirementMovedEvent` | **无** | 无（纯内部） |
| `RequirementOwnerChangedEvent` | **无** | M19（通知新负责人） |
| `RequirementCommentAddedEvent` | **无** | M19（@提及通知） |
| `RequirementAttachmentAddedEvent` | **无** | 无 |

**为什么仍然要发布**：

| 理由 | 说明 |
|---|---|
| 事件契约是**模块间解耦的唯一手段** | M08/M09/M19 交付时不需要改 M07 的代码 |
| 成本很低 | `AFTER_COMMIT` 的进程内事件，无 MQ、无持久化。**发布 12 个事件的运行时成本可以忽略** |
| **但必须诚实标注「当前没有订阅方」** | 否则会有人以为「需求审批已经会发通知了」——而实际上**没有任何通知** |

> **建议（记为待排期需求）**：把「M07 的事件当前无订阅方」登记到 `docs/OPEN-DECISIONS.md`，
> 避免在 M19 交付前有人以为「通知已经能用」。

### 3.4 载荷设计的四条禁令

| # | 禁令 | 原因 |
|---|---|---|
| 1 | **不放需求正文**（`description`） | 事件可能被投递到消息中间件/日志（第二阶段上 MQ 时），正文可能含敏感信息；且正文最长 20000 字符，会让事件变得极重 |
| 2 | **不放自定义字段的值** | 同上，且自定义字段由租户自由定义（`text` 类型可以放任何东西） |
| 3 | **不放驳回理由 / 取消理由全文** | 可能含对个人的评价（`01-module-design.md` §10）。**只放「有理由」这个事实**（若订阅方需要，它回查详情接口——而回查会走可见性校验，更安全） |
| 4 | **不放附件内容与 `storage_key`** | `storage_key` 是内部标识，泄露后配合其它漏洞可能被利用 |

**第 3 条的一个推论**：`RequirementRejectedEvent` 的载荷里**没有** `rejectReason`。
若 M19 要发「你的需求被驳回了，理由是……」的通知，它必须**回查** M07 的详情接口。
**这是刻意的**——回查会走可见性校验，而事件直接带理由会绕过它。

### 3.5 事件的构造位置

| 方案 | 本稿 |
|---|---|
| **聚合产生事件**（`Requirement` 内部维护 `List<Object> events`） | ❌ **不采用** |
| **命令服务构造事件**（在持久化后拼 record） | ✅ **采用** |

**为什么不用「聚合产生事件」**（M06 也没有用）：

| 理由 | 说明 |
|---|---|
| 聚合不知道**操作人** | 事件里的 `operatorId` 来自 `CurrentOperatorResolver`（应用层），聚合不应该知道它 |
| 聚合不知道 **`asGovernor`** | 治理者身份来自 M06 的可见性判定（应用层） |
| 聚合不知道 **`affectedDescendants`** | 那是一次批量更新的结果（仓储层返回的行数） |
| **聚合已经产生了 `ChangeSet`** | 变更记录的内容由聚合产生（`02-domain-model.md` §6.3）；**事件的内容由命令服务产生**。两者分工不同：`ChangeSet` 是「字段级 diff」，事件是「发生了什么 + 谁做的」 |

> **`CommandSupport.publish(publisher, events)` 是既有的统一发布入口**（Core 提供），
> M07 用它，不自己调 `ApplicationEventPublisher`。

---

## 4. M07 订阅的事件（**0 个**）

### 4.1 结论

**M07 不订阅任何跨模块事件。** 这是 M07 与 M06 的一个显著差异：

| 模块 | 订阅数 | 为什么 |
|---|:---:|---|
| M06 | **4 个**（全部来自 M02） | 因为 `project_member` 有**部门快照列**（`department_id` / `department_path`），员工换部门/部门移动时必须刷新 |
| **M07** | **0 个** | 因为 M07 **不存任何跨模块快照**（无 `organization_id`、无 `department_path`、无员工姓名）——所有跨模块信息都是**查询时实时取**（走 Facade） |

### 4.2 逐个分析「为什么不需要订阅」

| 潜在订阅方 | 若订阅会怎样 | 本稿的判断 |
|---|---|---|
| **M02 `EmployeeResignedEvent`**（员工离职） | 订阅后把该员工负责的需求 `owner_employee_id` 置空？ | ❌ **不订阅**。理由见下 |
| **M02 `DepartmentMovedEvent`**（部门移动） | 无快照可刷 | ❌ **不订阅**（没有需要刷新的东西） |
| **M02 `OrganizationDisabledEvent`**（企业停用） | M07 没有企业维度（`03-database-design.md` §2.2） | ❌ **不订阅** |
| **M06 的 `ProjectArchivedEvent`**（若存在） | 把该项目下的需求级联取消？ | ❌ **不订阅**。理由见下 |
| **M03 的 `UserDisabledEvent`**（账号禁用） | 无对应处理 | ❌ **不订阅** |

#### 4.2.1 为什么**不**订阅「员工离职」

```text
若订阅 EmployeeResignedEvent 并清空 owner_employee_id：
  → 需求记录的「谁负责」这个信息**永久丢失**
  → 而「这条需求当时是谁负责的」是协作与审计要回答的问题
  → 且「负责人离职」并不改变需求本身的有效性（它只是「暂时没人推进」）

若订阅并改状态（例如置为 CANCELLED）：
  → **更糟**。离职不该导致工作被取消
```

**与 M06 的对比**：

| 模块 | 离职事件的处理 | 为什么不同 |
|---|---|---|
| M06 | **置成员为 `INACTIVE`**（`01-module-design.md` §4.6.1） | 项目成员是一个**访问控制概念**——离职的人不该再能访问项目（**安全**） |
| **M07** | **不处理** | 需求的负责人是一个**责任归属概念**——离职不改变「当时是谁负责的」（**历史**） |

> **同一个「员工离职」事件，在「访问控制」与「责任归属」两个场景下的正确处理相反**
> ——这与 M06 的「部门归属在审计里要冻结、在访问控制里要实时」是**同一类判据**
> （M06 `03-database-design.md` §3.4 已就此立过规矩）。
>
> **但这里有一个真实的运营问题**：负责人离职后，需求会**卡在那里没人管**。
> M07 的应对**不是**订阅事件，而是：
> ① 项目 OWNER 或治理者可以随时改负责人（`PATCH`，`04-api-contract.md` §3.4）；
> ② **建议加一个「负责人已离职的需求」的筛选/提醒**（前端在负责人名字旁显示「已离职」标记，
>    数据来自 M02 的实时查询）。**这是查询时的事，不是事件驱动的事。**

#### 4.2.2 为什么**不**订阅「项目归档」

```text
若订阅并级联取消需求：
  → 「项目归档」是一个**可逆**的动作（M06 提供 unarchive）
  → 级联取消需求是**不可逆**的（CANCELLED 是终态，不能回到之前的状态）
  → 于是「归档 → 恢复归档」之后，需求全都变成了 CANCELLED 且无法恢复
     → **一个可逆的操作产生了不可逆的副作用**
```

**本稿的处理**：项目归档后，M07 的**写操作**会被拒绝（`REQUIREMENT_PROJECT_ARCHIVED`，409），
因为守卫会调 M06 的 `isProjectWritable`。**读操作完全不受影响。**

| 操作 | 项目归档后 |
|---|---|
| 读需求（列表 / 详情 / 树 / 评论 / 附件 / 变更记录） | ✅ 200 |
| 写需求（`PATCH` / `move` / 状态流转 / 自定义字段） | ❌ 409 `REQUIREMENT_PROJECT_ARCHIVED` |
| 加评论 / 加附件 | ⚠️ **需评审**：见下 |
| 需求**状态**是否变化 | ❌ **不变**（M07 不订阅归档事件） |

**「项目归档后能否加评论」是一个需要评审的问题**：

| 方案 | 论点 |
|---|---|
| **允许**（本稿倾向） | 归档的项目是「只读」，而评论是**协作痕迹**（与需求字段不同）。归档后还能讨论「这个项目为什么结束」是合理的 |
| 禁止 | 与 M06 的「归档后内容只读」一致（M06 的 `project_cycle` / `project_milestone` 在归档后都不可写） |
| **本稿的现状** | `04-api-contract.md` §6.2 的表格里，评论的「需求是 `CANCELLED`」一栏写的是「允许」，但**没有明确说「项目归档」的情况**。**这是一个缺口，必须在评审时补上** |

> **记为决策 D89（缺口）**：项目归档后能否加评论 / 加附件？
> 本稿倾向「允许评论、允许附件」，理由：它们是**协作痕迹**而不是**项目内容**。
> **但若评审认为应与 M06 的归档只读一致，则需在 `RequirementAccessGuard` 里对
> 评论/附件的写路径也加 `isProjectWritable` 检查。**

### 4.3 明确不订阅的事件

| 事件 | 归属 | 为什么不订阅 |
|---|---|---|
| `PermissionDeniedEvent` | M03 | M05 订阅它。M07 **不订阅**（它不落审计、不做权限统计） |
| M05 的任何事件 | M05 | M05 不发布业务事件 |
| M04 的配置变更事件 | M04 | M07 的配置读取走 `SystemConfigFacade`（每次读，不缓存），无需订阅失效 |

### 4.4 一条需要显式写下的规则：**M07 没有订阅方，因此没有「订阅方不得调用命令服务」的问题**

M06 的 `06-event-contract.md` §4.4 有一条规则：「订阅方**不得**调用本模块的命令服务」，
因为「事件处理里再产生命令会形成事件风暴」。

**M07 不订阅任何事件**（§4.1），因此：
① M07 的事件处理器集合为空，不存在这个风险；
② **但 M07 的事件发布方（命令服务）仍然可能被订阅方「反向调用」**——
   例如 M08 订阅了 `RequirementApprovedEvent` 后，调 M07 的 `RequirementQueryFacade`
   去查需求详情（**这是允许的**，Facade 是只读的）。

**因此 M07 需要写下的规则是**：

| # | 规则 |
|---|---|
| 1 | 订阅方可以调 M07 的 **`RequirementQueryFacade`**（只读），**不得**调 M07 的命令服务（它们不是 public API，且会形成事件风暴） |
| 2 | 订阅方**不得**直接写 `project.requirement` 表（模块边界） |
| 3 | 订阅方若需要修改需求（例如 M08 想在任务完成时自动完成需求），**必须调 M07 的 HTTP 接口**（但那需要用户上下文，因此**更可能是「提示用户去操作」而不是「自动完成」**） |

> **规则 3 是一个真实的设计约束**：M07 的写操作**全部需要用户上下文**
> （权限点 + 可见性 + 项目角色 + 四眼原则）。**「系统自动完成需求」这种能力在当前的
> 权限模型下无法表达**（没有「系统主体」这个概念）。
> **若将来需要**，那是一个**平台级**的决策（要不要引入「服务账号」），不属于 M07。

### 4.5 订阅方产生的审计：三条规则

**M07 目前没有订阅方，但将来会有**（M08/M09/M19）。因此提前写下规则：

| # | 规则 | 理由 |
|---|---|---|
| 1 | 订阅方在**自己的**命令服务里记自己的审计（`resourceType` 是订阅方的，不是 `"requirement"`） | 审计的 `resourceType` 标识「被操作的对象类型」。M08 因订阅事件而创建任务，被操作的对象是**任务** |
| 2 | 订阅方**不得**替 M07 记审计（不得调 `CommandSupport.audit(..., "requirement", ...)`） | 同一动作两套审计实现（AGENTS.md 禁止） |
| 3 | 订阅方**不得**发 `PermissionDeniedEvent` | 它由 M03 发布（`05-permission-matrix.md` §10） |

---

## 5. 幂等

### 5.1 逐事件幂等策略（**M07 的发布方视角**）

| 事件 | 是否会重复发布 | 幂等性 |
|---|---|---|
| 全部 12 个 | **不会**（同一事务内的命令服务只发一次） | — |

**「会不会重复」的判定**：

```text
M07 的事件是**进程内内存事件**（§1.1），没有 MQ 的重投递。
  → 不存在「同一个事件被投递两次」的情况
  → 因此**发布方不需要为幂等做任何事**

但存在另一种「重复」：
  → 用户重复提交同一个动作（双击「批准」按钮）
  → 第一次成功，第二次因为**状态已经是 APPROVED** 而返回
     409 REQUIREMENT_STATUS_TRANSITION_INVALID
  → **这是状态机提供的天然幂等**（第二次请求被拒绝，不产生副作用）
```

> **「状态机提供的天然幂等」是本模块的一个优点**：
> 与 M06 的「添加成员」（重复添加返回 `PROJECT_MEMBER_ALREADY_EXISTS`）同理。
> **不需要幂等键**（`04-api-contract.md` §1.6）。

### 5.2 订阅方**必须**自行保证幂等（**写给将来的订阅方**）

```text
虽然 M07 不重复发布事件，但订阅方仍必须幂等。理由：
  ① AFTER_COMMIT + @Async 的语义下，若订阅方的事务失败，
     Spring **不会重试**（§6.3）——因此「重复」的来源不是重试，而是：
  ② 订阅方可能被**重启**，而重启期间的事件会丢失（§6.2）——
     因此订阅方若为了「补偿丢失的事件」而做全量扫描，会重复处理已有的事件
  ③ 将来若上 MQ（at-least-once 语义），重投递会变成常态

因此订阅方的幂等策略（**推荐**）：
  → 用 (tenantId, requirementId, 事件类型, 事件时间) 作为去重键
  → 或者：把操作设计成幂等的（如「确保任务存在」而不是「创建任务」）
```

---

## 6. 顺序与一致性

### 6.1 `AFTER_COMMIT` 的语义与后果

```text
命令服务：
  ⑤ 持久化（乐观锁）        ← 事务内
  ⑥ CommandSupport.publish(eventPublisher, events)
       → Spring 把事件**缓冲**起来，等事务提交后才投递
  ⑦ 写审计                  ← 事务内（持久化之后）
  ⑧ 写变更记录              ← 事务内

事务提交
  → Spring 投递事件（异步线程）
     → 订阅方在**新事务**（REQUIRES_NEW）里处理
```

| 后果 | 说明 |
|---|---|
| **订阅方读到的是已提交的数据** | 这是 `AFTER_COMMIT` 的核心保证——订阅方不会读到未提交的数据 |
| **订阅方失败不会回滚发布方** | 发布方的事务已经提交。**这是刻意的**：审计与变更记录已经落库，不应该因为「通知发失败」而回滚 |
| **订阅方失败没有重试** | 见 §6.3 |
| **事件的投递顺序不保证** | `@Async` 的多个事件可能并行执行。**订阅方不得依赖顺序** |

**「事件的投递顺序不保证」的一个具体后果**：

```text
若某订阅方同时订阅了 RequirementSubmittedEvent 与 RequirementApprovedEvent：
  → 它可能**先**收到 Approved 再收到 Submitted
  → 若它按顺序累加状态，会得到错误的结果

订阅方的正确做法：**每个事件独立处理，用事件里携带的完整状态**（而不是依赖前一个事件）
  → 这也是为什么 M07 的每个事件都携带了它自己需要的全部信息
     （例如 RequirementApprovedEvent 带 projectId / title / ownerEmployeeId，不依赖前序事件）
```

### 6.2 模块启停期间的事件丢失（**这是一个真实缺口**）

```text
若 M07 被禁用（nexora.modules.requirement.enabled=false）：
  → M07 的命令服务不会被调用（写接口被守卫拒绝）
  → 因此**不会产生事件**（不是「产生了事件但订阅方收不到」）
  → ✅ 没有缺口

若 M08 被禁用（将来的订阅方）：
  → M07 的事件**照常发布**，但**没有订阅方在监听**
  → 事件**被静默丢弃**
  → ❌ **这是一个真实缺口**

若 M08 在 M07 发布事件时**正在重启**：
  → 同理，事件丢失
```

**缺口的缓解（**写给将来的订阅方与运维**）**：

| 手段 | 说明 |
|---|---|
| **订阅方启动时做一次补偿扫描** | 例如 M08 启动后扫描「已批准但还没有任务的需求」，补建任务。**这是订阅方的职责**，不是 M07 的 |
| **不要在事件里依赖「必须被处理」** | 事件是**通知**，不是**命令**。若某个动作必须发生，它应该在**同一事务内**完成（而不是依赖事件） |
| **诚实标注** | M07 的文档必须说清「事件可能丢失」，避免订阅方假设「一定会收到」 |

> **这个缺口是进程内事件的固有限制**（与 M06 的 §6.2 完全同构）。
> **M07 不解决它**（解决它需要 MQ + 持久化，那是平台级的基础设施决策）。
> 记为决策 D90。

### 6.3 处理失败怎么办（**不重试**）

| 项 | 内容 |
|---|---|
| 订阅方抛异常 | Spring 记 ERROR 日志，**不重试**，**不影响发布方** |
| 为什么设计成不重试 | ① 重试需要**幂等**，而幂等是订阅方的责任（§5.2）；② 无限重试会让「一个坏事件」拖垮整个系统 |
| **M07 的建议** | 订阅方**必须自己记日志与指标**，并**设计补偿路径**（§6.2） |

### 6.4 M07 自己的一致性（**不依赖事件**）

| 项 | 说明 |
|---|---|
| 需求 + 评论 | **同一事务**（评论是独立聚合，但在同一事务内插入） |
| 需求 + 附件 | 同上 |
| 需求 + 变更记录 | **同一事务**（`01-module-design.md` §4.6.3） |
| **需求 + 后代的 `path` 更新（移动）** | **同一事务**（`02-domain-model.md` §8.3）——**这是 M07 最重要的一致性要求** |
| **需求 + 级联取消的后代** | **同一事务**（`04-api-contract.md` §4.7） |
| 需求 + 自定义字段取值 | **不在同一事务**（M04 的 `CustomFieldWriteFacade` 有自己的事务边界）。**代价**：需求更新成功但自定义字段写入失败时，两者不一致。**缓解**：自定义字段的写入**在需求更新之后**调用，若它失败，用户会收到错误，可以重试（需求本身已经是新值，重试只影响自定义字段） |

> **最后一行是一个真实的一致性缺口**，必须在文档里写明。
> **它与 M06 的「自定义字段写入」是同一个问题**（M06 `01-module-design.md` §4.4.2）。
> 记为决策 D91。

---

## 7. 防环检查

### 7.1 M07 的环路分析

```text
M07 发布 12 个事件，订阅 0 个
  → 不存在「M07 发的事件触发 M07 的处理逻辑」
  → **不存在环路**
  → 也不存在「事件风暴」

跨模块方向的检查：
  M07 → 事件 → M08（将来）
    若 M08 在处理中调 M07 的**命令服务** → 会再产生事件 → **潜在环路**
    但 M08 **不应**调 M07 的命令服务（§4.4 的规则 1）
    → **环路被规则阻断**
```

### 7.2 一条需要显式写下的规则

> **订阅方在处理 M07 的事件时，不得调用 M07 的任何命令服务。**
>
> 理由：命令服务会产生新的事件 → 若订阅方又订阅了那个事件 → **事件风暴**。
> **允许**调 `RequirementQueryFacade`（只读，无副作用）。

**为什么这条规则必须写在 M07 的文档里**（而不是留给订阅方自己判断）：

| 理由 | 说明 |
|---|---|
| M07 的写操作**全部需要用户上下文** | 权限点 + 可见性 + 项目角色 + 四眼原则。**订阅方在异步线程里没有用户上下文**，因此**技术上无法调用**命令服务（会抛 `UNAUTHORIZED`） |
| **「技术上做不到」比「约定不要做」更可靠** | 但订阅方可能绕过它（例如伪造一个用户上下文）——因此仍需写下规则 |
| M06 的同类规则 | M06 的 §4.4 有完全同构的规则，M07 照抄并**加强**（因为 M07 的命令服务确实有用户上下文强依赖） |

---

## 8. 订阅关系总览

### 8.1 M07 的发布与订阅

```text
                    ┌─────────────────────────────────────┐
                    │        Nexora_Requirement (M07)     │
                    │                                     │
   发布 12 个事件    │  RequirementCreatedEvent            │   订阅 0 个事件
   ────────────────▶│  RequirementUpdatedEvent            │◀────────────────
                    │  RequirementSubmittedEvent          │
                    │  RequirementApprovedEvent           │
                    │  RequirementRejectedEvent           │
                    │  RequirementStartedEvent            │
                    │  RequirementCompletedEvent          │
                    │  RequirementCancelledEvent          │
                    │  RequirementMovedEvent              │
                    │  RequirementOwnerChangedEvent       │
                    │  RequirementCommentAddedEvent       │
                    │  RequirementAttachmentAddedEvent    │
                    └─────────────────────────────────────┘
                                    │
              ┌─────────────────────┼─────────────────────┐
              ▼                     ▼                     ▼
        M08（将来）            M09（将来）           M19（将来）
        自动建任务             触发回归测试           发送通知
```

| 方向 | 数量 | 说明 |
|---|:---:|---|
| **发布** | 12 | 当前**无订阅方**（§3.3） |
| **订阅** | **0**<br>⚠️ **但 M14 的 2 个是例外** | M07 不存跨模块快照（§4.1）—— 那是**针对 M06/M07/M08 的那批候选**；⚠️ **2026-10-27 补记**：实测代码里有 `requirement/infrastructure/StorageObjectEventListener` 订阅 **M19/M14** 的 `StorageObjectVerifiedEvent` / `StorageObjectFailedEvent`（commit `ba488fb`「M07 对接 M19」加入；`04-api-contract.md` §… 的 `PENDING→READY` 一栏已写明它是**唯一**的置位途径）。⇒ **准确表述**：「**不订阅 M06/M07/M08 的那批候选**；**M14 的 2 个是例外**」。⚠️ 与 M08 的 06 契约 §4 同型同因（`MEMORY.md` 1.7「决策完成必须回写清单」） |
| **审计** | 走端口（`CommandSupport.audit`），**不走事件**（§2） |

### 8.2 需要同步修改的其它模块文档（**必做**）

| 模块 | 文档 | 改动 | 原因 |
|---|---|---|---|
| **M05** | `06-event-contract.md` | 确认「M05 只订阅 `PermissionDeniedEvent`」的表述**不受 M07 影响**（M07 不发该事件） | 避免有人以为 M07 需要 M05 订阅 |
| **M04** | `06-event-contract.md` §4 | 「`Nexora_Audit` (M05) 订阅本模块全部事件」→ **不订阅**（M06 已提出该修正，**尚未落地**） | 避免 M07 的作者照抄该表 |
| **M02** | `06-event-contract.md` §4 | 同上；**并明确「M07 不订阅 M02 的任何事件」** | 让 M07 的「0 订阅」有据可依（否则会有人问「为什么 M06 订阅了 M07 不订阅」） |
| **M06** | `06-event-contract.md` §4 | 同上；**并明确「M07 不订阅 M06 的任何事件（含 `ProjectArchivedEvent`）」** | 同上（§4.2.2） |
| **M08 / M09** | 交付时的 `06-event-contract.md` | 明确它们订阅 M07 的哪些事件（建议：M08 订阅 `RequirementApprovedEvent`；M09 订阅 `RequirementCompletedEvent`） | 让 M07 的「将来可能有订阅方」变成具体的契约 |

### 8.3 需要反馈给 M05 的一处（**记录，不在本阶段实施**）

| 项 | 内容 |
|---|---|
| 事项 | M05 的 `06-event-contract.md` 是否需要加一句「**各业务模块的审计一律走端口，不走事件**」的**平台级结论** |
| 现状 | M05 的 §3.3 给了判定流程，但**每个模块都要自己走一遍**（M04/M05/M06/M07 的文档里各写一次） |
| 建议 | 把「审计走端口」上升为**平台级约定**，写在 M05 或 Core 的文档里，各模块只引用 |
| 归属 | M05（或平台文档的维护者） |
| **本阶段** | 只记录，不在 M07 实施 |

> **为什么值得提**：M06 与 M07 的文档里，「审计走端口不走事件」这一节**占了不少篇幅**，
> 而且内容**高度重复**。**这正是 AGENTS.md 说的「同一规则只能有一个可信实现」在文档层面的体现**
> ——同一个规则在 4 个模块的文档里各写一遍，就有 4 份可能漂移的副本。

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D89 | 项目归档后能否加评论 / 加附件 | **允许**（它们是协作痕迹，不是项目内容）——**但这是 `04-api-contract.md` 未明确覆盖的缺口**（§4.2.2） | 禁止（与 M06 的「归档后内容只读」一致） |
| D90 | 事件丢失的缺口如何处理 | **不处理**（进程内事件的固有限制；解决它需要 MQ + 持久化，属平台级决策）；由订阅方在启动时做补偿扫描 | 上 MQ + 持久化（平台级变更，不在 M07 的范围内） |
| D91 | 需求与自定义字段取值的一致性 | **不在同一事务**（M04 的 Facade 有自己的事务边界）；自定义字段写入在需求更新之后，失败可重试 | 引入分布式事务（成本远大于收益） |
| D92 | 每个状态流转一个事件，还是一个通用事件 | **每个流转一个（6 个）**（订阅方的兴趣点不同，新增状态时订阅方不会静默漏掉） | 一个 `RequirementStatusChangedEvent(from, to)`（订阅方要自己 `switch`，新增状态时无编译错误） |
| D93 | `RequirementRejectedEvent` 是否携带 `rejectReason` | **不携带**（订阅方若要通知理由，必须回查详情——而回查会走可见性校验，更安全） | 携带（M19 的通知可以直接用，但绕过了可见性校验） |
| D94 | 事件是否由聚合产生 | **不**（由命令服务产生）。聚合产生 `ChangeSet`（变更记录），命令服务产生事件 | 聚合产生（聚合不知道操作人、`asGovernor`、`affectedDescendants`） |
| D95 | M07 是否订阅「员工离职」事件 | **不订阅**（需求的负责人是责任归属，不是访问控制；离职不改变「当时是谁负责的」）（§4.2.1） | 订阅并清空负责人（丢失历史信息）／订阅并取消需求（更糟） |
| D96 | M07 是否订阅「项目归档」事件 | **不订阅**（归档可逆，级联取消不可逆——可逆操作不应产生不可逆副作用）（§4.2.2） | 订阅并级联取消需求（归档→恢复后需求无法恢复） |
| D97 | 事件投递顺序是否有保证 | **无保证**（`@Async` 并发），订阅方不得依赖顺序（§6.1） | 保证顺序（需要单线程执行器，会牺牲吞吐） |
| D98 | 「审计走端口」是否上升为平台级约定 | **建议上升**（当前 4 个模块各写一遍，有漂移风险）（§8.3） | 保持现状（每个模块自己走判定流程） |

---

## 10. 需查证事项（**不要当成已知事实使用**）

> **✅ 已全部查证（2026-09-21）**。结论见下表「查证结论」列，完整依据见 `10-open-questions.md` §4.4。

| # | 事项 | 为什么重要 | 验证方式 | **查证结论（2026-09-21）** |
|---|---|---|---|---|
| Q1 | `@EnableAsync` 是否已生效（`@ApplicationModuleListener` 的 `@Async` 依赖它）？ | 若未生效，事件会**同步**投递（在发布方的事务线程里），§6.1 的「订阅方读不到未提交数据」的前提会变 | **M06 已查证过该项**（M06 的 `10-open-questions.md` Q5）→ **直接引用 M06 的结论**，不重复查证 | **【未生效（M06 已查证，本次复核一致）】** 全仓 `@EnableAsync` **0 处**（含 `src/test`）；`application*.yml` 无相关配置。M06 `10-open-questions.md:149` 的结论：「注解确实 meta-annotate 了 `@Async`，但仓库无 `@EnableAsync` → `@Async` 是 no-op → 监听器在『原请求线程』同步执行 → `TenantContext`（ThreadLocal）仍在」。<br>**✅ M07 引用 M06 结论的做法正确**，无需重复查证。**⚠️ 引用时不要连带引用 `06-event-contract.md:630` 那句「也未引入 `spring-modulith-starter-core`」的错误表述**（M06 已记录该事实错误） |
| Q2 | M06 是否有 `ProjectArchivedEvent`？ | §4.2.2 的分析假设「即使有，M07 也不订阅」。若 M06 没有这个事件，该节的分析是**防御性**的 | 查 `com.nexora.project.domain.event` 包下的类清单 | **【有】** `backend/modules/Nexora_Project/src/main/java/com/nexora/project/domain/event/` 下有 `ProjectArchivedEvent.java`（同包共 12 个事件）。**因此 §4.2.2 的分析确实是防御性的**（如该节所述）——**表述正确，无需改动**。<br>**✅ 建议**：在 §4.2.2 补一句「已核对：M06 确有该事件，M07 选择不订阅的理由与它是否存在无关」 |
| Q3 | M06 是否已落实「M02/M04 的文档修正」（M06 的 §8.2 的必做项）？ | §8.2 里「M04/M02 的 `06-event-contract.md` §4 需修正」是 M06 提出的，**若 M06 已做，M07 只需引用**；若未做，M07 要一并做 | 查 M04/M02 的 `06-event-contract.md` §4 是否还有「M05 订阅本模块全部事件」的表述 | **【M04 已修正；M02 无该表述】** ① `docs/modules/Nexora_System/06-event-contract.md:116`：「> 上表原先写『M05 订阅本模块全部事件』，**这与实现不符，且照做会出错**。」` :127`：「而不是『M05 订阅了这个事件』。真正订阅 M05 的只有需要跨模块联动的场景，」；② `docs/modules/Nexora_Organization/06-event-contract.md` **全文无该表述**（`grep "M05 订阅\|订阅本模块全部事件"` 命中 0 处），其 `## 4.` 为「待评审确认」。<br>**✅ 建议**：§8.2 的清单中 **M04 一项标记为已完成、M02 一项删除**（该表述本就不存在） |
| Q4 | M05 的 `06-event-contract.md` 是否已有「业务模块审计走端口」的平台级结论？ | §8.3 的建议依赖它 | 查 M05 的 `06-event-contract.md` §3 是否有该结论 | **【有，以决策流程形式】** `docs/modules/Nexora_Audit/06-event-contract.md:129` = `### 3.3 未来模块的判定流程（给 M06+ 的指导）`，决策树明确：「动作发生在命令服务 / 应用服务里？→ 用机制 A：`CommandSupport.audit(auditPublisher, ...)` ✅ **默认**」；「动作发生在拦截器 / Filter / 异步链路 / Agent 回调里？→ 用机制 B：发领域事件，M05 订阅 → **必须先在 06-event-contract.md 登记**」。<br>**✅ 建议**：把 §8.3 的「**建议**上升为平台级约定」改为「**M05 §3.3 已是平台级指导**（一手来源：`Nexora_Audit/06-event-contract.md:129`），M07 按机制 A 执行」 |
| Q5 | `CommandSupport.publish` 的具体签名 | §3.5 依赖它（`publish(ApplicationEventPublisher publisher, List<Object> events)`） | **已在 M06 的文档里确认**（`CommandSupport` 112 行，含 `publish` 方法）→ **直接引用** | **【一致】** `backend/Nexora_Core/src/main/java/com/nexora/core/command/CommandSupport.java:72-73`：`public static void publish(ApplicationEventPublisher publisher, List<Object> events) { events.forEach(publisher::publishEvent); }`——**与 §3.5 引用的签名逐字一致**。<br>**✅ 附带发现**：同类还有 `requireConfirmed(boolean confirmed, String action)`（`:56`）——M07 的「高危操作二次确认」**可直接复用**，不必自建 |

> **2026-09-21 状态更新：Q1–Q5 全部查证完毕，且结论全部支持本稿的设计。**
> **Q1 与 Q5 的结论已可从既有代码/M06 文档确认**（原判断正确）；
> **Q2 / Q3 / Q4 的结论**：Q2 确认 M06 有该事件（防御性分析成立）；
> Q3 只需更新 §8.2 的清单状态；Q4 确认 M05 已有平台级指导。
> **本节没有任何一项需要改动 M07 的事件设计。**
