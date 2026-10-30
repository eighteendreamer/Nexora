# Nexora_Task 领域模型

> 依据：实施文档 §18（M08 Task / Issue）、§4.2（模块内分层）、§56（数据隔离）
> 同层：`01-module-design.md`（模块决策）、`03-database-design.md`（库层约束）、
> `04-api-contract.md`（接口形态）、`06-event-contract.md`（事件）、`09-test-plan.md`（测试）
> 上游：`Nexora_Requirement/02-domain-model.md`（**格式基准**，M08 的层级/状态机/协作痕迹均照抄其形状）
> 状态：设计稿

---

## 1. 聚合划分

### 1.1 五个聚合 + 两组关联

| 聚合 | 根 | 生命周期 | 为什么独立 |
|---|---|---|---|
| **Task** | `Task` | 与项目共存 | 主实体。状态机、层级、关联关系都挂在它身上 |
| `TaskComment` | `TaskComment` | 独立创建/删除（软删除） | 与 M07 的 `RequirementComment` 同因：**评论有自己的删除语义与权限点**（`task:comment:delete`），把它做成 `Task` 的内嵌集合会让「读任务详情」被迫带上全部评论 |
| `TaskAttachment` | `TaskAttachment` | 独立创建/删除 | 附件有自己的上传状态机（`PENDING`/`READY`/`FAILED`）与权限点 |
| **`TaskWorkLog`** | `TaskWorkLog` | 独立创建/修改/删除 | **工时明细是本模块唯一「按人按天」的数据**；它是 M13 报表的输入，有自己的权限点（`task:worklog`）与不变式（单日上限 24 小时） |
| `TaskChangeLog` | `TaskChangeLog` | **只追加、不可变** | 与 M07 的 `RequirementChangeLog` 同因：**用仓储接口的形状强制不可变**（不提供 update / delete），而不是靠约定 |

**两组关联（**不独立成聚合**）**：

| 关联 | 形态 | 为什么不是聚合 |
|---|---|---|
| **任务 ↔ 需求** | 多对多中间表 | 关联**没有独立生命周期**：它随任务存在而存在，随任务消失而消失（`ON DELETE CASCADE`）。它的**全部不变式都属于 `Task`**（「关联的需求必须与任务同项目」）——把它做成聚合等于把 `Task` 的一条不变式拆到两个聚合里，那样就没人在一个事务里同时检查两边 |
| **任务 ↔ 项目标签** | 多对多中间表 | 同上。且标签**定义**在 M06（项目内私有），M08 只存 `label_id` 引用 |

> **判据（与 M07 的「为什么层级不独立」同一判据）**：
> **「它有没有独立于父实体的生命周期与不变式？」**
> 评论有（可单独删除、有独立权限点）→ 独立聚合；
> 关联没有（随任务生灭、不变式属于任务）→ 不是聚合。

### 1.2 刻意**没有**的聚合

| 没有的东西 | 为什么不做 | 依据 |
|---|---|---|
| **`Issue` 聚合** | Issue 是 `Task` 的 `task_type`（`01-module-design.md` §4.1） | 00-scope D1 |
| **`SubTask` 聚合** | 子任务是 `Task` 的层级（`parent_id` + `path`），不是另一种实体 | 00-scope D3 |
| **`TaskTemplate` 聚合** | §18 未列「任务模板」 | `01-module-design.md` §15.1 |
| **`TaskDependency` 聚合** | §18 未列任务依赖；且它会引入「阻塞」这个 §18 没有的状态 | `01-module-design.md` §15.2 |
| **`Board` / `BoardColumn` 聚合** | 看板列由前端常量给出，视图配置归 M06 的 `project_view` | `01-module-design.md` §15.3 |
| **`TaskLink` 聚合** | 关联不是聚合（§1.1） | — |

---

## 2. `Task` 聚合

### 2.1 属性表

| 属性 | 类型 | 可空 | 可变 | 说明 |
|---|---|---|---|---|
| `id` | `Long` | 新建时 `null` | 否 | 主键（`bigserial`） |
| `tenantId` | `long` | 否 | 否 | 租户隔离。**构造时必填** |
| `projectId` | `long` | **否** | 否 | **任务必然属于一个项目**（`01-module-design.md` §4.3）。**不可变**——换项目会让层级、标签、迭代、可见性全部失效 |
| `code` | `TaskCode` | 否 | 否 | `TASK` + 6 位零填充（租户内唯一）。**被外部引用，不可变** |
| `title` | `String` | 否 | 是 | 1–256 字符（去空白后非空） |
| `description` | `String` | 是 | 是 | ≤ 20000 字符 |
| `taskType` | `TaskType` | 否 | **仅 `TODO` 时可改** | 决定状态机（`01-module-design.md` §4.1 D1a） |
| `status` | `TaskStatus` | 否 | 是（经状态机） | 七态（§3） |
| `priority` | `String` | 是 | 是 | M04 `PRIORITY` 字典的 item code（**不新增字典**） |
| `parentId` | `Long` | 是 | 是（经层级策略） | 空 = 根任务 |
| `path` | `TaskPath` | 否 | 是（移动时含子树） | 物化路径 `/12/45/`（**首尾都有斜杠**） |
| `depth` | `int` | 否 | 是 | **0-based，根 = 0** |
| `assigneeEmployeeId` | `Long` | 是 | 是 | 负责人（必须是项目 ACTIVE 成员） |
| `reporterEmployeeId` | `Long` | 是 | 否 | 报告人。创建时未指定则**默认 = 创建者**；创建后不可改（「谁报的」是历史事实） |
| `cycleId` | `Long` | 是 | 是 | 所属迭代（M06）。**必须属于同一个项目** |
| `dueDate` | `LocalDate` | 是 | 是 | 截止日期 |
| `estimatedHours` | `BigDecimal` | 是 | 是 | 预估工时，`[0, 10000]`，精度 2 位（`numeric(7,2)`） |
| `completedAt` | `Instant` | 是 | 是 | `status ∈ {DONE, VERIFIED}` 时非空；`reopen` 时**清空** |
| `cancelledAt` | `Instant` | 是 | 否（一次） | `status = CANCELLED` 时非空 |
| `cancelledReason` | `String` | 是 | 否 | `CANCELLED` 时必填，≤ 1000 |
| `reopenedAt` | `Instant` | 是 | 是 | **历史事实**：`REOPENED → IN_PROGRESS` 之后**保留** |
| `reopenReason` | `String` | 是 | 是 | `REOPENED` 时必填，≤ 1000 |
| `verifiedAt` | `Instant` | 是 | 否 | `status = VERIFIED` 时非空（Bug 专属） |
| `verifiedByEmployeeId` | `Long` | 是 | 否 | 确认修复的人（Bug 专属）；**四眼原则**：≠ `assigneeEmployeeId` |
| `version` | `long` | 否 | 是 | 乐观锁，`>= 0` |
| `createdAt` / `createdBy` | `Instant` / `String` | 否 / 是 | 否 | 审计字段 |
| `updatedAt` / `updatedBy` | `Instant` / `String` | 否 / 是 | 是 | 审计字段 |

