# Nexora_TestCase 事件契约

> 依据：实施文档 §4.2（模块间通过领域事件通信）、§56（数据隔离）、§57（Secrets）、§19（M09 TestCase）
> 同层：`01-module-design.md`（§4.7 D7「订阅 0 个」的判断）、`02-domain-model.md`（§12 事件清单）、
> `04-api-contract.md`（§10 对外 Facade）、`05-permission-matrix.md`（§10 审计走端口）、
> `09-test-plan.md`（§3.9 事件测试）
> 上游：`Nexora_Task/06-event-contract.md`（**格式基准**）、
> **且必须回应 M07 §8.2 与 M06 §3.2 对 M09 的两处明文承诺**（§1）
> 状态：设计稿

---

## 1. 与 M07 / M08 的关系（**先划清，并关闭两处上游承诺**）

| 维度 | M07 | M08 | **M09** |
|---|---|---|---|
| 发布事件 | 12 个 | 13 个 | **10 个** |
| 订阅事件 | **0 个** | **0 个** | **0 个** |
| 审计走端口还是事件 | **端口** | **端口** | **端口**（同一判断） |
| 对外契约 | `RequirementQueryFacade`（**无写方法**） | `TaskQueryFacade`（**无写方法**） | `TestCaseQueryFacade`（**无写方法**） |
| 被谁订阅 | 期望 M08/M09/M19 | 期望 M19/M13 | 期望 M13/M19 |
| 上游对本模块的承诺 | — | — | **2 处**（§1.1 / §1.2） |

### 1.1 **必须关闭的第一处承诺**：M07 建议 M09 订阅 `RequirementCompletedEvent`

**这个承诺在 M07 的文档里出现了三次**（已逐条核实）：

| 位置 | 原文 |
|---|---|
| `Nexora_Requirement/06-event-contract.md` 第 71 行 | 「`RequirementCompletedEvent` \| **M09（将来：触发回归测试）**／M18（报表）」 |
| 同上 第 227 行 | 「需求完成 → `RequirementCompletedEvent` \| 当前订阅方：**无** \| 将来：**M09**（触发回归测试）、M18（报表）」 |
| 同上 第 597 行（ASCII 图） | 「M07 → … → **M09（将来）触发回归测试**」 |
| 同上 第 615 行（**最明确的一处**） | 「**M08 / M09** \| 交付时的 `06-event-contract.md` \| 明确它们订阅 M07 的哪些事件（建议：M08 订阅 `RequirementApprovedEvent`；**M09 订阅 `RequirementCompletedEvent`**）」 |

> ⚠️ **这与 `02-domain-model.md` §12.2 写下的「已核实：M07 / M08 的事件契约里都没有
> 承诺 M09 订阅任何事件」直接矛盾。**
> **本稿的判断：`02-domain-model.md` §12.2 的那句核实是错的** ——
> 它只看了 M08（M08 确实没承诺 M09 订阅任何东西），
> **没有查 M07**（M07 承诺了三次，且第 615 行是明确的要求）。
> **已回改 `02-domain-model.md` §12.2**（见该文件）。
>
> **这条错误本身与 `MEMORY.md` 的纪律严丝合缝**：
> 「`grep` 的结果必须回到原文确认它出现在什么位置」的反面 ——
> **「我搜了一个方向得到空结果，就认为另一个方向也是空的」。**
> 更正它的成本是**一条 `grep`**（`grep -rn "M09" docs/modules/Nexora_Requirement/`）。

#### 1.1.1 结论：**M09 仍然不订阅**（三条理由）

| # | 理由 |
|---|---|
| 1 | **「需求完成 → 触发回归测试」要触发的是一个「运行」**，而 §19 **明列不实现测试执行**（`Test Runner` / `自动化测试执行` 都在「不实现 6 项」里）。**M09 没有「回归测试」这个对象可以触发。** 订阅后唯一能做的事是「发一条通知」——**那是 M19 的职责** |
| 2 | **M19 会独立订阅 `RequirementCompletedEvent`**（M07 的第 71 行与第 227 行都把 M19 列为订阅方）。**「需求完成 → 流程走到回归测试」的通知由 M19 负责，不需要 M09 中转** |
| 3 | **若 M09 订阅后什么都不做（或只打日志），那比不订阅更糟** —— M08 §4.2 理由 1 的原文：「订阅一个事件然后什么都不做，**比不订阅更糟**」（它会让人以为有联动，而实际没有） |

**因此：M09 明确回答 M07 的 §8.2 —— 不订阅 `RequirementCompletedEvent`。**

> ⚠️ **但 M07 的建议指向了一个真实的将来需求**，本稿**不把它丢掉**，而是**转交**：
>
> ```text
> 「需求完成 → 自动生成回归测试计划 / 触发外部测试平台」
> 是 M13（报表与自动化）或一个专门的规则引擎的职责，
> 不是 M09 的订阅逻辑。
> 触发点应当由它订阅 M07 的 RequirementCompletedEvent，
> 然后调用 M09 的 TestCaseQueryFacade.findByRequirement 取数
>   + M09 的 TestProvider 接口（未来由它实现）。
> ```
>
> **这与 M08 §8.3 对 `RequirementApprovedEvent` 的处置方式完全一致**
> （M08 同样拒绝订阅，并把「需求批准 → 自动建任务」转交给「独立的自动化规则」）。
> **两处上游承诺的关闭方式因此是同一种**——这不是巧合，
> 而是「M08 / M09 都不做跨模块写入」这一条边界的两次应用。

### 1.2 **必须关闭的第二处承诺**：M06 把 M09 列为 `ProjectArchivedEvent` 的订阅方

**M06 的文档**（`Nexora_Project/06-event-contract.md` §3.2，已核实）：

```text
M06 归档项目 P12
   → ProjectArchivedEvent(tenantId, projectId = 12)
      → M07 需求：把 P12 下的需求全部转只读
      → M08 任务/缺陷：把 P12 下的任务全部转只读
      → M09 测试用例：同上        ← 本处
      → M20 通知：通知项目成员「项目已归档」
```

且 §3.2 的表格原文明写：

> 「它是 **M07/M08/M09**『项目归档后内容只读』这条规则的**唯一触发源**。
> M06 的守卫（`ProjectLifecyclePolicy`）**管不到别的模块的表**」

**另有 5 处提到 M09**（M06 的 §3.1 事件表里 `ProjectCreatedEvent` /
`ProjectArchivedEvent` / `ProjectUnarchivedEvent` 的「预期订阅方」列都含 M09）。

#### 1.2.1 结论：**M09 不订阅它，且 M06 的这条表述对 M09 是错的**

**这是一个 M06 的设计错误，而不是 M09 的实现选择。** 理由：