> **为什么 `projectId` 不可变**（本稿新增的约束）：
> 项目决定**可见性**（`ProjectVisibilityFacade`）、**标签集合**、**迭代集合**、**项目角色**。
> 换项目意味着这四样全部要重新校验；而「重新校验」在并发下无法原子完成
> （校验完 A 项目、写入前用户被移出 B 项目）。**不支持换项目**比「支持但偶尔出错」好。

> **`reporterEmployeeId` 为什么存在**（而不是只留 `createdBy`）：
> `createdBy` 是**字符串**（审计字段，存的是用户标识，可能是 `system`）；
> `reporterEmployeeId` 是**员工标识**（数值，可用于「我提的 Bug」过滤与展示）。
> 两者的**标识空间不同**——M07 的教训原文：`created_by_employee_id` 与 `owner_employee_id`
> **两个标识都存**，因为「审计要的是操作人，业务要的是责任人」。

### 2.2 值对象

#### 2.2.1 `TaskCode`

```java
public record TaskCode(String value) {
    private static final Pattern PATTERN = Pattern.compile("^TASK[0-9]{6,12}$");
    // 构造：null / 空白 / 不匹配 → TASK_CODE_INVALID
}
```

- **不带类型前缀**（`01-module-design.md` §4.1 D1b）：`TASK000123`，缺陷也叫 `TASK000123`
- 格式与库层 `ck_task_code_format` **必须逐字一致**（`09-test-plan.md` §3.5 会断言两者一致）
- `TASK` 之后**至少 6 位**：`000123`；超过 999999 时自然变 7 位（**不截断、不跳号**）

#### 2.2.2 `TaskType`

```java
public enum TaskType {
    TASK, BUG, INCIDENT, IMPROVEMENT, TECHNICAL_DEBT;

    /** 「是不是 Issue」是派生概念，不落列（01-module-design.md §4.1）。 */
    public boolean isIssue() { return this != TASK; }

    /** 该类型是否允许 REOPENED / VERIFIED 两个状态。 */
    public boolean supportsVerification() { return this == BUG; }
}
```

- **只有 `BUG` 支持 `REOPENED` / `VERIFIED`**。`INCIDENT` **不支持**——虽然「故障」看起来也需要验证，
  但 **§18 的原话是「Bug 额外两条」**，只点名 Bug。**不为「看起来也应该」而放宽**
  （放宽会让库层 `ck_task_verified_only_for_bug` 与枚举不一致）。
  登记为 `01-module-design.md` §14 之外的**本文件待评审项**（§14 D25）。
- 取值集合与库层 `ck_task_type` **必须逐字一致**

#### 2.2.3 `TaskStatus`

```java
public enum TaskStatus {
    TODO, IN_PROGRESS, REVIEW, DONE, CANCELLED, REOPENED, VERIFIED;

    /**
     * 终态集合**全局一致**，与 taskType 无关（01-module-design.md §4.4.1）。
     * VERIFIED 对非 Bug 不可达，因此三元集合是安全的。
     */
    private static final Set<TaskStatus> TERMINAL = Set.of(DONE, CANCELLED, VERIFIED);

    public boolean isTerminal() { return TERMINAL.contains(this); }
}
```

> **为什么 `isTerminal()` 不接收 `taskType`**：若它随类型变化，**每一个**过滤条件、
> 每一个部分索引的 `WHERE`、每一个统计口径都要按类型分支（`01-module-design.md` §4.4.1）。

#### 2.2.4 `TaskPath`（**照抄 M07 的 `RequirementPath`**）

```java
public record TaskPath(String value) {
    // 格式：^/(\d+/)+$   例："/12/45/"（首尾都有斜杠）
    // 末段必须等于自身 id

    /** 0-based：根 = 0。 */
    public int depth() { return (int) value.chars().filter(c -> c == '/').count() - 1; }

    /** 直接子节点的前缀："/12/45/" → "/12/45/%"。 */
    public String descendantPrefix() { return value + "%"; }

    /** 是否包含（或等于）另一个路径 —— 环检测用。 */
    public boolean contains(TaskPath other) { return other.value.startsWith(this.value); }
}
```

**`TaskPath` 的三个必须测的用例**（照抄 M07，00-scope §5 坑 #4）：

| 输入 A | 输入 B | 期望 | 为什么 |
|---|---|---|---|
| `/12/45/` | `/12/45/` | `contains` = `true` | 自身 |
| `/12/45/` | `/12/45/67/` | `contains` = `true` | 真子树 |
| `/12/45/` | **`/12/450/`** | **`false`** | **尾斜杠防误命中**。若路径写成 `/12/45`（无尾斜杠），`startsWith` 会把 `/12/450/` 判成子树 —— 这是**静默的** |

> **00-scope §5 坑 #4 的落点**：「构造**兄弟**节点测」。上表第 3 行就是兄弟节点
> （`45` 与 `450` 的父都是 `12`）。**链式测试测不出这个 bug**（`/12/45/67/` 会正常通过）。

#### 2.2.5 `WorkHours`

```java
public record WorkHours(BigDecimal value) {
    // > 0 且 <= 24，精度 2 位（库层 numeric(5,2)）
}
```

**为什么单条工时上限 24 小时**：一天只有 24 小时。
库层写 `CHECK (hours > 0 AND hours <= 24)`，领域层再校验一次（**库层是兜底，不是唯一防线**——
库层拒绝会变成 500，领域层拒绝是 400）。

#### 2.2.6 `EstimatedHours`

```java
public record EstimatedHours(BigDecimal value) {
    // >= 0 且 <= 10000，精度 2 位（库层 numeric(7,2)）
}
```

**为什么预估与实际上限不同**（10000 vs 24）：预估是**整个任务**的工作量（可以很大），
实际是**一天一条**的明细（一天不超过 24）。**两者不是同一个量纲，因此不是同一个值对象。**

#### 2.2.7 `Transition`（**M07 最贵的陷阱，必须重写 `equals`/`hashCode`**）

```java
/** 一次状态流转。**必须只按 (from, to) 判定相等**。 */
public record Transition(TaskStatus from, TaskStatus to) {
    @Override public boolean equals(Object o) {
        return o instanceof Transition t && t.from == from && t.to == to;
    }
    @Override public int hashCode() { return Objects.hash(from, to); }
}
```

> **为什么必须重写**（M07 的原文教训）：`record` 的默认 `equals` 会比较**全部**组件。
> 若 `Transition` 将来多了一个字段（例如「动作名」），`Set.contains` 就会**恒为 `false`**
> —— 而它的表现是**拒绝所有状态流转**（不是放行，所以不会造成数据错误，但整个模块不可用）。
> **`record` + `Set` 是 JDK 里最容易「今天正确、明天静默错」的组合之一。**

### 2.3 不变式

| # | 不变式 | 强制在哪 |
|---|---|---|
| 1 | `code` 租户内唯一 | 库层 `uk_task_code` |
| 2 | `title` 去空白后非空、≤ 256 | 领域层 + 库层 `ck_task_title_not_blank` |
| 3 | `tenantId > 0` | 领域层 + 库层 `ck_task_tenant_positive` |
| 4 | `projectId > 0` | 领域层 + 库层 `ck_task_project_positive` |
| 5 | `(parentId == null) == (depth == 0)` | 领域层 + 库层 `ck_task_depth_parent` |
| 6 | `depth ∈ [0, maxDepth]` | 领域层 + 库层 `ck_task_depth_range`（`maxDepth` 默认 2） |
| 7 | `path` 匹配 `^/(\d+/)+$`、长度 ≤ 512、**末段 = id** | 领域层 + 库层（末段 = id 只能靠**两步插入**保证，见 `03-database-design.md` §3.5） |
| 8 | `parentId != id` | 领域层 + 库层 `ck_task_self_parent` |
| 9 | 父任务与子任务**同租户、同项目** | **领域层**（库层 CHECK 看不到另一行） |
| 10 | 状态流转只走 11 条合法边 | 领域层（`TaskStatusPolicy`）；库层只能守住「状态取值合法」 |
| 11 | `status = CANCELLED` ⇔ `cancelledAt != null`，且 `cancelledReason` 非空 | 领域层 + 库层 |
| 12 | `status ∈ {DONE, VERIFIED}` ⇔ `completedAt != null` | 领域层 + 库层 |
| 13 | `status = REOPENED` ⇒ `reopenedAt != null` 且 `reopenReason` 非空（**单向**：`REOPENED → IN_PROGRESS` 后 `reopenedAt` 保留） | 领域层 + 库层（**单向蕴含**，不是双向） |
| 14 | `status = VERIFIED` ⇔ `verifiedAt != null` 且 `verifiedByEmployeeId != null` | 领域层 + 库层 |
| 15 | `status ∈ {REOPENED, VERIFIED}` ⇒ `taskType = BUG` | 领域层 + **库层**（`ck_task_verified_only_for_bug` —— 这条库层能表达，见 §2.4） |
| 16 | `taskType` 变更仅当 `status = TODO` | **领域层**（CHECK 看不到「旧值」；由乐观锁 + 领域方法共同保证） |
| 17 | `verifiedByEmployeeId != assigneeEmployeeId`（四眼，**治理者不豁免**） | 领域层（`TaskVerificationPolicy`） |
| 18 | `estimatedHours ∈ [0, 10000]` 或 `null` | 领域层 + 库层 |
| 19 | `cycleId` 所属项目 = `projectId` | **领域层**（M06 的表，库层看不到） |
| 20 | `assigneeEmployeeId` 是项目 ACTIVE 成员 | **领域层**（M06 的表） |
| 21 | 关联需求的 `projectId` = `projectId`，且需求可写 | **领域层**（M07 的表） |
| 22 | 标签属于同一项目 | **领域层**（M06 的表） |
| 23 | 单条工时 `∈ (0, 24]`；`workDate` 不晚于今天 | 领域层 + 库层（`hours` 上下限）；**`workDate` 只能领域层**（§2.4） |
| 24 | `version >= 0` | 库层 `ck_task_version_non_negative` |

### 2.4 库层**能**表达但容易被漏掉的两条

M07 的 `02-domain-model.md` §2 有一节「两处库层无法表达」。M08 反过来，
先记两条**库层能表达、但设计时容易漏**的：

| # | 约束 | 库层写法 | 漏掉的后果 |
|---|---|---|---|
| 1 | **状态与类型匹配** | `CHECK (status NOT IN ('REOPENED','VERIFIED') OR task_type = 'BUG')` | 若漏掉，一个 `TASK` 可以进入 `VERIFIED`。此后「`VERIFIED` ⇒ 有 `verifiedBy`」的 CHECK 仍然成立，**没有任何一层会报错** —— 于是统计口径里出现了「没有 Bug 的验证数」 |
| 2 | **`REOPENED` 的理由必填** | `CHECK (status <> 'REOPENED' OR (reopen_reason IS NOT NULL AND length(btrim(reopen_reason)) > 0))` | 若漏掉，`REOPENED` 会变成「一个没有原因的退回」。而 `REOPENED` 的**全部价值**就是「让回归失败这件事在状态上可见」——没有理由的 `REOPENED` 等于一个更长的 `IN_PROGRESS` |

**而库层确实无法表达的三条**（必须写在应用层，且必须被测试锁住）：

| # | 约束 | 为什么库层做不到 |
|---|---|---|
| 1 | 关联需求必须同项目、且需求可写 | 需求在 **M07** 的表里。PostgreSQL 的 CHECK **不能跨表**（跨表约束只能靠触发器或外键，而跨模块**不建外键**——M07 的规则） |
| 2 | 标签属于同一项目 | 同上（标签在 **M06** 的表里） |
| 3 | `workDate` 不晚于今天 | 在 CHECK 里用 `CURRENT_DATE` 是**非 IMMUTABLE 表达式**。PostgreSQL **允许**写，但 `pg_dump` / 恢复时会因「约束不可重现」而失败或产生不一致数据。**这类约束的正确位置是应用层**（这一条值得写下来，因为「用 CHECK 挡住未来日期」是一个很自然的错误想法） |

---

## 3. 状态机

### 3.1 流转图

```text
通用（所有 task_type）：
                    ┌──────────────────── request-changes ─────────────────┐
                    │                                                       │
                    ▼                                                       │
  TODO ──start──▶ IN_PROGRESS ──submit-review──▶ REVIEW ──complete──▶ DONE
    │                  │                            │
    │                  │                            │
    └──────cancel──────┴────────cancel──────────────┘
                    │
                    ▼
                CANCELLED

仅 Bug（task_type = BUG）：
  DONE ──verify──▶ VERIFIED            （终态）
  DONE ──reopen──▶ REOPENED ──start──▶ IN_PROGRESS
                      │
                      └──cancel──▶ CANCELLED
```

### 3.2 流转表（**编码与测试的唯一依据**）