| # | 理由 |
|---|---|
| 1 | **M08 已经明确拒绝了这个模式，且 M09 有更强的理由** —— M08 的 §4.2 理由 2 原文：「M08 **不做缓存**……**没有需要失效的东西** → 不需要订阅任何事件」。M09 同样**不做缓存**（`01-module-design.md` §4.10 D7），因此同样没有需要失效的东西 |
| 2 | **M09 的只读是「读时实时判定」，不是「事件驱动的状态」**（**核心论证**，见下） |
| 3 | **M09 的一层容器是「M09 测试项目」，不是「M06 项目」** —— 即使要「转只读」，触发源也**不止** `ProjectArchivedEvent` 一个（M09 自己的测试项目归档同样会让用例只读）。**收一个事件只覆盖了一半的情况**，反而会让人以为「收不到事件 = 内容可写」 |
| 4 | **事件可能丢失**（M06 自己承认：「M06 无法保证 M07/M08 一定收到」）。**若只读依赖事件，事件一丢，归档项目下的用例就又可写了**——这是一个**静默的越权窗口**，而 M06 说它「无法察觉」 |

#### 1.2.2 **核心论证：M09 的「容器归档 ⇒ 内容只读」是读时判定，不是订阅**

这是本文件最重要的一个判断，必须写清：

```text
❌ 事件驱动的形态（M06 §3.2 设想的）：
   M06 归档项目 → ProjectArchivedEvent → M09 收到 → 批量 UPDATE 用例为只读
   问题：① 事件丢了就漏 ② M09 的测试项目归档不会发这个事件 ③ 批量更新产生 N 条审计

✅ 读时判定的形态（M09 采用）：
   每次写用例前：
     ④a. ProjectQueryFacade.isProjectWritable(tenantId, projectId)   ← 实时查 M06
     ④b. 本地判 test_project.status == 'ARCHIVED'                     ← 实时查本模块
   两者任一为「只读」→ 拒绝写
   优点：① 不可能漏（每次写都查）② 覆盖两层容器 ③ 不产生批量写入与审计
```

> **这与 `04-api-contract.md` §3.3 的一句话是同一件事**：
> 「**归档测试项目 ⇒ 其下所有套件与用例变为只读，但不改变它们的 `status`。
> 实现方式是「查测试项目的状态」，不是「批量更新用例」**。」
>
> **把这句话从「M09 测试项目」平移到「M06 项目」，就是本节的结论** ——
> **两层容器用同一种机制**（读时查状态），因此**不需要为任何一层订阅事件**。

**M06 为什么会写出那条表述**：它把「只读」理解成了**M06 项目内的一个状态**，
因此认为「M06 项目归档时需要通知所有承载内容的模块」。
**而 M09（与 M08）的实际实现是「内容模块在读时问容器可不可写」** ——
**通知的方向反了**：不是 M06 推、M09 收，而是 **M09 拉、M06 答**。

**登记为 P-EVT-1 待评审**，并**建议在 M06 的 `06-event-contract.md` §3.2 里更正这条表述**
（把「M09 测试用例：同上」改为「M09：不订阅，改为写时调 `isProjectWritable`」）。
**本稿不改 M06 的文件**（硬约束：M09 只改自己的文件），
**但在 Task #350 的 `ROADMAP.md` 同步里会把它登记为「M06 的实验性结论需要修正」**。

> ⚠️ **为什么 M07 / M08 也不订阅、但 M06 只把 M09 标错了一半**：
> M06 的表格把「M07 需求」「M08 任务/缺陷」「M09 测试用例」三行写成同一个模式。
> **而 M07 与 M08 的 `06-event-contract.md` 都已经明确拒绝了它**（M07 §4 订阅 0 个；
> M08 §4.1 的表里 `ProjectArchivedEvent` 一行写着「**否**」）。
> **因此 M06 的这条表述对 M07 / M08 / M09 三方都是待更正的**，
> 只是 M09 是最后一个发现的。

### 1.3 一句话总结与 M08 / M07 的关系

> **M09 订阅 0 个事件，因为 M09 的跨模块数据全部是「读时实时查询 + 写时校验」，
> 没有任何「需要被通知才知道」的状态。**
> ——**这与 M08 §4.3 的结论逐字相同**，而 M09 有**更强的理由**（本模块主动放弃执行能力）。

---

## 2. **审计走端口，不走事件**（**与 M08 §2 逐字同源**）

### 2.1 事实

M09 的 **17 个审计动作**（`01-module-design.md` §10.2）**全部**通过
`CommandSupport.audit(...)` 写入，而它内部走 **`AuditEventPublisher` 端口**
（`com.nexora.core.audit.AuditEventPublisher`），**不是** `ApplicationEventPublisher`。

```java
// 命令服务里（持久化之后）
CommandSupport.audit(auditPublisher, "testcase", "testcase.archive", testCaseId, true, detail);
```

### 2.2 为什么（三条，逐条与 `CommandSupport` 的 Javadoc 同源）

| # | 理由 |
|---|---|
| 1 | **审计是合规要求，不能丢。** 走 `ApplicationEventPublisher` 意味着「订阅方挂了 → 审计丢了」，而订阅方（M05 Audit）是一个独立模块，**它可以被禁用**。**审计不能因为一个模块被关掉就消失** |
| 2 | **字段填充规则必须全平台一致。** `CommandSupport.audit` 的 Javadoc 原文：「审计事件的字段填充规则（租户上下文、成功位、时间戳）必须全平台一致，否则同一个审计表里会出现两种口径，检索与合规核对都会失真」 |
| 3 | **审计必须在持久化之后、且在同一调用栈内。** 其 Javadoc 原文：「调用点必须位于持久化**之后**，否则会出现『审计说改了、实际没改』」。走事件的异步投递会**丢掉「调用点」这个信息** |

### 2.3 一条必须写下的边界

> **「审计」与「领域事件」是两件事，M09 不得把审计做成领域事件。**

| | 审计 | 领域事件 |
|---|---|---|
| 通道 | `AuditEventPublisher`（端口） | `ApplicationEventPublisher`（Spring 事件） |
| 时机 | **同步**，持久化之后、返回之前 | `AFTER_COMMIT` + `@Async` |
| 丢了会怎样 | **合规缺口**（不可接受） | 订阅方漏一次通知（可接受） |
| 谁消费 | M05 Audit（**核心模块，不建议禁用**） | M13 Report、M19 Notification |
| 幂等 | 不需要（一次写一条） | **需要**（见 §5） |

### 2.4 M09 的 17 个审计动作（`01-module-design.md` §10.2 的落点）

| # | 审计动作 | 是否高危 | 对应权限点 |
|---|---|---|---|
| 1 | `testcase.project.create` | | `testcase:project:create` |
| 2 | `testcase.project.update` | | `testcase:project:update` |
| 3 | `testcase.project.archive` | ✅ | `testcase:project:archive` |
| 4 | `testcase.project.delete` | ✅ | `testcase:project:delete` |
| 5 | `testcase.suite.create` | | `testcase:suite:create` |
| 6 | `testcase.suite.update` | | `testcase:suite:update` |
| 7 | `testcase.suite.move` | ✅ | `testcase:suite:update` |
| 8 | `testcase.suite.delete` | ✅ | `testcase:suite:delete` |
| 9 | `testcase.create` | | `testcase:create` |
| 10 | `testcase.update` | | `testcase:update` |
| 11 | `testcase.steps.replace` | | `testcase:update` |
| 12 | `testcase.status.activate` | | `testcase:status:change` |
| 13 | `testcase.status.deprecate` | | `testcase:status:change` |
| 14 | `testcase.archive` | ✅ | `testcase:archive` |
| 15 | `testcase.link.change` | | `testcase:link:requirement` / `link:task` |
| 16 | `testcase.tags.replace` | | `testcase:tag:replace` |
| 17 | `testcase.attachment.delete` | ✅ | `testcase:attachment:delete` |