| # | from | to | 动作 | 权限点 | 要求 | 副作用 |
|---|---|---|---|---|---|---|
| 1 | `TODO` | `IN_PROGRESS` | `start` | `task:update` | — | 无 |
| 2 | `IN_PROGRESS` | `REVIEW` | `submit-review` | `task:update` | — | 无 |
| 3 | `REVIEW` | `DONE` | `complete` | `task:update` | — | 写 `completedAt` |
| 4 | `REVIEW` | `IN_PROGRESS` | `request-changes` | `task:update` | `reason` 必填 | 无（打回） |
| 5 | `TODO` | `CANCELLED` | `cancel` | `task:cancel` | `reason` 必填 | 写 `cancelledAt` + `cancelledReason` |
| 6 | `IN_PROGRESS` | `CANCELLED` | `cancel` | `task:cancel` | 同上 | 同上 |
| 7 | `REVIEW` | `CANCELLED` | `cancel` | `task:cancel` | 同上 | 同上 |
| 8 | `DONE` | `VERIFIED` | `verify` | `task:verify` | **仅 Bug**；**四眼** | 写 `verifiedAt` + `verifiedByEmployeeId` |
| 9 | `DONE` | `REOPENED` | `reopen` | `task:reopen` | **仅 Bug**；`reason` 必填 | **清空 `completedAt`**；写 `reopenedAt` + `reopenReason` |
| 10 | `REOPENED` | `IN_PROGRESS` | `start` | `task:update` | **仅 Bug** | 无（**保留 `reopenedAt`**） |
| 11 | `REOPENED` | `CANCELLED` | `cancel` | `task:cancel` | **仅 Bug**；`reason` 必填 | 写 `cancelledAt` + `cancelledReason` |

**合法边 11 条**（通用 7 + Bug 专属 4）。**非法组合 = 7×7 − 11 = 38 种**（含自环）。

> **一个必须先算清的账**（M07 的教训：`02-domain-model.md` §3.2 的流转表是 11 行，
> 但第 11 行是一个 `from` 集合，展开后是 6 条边，**「11 行」≠「11 条边」**）。
> M08 的表**已经是展开形态**（每一行一条边，第 5–7 行与第 11 行是分开的三/一行），
> 因此 **11 行 = 11 条边**。**这个差异必须写下来**——否则编码时会把 5/6/7 行合并成一行
> （那是对的，`cancel` 是一个动作），然后误以为「行数 ≠ 边数」而少测几条。

### 3.3 非法组合（**参数化测试，38 种**）

按源状态分组。非法目标 = 7 个状态 − 该状态的合法目标（**含自环**）：

| 源状态 | 合法目标数 | 非法目标 | 非法数 |
|---|---|---|---|
| `TODO` | 2（`IN_PROGRESS` / `CANCELLED`） | **`DONE`（跳步）**、`TODO`(自环)、`REVIEW`、`REOPENED`、`VERIFIED` | **5** |
| `IN_PROGRESS` | 3（`REVIEW` / `CANCELLED` / 无其它） | **`DONE`（跳步）**、`TODO`、`IN_PROGRESS`(自环)、`REOPENED`、`VERIFIED` | **5** |
| `REVIEW` | 3（`DONE` / `IN_PROGRESS` / `CANCELLED`） | `TODO`、`REVIEW`(自环)、`REOPENED`、`VERIFIED` | **4** |
| `DONE` | 2（`VERIFIED` / `REOPENED`，**仅 Bug**） | `TODO`、`IN_PROGRESS`、`REVIEW`、`DONE`(自环)、**`CANCELLED`** | **5** |
| `CANCELLED` | **0（终态）** | **全部 7 个**（含自环） | **7** |
| `REOPENED` | 2（`IN_PROGRESS` / `CANCELLED`，**仅 Bug**） | `TODO`、`REVIEW`、`DONE`、`REOPENED`(自环)、`VERIFIED` | **5** |
| `VERIFIED` | **0（终态）** | **全部 7 个**（含自环） | **7** |
| | | **合计** | **38** |

**四条必须单独命名断言的边界**（它们是「跳步」这个概念的精确边界）：

| # | 用例 | 断言 |
|---|---|---|
| 1 | `TODO → DONE` | **拒绝**（跳过 `IN_PROGRESS` 与 `REVIEW`）。这是最常见的跳步 |
| 2 | `TODO → REVIEW` | **拒绝**（跳过 `IN_PROGRESS`） |
| 3 | `DONE → CANCELLED` | **拒绝**（`DONE` 不是「可取消」态）。**注意 `REVIEW → CANCELLED` 是允许的**——两者不对称 |
| 4 | **非 Bug 的 `DONE → VERIFIED`** | **拒绝**，错误码 `TASK_VERIFY_ONLY_FOR_BUG`（**不是** `TASK_STATUS_TRANSITION_INVALID`）。理由见 §3.6 |

### 3.4 「先校验状态，再产生副作用」的 8 步

**照抄 M07 的教训**：靠约定保证顺序不可靠，必须由代码形状强制。
`TaskTransitionService.transit(...)` 的固定顺序：

```java
// 1. 租户从 TenantContext 取（不解析请求头）
long tenantId = TenantContext.get();
// 2. 查任务（带 tenantId 条件）
Task task = repository.findById(tenantId, taskId)
        .orElseThrow(() -> new NexoraException(TASK_NOT_FOUND, ...));
// 3. 可见性（不可见 = 不存在，不区分）
if (!visibility.isProjectVisible(tenantId, userId, task.projectId())) throw TASK_NOT_FOUND;
// 4. 权限点（@RequiresPermission 已在拦截器完成）
// 5. 项目角色（≥ MEMBER 或治理者）
guard.requireProjectRole(tenantId, task.projectId(), employeeId, MEMBER, governor);
// 6. 项目只读
if (!projectQuery.isProjectWritable(tenantId, task.projectId())) throw TASK_PROJECT_ARCHIVED;
// 7. 状态机（此时尚未改任何数据）  ← 关键
policy.requireTransition(task.status(), target, task.taskType());
policy.requireExtraPreconditions(target, command);   // reason 必填、四眼等
// 8. 乐观锁 + 持久化 + 事件 + 审计
task.transit(target, command, actor);
repository.save(task, expectedVersion);              // version 不匹配 → TASK_VERSION_CONFLICT
CommandSupport.publish(publisher, events);
CommandSupport.audit(auditor, "task", action, taskId, highRisk, detail);
```

> **第 7 步必须在第 8 步之前**：反过来的话，「跳步被拒」的请求会**先改了数据再报错**。
> M05 踩过这个坑（先改再校验，异常路径下数据已脏）。
> **测试怎么锁住它**：`09-test-plan.md` §3.6 用「跳步请求 + 断言数据库里的 `status`/`version` 未变」
> 来验证顺序——**只断言「返回 4xx」是不够的**。

### 3.5 治理者与四眼原则

| 规则 | 治理者是否豁免 | 依据 |
|---|---|---|
| 数据范围（`ALL` = 项目内隐式 `OWNER`） | — （治理者规则**本身**） | M06 决策 D78 |
| 项目角色要求（`≥ MEMBER` / `≥ OWNER`） | **豁免**（治理者视为 `OWNER`） | M06 决策 D78 + O-25 的 `governor` 标记 |
| 项目只读（归档） | **不豁免** | 归档是「项目级冻结」，与谁在看无关 |
| **四眼原则（`verify` 时 `verifiedBy ≠ assignee`）** | **不豁免** | 与 M07 的 §4.4 逐字同源：治理者是「能看到全部数据的人」，**不是「可以绕过内控的人」** |
| 状态机 | **不豁免** | 状态机是业务规则，不是权限规则 |

### 3.6 错误码的分工（**易错点**）

「操作被拒」有**四种**原因，必须给**四个不同**的错误码，否则排障时无法区分：

| 错误码 | 何时 | HTTP |
|---|---|---|
| `TASK_STATUS_TRANSITION_INVALID` | `(from, to)` 不在 11 条合法边里 | 409 |
| `TASK_VERIFY_ONLY_FOR_BUG` | `to = VERIFIED` 但 `taskType ≠ BUG` | 409 |
| `TASK_REOPEN_ONLY_FOR_BUG` | `to = REOPENED` 但 `taskType ≠ BUG` | 409 |
| `TASK_VERIFY_SAME_AS_ASSIGNEE` | 四眼原则不满足 | 409 |
| `TASK_VERSION_CONFLICT` | 乐观锁冲突 | 409 |

> **为什么 `VERIFY_ONLY_FOR_BUG` 不合并进 `TRANSITION_INVALID`**：
> 两者对用户的意义不同——前者是「这个任务类型没有验证环节」（用户该去建 Bug 或改类型），
> 后者是「当前状态不允许这么做」（用户该去看状态）。**合并会让用户拿着错误提示去找错地方**
> ——这正是 M07 的 O-27（错误消息指向错误字段）的同类问题。

---

## 4. `TaskComment` 聚合

### 4.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `Long` | 新建时 null | |
| `tenantId` | `long` | 否 | |
| `taskId` | `long` | 否 | |
| `content` | `String` | 否 | 1–4000 字符（去空白后非空） |
| `parentCommentId` | `Long` | 是 | **只支持一级回复**：只能指向顶层评论（`parentCommentId` 为空的评论） |
| `createdAt` / `createdBy` | `Instant` / `String` | 否 / 是 | |
| `deletedAt` / `deletedBy` | `Instant` / `String` | 是 | **软删除** |

### 4.2 两条与 M07 逐字同源的规则

1. **软删除**（`deletedAt`）：讨论的上下文会因删除而断裂——「@张三 这个方案我不同意」
   被物理删除后，后面「同意张三」的回复会变得莫名其妙；且审计里记了
   `task.comment.delete`，物理删除会让**审计指向一个不存在的 id**。
2. **只支持一级回复**：`parentCommentId` 只能指向**顶层评论**。
   **库层无法表达「父的父必须为 NULL」**（CHECK 看不到另一行）→ 应用层校验；
   查询时用 `COALESCE(parent_comment_id, id)` 分组，让「顶层评论 + 它的所有回复」自然相邻。

> **@提及（`@张三`）不在本阶段范围**：它需要一个 `mentioned_employee_ids` 列
> （数组或中间表）与 M19 的通知联动。§18 只列了「评论」，未列「提及」。
> **不做**——但上面的软删除理由里引用了「@张三」，那是**为了说明「为什么不能物理删除」**，
> 不是说本阶段支持提及。**这两件事必须区分开**，否则会误以为要加数组列。

---

## 5. `TaskAttachment` 聚合

### 5.1 属性（**照抄 M07 的 `requirement_attachment`**）

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `Long` | 新建时 null | |
| `tenantId` / `taskId` | `long` | 否 | |
| `fileName` | `String` | 否 | ≤ 256；**用户提供的**，禁止路径分隔符与 `..` |
| `fileSize` | `long` | 否 | `> 0` 且 `<= 104857600`（100MB 库层兜底） |
| `contentType` | `String` | 是 | ≤ 128 |
| `storageKey` | `String` | 否 | **后端生成的**对象键；**不允许是 URL**（字符集不含 `:`） |
| `uploadStatus` | `UploadStatus` | 否 | `PENDING` / `READY` / `FAILED` |
| `createdAt` / `createdBy` / `updatedAt` / `updatedBy` | | | |

### 5.2 三条安全规则（**M07 已用库层 CHECK 表达，M08 照抄**）

| # | 规则 | 库层写法 | 为什么 |
|---|---|---|---|
| 1 | `storageKey` **不允许是 URL** | `CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$')` —— 字符集**不含 `:`** | 预签名 URL 带签名，写进库就等于把访问凭据持久化（§57） |
| 2 | `fileName` **不允许路径** | `CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.')` | 它是**用户提供的**（可能恶意） |
| 3 | 正则允许了 `.`，因此 `a/../b` 能通过 → **拆成第二条 CHECK** 拒绝连续的点 | `CHECK (storage_key !~ '\.\.')` | PostgreSQL 正则**不支持 lookahead**，无法在一条里表达「不含 `..`」 |

> **M07 的 `project_doc_link.url` 方向相反**（那里用 CHECK 要求它是 `https://`）——
> 因为 M06 的链接**是**用户提供的可点击 URL，M08 的键**是**对象存储的内部标识。
> **同一种「字符串列」，因为语义不同，约束方向相反。**

### 5.3 为什么**没有** `metadata` / `jsonb` 列

`01-module-design.md` §6.4 已说明：**M08 不引入 jsonb / 数组列**。
附件元数据固定为上面 5 个字段（与 M07 逐字相同），**没有「形状随类型变化」的部分**。
**不为覆盖一个测试项而给生产表加一个永远为空的列。**

---

## 6. `TaskWorkLog` 聚合

### 6.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `Long` | 新建时 null | |
| `tenantId` / `taskId` | `long` | 否 | |
| `employeeId` | `long` | 否 | **谁**（必须是本租户在职员工） |
| `workDate` | `LocalDate` | 否 | **哪天**（不晚于今天，**应用层校验**） |
| `hours` | `WorkHours` | 否 | **几小时**，`(0, 24]` |
| `note` | `String` | 是 | 备注，≤ 500 |
| `createdAt` / `createdBy` / `updatedAt` / `updatedBy` | | | 审计字段 |
| `version` | `long` | 否 | 乐观锁（工时**可改可删**，需要它） |

### 6.2 三条不变式

| # | 不变式 | 强制在哪 | 为什么 |
|---|---|---|---|
| 1 | `hours ∈ (0, 24]` | 领域层 + 库层 `CHECK (hours > 0 AND hours <= 24)` | 一天只有 24 小时 |
| 2 | `workDate <= 今天` | **仅领域层** | CHECK 里的 `CURRENT_DATE` 是非 IMMUTABLE（§2.4） |
| 3 | `employeeId` 是本租户在职员工 | 领域层（M02 的 `EmployeeQueryFacade`） | 跨模块 |

### 6.3 **允许同一人同一天同一任务多条**

| 方案 | 代价 |
|---|---|
| **允许（本稿）** | 「上午修 A、下午修 B」需要两条；报表按 `SUM(hours)` 汇总，**不受影响** |
| 加 `UNIQUE (task_id, employee_id, work_date)` | 会强迫用户把两条合并成一条，从而**丢失「做了什么」的区分**（`note` 只能写一个） |