> ⚠️ **两处必须说明**：
>
> 1. **`testcase.link.change` 是「一个动作、两个权限点」** ——
>    关联需求与关联任务走**各自的权限点**（§5.4 易错点 3 的分离），
>    **但审计动作只有一个**（`detail` 里区分 `requirement` / `task`）。
>    理由：审计回答「谁改了这个用例的关联」，而不是「他用的是哪个权限点」。
> 2. **`testcase.link:replace`（外部链接）没有独立审计动作** ——
>    它归入 `testcase.update`（§6.2 的注记），因为它改的是**用例自身的内容字段**意义上的数据
>    （与本节的 17 个动作是**同一份** `01-module-design.md` §10.2 的清单，
>    **`05-permission-matrix.md` §3 的 18 个权限点不等于 17 个审计动作** ——
>    两个清单的维度不同：一个是「能不能做」，一个是「做没做、谁做的」）。

---

## 3. 发布的事件（10 个）

### 3.1 清单

| # | 事件 | 包 | 载荷字段 | 触发点 |
|---|---|---|---|---|
| 1 | `TestProjectCreatedEvent` | `com.nexora.testcase.domain.event` | `tenantId, testProjectId, projectId, name, occurredAt` | 创建测试项目后 |
| 2 | `TestSuiteCreatedEvent` | 同上 | `tenantId, testSuiteId, testProjectId, parentId, name, occurredAt` | 创建套件后 |
| 3 | `TestSuiteMovedEvent` | 同上 | `tenantId, testSuiteId, testProjectId, previousParentId, newParentId, affectedCount, occurredAt` | 移动套件（含子树） |
| 4 | `TestCaseCreatedEvent` | 同上 | `tenantId, testCaseId, projectId, testProjectId, testSuiteId, code, occurredAt` | 创建用例后 |
| 5 | `TestCaseUpdatedEvent` | 同上 | `tenantId, testCaseId, projectId, changedFields, occurredAt` | **`ChangeSet` 非空时** |
| 6 | `TestCaseStepsReplacedEvent` | 同上 | `tenantId, testCaseId, projectId, stepCount, occurredAt` | 整体替换步骤 |
| 7 | `TestCaseStatusChangedEvent` | 同上 | `tenantId, testCaseId, projectId, fromStatus, toStatus, occurredAt` | **每次**流转 |
| 8 | `TestCaseVersionCreatedEvent` | 同上 | `tenantId, testCaseId, projectId, versionNo, occurredAt` | **关键变更**导致新版本 |
| 9 | `TestCaseLinkedEvent` | 同上 | `tenantId, testCaseId, projectId, linkType, targetId, occurredAt` | 关联需求 / 任务变更 |
| 10 | `TestCaseAttachmentAddedEvent` | 同上 | `tenantId, testCaseId, projectId, attachmentId, fileName, occurredAt` | 登记附件元数据 |

**包可见性**：`package-info.java` 标 `@NamedInterface("events")`。
**其它模块只能依赖 `com.nexora.testcase.api` 与 `com.nexora.testcase.domain.event`。**

**与 M08 的 13 个相比更少**（`02-domain-model.md` §12.1 的说明）：

| 少了什么 | 为什么 |
|---|---|
| 评论事件（M08 的 #12） | §19 **未列**用例评论 |
| 工时事件（M08 的 #13） | §19 **未列**工时 |
| `TaskCompletedEvent` / `CancelledEvent` / `ReopenedEvent` / `VerifiedEvent`（M08 的 #5–#8） | M08 有两个类型分支（Task / Bug），因此有 `completed` / `verified` 等**语义事件**；**M09 只有一个状态机且没有验证环节** → 只有通用的 `TestCaseStatusChangedEvent` |
| `TaskAssignedEvent`（M08 的 #3） | §19 未列用例的**负责人**字段（`02-domain-model.md` §2 的属性表里没有 `assignee`） |

### 3.2 三个最重要的事件

#### 3.2.1 `TestCaseStatusChangedEvent`（**最可能被 M13 订阅**）

```java
public record TestCaseStatusChangedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        String fromStatus,      // 用 String 不用枚举（§3.4 禁令 3）
        String toStatus,        // DRAFT / ACTIVE / DEPRECATED / ARCHIVED
        Instant occurredAt) { }
```

**为什么它是唯一的状态事件**（与 M08 的关键差异）：

> M08 在 `TaskStatusChangedEvent` 之外**另发** `TaskCompletedEvent` / `TaskCancelledEvent` 等，
> 因为**订阅方要的粒度不同**（M19 要「状态变了」，M13 要「完成了」）。
>
> **M09 只有 4 个状态、没有终态之外的语义分支**，
> 因此**发一个就够**：订阅方从 `toStatus` 就能判断它关心什么。
> **多发明细事件会让「一次流转产生几个事件」变成订阅方要依赖的常识**——
> 而 M08 §6.1 已经明确「订阅方不得依赖同一操作内多个事件的顺序」。
> **M09 干脆不产生这个复杂度。**

#### 3.2.2 `TestCaseLinkedEvent`（**跨模块关联的唯一信号**）

```java
public record TestCaseLinkedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        String linkType,        // "REQUIREMENT" / "TASK"；String 而非枚举
        Long targetId,          // 关联目标的 id；null = 解除关联
        Instant occurredAt) { }
```

**为什么 `linkType` 用 `String` 而不是两个事件**：

| 方案 | 代价 |
|---|---|
| **两个事件**（`RequirementLinkedEvent` / `TaskLinkedEvent`） | 订阅方要写两个 handler，而**它做的事几乎一样**（「某用例的关联变了」）；且将来若加第三种关联类型（如「关联缺陷单」），要**再加一个事件** |
| **一个事件 + `linkType` 字段（本稿）** | 订阅方要 `switch` 一下 `linkType`，且**必须处理未知值**（禁令 3 的同一理由） |

**`targetId` 为 `null` = 解除关联**（与 `04-api-contract.md` §8.3 的三种请求体语义对应）。

> ⚠️ **为什么带 `targetId` 而不带 `targetTitle`**（`02-domain-model.md` §12.3 禁令 3）：
> 需求的标题**属于 M07**，把它复制进 M09 的事件等于**在事件里存了一份会漂移的副本**。
> 订阅方需要标题时**回查 M07**（那会经过权限与可见性判定）。

#### 3.2.3 `TestCaseVersionCreatedEvent`（**M09 独有**）

```java
public record TestCaseVersionCreatedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        int versionNo,          // 业务版本号（不是乐观锁 version）
        Instant occurredAt) { }
```