**不做唯一约束**（`01-module-design.md` §14 D24）。

### 6.4 「实际工时」是**派生值**，不落列

```text
task.estimated_hours      ← 落列（任务属性）
actualHours(task) = SUM(task_work_log.hours WHERE task_id = task.id)   ← 派生，不落列
```

**为什么不落列**：落列就要维护（工时增删改时同步更新），而同步会漏
（「漏了」的表现是「工时数字对不上」，不会报错）。**派生值用查询算，永远一致。**

---

## 7. `TaskChangeLog` 聚合 + `ChangeSet`

### 7.1 属性（**照抄 M07 的 `requirement_change_log`**）

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` | `Long` | |
| `tenantId` / `taskId` | `long` | |
| `changeType` | `ChangeType` | `FIELD` / `STATUS` / `HIERARCHY` / `LINK` |
| `fieldName` | `String` | ≤ 64；**`FIELD` 类型必须有，其它类型必须没有**（双向蕴含） |
| `oldValue` / `newValue` | `String` | ≤ 512 |
| `operatorId` | `String` | 操作人（用户标识，非空） |
| `operatorEmployeeId` | `Long` | 可空 |
| `asRole` | `AsRole` | `OWNER` / `MEMBER` / `VIEWER` / **`GOVERNOR`** / `SYSTEM` |
| `changedAt` | `Instant` | **本表唯一的时间戳** |

### 7.2 两条形状约束

1. **只追加、不可变**：仓储接口**不提供** `update` / `delete`（用接口形状强制不可变，
   与 M05 的审计表、M07 的变更记录同一做法）。
2. **没有 `updatedAt` / `updatedBy`**：不可变表无「更新时间」（这是「标准审计字段」的
   **第二次例外**，第一次是 M05 的 `audit_log`）。

### 7.3 `oldValue` / `newValue` 的内容禁令

| ✗ 禁止 | 理由 |
|---|---|
| 任务描述正文 | 上限 20000 字符，写进 `varchar(512)` 会被截断，**截断后的「旧值」比没有更误导** |
| 评论正文 | 可能含个人评价 |
| 自定义字段的值 | 脱敏只认键值形态，认不出「一段看起来正常的敏感信息」 |
| 附件 `storageKey` | 内部对象标识，多一处落点就多一处风险 |
| 任何密码 / 散列 / 密钥 | §57 |

✓ 允许：状态名、`taskType`、优先级 code、负责人/报告人 id、截止日期、标题、标签 id、需求 id、预估工时。

### 7.4 `ChangeSet`（**与 M07 同名同义**）

```java
/** 一次操作产生的字段级变更集合。空集合 = 没有实际变化。 */
public record ChangeSet(List<FieldChange> changes) {
    public record FieldChange(String field, String oldValue, String newValue) {}
    public boolean isEmpty() { return changes.isEmpty(); }
}
```

**`ChangeSet` 的两个用途**：
1. **决定要不要发事件**：`isEmpty()` 为真时**不发** `TaskUpdatedEvent`（避免「保存了但没改」也发事件）
2. **决定审计的 detail**：变更内容进审计的 `detail`（受 §7.3 的禁令约束）

---

## 8. 层级结构：`TaskHierarchyPolicy`

### 8.1 六项校验（**照抄 M07 的 `RequirementHierarchyPolicy`，第 4/5 项是 M08 新增**）

| # | 校验 | 失败错误码 |
|---|---|---|
| 1 | 父任务存在（**同租户**） | `TASK_PARENT_NOT_FOUND` |
| 2 | 父任务**不可见**时视同不存在 | `TASK_PARENT_NOT_FOUND` |
| 3 | 父任务与子任务**同项目**（M08 新增 D5b） | `TASK_PARENT_CROSS_PROJECT` |
| 4 | 父任务 ≠ 自身 | `TASK_PARENT_SELF` |
| 5 | **不产生环**：父任务的 `path` **不能**包含本任务的 `path` | `TASK_PARENT_CYCLE` |
| 6 | 移动后的 `depth` ≤ `maxDepth`（含整棵子树的深度增量） | `TASK_DEPTH_EXCEEDED` |

**第 5 项的判据**（与 M07 同一做法）：

```text
合法 ⇔ ! parent.path.contains(this.path)
```

用 `contains`（`startsWith` + **尾斜杠**）而不是字符串比较 —— 尾斜杠防 `/12/450/` 误判（§2.2.4）。

### 8.2 移动时的子树批量更新（**前缀替换 SQL**）

```sql
-- 把子树里所有节点的 path 前缀从 oldPrefix 换成 newPrefix，并同步 depth
UPDATE project.task
   SET path  = ? || substring(path from length(?) + 1),
       depth = depth + ?,
       version = version + 1,
       updated_at = now(),
       updated_by = ?
 WHERE tenant_id = ?
   AND path LIKE ?          -- oldPrefix || '%'，走 idx_task_path（varchar_pattern_ops）
   AND id <> ?;             -- 自身单独更新（它的 path 末段是它自己的 id）
```

> **方向不能写反**（00-scope §5 坑 #3）：必须是 `path LIKE 'oldPrefix%'`
> （**前缀匹配**），不是 `'%oldPrefix%'`。写反的表现是**静默返回空集**——
> 移动「成功」了，但子树没跟着走，于是树断裂。
> **测试断言「能查到子树」**（`09-test-plan.md` §3.3）。

### 8.3 树深上限

- 配置项 `nexora.task.tree.max-depth`（默认 **2**，即最多三层：根 + 子 + 孙）
- 库层 `ck_task_depth_range CHECK (depth BETWEEN 0 AND 2)`
- **改配置必须同时新增迁移修改这条 CHECK**（CHECK 里不能读配置）
- **为什么 M08 也用 2**：与 M07 一致。任务树比需求树更扁平（任务通常只拆一层）。

---

## 9. 关联关系：`TaskLinkPolicy`

### 9.1 关联需求（多对多）

| # | 校验 | 失败错误码 |
|---|---|---|
| 1 | 需求存在（同租户） | `TASK_REQUIREMENT_NOT_FOUND` |
| 2 | 需求**可见**（不可见视同不存在） | `TASK_REQUIREMENT_NOT_FOUND` |
| 3 | 需求 `projectId` = 任务 `projectId` | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 4 | 需求 `projectId` 非空（M07 的 `DRAFT` 草稿不允许关联） | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 5 | 需求**可写**（`isRequirementWritable`） | `TASK_REQUIREMENT_READ_ONLY` |
| 6 | 关联数量 ≤ `maxLinksPerTask`（默认 20） | `TASK_REQUIREMENT_LIMIT_EXCEEDED` |

**第 5 项一次调用覆盖两个条件**（M07 的 Javadoc 原文）：需求不是 `DONE`/`CANCELLED`
**且**需求所属项目未归档。**M08 不需要自己拼这两个条件**——这就是「复用而非重实现」。

**为什么第 6 项要有上限**：无上限的多对多会让「一次整体替换」变成一次无界写入
（前端传 10000 个 id）。**上限是防御性的，不是业务规则。**

### 9.2 标签（多对多）

| # | 校验 | 失败错误码 |
|---|---|---|
| 1 | 标签属于**同一个项目** | `TASK_LABEL_NOT_IN_PROJECT` |
| 2 | 标签数量 ≤ `maxLabelsPerTask`（默认 10） | `TASK_LABEL_LIMIT_EXCEEDED` |

**校验方式**：一次调 `ProjectQueryFacade.labelsOf(tenantId, projectId)` 拿全量标签，
在内存里比对 `labelId` 集合 —— **不是**逐个调（那会是 N 次跨模块查询）。

### 9.3 一个必须写下的取舍：**只存 `labelId`，不存 `code`**

`ProjectLabelSnapshot` 的 Javadoc 说「`code` 不可变更：它会被 M08 引用」——
**M08 仍然只存 `labelId`（主键），不存 `code`。**

| 方案 | 代价 |
|---|---|
| **只存 `labelId`（本稿）** | 展示时要调 `labelsOf` 解析 `code`/`name`/`color`。**标签被删除后，任务上留下一个解析不到的 `labelId`** → 前端显示「标签已删除」 |
| 存 `labelId` + `code`（冗余） | 展示不用解析（快）；**但 `code` 是第二个真相来源**：M06 的标签被删后重建（同 `code` 新 `id`），任务会挂到一个**看起来一样但其实是新的**标签上——而这**不会报错** |

**M06 那句 Javadoc 的意思是「`code` 不会被改，所以你（M08）如果需要，可以用它做稳定映射」，
不是「你必须存它」。** M08 的选择是「存 `id`、解析 `code`、对解析失败做容错」。
**这是与 M06 预期的一处细节不同，登记在 §14。**

---

## 10. 领域服务

| # | 服务 | 职责 | 依赖 |
|---|---|---|---|
| 1 | `TaskStatusPolicy` | 11 条合法边；`canTransit(from, to, type)`；`allowedTargets(from, type)`；额外前置条件（`reason` 必填） | 无（**纯函数**） |
| 2 | `TaskHierarchyPolicy` | 六项校验（§8.1）；子树路径前缀替换的**参数计算** | 无（纯函数；父任务由调用方传入） |
| 3 | `TaskCodePolicy` | 生成 `TASK` + 6 位零填充 | `TaskCodeGenerator`（端口） |
| 4 | `TaskAccessGuard` | 五层判定（权限点 → 可见性 → 项目只读 → 项目角色 → 内控） | `ProjectVisibilityFacade` / `ProjectQueryFacade` |
| 5 | `TaskTransitionService` | 8 步顺序（§3.4）；产生 `ChangeSet` 与事件 | `TaskStatusPolicy` / `TaskAccessGuard` / 仓储 |
| 6 | `TaskVerificationPolicy` | 四眼原则（`verifiedBy ≠ assignee`）；是否可配 | 配置项 |
| 7 | `TaskLinkPolicy` | 关联需求（§9.1）与标签（§9.2）的校验 | `RequirementQueryFacade` / `ProjectQueryFacade` |
| 8 | `TaskWorkLogPolicy` | 工时上限、`workDate` 不晚于今天、员工在职 | `EmployeeQueryFacade` |

**七个服务的共同特征**：**它们都不碰数据库**（除了通过仓储接口）。
这是「纯函数优先」的落地——M07 的教训是「状态机与层级的正确性只能靠穷举测试」，
而**可穷举的前提是纯函数**。

---

## 11. 仓储接口

```java
public interface TaskRepository {
    Optional<Task> findById(long tenantId, long taskId);
    List<Task> findAllByIds(long tenantId, Collection<Long> taskIds);
    /** 编码生成 + 两步插入（path 回填）在同一事务内完成。 */
    Task insert(Task task, String code);
    /** 乐观锁：expectedVersion 不匹配 → 返回 false（调用方抛 TASK_VERSION_CONFLICT）。 */
    boolean update(Task task, long expectedVersion);
    /** 子树批量前缀替换（§8.2）。返回受影响行数。 */
    int moveSubtree(long tenantId, TaskPath oldPrefix, TaskPath newPrefix,
                    int depthDelta, String updatedBy);
    boolean existsByProjectAndCode(long tenantId, long projectId, String code);
    long countByProject(long tenantId, long projectId, String status);
}