**为什么这个事件必须是「关键变更才发」**：

| 若每次写都发 | 后果 |
|---|---|
| 订阅方（M13）会收到大量**内容相同**的版本事件 | 「这条用例这一周改了多少次」变成一个巨大的数字，而其中大部分是**改标题** |
| 因此：**只有生成新版本的写操作才发**（§5.1 的「内容不变不发事件」的加强版） | M13 的「用例变更频次」报表才反映**真正的内容修改** |

> ⚠️ **`versionNo` 是业务版本号，不是乐观锁 `version`**（`02-domain-model.md` §2.1.2 的区分）。
> **事件里必须带 `versionNo`**，因为它是订阅方能用来做「这版和上版比什么变了」的锚点。
> **乐观锁 `version` 不带**——它是**本模块的并发控制细节**，订阅方不需要、也不该知道。

### 3.3 诚实说明：**当前订阅方为零**

与 M07 §3.3 / M08 §3.3 同样诚实：

| 事实 | 说明 |
|---|---|
| **当前没有任何模块订阅 M09 的事件** | M13（报表）、M19（通知）都未交付 |
| 且**没有任何已交付文档承诺 M13 / M19 会订阅** | ⚠️ **与 M07 / M08 不同**：M07 承诺了 M08/M09 会订阅（§1.1），M08 的文档里也记了 M19 的预期。**M09 的事件是「契约已定、订阅方尚未出现、也无明确承诺」** |
| 因此这些事件**目前只被发布、不被消费** | 它们的存在价值是「**契约已定，订阅方一到就能接**」 |
| **不因此删掉它们** | 删掉会让 M13 / M19 交付时**没有契约可依**，只能回头改 M09（跨模块改文件） |
| **也不因此「顺便实现通知」** | 通知是 M19 的职责（`01-module-design.md` §11.2） |

> ⚠️ **M09 的这一处与 M08 有一处实质差异，必须写清**：
> M08 的 §3.3 说它的订阅方「**有明确的预期**（M19 通知、M13 报表）」。
> **M09 的这一预期更弱** —— 因为**没有任何上游文档把 M13 / M19 写成 M09 事件的订阅方**
> （已逐条核实 M06/M07/M08 的事件契约，只有 §1.1 与 §1.2 那两处**把 M09 当订阅方**，
> 而没有一处**把 M13/M19 当 M09 的订阅方**）。
> **本稿如实登记这一点**（§8.1 的「状态」列全部是「**未承诺**」），
> 并建议 M13 / M19 交付时**参考本表自行决定**，而不是假设「M09 的事件一定会被订阅」。

**三条与 M07 / M08 逐字同源的对价**：

1. **事件字段用 `String` 不用枚举**（§3.4 禁令 3）→ 订阅方不会因为 M09 加了取值而编译失败
2. **载荷只含值类型** → 订阅方不需要理解 M09 的领域模型
3. **事件名与语义写在文档里**（本节）→ 订阅方不需要读 M09 的代码

### 3.4 载荷的三条禁令（**照抄 M07 §3.4 并收缩，`02-domain-model.md` §12.3 的落点**）

| # | 禁令 | 理由 |
|---|---|---|
| 1 | **不携带用例正文** | `description` / `precondition` / `expectedResult`（各上限 20 000）、**步骤内容**。⚠️ **本模块的正文风险高于 M07/M08**：用例的 `precondition` 里**经常写着测试账号与密码**（`01-module-design.md` §10.4 的同一禁令）。**事件会被序列化进日志** |
| 2 | **不携带 `snapshot`（jsonb）的任何内容** | 它是**历史内容的完整副本**，含禁令 1 的全部风险，且**体积可能很大**（可能有大小上限，见 `04-api-contract.md` §2.1.5 的 `TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE`） |
| 3 | **字段用 `String` 不用枚举 + 只含值类型** | `String` / 基本类型 / `Instant` / `List<String>`。**不含本模块的领域类型**（如 `TestCaseStatus` 枚举）、**不含实体** |

**四个「看起来应该带但刻意不带」的字段**：

| 字段 | 为什么不带 |
|---|---|
| `title` | M08 §3.4 已经判定**不带**（「它不是订阅方的必需信息……事件的定位是『通知发生了什么』，不是『传输数据』」）。**M09 沿用** |
| **`steps` 的内容** | 禁令 1。**但带 `stepCount`（在 `TestCaseStepsReplacedEvent` 里）** —— 它是一个数字，能回答「步骤变多了还是变少了」而不泄露内容 |
| **`snapshot`** | 禁令 2 |
| `version`（乐观锁） | 它是**本模块的并发控制细节**（§3.2.3 的注记）。带 `versionNo` 就够了 |
| `requirementTitle` / `taskTitle` | 禁令 3（跨模块实体的全文）。只带 `targetId` |

> ⚠️ **一处例外必须写明**：`TestCaseAttachmentAddedEvent` **带了 `fileName`**。
> 这与禁令 1「不携带正文」**不冲突**：
> - `fileName` 是**元数据**（不是内容），且它在 `test_case_attachment` 表里**本来就是一列**
> - **它的价值 > 风险**：M19 做通知时「上传了 登录流程图.png」比「上传了一个附件」有用得多
> - **但 `storageKey` 不带**（禁令：它是敏感值，`03-database-design.md` §6.2 的同一禁令）
>
> **判据**：**元数据可以带，内容不可以带。** `fileName` 是元数据，`precondition` 是内容。

### 3.5 事件的发布时机（**必须写在持久化之后**）

```java
// 命令服务的固定形状
TestCase saved = repository.update(testCase, expectedVersion);   // 1. 持久化
CommandSupport.publish(publisher, events);                       // 2. 发事件
CommandSupport.audit(auditor, "testcase", action, testCaseId, highRisk, detail);  // 3. 写审计
```

`CommandSupport.publish` 的 Javadoc 原文：

> 调用点必须位于持久化**之后**；订阅方默认 AFTER_COMMIT，因此事件到达时数据已落库。

**反过来的后果**：事件先发、持久化失败 → 订阅方处理了一条**不存在**的用例。

### 3.6 订阅方的接收方式（**平台约定，M09 只是发布方**）

```java
@ApplicationModuleListener      // = @TransactionalEventListener(AFTER_COMMIT) + @Async + @Transactional(REQUIRES_NEW)
public void on(TestCaseStatusChangedEvent event) { ... }
```

| 特性 | 含义 | 对 M09 的影响 |
|---|---|---|
| `AFTER_COMMIT` | 事件在**发布方的事务提交后**才投递 | M09 的持久化已生效 → 订阅方回查能得到新数据 |
| `@Async` | **异步**（另一个线程） | 订阅方**不在** M09 的事务里 |
| `REQUIRES_NEW` | 订阅方有**自己的**事务 | 订阅方失败**不会**回滚 M09 的数据 |

**三条 M09 必须知道的后果**：

| # | 后果 | 对价 |
|---|---|---|
| 1 | **`TenantContext` 在异步线程里可能为空**（ThreadLocal 不跨线程） | 事件的**载荷里带 `tenantId`**（全部 10 个事件都有）——订阅方用它，**不读 `TenantContext`** |
| 2 | **事件可能在模块被禁用期间丢失** | §6.3 |
| 3 | **订阅方异常不会回滚 M09** | 这正是想要的（一次通知失败不该让用例流转失败） |

---

## 4. 订阅：**0 个**（**这是判断，不是遗漏**）

### 4.1 六类「预期订阅方含 M09」的事件，M09 全都不订阅

| 事件 | 来源 | 上游的声明 | M09 订阅吗 | 本稿的落点 |
|---|---|---|---|---|
| `ProjectArchivedEvent` / `ProjectUnarchivedEvent` | M06 | 「预期 M07/M08/**M09**」 | **否** | **§1.2** |
| `ProjectCreatedEvent` / `ProjectUpdatedEvent` | M06 | 预期含 M09 | **否** | §1.2.1 理由 2 |
| `ProjectLabelChangedEvent` | M06 | 预期 M08（标签引用校验） | **否** | §4.2 理由 1 |
| `ProjectCycleStatusChangedEvent` / `ProjectMilestoneCompletedEvent` | M06 | 预期 M08 | **否** | §4.2 理由 2 |
| **`RequirementCompletedEvent`** | M07 | 「**建议 M09 订阅**」 | **否** | **§1.1** |
| `RequirementApprovedEvent` / 其余 10 个 M07 事件 | M07 | M08 / M19 | **否** | §4.2 理由 3 |

### 4.2 四条理由（**逐条对应上表**）

#### 理由 1：标签引用校验是「写时校验」，不是「订阅事件后校验」

写用例时调 `ProjectQueryFacade.labelsOf` 确认标签还在
（M06 的 Javadoc 原文就是「**供 M08 校验标签引用**」，M09 复用同一方法）。

**订阅事件只能**事后**发现「标签被删了」**，而那时用例上已经挂着无效引用——**已经晚了**。

**正确的做法**（与 M08 §4.2 理由 1 逐字同）：

```text
写时：labelsOf 校验（拒绝挂一个不存在的标签）  → 400 TEST_CASE_TAG_NOT_IN_PROJECT
读时：容错（label_id 解析不到 → 返回 { labelId, code: null, name: null, deleted: true }）
      ← 04-api-contract.md §7.1
```

#### 理由 2：M09 **不做缓存**

| 数据 | 怎么拿 |
|---|---|
| 项目可写性 | 每次写操作前调 `isProjectWritable`（**实时**） |
| 项目可见性 | 每次列表 / 详情请求时调 `visibleProjects`（**实时**） |
| 项目标签 | 写标签 / 渲染详情时调 `labelsOf`（**实时**） |
| 需求快照 | 关联时调 `RequirementQueryFacade`（**实时**） |
| 任务快照 | 关联时调 `TaskQueryFacade`（**实时**） |
| 员工姓名 | 渲染时调 M02（**实时**） |

**没有需要失效的东西** → 不需要订阅任何事件。
（`01-module-design.md` §4.10 D7 原文：「『不做缓存』是一个决策，不是一个遗漏」）

**M07 与 M08 也没有订阅任何事件** → M09 与它们保持一致。

#### 理由 3：`RequirementApprovedEvent` 不订阅，因为「需求 → 用例的自动生成」**不做**

**M09 有没有「需求批准 → 自动生成用例」的需求？**
**没有**：§19 只要求「用例关联需求」，**不要求「生成用例」**；
且「从一个需求标题自动生成一条有意义的测试用例」**在语义上不可能**
（用例的价值在于「怎么验」，而那是人工知识）。

**M08 §4.2 理由 3 的四条路，M09 逐条都走不通**（更强的形式）：

| 若订阅 `RequirementApprovedEvent` 会怎样 | 判断 |
|---|---|
| M09 在需求批准时**自动建用例** | **违反模块边界**：M07 的 Facade **没有写方法**，而**反向同理**——M09 不该因为 M07 的事件而**在自己的模块里造数据**。而且**造什么样的用例？** 没有答案 |
| M09 在需求批准时**发一条通知** | 那是 **M19** 的职责 |
| M09 在需求批准时**刷新缓存** | M09 没有缓存（理由 2） |
| M09 在需求批准时**校验已有用例的关联** | 关联的校验在**写关联时**（理由 1 的同一逻辑） |

**四条路都走不通** → **不订阅**。

#### 理由 4（**M09 特有**）：`RequirementCompletedEvent` 不订阅，因为**本模块没有「回归测试」这个对象**

`02-domain-model.md` §1 的**七个聚合里没有 `TestRun`**，`04-api-contract.md` §10.3 的
`TestProvider` **零实现**（`01-module-design.md` §4.8 D6）。
**因此「需求完成 → 触发回归测试」这件事，M09 在结构上没有可以触发的对象。**

**这与 §1.1.1 的三条理由完全一致**（那里从「上游承诺」的角度说，这里从「本模块能力」的角度说）。

### 4.3 一句话总结

> **M09 订阅 0 个事件，因为 M09 的跨模块数据全部是「读时实时查询 + 写时校验」，
> 没有任何「需要被通知才知道」的状态。**

**登记为 D7 待评审**（`01-module-design.md` §14；**本稿关闭了 M07 与 M06 的两处上游承诺**）。

---

## 5. 幂等

### 5.1 发布方的责任：**一次业务操作 → 一次事件发布**

| 场景 | 事件数 |
|---|---|
| 创建测试项目 | 1（`TestProjectCreatedEvent`） |
| 创建套件 | 1（`TestSuiteCreatedEvent`） |
| 移动套件（影响 4 个节点） | **1**（`TestSuiteMovedEvent`，带 `affectedCount = 4`） |
| 创建用例 | 1（`TestCaseCreatedEvent`） |
| 用例状态流转 `DRAFT → ACTIVE` | 1（`TestCaseStatusChangedEvent`） |
| 用例状态流转 `ACTIVE → ARCHIVED` | **1**（`TestCaseStatusChangedEvent`）——**不另发 `TestCaseArchivedEvent`**（§3.2.1 的判断） |
| 改 `precondition`（关键变更） | **2**（`TestCaseUpdatedEvent` + `TestCaseVersionCreatedEvent`） |
| 整体替换步骤（关键变更） | **2**（`TestCaseStepsReplacedEvent` + `TestCaseVersionCreatedEvent`） |
| 改标题（非关键变更） | 1（`TestCaseUpdatedEvent`） |
| `PATCH` 但内容不变 | **0**（`ChangeSet` 为空 → `TestCaseUpdatedEvent` 不发） |
| 整体替换标签但内容不变 | **0**（同 M08 §5.1 的同一判断） |
| **整体替换步骤但内容不变** | **0**（步骤内容逐字相同 → 不发事件、不生成版本） |
| 关联需求（`requirementId` 从 456 改成 456） | **0**（值未变 → 不发事件） |

> ⚠️ **「内容不变不发事件」在本模块有三个落点，必须逐条实现**：
>
> | 落点 | 判据 |
> |---|---|
> | `TestCaseUpdatedEvent` | `ChangeSet` 非空（服务端**比较新旧值**） |
> | `TestCaseStepsReplacedEvent` | 步骤数组**逐字段比较**后不同 |
> | `TestCaseLinkedEvent` | 目标 id **与当前值不同** |
>
> **这与 `04-api-contract.md` §4.6 第 2 条是同一件事的两面**：
> 「服务端**比较新旧值**，值未变即使字段出现在请求体里**也不触发版本**」。
> **落点**：`09-test-plan.md` 有一条断言「改标题不产生版本」，另一条断言「改主体字段产生版本」。

### 5.2 订阅方的责任：**必须幂等**

**M09 无法替订阅方保证幂等**（`AFTER_COMMIT` + `@Async` 的投递语义下，
**至少一次**是平台约定）。因此 M09 在契约里**明确要求**：

```text
订阅方必须用「事件里带的业务标识」做幂等：
  · 用 testCaseId + occurredAt 做去重键（或 testCaseId + toStatus）
  · 不要依赖「这个事件只会来一次」
```

**M09 为订阅方准备的三样东西**：

| # | 准备 | 说明 |
|---|---|---|
| 1 | **`occurredAt`**（全部 10 个事件都有） | 订阅方可以用它做去重键的一部分 |
| 2 | **业务标识**（`testCaseId` + 具体变更内容） | 例如 `TestCaseStatusChangedEvent` 带 `fromStatus` / `toStatus` → 订阅方可以判断「这条我已经处理过了」 |
| 3 | **不发「无变化」的事件**（§5.1 的四行 0） | 减少无意义的重复 |

### 5.3 一个必须写下的边界：**M09 不重试**

| 场景 | M09 的行为 |
|---|---|
| 订阅方抛异常 | M09 **不知道**（异步、独立事务）→ **不重试** |
| 事件投递失败 | Spring 的事件机制**不保证**投递成功（内存事件总线）→ **不重试** |

**为什么不做「事件表 + 重试」**：

| 方案 | 代价 |
|---|---|
| **内存事件总线（现状）** | 模块重启期间的事件**丢失** |
| 事件表（outbox）+ 重试 | 需要一张新表 + 一个调度器 + 一套重试策略 → **这是平台级能力**，不是 M09 的 |

**登记为 P-EVT-2 待评审**（若 M13 的报表必须**不丢**，则需要平台级的 outbox，
而不是 M09 单独做）。**M07 §5.3 与 M08 §5.3 同一判断。**

---

## 6. 顺序与一致性

### 6.1 同一业务操作内的多个事件：**发布顺序 = 代码里的顺序**

```java
// TestCaseCommandService（改 precondition）
List<Object> events = new ArrayList<>();
events.add(new TestCaseUpdatedEvent(...));         // 内容变更在前
events.add(new TestCaseVersionCreatedEvent(...));  // 版本信号在后
CommandSupport.publish(publisher, events);
```

**约定：内容事件在前、版本信号在后。**
**但订阅方不得依赖顺序**——`@Async` 的投递顺序不保证。

> **因此：订阅方需要「先内容后版本」的保证时，应当只用 `TestCaseVersionCreatedEvent`**
> ——**它本身就蕴含「内容变了」这个事实**。

### 6.2 `AFTER_COMMIT` 的语义（**必须理解**）

```text
时间线：
  T1  M09 开启事务
  T2  持久化（UPDATE project.test_case）
  T3  发布事件（此时事务**尚未提交**）
  T4  写审计（同一事务）
  T5  M09 提交事务          ← 此刻事件才被投递（AFTER_COMMIT）
  T6  订阅方（另一个线程、另一个事务）收到事件
```

| 时刻 | 订阅方看得到什么 |
|---|---|
| T3（发布时） | **看不到**（事务未提交；且订阅方是异步的，还没被唤醒） |
| T6（收到时） | **看得到**（T5 已提交） |

**因此：事件载荷里的数据必须与「订阅方回查时能看到的数据」一致。**

**一个 M09 特有的陷阱必须写明**：

```text
TestCaseVersionCreatedEvent 带 versionNo = 4
→ 订阅方回查用例，看到 currentVersionNo = 4 ✅ 一致

但若 M09 在发布事件之后**又改了数据**，就不一致了。
```

> **纪律：发布事件之后不得再修改本用例的数据。**
> **M09 的具体落点**：`TestCaseVersionCreatedEvent` 的 `versionNo` 与
> `test_case.current_version_no` **必须在同一个事务里、且发布事件时已经是新值**
> （`03-database-design.md` §5 的 DDL 与 §5.3 的两条 CHECK 保证这一点）。

### 6.3 模块启停期间的事件丢失

| 场景 | 结果 |
|---|---|
| **M09 被禁用** | 写操作返回 `MODULE_DISABLED` → **不产生事件**（合理） |
| **M13 / M19（订阅方）被禁用** | M09 照常发事件，**但没人消费** → 通知 / 报表增量丢失 |
| **应用重启** | 内存事件总线里未投递的事件**丢失** |

**这是平台级事实，M09 无法解决**（§5.3）。
**M09 的对价**：**事件不是「业务数据」，而是「通知信号」**——
丢了通知，业务数据仍然完整（用例确实流转了）。
**真正不能丢的东西（审计）走端口，不走事件**（§2）。

### 6.4 事务边界

| 操作 | 事务范围 |
|---|---|
| 创建用例 | 编码生成（`testcase_seq`）+ 两步插入 + 关联/标签写入 + 审计 → **一个事务** |
| 状态流转 | 更新用例 + 变更记录 + 审计 → **一个事务**（事件在提交后投递） |
| 整体替换步骤 | 删旧步骤 + 插新步骤 + **版本快照** + 变更记录 + 审计 → **一个事务** |
| 移动套件 | 自身更新 + 子树路径批量更新 + 审计 → **一个事务** |
| 删除套件 | 子树的 `test_suite_id` 置空 + 删套件子树 + 审计 → **一个事务** |
| 关联需求 | 用例更新 + 变更记录 + 审计 → **一个事务**；**M07 的 Facade 调用不在事务内** |

**没有跨模块事务**：M09 调 M06 / M07 / M08 的 Facade 是**同步调用**，
但它们**不共享事务**（对方 Facade 里是它自己的查询）。
**后果**：M09 校验「需求可写」之后、写入之前，需求可能变成只读
（TOCTOU）。**这是接受的**——它是**校验**而不是**约束**，
且窗口极小（同一个进程内、毫秒级）。
**对价**：若真出现，后果是「关联了一条刚被取消的需求」，而不是数据损坏。

> ⚠️ **M09 有一处比 M08 更需要注意的地方**：§6.2 的 ④a 步（`isProjectWritable`）
> 与 ④b 步（本地测试项目状态）**不在同一个事务里读**。
> **若两者之间 M06 归档了项目**，会出现「读到项目可写、写入后项目已归档」。
> **这与上一条同性质，同样接受** —— 因为**下一次写会被 ④a 拦住**，
> 而这一次的写入本身没有损坏任何不变式。

---

## 7. 防环

### 7.1 当前不存在环（因为订阅 0 个）

```text
M09 → （发布 10 个事件） → 无人订阅
M09 → （订阅 0 个） → 无人被订阅
```

**因此不存在「M09 发事件 → 订阅方发事件 → M09 又收到」的环。**

### 7.2 未来若 M13 / M19 订阅，环的风险在哪

```text
M09 发 TestCaseStatusChangedEvent → M13 更新覆盖率报表（不回调 M09）  ✅ 无环
M09 发 TestCaseCreatedEvent       → M19 发通知（不回调 M09）          ✅ 无环
```

**真正的风险**：若 M13 的「报表」实现成「给用例加个标签」，
而 M13 **又调 M09 的写接口**（而不是订阅事件）——

```text
M09 发 TestCaseStatusChangedEvent → M13 调 M09 的 PUT /test-cases/{id}/tags
  → M09 发 TestCaseUpdatedEvent → M13 又收到 → …
```

**M09 的防环措施（三条）**：

| # | 措施 | 说明 |
|---|---|---|
| 1 | **`TestCaseQueryFacade` 没有写方法** | M13 / M19 **无法**通过 Facade 写用例（与 M06/M07/M08 同源）。它只能用 HTTP 接口（那会经过完整的权限判定，且**用真实用户身份**，不会形成系统级的环） |
| 2 | **事件载荷里带 `tenantId`，不带「来源」标记** | 不需要「事件来源」字段——因为**跨模块写只能通过 HTTP**（措施 1） |
| 3 | **文档明确「订阅方不得反向调用 M09 的写接口」** | 本节即是 |

### 7.3 一条给 M13 / M19 的明确建议（**写在契约里，而不是口头**）

```text
M13 / M19 订阅 M09 的事件时：
  ✅ 收到事件 → 更新报表 / 生成通知记录 → 推送
  ❌ 收到事件 → 调用 M09 的写接口（会产生新的事件 → 环）
若 M13 需要「在用例上留一条痕迹」（例如「这条用例已被 v2.3 回归覆盖」），
   那应当是 M13 自己的关联记录，
   而不是往 M09 的标签或链接里写。
```

> ⚠️ **这一条对 M13 尤其重要**：M13 的核心职责是「覆盖率」，
> 而「覆盖率」最自然的实现方式是**给用例打一个「已覆盖」的标签** ——
> **那正是本节的环**。**正确的做法**：M13 维护自己的覆盖记录表，
> 需要渲染时调 `TestCaseQueryFacade.findByProject` 取用例清单。

---

## 8. 订阅关系总览

### 8.1 M09 的发布 → 预期订阅方（**全部「未承诺」**）

| 事件 | 预期订阅方 | 状态 |
|---|---|---|
| `TestProjectCreatedEvent` | — | **未承诺** |
| `TestSuiteCreatedEvent` | — | **未承诺** |
| `TestSuiteMovedEvent` | — | **未承诺** |
| `TestCaseCreatedEvent` | M13（统计）、M19（通知项目成员） | **未承诺** |
| `TestCaseUpdatedEvent` | M13 | **未承诺** |
| `TestCaseStepsReplacedEvent` | M13 | **未承诺** |
| `TestCaseStatusChangedEvent` | **M13（覆盖率的核心输入）** | **未承诺** |
| `TestCaseVersionCreatedEvent` | M13（变更频次报表） | **未承诺** |
| `TestCaseLinkedEvent` | **M13（覆盖率按需求聚合）** | **未承诺** |
| `TestCaseAttachmentAddedEvent` | M19 | **未承诺** |

> ⚠️ **「未承诺」的含义必须写清**（§3.3 的说明）：
> **没有任何已交付文档把 M13 / M19 写成 M09 事件的订阅方。**
> 上表的「预期订阅方」是**本稿的推测**，不是上游契约。
> **M13 / M19 交付时应当自行决定**，而不是假设「M09 的事件一定会被订阅」。

### 8.2 M09 的订阅 → 发布方

**无。**

### 8.3 回答 M07 §8.2 与 M06 §3.2 的两处要求（**本稿的核心交付之一**）

M08 的 §8.3 写过：

```text
M09 / M13 / M19 交付时，它们的 06-event-contract.md 必须明确：
  ① 它们订阅 M08 的哪些事件（M08 的 §8.1 是建议，不是承诺）
  ② 它们的幂等键是什么（§5.2）
  ③ 它们不反向调用 M08 的写接口（§7.3）
```

**本稿逐条回答**：

| # | 要求 | M09 的回答 |
|---|---|---|
| ① | 订阅 M08 的哪些事件 | **不订阅 M08 的任何事件**（§4.1） |
| ①' | 订阅 M07 的哪些事件（M07 §8.2 的要求） | **不订阅 M07 的任何事件**，**明确拒绝 `RequirementCompletedEvent`**（§1.1，三条理由） |
| ①'' | 订阅 M06 的哪些事件（M06 §3.2 的表述） | **不订阅 M06 的任何事件**，**并指出 M06 的表述对 M09 是错的**（§1.2，四条理由 + §1.2.2 的核心论证） |
| ② | 幂等键 | M09 是**发布方**，它要求订阅方用 `testCaseId + occurredAt`（§5.2）；**M09 自己没有幂等键**（因为它不订阅） |
| ③ | 不反向调用 M08 的写接口 | ✅ 遵守。**并且 M09 的 `TestCaseQueryFacade` 也没有写方法**（§7.2 措施 1） |

### 8.4 给 M13 / M19 / 后续模块交付时的要求

```text
M13 / M19 交付时，它们的 06-event-contract.md 必须明确：
  ① 它们订阅 M09 的哪些事件（本表 §8.1 是**推测**，不是承诺）
  ② 它们的幂等键是什么（§5.2）
  ③ 它们不反向调用 M09 的写接口（§7.3）
  ④ 它们不把「覆盖率」实现成「给用例打标签」（§7.3 的注记）
```

> ⚠️ **并且本稿建议把 §1.1 / §1.2 的两处上游承诺的关闭结果回写到上游**：
> - **M07 的 `06-event-contract.md` §8.2**：把「建议 M09 订阅 `RequirementCompletedEvent`」改为
>   「M09 已明确不订阅，该能力归 M13 或独立规则引擎」
> - **M06 的 `06-event-contract.md` §3.2**：把「M09 测试用例：同上」改为
>   「M09：不订阅，改为写时调 `isProjectWritable` + 本地测试项目状态判定」
>
> **本稿不改 M06 / M07 的文件**（硬约束：M09 只改自己的文件）。
> **落点**：Task #350 同步 `ROADMAP.md` 时登记这两条「上游文档待更正」。

---

## 9. 待评审确认（P-EVT 起）

| # | 事项 | 本稿的倾向 | 依据强度 |
|---|---|---|---|
| **P-EVT-1** | **M06 的 `ProjectArchivedEvent` 对 M09 的表述是错的**（M09 不订阅，改读时判定） | **改 M06 的表述**（§1.2） | **高**（§1.2.2 的核心论证） |
| **P-EVT-2** | 事件**不做 outbox、不重试**（内存事件总线，重启丢事件） | **接受**（§5.3）；若 M13 要求不丢，走平台级方案 | 中高 |
| **P-EVT-3** | **明确拒绝** M07 的「M09 订阅 `RequirementCompletedEvent`」建议 | **拒绝**，并转交 M13 / 规则引擎（§1.1.1） | **高**（§19 不实现测试执行） |
| **P-EVT-4** | 只发一个 `TestCaseStatusChangedEvent`（不像 M08 那样发「通用 + 语义」双事件） | **采用**（§3.2.1） | 中高 |
| **P-EVT-5** | `TestCaseLinkedEvent` 用「一个事件 + `linkType`」而非两个事件 | **采用**（§3.2.2） | 中高 |
| **P-EVT-6** | `TestCaseAttachmentAddedEvent` **带 `fileName`**（其他事件不带正文类字段） | **采用**（§3.4 的例外，判据是「元数据 vs 内容」） | 中 |
| **P-EVT-7** | 事件**不带 `title`**（订阅方需要时回查） | **采用**（§3.4，沿 M08 的 D77） | 中高 |
| **P-EVT-8** | 「内容不变不发事件」在本模块有**三个落点** | **采用**（§5.1） | 高 |
| **P-EVT-9** | 订阅方不得依赖同一操作内多个事件的**顺序** | **采用**（§6.1） | 中高 |
| **P-EVT-10** | M09 订阅 0 个事件（与 M06/M07 的预期不同） | **采用**（§4） | **高** |
| **P-EVT-11** | `TestCaseVersionCreatedEvent` 的 `versionNo` 用**业务版本号**而非乐观锁 `version` | **采用**（§3.2.3） | 中高 |
| **P-EVT-12** | M09 的 10 个事件**当前订阅方为零且无上游承诺**（比 M08 更弱） | **如实登记**（§3.3 / §8.1）；**不因此删事件** | 中高 |

---

## 10. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-27**） |
|---|---|---|
| **Q1** | `CommandSupport.publish` 的签名与约定？ | ✅ **已核对**（沿用 M08 §14 Q1）。`publish(ApplicationEventPublisher publisher, List<Object> events)`，Javadoc：「调用点必须位于持久化**之后**；订阅方默认 AFTER_COMMIT，因此事件到达时数据已落库」。**文件位置**：`backend/Nexora_Core/src/main/java/com/nexora/core/application/CommandSupport.java` |
| **Q2** | `CommandSupport.audit` 走的是端口还是事件？ | ✅ **已核对**。它接收 `AuditEventPublisher`（`com.nexora.core.audit`），**不是** `ApplicationEventPublisher` |
| **Q3** | `AuditEventPublisher` 是端口（interface）吗？ | ✅ **已核对**。`com.nexora.core.audit.AuditEventPublisher`，`CommandSupport.audit` 调它的 `publish(AuditEvent)` |
| **Q4** | `@ApplicationModuleListener` 的语义？ | ✅ **已核对**（沿用 M08 §14 Q4，`backend/pom.xml` 的注释）：由 `spring-modulith-events-api` 提供。**= `AFTER_COMMIT` + `@Async` + `REQUIRES_NEW`** |
| **Q5** | **M07 的 `06-event-contract.md` 是否真的建议 M09 订阅 `RequirementCompletedEvent`？** | ✅ **已核对**。**是，且出现三次**（第 71 行、第 227 行、第 597 行的 ASCII 图），**最明确的一处在第 615 行**：「建议：M08 订阅 `RequirementApprovedEvent`；**M09 订阅 `RequirementCompletedEvent`**」。⚠️ **这与 `02-domain-model.md` §12.2 的「已核实 M07/M08 都没承诺」矛盾** → **本节更正了它**（§1.1），**并已回改 `02-domain-model.md`** |
| **Q6** | **M06 的 `06-event-contract.md` 是否真的把 M09 列为 `ProjectArchivedEvent` 的订阅方？** | ✅ **已核对**。**是**（`Nexora_Project/06-event-contract.md` §3.2 的 ASCII 图「→ M09 测试用例：同上」+ 表格原文「它是 **M07/M08/M09**『项目归档后内容只读』这条规则的**唯一触发源**」）。另有 §3.1 的三行事件表把 M09 列入「预期订阅方」。**M06 未记录 M07 的 §8.2 那样的「建议 M09 订阅」的明文要求**，但**承诺的性质相同** |
| **Q7** | M08 是否把 M09 列为任何事件的订阅方？ | ✅ **已核对**：**没有**（M08 §4.1 的六行表里**没有 M09**；§8.1 的「预期订阅方」列也没有 M09）→ M08 的转向是正确的（它在 §8.3 要求 M09 自己声明，而不是替 M09 决定） |
| **Q8** | M07 / M08 订阅了几个事件？ | ✅ **已核对**：**都是 0 个**（M07 的 §4、M08 的 §4） |
| **Q9** | `TestCaseQueryFacade` 是否有写方法？ | ✅ **已核对**（`04-api-contract.md` §10.1）——**没有**。与 M07 / M08 的 Facade 同源 |
| **Q10** | M06 / M07 的订阅方是否也有「不订阅 `ProjectArchivedEvent`」的先例？ | ✅ **已核对**：**有**。M08 §4.1 的表里 `ProjectArchivedEvent` / `ProjectUnarchivedEvent` 一行写着「**否**」；M07 的 `06-event-contract.md` §4.2.2 明确「M07 不订阅 M06 的任何事件（含 `ProjectArchivedEvent`）」。**因此 M09 是第三方拒绝，而不是第一个拒绝** —— M06 的那条表述**对 M07/M08 也是待更正的**（§1.2.3 说明） |
| **Q11** | 事件的 `record` 是否必须是 `public`？ | ⚠️ **需在编码前确认**。`02-domain-model.md` §12.4 已明确「必须是 `public`」；`package-info.java` 标 `@NamedInterface("events")`。**编码前打开一个 M07 / M08 的事件文件确认**（登记为编码前检查项） |
| **Q12** | 项目里有没有「事件表」或 outbox 的既有实现？ | ⚠️ **需在编码前确认**。若 M02–M08 都没做，M09 也不做（§5.3）。**从 `CommandSupport.publish` 直接用 `ApplicationEventPublisher` 看，没有 outbox** |
| **Q13** | M05 的 `06-event-contract.md` 是否只订阅 `PermissionDeniedEvent`？ | ✅ **已核对**（沿用 M07 §2.2 / M08 §10.1）。M05 **只订阅** `PermissionDeniedEvent`，**M09 不发布它**（它由 M03 发布，M09 不得重复实现） |
| **Q14** | M09 的审计动作数（17）与权限点数（18）为什么不等？ | ✅ **已核对**：两个清单的**维度不同**——权限点回答「能不能做」（`05-permission-matrix.md` §3），审计动作回答「做没做、谁做的」（`01-module-design.md` §10.2）。**差 1 的原因**：`testcase:link:replace`（外部链接）归入 `testcase.update` 的审计（§2.4 的注记） |