public interface TaskCommentRepository { /* 只提供 insert / softDelete / list */ }
public interface TaskAttachmentRepository { /* insert / update / delete / list */ }
public interface TaskWorkLogRepository { /* insert / update / delete / list / sumByTask */ }
public interface TaskChangeLogRepository {
    void append(TaskChangeLog log);          // 只追加
    List<TaskChangeLog> listByTask(long tenantId, long taskId, int limit);
    // 刻意没有 update / delete（形状强制不可变，§7.2）
}
public interface TaskRequirementLinkRepository {
    List<Long> requirementIdsOf(long tenantId, long taskId);
    /** 整体替换：删掉不在 ids 里的、插入新增的。返回 (removed, added)。 */
    ReplaceResult replace(long tenantId, long taskId, List<Long> requirementIds, String operator);
    List<Long> taskIdsOfRequirement(long tenantId, long requirementId);   // 反查
}
public interface TaskLabelRepository {
    List<Long> labelIdsOf(long tenantId, long taskId);
    ReplaceResult replace(long tenantId, long taskId, List<Long> labelIds, String operator);
}
```

**三条接口形状的纪律**：

1. **每个方法都带 `tenantId`**（不提供不带租户的重载）
2. **`TaskChangeLogRepository` 没有 `update` / `delete`**（用形状强制不可变）
3. **`update` 返回 `boolean` 而不是抛异常**：乐观锁冲突是**预期内的并发结果**，
   不是「异常情况」。返回布尔让调用方决定错误码（`TaskTransitionService` 抛
   `TASK_VERSION_CONFLICT`，而批量场景可能选择跳过）。

---

## 12. 领域事件

### 12.1 发布（13 个）

| # | 事件 | 载荷 | 何时发 |
|---|---|---|---|
| 1 | `TaskCreatedEvent` | `tenantId, taskId, projectId, taskType, code, reporterEmployeeId, occurredAt` | 创建后 |
| 2 | `TaskUpdatedEvent` | `tenantId, taskId, projectId, changedFields, occurredAt` | **`ChangeSet` 非空时**（§7.4） |
| 3 | `TaskAssignedEvent` | `tenantId, taskId, projectId, assigneeEmployeeId, previousAssigneeEmployeeId, occurredAt` | 负责人变更 |
| 4 | `TaskStatusChangedEvent` | `tenantId, taskId, projectId, fromStatus, toStatus, taskType, occurredAt` | **每次**流转（含 `verify`/`reopen`） |
| 5 | `TaskCompletedEvent` | `tenantId, taskId, projectId, taskType, completedAt, occurredAt` | `→ DONE` |
| 6 | `TaskCancelledEvent` | `tenantId, taskId, projectId, occurredAt` | `→ CANCELLED`（**不带 `cancelledReason`**，§12.3） |
| 7 | `TaskReopenedEvent` | `tenantId, taskId, projectId, occurredAt` | `DONE → REOPENED`（**不带 `reopenReason`**） |
| 8 | `TaskVerifiedEvent` | `tenantId, taskId, projectId, verifiedByEmployeeId, occurredAt` | `DONE → VERIFIED` |
| 9 | `TaskMovedEvent` | `tenantId, taskId, projectId, previousParentId, newParentId, affectedCount, occurredAt` | 移动层级（`affectedCount` = 子树节点数） |
| 10 | `TaskRequirementLinkedEvent` | `tenantId, taskId, projectId, addedRequirementIds, removedRequirementIds, occurredAt` | 关联变更（**带差集**） |
| 11 | `TaskLabelChangedEvent` | `tenantId, taskId, projectId, addedLabelIds, removedLabelIds, occurredAt` | 标签变更 |
| 12 | `TaskCommentAddedEvent` | `tenantId, taskId, projectId, commentId, authorEmployeeId, occurredAt` | 评论（**不带正文**） |
| 13 | `TaskWorkLogRecordedEvent` | `tenantId, taskId, projectId, employeeId, workDate, hours, occurredAt` | 工时登记 |

> **`TaskStatusChangedEvent` 与 5–8 号事件的关系**：前者是「**所有**流转都发」的通用事件，
> 后者是「特定流转」的语义事件。**两者都发**（一次流转可能发两个事件）。
> 理由：订阅方要的粒度不同——M19 通知要「状态变了」，M13 统计要「完成了」。
> **代价**：订阅方可能收到重复语义 → **`09-test-plan.md` §3.9 会断言「一次流转产生的事件数量与种类」**，
> 让「多发了一个」这件事在测试里可见。

### 12.2 订阅（**0 个**）

见 `01-module-design.md` §4.9。**这不是遗漏，是判断**——三条理由原文见该节。

### 12.3 载荷的四条禁令（**照抄 M07 的 `06-event-contract.md` §3.4**）

| # | 禁令 | 理由 |
|---|---|---|
| 1 | **不携带长文本**（描述正文、评论正文、`cancelledReason`、`reopenReason`） | 事件会被序列化进日志与可能的消息表；长文本让事件变重，且**理由里可能含个人评价** |
| 2 | **不携带敏感值**（`storageKey`、自定义字段值、任何凭据） | §57 |
| 3 | **字段用 `String` 不用枚举** | 「M09 因为 M08 加了一个 `task_type` 取值而编译失败」是不必要的耦合（与 M06 的 `projectRoleOf` 返回 `String`、M07 的 `RequirementSnapshot` 同一决策） |
| 4 | **只含值类型**（`String` / 基本类型 / `Instant`），不含实体、集合用 `List<Long>` | 事件是 `record`；引用实体会让订阅方拿到一个已脱离会话的对象 |

### 12.4 事件的包与可见性

- 包：`com.nexora.task.domain.event`
- `package-info.java` 标 `@NamedInterface("events")`
- **其它模块只能依赖 `com.nexora.task.api` 与 `com.nexora.task.domain.event`**

---

## 13. 值对象约束汇总

| 值对象 | 约束 | 库层 CHECK 名 | 错误码 |
|---|---|---|---|
| `TaskCode` | `^TASK[0-9]{6,12}$`、≤ 16 | `ck_task_code_format` | `TASK_CODE_INVALID` |
| `TaskType` | 5 个取值之一 | `ck_task_type` | `TASK_TYPE_INVALID` |
| `TaskStatus` | 7 个取值之一 | `ck_task_status` | `TASK_STATUS_INVALID` |
| `TaskPath` | `^/(\d+/)+$`、≤ 512 | `ck_task_path_format` / `ck_task_path_length` | `TASK_PATH_INVALID` |
| `depth` | `[0, 2]` 且与 `parentId` 一致 | `ck_task_depth_range` / `ck_task_depth_parent` | `TASK_DEPTH_EXCEEDED` |
| `WorkHours` | `(0, 24]` | `ck_task_work_log_hours` | `TASK_WORK_LOG_HOURS_INVALID` |
| `EstimatedHours` | `[0, 10000]` | `ck_task_estimated_hours` | `TASK_ESTIMATED_HOURS_INVALID` |
| `UploadStatus` | 3 个取值之一 | `ck_task_attachment_status` | — |
| `ChangeType` | 4 个取值之一 | `ck_task_change_log_type` | — |
| `AsRole` | 5 个取值之一（含 `GOVERNOR`） | `ck_task_change_log_as_role` | — |

> **「值对象约束 ↔ 库层 CHECK ↔ 错误码」三者必须一一对应**，
> `09-test-plan.md` §3.5 会**逐行断言**这个对应关系（枚举取值集合 == CHECK 的 `IN` 列表）。

---

## 14. 待评审确认（D25 起，D1–D24 见 `01-module-design.md` §4/§14）

| # | 事项 | 本稿的倾向 | 影响面 |
|---|---|---|---|
| **D25** | `INCIDENT` 是否也支持 `REOPENED` / `VERIFIED` | **不支持**（§18 只点名 Bug） | 枚举 + 库层 CHECK + 状态机 |
| **D26** | `projectId` 不可变（不支持「任务换项目」） | 不可变（§2.1） | 领域方法 + API（无该端点） |
| **D27** | `reporterEmployeeId` 创建后不可改 | 不可改（§2.1） | 领域方法 |
| **D28** | `request-changes` 是否要求 `reason` 必填 | **必填**（§3.2 第 4 行） | 领域 + API |
| **D29** | `DONE → CANCELLED` 被拒（`REVIEW → CANCELLED` 允许）这个不对称是否接受 | 接受（§3.3） | 状态机 |
| **D30** | 关联需求上限 20、标签上限 10 的取值 | 接受 | 配置项 |
| **D31** | 工时是否需要「审批」环节 | **不需要**（§18 未列） | — |
| **D32** | `TaskChangeLog` 是否记录 `FIELD` 级变更的全部字段，还是只记关键字段 | **只记关键字段**（状态/类型/负责人/优先级/截止/父/标题），描述正文的变更只记「已修改」 | 领域 + 存储量 |
| **D33** | `TaskStatusChangedEvent` 与语义事件（`TaskCompletedEvent` 等）**都发**是否接受 | 接受（§12.1 的说明） | 事件契约 |
| **D34** | 标签解析失败（M06 的标签被删）时，前端显示「标签已删除」是否可接受 | 接受（§9.3） | 前端 |
| **D35** | `maxDepth = 2` 是否够（任务树比需求树更扁平） | 够 | 配置 + 库层 CHECK |
