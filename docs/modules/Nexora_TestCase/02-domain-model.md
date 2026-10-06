# Nexora_TestCase 领域模型

> 依据：实施文档 §19（M09 TestCase）、§4.2（模块内分层）、§56（数据隔离）
> 同层：`03-database-design.md`（库层约束）、`04-api-contract.md`（接口形态）、
> `06-event-contract.md`（事件）、`09-test-plan.md`（测试）
> 上游：`Nexora_Task/02-domain-model.md`（**格式基准**，M09 的层级/状态机/协作痕迹/版本快照均照抄其形状）
> 状态：设计稿

---

## 1. 聚合划分

### 1.1 七个聚合 + 三组关联

| 聚合 | 根 | 生命周期 | 为什么独立 |
|---|---|---|---|
| `TestProject` | `TestProject` | 与 M06 项目共存 | §19 的第 1 项业务。**用例的容器**，有自己的权限点（`testcase:project:*`）与归档语义 |
| `TestSuite` | `TestSuite` | 独立创建 / 移动 / 删除 | **树的节点**。层级不变式由领域服务强制（§8）；与 M07 的 `Requirement` 同因 |
| **`TestCase`** | `TestCase` | 与项目共存 | **主实体**。状态机、步骤、关联、标签都挂在它身上 |
| `TestCaseVersion` | `TestCaseVersion` | **只追加、不可变** | 与 M08 的 `TaskChangeLog` 同因：**用仓储接口的形状强制不可变**（不提供 `update`）。另有一条独立理由：**版本数可能远大于用例数**（每次关键变更一版），装进 `TestCase` 聚合会让「读用例详情」被迫拖出全部历史 |
| `TestCaseAttachment` | `TestCaseAttachment` | 独立创建 / 删除 | 附件有自己的上传状态机（`PENDING` / `READY` / `FAILED`）与权限点（`testcase:attachment:delete`）。与 M07 的 `RequirementAttachment` 同因 |
| `TestCaseChangeLog` | `TestCaseChangeLog` | **只追加、不可变** | 与 M07 的 `RequirementChangeLog` 逐字同因 |
| `TestCaseLink` | `TestCaseLink` | 独立创建 / 删除 | **外部链接**（URL），有自己的权限点。⚠️ 不是「需求/Issue 关联」，见 §9.1 |

**三组关联（**不独立成聚合**）**：

| 关联 | 形态 | 为什么不是聚合 |
|---|---|---|
| **`TestCaseStep`**（用例 ↔ 步骤） | **内嵌集合**（`test_case_step` 表，整组替换） | 步骤**没有独立生命周期**：不单独创建 / 删除，没有自己的权限点；**顺序是它的一部分**（`stepNo` 连续无空洞），且「步骤完整性」是**用例的不变式**（「至少 1 步」）。做成聚合会让这条不变式失去唯一的事务边界 |
| **用例 ↔ 需求** | **单值可空外键**（`test_case.requirement_id`） | 关联**没有独立生命周期**（随用例生灭）。**且是单值** —— 做成「聚合」或「中间表」都等于为一个不存在的关系花复杂度（`01-module-design.md` §4.3） |
| **用例 ↔ 任务/缺陷** | **单值可空外键**（`test_case.task_id`） | 同上 |
| **用例 ↔ 项目标签** | 多对多中间表（`test_case_tag`） | 标签**定义**在 M06（项目内私有），M09 只存 `label_id` 引用。关联本身没有独立生命周期 |

> **判据（与 M07 §1.1、M08 §1.1 同一判据）**：
> **「它有没有独立于父实体的生命周期与不变式？」**
> 步骤没有 → 内嵌集合；版本 / 附件 / 变更记录 / 外部链接有 → 独立聚合。
>
> ⚠️ **本模块与 M07/M08 的一处判据差异**：
> M07/M08 的「关联」都是**多对多中间表**，M09 的两条关联是**单值的可空外键**。
> 判据没变（「关联没有独立生命周期」），变的是**基数**：
> M07/M08 的关联**确实可能多对多**，而 M09 的用例**很少同时覆盖多个需求**
> （`01-module-design.md` §4.3 的三条理由）。**基数不同 → 形态不同 → 都是对的。**

### 1.2 刻意**没有**的聚合

| 没有的东西 | 为什么不做 | 依据 |
|---|---|---|
| **`TestCaseStep` 聚合** | 步骤是用例的内嵌集合（§1.1） | `01-module-design.md` §4.3 |
| **`TestRun` / `TestResult` 聚合** | §19 明确不实现测试执行，**且核心表清单里没有任何 `*_run` / `*_result` 表** | `01-module-design.md` §1（§19 不实现清单） |
| **`TestEnvironment` 聚合** | §19 明列「测试环境管理」不实现 | 同上 |
| **`TestDataset` 聚合** | §19 未列；且属「测试环境管理」范畴 | `01-module-design.md` §15.3 |
| **`TestSuite ↔ TestCase` 中间表** | 用例**只属于一个套件**（`test_suite_id` 单值）。中间表会把「一条用例同时属于多个套件」变成合法状态，而 §19 未要求 | `01-module-design.md` §4.2 |
| **`TestCaseDependency` 聚合** | §19 未列；且它会引入**执行顺序**，而 §19 不做执行 | `01-module-design.md` §15.2 |
| **`TestCaseReview` 聚合** | §19 未列；且会引入「评审者」这个必须配置的角色 | `01-module-design.md` §15.1 |
| **`TestCase ↔ TestCase` 关联** | 同上 | `01-module-design.md` §15.2 |
| **`TestCaseLink`（需求/Issue 关联）** | **这一项是「名字误导」的落点**：`test_case_link` 表**不是**「需求/Issue 关联表」（`00-scope.md` §1.1）。需求/Issue 关联是**主表上的两列** | `00-scope.md` §1.1、`01-module-design.md` §14 P1 |

---

## 2. `TestCase` 聚合

### 2.1 属性表

| 属性 | 类型 | 可空 | 可变 | 说明 |
|---|---|:---:|---|---|
| `id` | `Long` | 新建时 `null` | 否 | 主键（`bigserial`） |
| `tenantId` | `long` | 否 | 否 | 租户隔离。**构造时必填** |
| `projectId` | `long` | **否** | 否 | **用例必然属于一个 M06 项目**（`01-module-design.md` §4.1）。**不可变** —— 换项目会让可见性、标签集合、项目角色全部失效 |
| `testProjectId` | `long` | **否** | 否 | **测试项目**（本模块的容器，§19 第 1 项）。**不可变** —— 换测试项目会让「测试项目内的编号连续性」失效 |
| `testSuiteId` | `Long` | **是** | 是 | 所属套件。`null` = **未分组**。⚠️ **`ON DELETE SET NULL`**（`01-module-design.md` §4.2） |
| `code` | `TestCaseCode` | 否 | 否 | `TC` + 6 位零填充（**租户内**唯一）。**被外部引用，不可变** |
| `title` | `String` | 否 | 是 | 1–256 字符（去空白后非空） |
| `description` | `String` | 是 | 是 | ≤ 20 000 字符 |
| `precondition` | `String` | 是 | 是 | **前置条件**（§19 第 5 项）。≤ 20 000 字符 |
| `expectedResult` | `String` | 是 | 是 | **用例级预期结果**（§19 第 7 项）。≤ 20 000 字符。⚠️ 与**步骤级** `expectedResult` 并存，见 §2.1.1 |
| `status` | `TestCaseStatus` | 否 | 是（经状态机） | 四态（§3） |
| `priority` | `String` | 是 | 是 | M04 `PRIORITY` 字典的 item code（**不新增字典**） |
| `requirementId` | `Long` | **是** | 是 | **关联需求**（§19 第 13 项）。**跨模块不建 FK**；写前须调 `isRequirementWritable`（§9.1） |
| `taskId` | `Long` | **是** | 是 | **关联任务/缺陷**（§19 第 14 项）。同上 |
| `version` | `long` | 否 | 是 | **乐观锁**，`>= 0`。⚠️ 与业务版本号 `versionNo` 不同，见 §2.1.2 |
| `currentVersionNo` | `int` | 否 | 是 | **当前业务版本号**（最新一版的 `version_no`）。从 0 开始（还没生成过任何版本 = 0） |
| `createdAt` / `createdBy` | `Instant` / `String` | 否 / 是 | 否 | 审计字段 |
| `updatedAt` / `updatedBy` | `Instant` / `String` | 否 / 是 | 是 | 审计字段 |

#### 2.1.1 ⚠️ 两个 `expectedResult`（**易错点，必须写清**）

§19 把「预期结果」列成**独立业务项**，而「测试步骤」也是独立一项。**两者都有预期结果**：

| 位置 | 语义 | 必填性 |
|---|---|---|
| `TestCaseStep.expectedResult` | **这一步**做完之后应该看到什么 | **必填**（每一步必须能判断对错） |
| `TestCase.expectedResult` | **整条用例**的最终预期（多条步骤的汇总结论） | **可空** |

**为什么两个都保留**：

- 只有步骤级的化：**「这条用例验的到底是什么」被埋在第 N 步里** ——
  列表页无法展示，报表无法聚合
- 只有用例级的：**步骤就没有「对错判据」** —— 那就不叫测试步骤，叫操作说明

**界面约定**（`07-ui-pages.md` §4 会写）：**步骤级是主**，用例级是**可选的总结**，
默认折叠。**前端不得把用例级的空值显示成「未填写」**（那是可选的，不是漏的）。

#### 2.1.2 ⚠️ 两个 `version`（**本模块最易混淆的一处命名**）

| 名字 | 列 | 语义 | 什么时候 +1 |
|---|---|---|---|
| `version` | `test_case.version` | **乐观锁** | **每次 UPDATE 都 +1** |
| `currentVersionNo` | `test_case.current_version_no` | **业务版本号** | **仅在关键变更时 +1**（`01-module-design.md` §4.4 D4b） |

**API 契约里的名字**（`04-api-contract.md` 会逐字写）：

- `version` → **`version`**（乐观锁，请求体里要带上）
- `currentVersionNo` → **`versionNo`**（只读，响应体里返回）

> **为什么不把乐观锁改名为 `lockVersion`**：会更清晰，但 **M07 / M08 都叫 `version`**。
> 三个模块的契约不一致对调用方的伤害大于「本模块内部的一点清晰度」。
> **因此本稿的做法是：名字不改，但用这一张表 + API 契约里的一段说明把它钉死。**

### 2.2 值对象

#### 2.2.1 `TestCaseCode`

```java
public record TestCaseCode(String value) {
    private static final Pattern PATTERN = Pattern.compile("^TC[0-9]{6,12}$");
    // 构造：null / 空白 / 不匹配 → TEST_CASE_CODE_INVALID
}
```

- **不带类型前缀**（与 M08 的 `TaskCode` 同一判断）：测试用例不按类型分（§19 无「用例类型」业务项）
- 格式与库层 `ck_test_case_code_format` **必须逐字一致**（`09-test-plan.md` §3.5 会断言两者一致）
- `TC` 之后**至少 6 位**：`000123`；超过 999999 时自然变 7 位（**不截断、不跳号**）

#### 2.2.2 `TestCaseStatus`

```java
public enum TestCaseStatus {
    DRAFT, ACTIVE, DEPRECATED, ARCHIVED;

    /**
     * 终态集合**只有一个元素**（01-module-design.md §4.6）。
     * DEPRECATED **不是终态** —— 「过时的用例在需求回归时被重新启用」是真实场景。
     */
    private static final Set<TestCaseStatus> TERMINAL = Set.of(ARCHIVED);

    public boolean isTerminal() { return TERMINAL.contains(this); }

    /** 该状态下内容是否可改。 */
    public boolean isEditable() { return this != ARCHIVED; }
}
```

> **`isEditable()` 与 `isTerminal()` 对 `DEPRECATED` 给出不同答案**：
> `DEPRECATED.isTerminal()` = `false`，但**它仍然可编辑**（过时的用例可以被补充说明）。
> **两个方法都不是多余的** —— 它们回答不同的问题（「能不能再流转」vs「能不能改内容」）。
> ⚠️ **但边界是 0 且只有 0**：`ARCHIVED`。**不要**给 `DEPRECATED` 加任何额外限制
> —— 「已过时所以不能改」是**直觉**，而它会让「给一条过时用例补一句为什么过时」变成不可能。

#### 2.2.3 `SuitePath`（**照抄 M07 的 `RequirementPath` / M08 的 `TaskPath`**）

```java
public record SuitePath(String value) {
    // 格式：^/(\d+/)+$   例："/12/45/"（首尾都有斜杠）
    // 末段必须等于自身 id

    /** 0-based：根 = 0。 */
    public int depth() { return (int) value.chars().filter(c -> c == '/').count() - 1; }

    /** 直接子节点的前缀："/12/45/" → "/12/45/%"。 */
    public String descendantPrefix() { return value + "%"; }

    /** 是否包含（或等于）另一个路径 —— 环检测用。 */
    public boolean contains(SuitePath other) { return other.value.startsWith(this.value); }
}
```

**`SuitePath` 的三个必须测的用例**（照抄 M07，`00-scope.md` §5 坑 #2 / #4）：

| 输入 A | 输入 B | 期望 | 为什么 |
|---|---|---|---|
| `/12/45/` | `/12/45/` | `contains` = `true` | 自身 |
| `/12/45/` | `/12/45/67/` | `contains` = `true` | 真子树 |
| `/12/45/` | **`/12/450/`** | **`false`** | **尾斜杠防误命中**。若路径写成 `/12/45`（无尾斜杠），`startsWith` 会把 `/12/450/` 判成子树 —— **静默** |

> **`00-scope.md` §5 坑 #4 的落点**：「构造**兄弟**节点测」。
> 上表第 3 行就是兄弟节点（`45` 与 `450` 的父都是 `12`）。
> **链式测试测不出这个 bug**（`/12/45/67/` 会正常通过）。
>
> ⚠️ **`depth()` 的实现必须与库层的 `depth` 列一致**（0-based，根 = 0）。
> M07 踩过「差 1」的坑（坑 #2）：
> `/12/` 的斜杠数是 2，减 1 = 1 → 但根节点的 path 是 **`/12/`**，
> 它的 depth 应该是 **0**。**上式的 `- 1` 正是修正这一点的**。
> **`09-test-plan.md` §2.2 会断言 `/N/` 的 depth = 0。**

#### 2.2.4 `StepNo`

```java
public record StepNo(int value) {
    // >= 1；由**服务端**按数组顺序重排，不接受客户端传入
}
```

> **为什么由服务端重排**（`01-module-design.md` §4.3）：
> 客户端传 `stepNo` 会出现 `1, 2, 5` 这种**带空洞的序列**，
> 而「步骤序号连续」是用例可读性的一部分，也是「整组替换」这个设计的收益之一。

#### 2.2.5 `VersionNo`

```java
public record VersionNo(int value) {
    // >= 1。用例内递增，从 1 开始
}
```

#### 2.2.6 `Transition`（**M07 最贵的陷阱，必须重写 `equals`/`hashCode`**）

```java
public record Transition(TestCaseStatus from, TestCaseStatus to) {
    // ⚠️ record 的默认 equals/hashCode 已经是按分量比较的，
    //    因此这里**不需要**额外重写 —— 但 M07 的教训是：
    //    **当时的问题不在 record，而在「用枚举做 Map 的 key 时忘了它是引用还是值」**。
    //    本模块的流转表用 `Set<Transition>`，其正确性**依赖 record 的 equals 是值比较**。
    //    落实为一条测试：断言 new Transition(DRAFT, ACTIVE).equals(new Transition(DRAFT, ACTIVE))
}
```

### 2.3 不变式

> **不变式 = 「不满足就必须拒绝写入」的条件。**
> 每一条都要有：① 领域层的校验 ② 库层的约束（能表达的） ③ 一条测试。

| # | 不变式 | 领域层 | 库层 | 说明 |
|---|---|---|---|---|
| 1 | `title` 去空白后非空 | ✅ | ✅ `CHECK (btrim(title) <> '')` | |
| 2 | `title` ≤ 256 字符 | ✅ | ✅ `CHECK (char_length(title) <= 256)` | |
| 3 | `code` 格式 `^TC[0-9]{6,12}$` | ✅ | ✅ `CHECK` | |
| 4 | `code` 租户内唯一 | ⚠️ 靠序列 | ✅ `UNIQUE (tenant_id, code)` | |
| 5 | `status` 取值合法 | ✅ 枚举 | ✅ `CHECK (status IN (...))` | |
| 6 | **`status = ACTIVE` 时至少 1 个步骤** | ✅ **领域服务** | ❌ **库层无法表达**（跨表） | ⚠️ **本模块最重要的一条**，见 §2.4 |
| 7 | **`status = ACTIVE` 时每步有 `expectedResult`** | ✅ | ❌ 跨表 | 同上 |
| 8 | `stepNo` 连续从 1 开始、无空洞 | ✅ **整组替换时重排** | ✅ `UNIQUE (test_case_id, step_no)` | 唯一约束只能防重复，**防不了空洞** → 必须靠重排 |
| 9 | `testSuiteId` 非空时必须是**同测试项目**的套件 | ✅ **领域服务** | ❌ 跨模块（套件在 `test_suite`，但同库可查 —— **见 §2.4 的说明**） | |
| 10 | `requirementId` 非空时**必须与用例同项目** | ✅ **领域服务 + M07 快照** | ❌ | `isRequirementWritable` **不覆盖同项目**，要额外比 `projectId`（§9.1） |
| 11 | `taskId` 非空时**必须与用例同项目** | ✅ **领域服务 + M08 快照** | ❌ | 同上 |
| 12 | **写 `requirementId` / `taskId` 前，目标必须可写** | ✅ **领域服务 + M07/M08 Facade** | ❌ | `01-module-design.md` §4.5（**fail-closed**） |
| 13 | `currentVersionNo >= 0` | ✅ | ✅ `CHECK` | 0 = 还没生成过版本 |
| 14 | `version >= 0` | ✅ | ✅ `CHECK` | 乐观锁 |
| 15 | `ARCHIVED` 时不可再流转 | ✅ 状态机 | ❌ | §3 |
| 16 | `expectedResult` / `precondition` ≤ 20 000 | ✅ | ✅ `CHECK` | |

### 2.4 库层**能**表达但容易被漏掉的两条

#### 2.4.1 不变式 #6 / #7 在库层**无法表达**（跨表）

「`ACTIVE` 的用例至少 1 步」需要查 `test_case_step` 表 ——
**这是跨表的不变式，`CHECK` 做不到**。可行的库层手段是**触发器**，
而**本模块不用触发器**（与 M07/M08 同：触发器把业务规则藏进库层，
使「同一规则只有一个可信实现」变成「一个在代码里、一个在库里」）。

**因此这条不变式的唯一防线是领域服务**，且**必须在状态流转命令里校验**
（`01-module-design.md` §4.6 的流转表：`DRAFT → ACTIVE` 要求「至少 1 个步骤、有预期结果」）。

> ⚠️ **这正是 `ROADMAP.md` §5.2「校验缺位（有规则，但不在服务端）」那一类形态的高危点**：
> 一条**只存在于文档里**的规则 = 一条**不存在的**规则。
> **落点**：`09-test-plan.md` 必须有「**没有步骤的用例不能提交生效**」的集成用例，
> 且断言**具体的错误码**。

#### 2.4.2 不变式 #9 为什么列成「领域服务」而库层做不到

`test_suite_id` 指向的套件**在同一个 `project` schema 里**（同库），
因此**技术上**可以写成 `CHECK (test_suite_id IS NULL OR EXISTS (...))` ——
但 PostgreSQL 的 `CHECK` **不允许子查询**（也不允许引用其它行）。

**可行的替代**：复合外键 `FOREIGN KEY (test_suite_id, test_project_id)
REFERENCES test_suite (id, test_project_id)` ——
**前提是 `test_suite` 上有 `UNIQUE (id, test_project_id)`**。
这是**本模块可以采用的一个库层加固**（M07/M08 的树结构没用它，
因为它们的跨模块同项目校验本来就要调 Facade）。

**本稿的取舍：采用复合外键**。

| 方案 | 取舍 |
|---|---|
| **A（采纳）** 复合外键 | 「套件必须属同测试项目」在**库层**就成立。代价：`test_suite` 要多一个 `UNIQUE (id, test_project_id)`（**冗余但廉价**），且 `test_suite_id` 置空时外键的 `SET NULL` **只置 `test_suite_id`**（复合外键的 `ON DELETE SET NULL` 会把两列都置空 → ⚠️ **因此这里不能用 `SET NULL`**，见下） |
| B 只靠领域服务 | M07/M08 的做法。代价：绕过服务直接写库（如运维脚本）会破坏它 |

> ⚠️ **一处必须写下的冲突（本稿主动暴露）**：
> `01-module-design.md` §4.2 要求 `test_case.test_suite_id` 用 **`ON DELETE SET NULL`**，
> 而**复合外键的 `ON DELETE SET NULL` 会把 `test_suite_id` 与 `test_project_id`
> 两列一起置空** —— 而 `test_project_id` 是 `NOT NULL`，**语句会直接失败**。
>
> **两种解法**：
> 1. **放弃复合外键**，只用单列外键 + 领域服务（回到方案 B）
> 2. **保留复合外键，但把删除套件的动作做成「先 `UPDATE` 置空、再 `DELETE`」**
>    ——即**不用 `ON DELETE SET NULL`**，由应用层显式两步走
>
> **本稿采纳解法 2**，理由：不变式 #9 是**真实会错的**（前端的套件选择器若按名字而非
> 按测试项目过滤，就会出现跨测试项目的套件引用），**库层挡住它的收益高于应用层两步走的成本**。
> 而「删除套件」本来就是**高危 + 二次确认**的动作（`01-module-design.md` §10.2），
> **它本来就在一个显式的事务里**，多一步 `UPDATE` 不增加复杂度。
>
> **落到 `03-database-design.md` §3/§5 与 `09-test-plan.md` §3**：
> 断言「删除套件后其下用例的 `test_suite_id` 为 `null` **且 `test_project_id` 不变**」。

---

## 3. 状态机

### 3.1 流转图

```
             ┌──────────────────┐
             │                  ▼
DRAFT ──────▶ ACTIVE ◀────── DEPRECATED
  │             │                 │
  └─────────────┴─────────────────┴──────▶ ARCHIVED（终态）
```

### 3.2 流转表（**编码与测试的唯一依据**）

| # | from → to | 允许 | 前置条件 | 错误码（若拒绝） |
|---|---|:---:|---|---|
| 1 | `DRAFT` → `ACTIVE` | ✅ | **至少 1 个步骤**，且**每步有 `expectedResult`** | `TEST_CASE_STEPS_REQUIRED` |
| 2 | `DRAFT` → `ARCHIVED` | ✅ | 无 | — |
| 3 | `ACTIVE` → `DEPRECATED` | ✅ | 无 | — |
| 4 | `ACTIVE` → `ARCHIVED` | ✅ | 无 | — |
| 5 | `DEPRECATED` → `ACTIVE` | ✅ | **至少 1 个步骤**（同 #1） | `TEST_CASE_STEPS_REQUIRED` |
| 6 | `DEPRECATED` → `ARCHIVED` | ✅ | 无 | — |
| 7 | `ARCHIVED` → 任何 | ❌ | — | `TEST_CASE_STATUS_TERMINAL` |
| 8 | 自我流转（X → X） | ❌ | — | `TEST_CASE_STATUS_NO_CHANGE` |

**合计 6 条合法流转 + 2 条拒绝规则。**

⚠️ **`DRAFT` → `DEPRECATED` 不在表里** —— **它是非法的**。
理由：`DEPRECATED` 的语义是「**曾经生效过，现在过时了**」。
一条从未生效的草稿**不能被称为「过时」**，它只能是「弃稿」（`DRAFT → ARCHIVED`）。
**这是一条容易随手加上去的流转，但它会让 `DEPRECATED` 的含义失真。**

### 3.3 非法组合（**参数化测试，10 种**）

`4 状态 × 4 状态 = 16` 种组合，减去 6 条合法 = **10 种非法**：

| # | 组合 | 期望错误码 |
|---|---|---|
| 1 | `DRAFT` → `DRAFT` | `TEST_CASE_STATUS_NO_CHANGE` |
| 2 | `DRAFT` → `DEPRECATED` | `TEST_CASE_STATUS_TRANSITION_INVALID` |
| 3 | `ACTIVE` → `DRAFT` | `TEST_CASE_STATUS_TRANSITION_INVALID` |
| 4 | `ACTIVE` → `ACTIVE` | `TEST_CASE_STATUS_NO_CHANGE` |
| 5 | `DEPRECATED` → `DRAFT` | `TEST_CASE_STATUS_TRANSITION_INVALID` |
| 6 | `DEPRECATED` → `DEPRECATED` | `TEST_CASE_STATUS_NO_CHANGE` |
| 7 | `ARCHIVED` → `DRAFT` | `TEST_CASE_STATUS_TERMINAL` |
| 8 | `ARCHIVED` → `ACTIVE` | `TEST_CASE_STATUS_TERMINAL` |
| 9 | `ARCHIVED` → `DEPRECATED` | `TEST_CASE_STATUS_TERMINAL` |
| 10 | `ARCHIVED` → `ARCHIVED` | `TEST_CASE_STATUS_TERMINAL` |

> ⚠️ **第 10 行的判定要写清**：`ARCHIVED → ARCHIVED` 是**「终态」还是「无变化」**？
> **本稿判定：报 `TEST_CASE_STATUS_TERMINAL`**。
> 理由：终态的第一条规则是「**任何流转都不允许**」。若先判「无变化」，
> 那么「对一个已归档用例再点一次归档」会得到「状态未变化」这个**看起来无害**的消息，
> 而它的真实含义是**这个用例已经被封存了**。**消息必须指向真实原因**
> （`00-scope.md` §5 坑 #10：错误消息指向错误的字段/原因）。
> **顺序：先判终态，再判无变化。**

### 3.4 「先校验状态，再产生副作用」的顺序（**照抄 M08 §3.4**）

状态流转命令服务的**七步**（**顺序不可调换**）：

```
① 加载用例（带租户过滤）                    → 不存在 = TEST_CASE_NOT_FOUND
② 【校验】乐观锁 version 匹配                → 不匹配 = TEST_CASE_VERSION_CONFLICT
③ 【校验】目标可写（isTestCaseWritable）      → 不可写 = TEST_CASE_NOT_WRITABLE
   （内部经 M06 判定项目归档）
④ 【校验】状态机：from → to 合法              → 非法 = 见 §3.3
⑤ 【校验】流转的前置条件（#1/#5 要步骤）
⑥ 【副作用】更新状态 + 写变更记录 + 审计
⑦ 【副作用】发布 TestCaseStatusChangedEvent（在持久化之后）
```

**每一步为什么在这里**：

| 步 | 若提到后面 | 后果 |
|---|---|---|
| ② 乐观锁 | 若放到 ④ 之后 | 状态机校验通过后才说「版本不对」—— 用户白填了一遍 |
| ③ 可写 | 若放到 ⑥ 之后 | 中间态已被别的事务看到（且回滚要重做 ④⑤ 的判定） |
| ⑤ 前置条件 | 若与 ④ 合并成一个「能流转吗」 | **`TEST_CASE_STATUS_TRANSITION_INVALID` 与 `TEST_CASE_STEPS_REQUIRED` 是两个不同的用户问题**：「这条线走不通」vs「走之前你得先写步骤」。合并后用户看到的永远是前者（O-41 的形态） |
| ⑦ 事件 | **必须在提交后** | 若在提交前发，订阅方（未来 M19）可能读到还没提交的数据 |

### 3.5 错误码的分工（**易错点，照抄 M08 §3.6**）

| 错误码 | 归属枚举 | 谁看到 | 什么时候 |
|---|---|---|---|
| `TEST_CASE_STATUS_TRANSITION_INVALID` | `TestCaseErrorCode`（`domain`） | **用户** | 状态机不允许这条边 |
| `TEST_CASE_STATUS_NO_CHANGE` | `TestCaseErrorCode` | **用户** | 同状态流转 |
| `TEST_CASE_STATUS_TERMINAL` | `TestCaseErrorCode` | **用户** | 终态流转 |
| `TEST_CASE_STEPS_REQUIRED` | `TestCaseErrorCode` | **用户** | 流转的前提条件不满足 |
| `TEST_CASE_LINK_TARGET_NOT_WRITABLE` | `TestCaseErrorCode` | **用户** | 关联目标不可写（§4.5） |
| `TEST_CASE_LINK_CROSS_PROJECT` | `TestCaseErrorCode` | **用户** | 关联目标不在同项目（§4.5） |
| `TEST_CASE_API_DEPENDENCY_MISSING` | `TestCaseApiErrorCode`（`api`） | **调用方开发者** | 门面参数非法 / 依赖不可用（§7） |

> **分工的理由**（与 M05/M06/M07/M08 逐字同源）：
> `domain` 的错误码 message 是**给用户看的**；`api` 的错误码 message 是**给调用方开发者看的**。
> 二者使用者不同 —— 内部错误码可以随实现调整，**契约上的错误码一旦发布就要保持稳定**。

### 3.6 三个拒绝的**文案必须能解释「为什么」**

| 场景 | ❌ 不要这样写 | ✅ 应该这样写 |
|---|---|---|
| `DRAFT → DEPRECATED` | 「不允许的状态流转」 | 「草稿不能直接标记为已过时（它从未生效过）。可以先激活，或者直接归档」 |
| 无步骤提交 | 「状态流转失败」 | 「提交生效前需要至少 1 个测试步骤，且每一步都要填预期结果」 |
| 终态流转 | 「操作失败」 | 「该用例已归档，归档后不能再改变状态。如需继续使用，请新建一条用例」 |

> **依据**：`00-scope.md` §5 坑 #10 / `ROADMAP.md` §5.2 第 5 条
> ——「**错误消息必须能被『按它去做』**」。上表第 1 行的文案**直接给出了两条出路**，
> 这是 M07 的 O-27 修好之后的写法。

---

## 4. `TestProject` 聚合

### 4.1 属性

| 属性 | 类型 | 可空 | 可变 | 说明 |
|---|---|:---:|---|---|
| `id` | `Long` | 新建时 `null` | 否 | 主键 |
| `tenantId` | `long` | 否 | 否 | |
| `projectId` | `long` | **否** | **否** | 所属 M06 项目。**不可变**（换项目 = 换容器，其下套件与用例全失效） |
| `name` | `String` | 否 | 是 | 1–128 字符。**同一 `projectId` 内唯一** |
| `description` | `String` | 是 | 是 | ≤ 2 000 字符 |
| `status` | `String` | 否 | 是 | `ACTIVE` / `ARCHIVED`（**只有两态**，见 §4.2） |
| `version` | `long` | 否 | 是 | 乐观锁 |
| 审计字段 | | | | |

### 4.2 为什么 `TestProject` 只有两态

`DRAFT` / `DEPRECATED` 对它没有意义：

- **`DRAFT`**：测试项目是**容器**。一个还没准备好的容器里放不放进用例？若放，那「草稿」约束了什么？**没有意义**
- **`DEPRECATED`**：「过时的测试项目」—— 那它就是归档。**两个词一个意思就不要两个状态**

**因此**：`ACTIVE`（可用）/ `ARCHIVED`（只读、从默认列表消失）。
**这是本模块第二处主动收缩**（第一处是 `TestCaseStatus` 的四态）。

### 4.3 归档 `TestProject` 的语义（**必须写清**）

**归档一个测试项目 ⇒ 其下所有套件与用例变为只读**（**但不改变它们的 `status`**）。

> ⚠️ **这是与 `TestCase.status` 不同步的一个刻意设计**：
> 「测试项目归档」是**容器级**的只读，**用例自己的 `status` 保持 `ACTIVE`**
> —— 因为它**仍然是生效的用例**，只是它所属的容器被封存了。
>
> **若把它实现成「批量把用例改成 `ARCHIVED`」**，会有两个后果：
> ① **不可逆** —— 取消归档时无法知道哪些用例原本是 `ARCHIVED`、哪些是被牵连的；
> ② **审计爆炸** —— 一次操作产生 N 条用例审计。
>
> **实现方式**：`isTestCaseWritable` 里查**测试项目**的状态（**一次查询**），
> **不做批量更新**。这与 M08 的「项目归档 → 任务只读」完全同构
> （M08 也不批量改任务状态）。

---

## 5. `TestSuite` 聚合

### 5.1 属性（**照抄 M07 的 `Requirement` 树部分**）

| 属性 | 类型 | 可空 | 可变 | 说明 |
|---|---|:---:|---|---|
| `id` | `Long` | 新建时 `null` | 否 | 主键 |
| `tenantId` | `long` | 否 | 否 | |
| `projectId` | `long` | **否** | **否** | 所属 M06 项目 |
| `testProjectId` | `long` | **否** | **否** | 所属测试项目。**不可变**（与 `TestCase.testProjectId` 同因） |
| `parentId` | `Long` | 是 | 是（经层级策略） | 空 = 根套件 |
| `path` | `SuitePath` | 否 | 是（移动时含子树） | 物化路径 `/12/45/`（**首尾都有斜杠**） |
| `depth` | `int` | 否 | 是 | **0-based，根 = 0** |
| `name` | `String` | 否 | 是 | 1–128 字符。**同一父节点下唯一** |
| `sortOrder` | `int` | 否 | 是 | 同级排序（手工维护，**不做拖拽**，见 §5.3） |
| `version` | `long` | 否 | 是 | 乐观锁 |
| 审计字段 | | | | |

### 5.2 六项层级校验（**照抄 M07 的 `RequirementHierarchyPolicy`**）

| # | 校验 | 说明 |
|---|---|---|
| 1 | 父节点存在且**同租户** | |
| 2 | 父节点**同项目**（M06 项目） | |
| 3 | 父节点**同测试项目** | ⚠️ **M09 新增的一条**（M07/M08 没有「测试项目」这一层） |
| 4 | **不构成环**（`SuitePath.contains`） | 移动到自己的后代下 → 拒绝 |
| 5 | **深度不超上限**（4 层） | 移动时是**子树整体下移**，要算**子树最深节点**的新深度 |
| 6 | **同一父下名称唯一** | ⚠️ **M09 新增的一条**（M07/M08 允许同名；套件同名会让选择器无法区分） |

### 5.3 为什么有 `sortOrder` 但**不做拖拽**

§19 未列「拖拽排序」，但**同级顺序是真实需求**（套件列表按什么排？）。

| 方案 | 取舍 |
|---|---|
| **A（采纳）** `sortOrder` + 上/下移按钮 | 简单、可审计（每次移动是一个命令）、**无并发问题的复杂度**（拖拽要处理「别人同时也在拖」） |
| B 拖拽（前端直接 `PATCH` 一串 order） | 需要「整组重排」接口 + 冲突处理。**§19 未要求** |
| C 按 `name` 排序 | 无法表达「先跑登录再跑下单」这种**业务顺序** |

> **`sortOrder` 的初始值 = 同级最大 + 10**（留间隔，未来插入时不用重排全组）。

### 5.4 移动套件的子树批量更新（**前缀替换 SQL**）

与 M07/M08 逐字同：把子树的 `path` 前缀整体替换，并**同时更新 `depth`**。

```sql
UPDATE project.test_suite
   SET path  = :newPrefix || substring(path FROM :oldPrefixLen + 1),
       depth = depth + :depthDelta,
       version = version + 1
 WHERE tenant_id = :tenantId
   AND path LIKE :oldPrefix || '%'
```

> ⚠️ **`LIKE :oldPrefix || '%'` 里的 `oldPrefix` 必须以 `/` 结尾**
> （即 `SuitePath.value` 本身），否则会误命中兄弟节点（`00-scope.md` §5 坑 #4）。
> **`09-test-plan.md` §3.3 会断言**：移动 `/12/45/` 后 `/12/450/` 的 `path` **不变**。

---

## 6. `TestCaseStep`（内嵌集合，不是聚合）

### 6.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `Long` | 新建时 `null` | 主键（**仍是独立表**，只是不成聚合） |
| `testCaseId` | `long` | 否 | 所属用例 |
| `stepNo` | `StepNo` | 否 | **服务端重排**，从 1 连续 |
| `action` | `String` | 否 | **操作步骤**，1–2 000 字符 |
| `testData` | `String` | 是 | **测试数据**（§19 的「测试步骤」在实践中含输入数据）。≤ 2 000 字符 |
| `expectedResult` | `String` | **否** | **本步的预期结果**，1–2 000 字符。⚠️ **必填**（§2.3 不变式 #7） |

### 6.1.1 编码后与上表的**一处偏差**：领域值对象**没有 `id`**（2026-09-30 登记）

上表把 `id` 列为 `TestCaseStep` 的属性（「主键（**仍是独立表**，只是不成聚合）」）。
**实际落点没有它**：`TestCaseStep` 是一个 **4 分量的 record**
（`stepNo` / `action` / `testData` / `expectedResult`）。

**这不是遗漏，是刻意的**，理由：

| 论点 | 内容 |
|---|---|
| 步骤只接受**整组替换** | 每次保存都是「删旧插新」，数据库会**重新生成**全部 id |
| 因此领域对象上的 id **永远过期** | 调用方拿到的 id 在下一个保存动作之后就不再指向任何一行 |
| 而且**没有任何调用方能使用它** | 没有「按 step id 查 / 改 / 删」的接口（§6.2 的约束 1 刻意不给） |

> **表的 `id` 仍然存在**（它是主键、是 `fk_test_case_step_case` 的锚点、
> 也是 `uk_test_case_step_no` 的载体），**只是不进领域模型**。
> 判据是：**一个字段如果「永远是过期的、且没有调用方」，它就不该出现在领域对象上**——
> 让类型里没有它，比在 Javadoc 里写「请不要使用这个 id」可靠。

⚠️ **同类偏差已在 §10.1 登记过两处**（`TestCaseStepsPolicy` / `TestCaseWritabilityPolicy`
的落点与设计稿的类名不同）。**本模块的惯例是：落点与设计稿不一致时必须登记，
而不是让设计稿与代码各说一套。**

### 6.2 三条约束

| # | 约束 | 为什么 |
|---|---|---|
| 1 | **整组替换**，不接受逐步修改 | §1.1 的判据 + `01-module-design.md` §4.3 |
| 2 | **至少 1 步**（仅当 `status = ACTIVE` 时强制） | `DRAFT` 允许 0 步（还没写完）；`ACTIVE` 不允许（§2.3 #6） |
| 3 | **每步 `expectedResult` 必填** | 没有预期结果的「步骤」是操作说明，不是测试步骤（§2.1.1） |

> ⚠️ **约束 2 的这个「仅当」必须写清楚**：
> 若不加这个前缀，`DRAFT` 的新建用例会**必须立刻带一个步骤**，
> 而真实用法是「先建个空壳记下来，回头补」。
> **「至少 1 步」是 `ACTIVE` 的门槛，不是创建的门槛。**

### 6.3 步骤数与用例的关系（**不冗余计数列**）

**`TestCase` 上不建 `stepCount` 列。** 理由（与 M07/M08 的「派生值不落列」同）：

- 它是**派生值**，落列就要维护一致性（每次步骤替换都要更新）
- 「这条用例有多少步」的查询频率**低于**「读这条用例的步骤」——
  后者本来就要查 `test_case_step` 表
- 列表页若需要展示步数，用 `LEFT JOIN ... GROUP BY` 或**按需查**

> ⚠️ **但本稿承认一处例外**：列表页若**必须**展示步数，
> `GROUP BY` 会拖慢列表查询。**届时的做法是加一个「列表专用」的子查询或物化视图**，
> **而不是在 `test_case` 上加一个需要同步的计数列**。
> 这与 M08 的「实际工时是派生值不落列」（`Nexora_Task/02-domain-model.md` §6.4）同一判断。

---

## 7. `TestCaseVersion` 聚合（**只追加、不可变**）

### 7.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `Long` | 新建时 `null` | 主键 |
| `tenantId` | `long` | 否 | |
| `testCaseId` | `long` | 否 | 所属用例 |
| `versionNo` | `VersionNo` | 否 | **用例内**递增，从 1 开始 |
| `snapshot` | `String`（映射 `jsonb`） | **否** | **用例的完整快照**（含步骤），**JSON 对象** |
| `changeSummary` | `String` | 是 | 变更摘要（如「测试步骤由 5 步改为 7 步」）。≤ 500 字符 |
| `createdAt` / `createdBy` | `Instant` / `String` | 否 / 是 | 审计字段 |

**没有 `updatedAt` / `updatedBy`** —— 与 M07 的 `requirement_change_log` 同：
**用表的形状强制不可变**（没有更新列，就无法表达「这一版被改过」）。

### 7.2 快照的内容（**必须逐字写清范围**）

`snapshot` 是**下面这些字段的 JSON 对象**：

```json
{
  "code": "TC000123",
  "title": "登录失败三次后账号锁定",
  "description": "...",
  "precondition": "已注册账号，且未被锁定",
  "expectedResult": "账号被锁定 30 分钟",
  "status": "ACTIVE",
  "priority": "P1",
  "steps": [
    { "stepNo": 1, "action": "输入错误密码", "testData": "wrong-pwd", "expectedResult": "提示密码错误" },
    { "stepNo": 2, "action": "重复 3 次", "testData": null, "expectedResult": "账号被锁定" }
  ],
  "requirementId": 456,
  "taskId": 789,
  "labelIds": [10, 20]
}
```

**刻意**不含**的字段**：

| 不含 | 为什么 |
|---|---|
| `id` / `tenantId` / `projectId` / `testProjectId` / `testSuiteId` | 这些是**容器与标识**，不是用例内容。且 `testSuiteId` **会变**（套件移动/删除）—— 把它写进快照会让「还原一版」产生一个指向错误套件的用例 |
| `version`（乐观锁） | 它是并发控制，不是内容 |
| `createdAt` / `updatedAt` | 快照自己的 `createdAt` 已经回答了「这一版是什么时候的」 |
| 附件列表 | 附件是**独立聚合**，数量可能多；且它是「资料」不是「内容」 |

> ⚠️ **`labelIds` 进快照、`testSuiteId` 不进** —— 这两者的区别要能说清：
> **标签是「这条用例的内容属性」**（它验的是什么类型的东西），
> **套件是「这条用例在哪个抽屉里」**。前者变更**触发版本**（部分地），后者变更**不触发**。

### 7.3 快照的四条禁令（**照抄 M07 的变更记录禁令**）

**`snapshot` 不得包含**：

1. **用户标识到姓名的映射**（姓名会变，快照里的姓名会与组织模块不一致）
2. **附件内容 / `storage_key` 的可访问 URL**
3. **其它模块的实体全文**（如关联需求的 `title`）—— 只存 `requirementId`
4. **任何"当前时间"派生值**（如「距上次修改 3 天」）

> 理由：**快照要能被「原样还原」，因此它只能含「用例自己的、那一刻的」内容。**
> 含了别的模块的数据，它的"那一刻"就与那些模块的"那一刻"对不上。

### 7.4 版本号的一致性（**一条必须有的校验**）

`TestCase.currentVersionNo` **必须等于** `MAX(test_case_version.version_no)`。

**这是本模块的一处冗余**（可查询推出的值落了个列），**为什么仍要落列**：

- 「取最新版号」是**列表页与详情的必读字段**，每次都 `MAX()` 聚合会让查询变重
- 冗余的代价是**可能不一致** → **必须用一条集成测试＋巡检 SQL 钉住**：
  - `09-test-plan.md`：「生成新版本后，`current_version_no` 等于最新 `version_no`」
  - `03-database-design.md` §11 巡检：断言不存在 `current_version_no <> MAX(version_no)` 的用例

> ⚠️ **只追加的表 + 冗余的计数 = 一处典型的「静默不一致」风险**。
> **本稿明确说：这个冗余是可接受的，但它的守卫测试不是可选的。**

---

## 8. `TestCaseAttachment` 聚合

### 8.1 属性（**照抄 M07 的 `requirement_attachment`**）

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `Long` | 新建时 `null` | 主键 |
| `tenantId` | `long` | 否 | |
| `testCaseId` | `long` | 否 | 所属用例 |
| `fileName` | `String` | 否 | 原文件名，≤ 256 |
| `fileSize` | `Long` | 否 | 字节数，`>= 0` |
| `contentType` | `String` | 是 | MIME 类型，≤ 128 |
| `storageKey` | `String` | 是 | M19 Storage 的键。**上传完成前为空** |
| `uploadStatus` | `String` | 否 | `PENDING` / `READY` / `FAILED` |
| `version` | `long` | 否 | 乐观锁 |
| 审计字段 | | | |

### 8.2 三条安全规则（**M07 已用库层 CHECK 表达，M09 照抄**）

| # | 规则 | 库层表达 |
|---|---|---|
| 1 | `uploadStatus = READY` 时 `storageKey` **必须非空** | `CHECK (upload_status <> 'READY' OR storage_key IS NOT NULL)` |
| 2 | `uploadStatus = FAILED` 时 `storageKey` **必须为空**（失败就没产生文件） | `CHECK (upload_status <> 'FAILED' OR storage_key IS NULL)` |
| 3 | `uploadStatus` 取值合法 | `CHECK (upload_status IN ('PENDING','READY','FAILED'))` |

> **第 1 条为什么重要**：`READY` 但没有 `storageKey` = **一个用户以为存在、实际打不开的附件**。
> 这类缺陷**不会在任何代码路径上报错**，只会在用户点击下载时表现为「文件不存在」。

### 8.3 为什么**没有** `metadata` / `jsonb` 列

与 M07 §5.3 逐字同：附件的元数据（文件名、大小、类型）**已经被结构化列表达**。
再加一个 `metadata` jsonb 会变成「**任何东西都能塞进去**」的通道，
而它的内容**没有契约、没有校验、没有类型**。

---

## 9. 关联关系

### 9.1 关联需求 / 关联任务（**单值可空外键**）

#### 9.1.1 三列的分工

| 列 | 指向 | 跨模块 FK | 可空 |
|---|---|---|:---:|
| `requirement_id` | M07 的 `project.requirement.id` | ❌ **不建** | 是 |
| `task_id` | M08 的 `project.task.id` | ❌ **不建** | 是 |

**为什么跨模块不建 FK**（与 M06/M07/M08 逐字同）：
**外键会把两个模块的迁移耦合在一起** —— M07 删一条需求要等 M09 的约束检查，
而 M09 的迁移要能**独立**应用。**租户隔离靠 `tenant_id` 显式条件，不靠 FK。**

#### 9.1.2 写关联的**五步**（`01-module-design.md` §4.5 的落实）

```
① 加载用例（带租户过滤）                        → 不存在 = TEST_CASE_NOT_FOUND
② 【校验】乐观锁 version 匹配                    → 不匹配 = TEST_CASE_VERSION_CONFLICT
③ 【校验】用例自身可写（isTestCaseWritable）      → 不可写 = TEST_CASE_NOT_WRITABLE
④ 【跨模块】目标可写                            → 见下表的「两个判定」
⑤ 【副作用】更新列 + 变更记录 + 审计 + 事件
```

**第 ④ 步的「两个判定」（**必须是两个独立判断**）：**

| 判定 | 怎么查 | 失败的错误码 |
|---|---|---|
| **目标可写** | `isRequirementWritable(tenantId, id)` / `isTaskWritable(tenantId, id)` | `TEST_CASE_LINK_TARGET_NOT_WRITABLE` |
| **目标同项目** | `findById(tenantId, id).map(Snapshot::projectId)` 与用例的 `projectId` 比较 | `TEST_CASE_LINK_CROSS_PROJECT` |

> ⚠️ **两个判定不能合并**（`01-module-design.md` §4.5 已说，这里再强调）：
> - `isRequirementWritable` **完全不看项目**（它的 Javadoc 说的是「状态 + 项目归档」，
>   而**「项目归档」不等同于「项目不同」**）
> - 一条在**别的项目**里状态健康的 `ACTIVE` 需求，`isRequirementWritable` 会返回 **`true`**
> - **两者合并后，用户会看到「目标不可写」而真实原因是「跨项目」** → O-41 的形态
>
> **两次调用是必要的**（`isXxxWritable` + `findById`），**且不能靠一次 `findById` 的结果自己判可写** ——
> 那等于在 M09 里重新实现「需求/任务可写」的规则（违反硬约束 ②）。
>
> **优化（可选）**：先 `findById` 拿快照（同时得到 `projectId` 与 `status`），
> **若发现跨项目就立即拒绝**（省一次 `isXxxWritable` 调用）；
> **但同项目时仍必须调 `isXxxWritable`**（因为「项目归档」与「状态终态」它才看得到）。
> ⚠️ **不得**用快照的 `status` 自己判「是不是终态」—— `TaskSnapshot.status` 是
> **`String` 且调用方必须处理未知值**（其 Javadoc 明写），
> 而 `isTaskWritable` 的 fail-closed 语义（**依赖不可用时返回 `false`**）
> **是快照的 `status` 字段表达不了的**。

#### 9.1.3 双关联（两列同时非空）

**允许。** 且**不需要额外的约束** —— 两列是「各自独立可选」，不是「二选一」。

**但两者的写入是「同一个命令」还是「两个命令」？**

| 方案 | 取舍 |
|---|---|
| **A（采纳）** 详情接口的 `PATCH` 一次带两列（`null` 表示清空） | 与 M08 的「整体替换关联需求」「整体替换标签」同构。**一次请求、一个事务、一次审计** |
| B 两个独立端点（`PUT /requirement`、`PUT /task`） | 前端要发两次；且「我想同时换掉这两个」时要处理两次请求的部分成功 |

> ⚠️ **A 方案的一个必须写清的语义**：`PATCH` 里**字段缺失**与**字段为 `null`** 必须区分：
> - **字段缺失** → 不改这一列
> - **字段为 `null`** → 清空这一列
>
> 这与 M08 的 `PUT`（整体替换，缺失即清空）**不同** ——
> M08 的关联是**多对多集合**，整体替换是自然的；M09 的关联是**两个可空列**，
> **「我只想改任务关联，不想动需求关联」是常见诉求**。
> **落到 `04-api-contract.md` §8 会逐字写明，`09-test-plan.md` 会测这两个分支。**

### 9.2 标签（**多对多中间表**）

| 属性 | 类型 | 说明 |
|---|---|---|
| `tenantId` | `long` | |
| `testCaseId` | `long` | |
| `labelId` | `long` | M06 的 `project_label.id`（**跨模块不建 FK**） |

**三条规则**（照抄 M08 §9.2）：

1. **整体替换**（`PUT /testcases/{id}/tags`，传完整 `labelIds` 列表）
2. **写时校验**：每个 `labelId` 必须**属于用例的项目**（经 M06 的 `ProjectQueryFacade.labelsOf`）
3. **数量上限 20**（`01-module-design.md` §9）

### 9.3 一个必须写下的取舍：**只存 `labelId`，不存 `code`**

与 M08 §9.3 逐字同：**`code` 会变**（M06 允许改标签的 `code`），
存 `code` 会在改 code 之后产生**静默的悬空引用**。
**展示时用 `labelId` 去 M06 解析 `code`。**

> ⚠️ **代价如实登记**：标签被**删除**后，`test_case_tag` 里的行**会悬空**。
> 处置：**运维巡检 SQL**（`03-database-design.md` §11，照抄 M08 §11.3）
> + **界面降级显示**（引用不存在时显示「标签已删除」）。
> **M09 不订阅 `ProjectLabelChangedEvent`**（`01-module-design.md` §4.7），
> **因此这是唯一的防线** —— 而它是**够的**，因为悬空引用**不影响用例本身的可读性**。

### 9.4 关联形态的总对比（**一张表说清 M07/M08/M09 的差异**）

| 模块 | 关联 | 形态 | 为什么 |
|---|---|---|---|
| M07 需求 | 需求 ↔ 任务 | 数据在 **M08**（`task_requirement_link`） | M08 是「引用方」 |
| M07 需求 | 需求 ↔ 用例 | 数据在 **M09**（`test_case.requirement_id`） | M09 是「引用方」 |
| M08 任务 | 任务 ↔ 需求 | **多对多中间表** | 一个需求拆成多个任务；一个任务偶尔服务多个需求 |
| M08 任务 | 任务 ↔ 用例 | 数据在 **M09** | 同上 |
| **M09 用例** | 用例 ↔ 需求 | **单值可空外键** | 测试用例的粒度是「验一件事」（§1.1） |
| **M09 用例** | 用例 ↔ 任务 | **单值可空外键** | 同上 |
| M09 用例 | 用例 ↔ 标签 | 多对多中间表 | 标签天然是多值 |

> **这张表回答了一个会被反复问到的问题**：「为什么 M08 的需求关联是多对多，
> M09 的就是单值？」——**因为基数不同，而基数是业务事实，不是设计偏好。**

---

## 10. 领域服务

| 服务 | 职责 | 纯函数？ |
|---|---|---|
| `TestCaseStatusPolicy` | §3 的流转表判定 + 前置条件校验 | ✅ 纯（输入 `from` / `to` / `stepCount`，输出「允许/拒绝 + 错误码」） |
| `TestSuiteHierarchyPolicy` | §5.2 的六项层级校验 | ✅ 纯（输入父路径 / 子路径 / 新深度） |
| `TestCaseCodePolicy` | 编码生成（通过仓储的序列） | ❌ 有副作用（写序列） |
| `TestCaseVersionPolicy` | **判断「这次变更是否触发新版本」**（§7 + `01-module-design.md` §4.4 D4b） | ✅ 纯（输入旧快照与新内容，输出「要不要记版本 + 摘要」） |
| `TestCaseLinkPolicy` | §9.1 的同项目校验（**不含**跨模块调用） | ✅ 纯（输入用例 `projectId` 与目标 `projectId`） |
| `TestCaseStepsPolicy` | 步骤列表的规范化（重排 `stepNo`）+ §6.2 的三条约束 | ✅ 纯 |
| `TestCaseWritabilityPolicy` | 聚合「用例可写」的判定（**组合** M06 的项目/测试项目状态 + 用例自身状态） | ❌ 依赖 M06 Facade |

> **`TestCaseVersionPolicy` 是本模块最有价值的纯函数** ——
> 「什么算关键变更」是**最容易写错、也最难在集成测试里覆盖**的规则
> （要构造「改标题」「改步骤」两组场景）。**做成纯函数后可以用参数化单测穷尽**。
> `09-test-plan.md` §2 会给它**一个独立的用例集**。

### 10.1 编码后与上表的**两处偏差**（2026-09-30 登记）

上表是**职责清单**，不是类名清单。编码完成后有两处落点与表中的类名不同，
**两者都是刻意的**，记在这里以免后人以为「漏写了两个类」：

| 表中的名字 | 实际落点 | 为什么 |
|---|---|---|
| `TestCaseStepsPolicy` | **`TestCaseStepList`**（值对象）+ `TestCaseStep.renumber` | 职责是「重排 `stepNo` + 三条约束」。把它做成一个**独立的服务类**会得到两个入口（`TestCaseStepList` 的构造器与服务方法），而「序号连续」是值对象的**不变式**——**不变式应当由构造器保证，而不是由一个「调用方可能忘记调」的方法保证**。若再建一个 `TestCaseStepsPolicy`，它就是同一规则的**第二处实现**（硬约束 ②） |
| `TestCaseWritabilityPolicy` | **`application` 层**（对应 M08 的 `TaskAccessGuard`） | 它**依赖 M06 的 Facade**（要查项目是否归档、测试项目是否归档）。把它放进 `domain` 会让领域层**依赖另一个模块的门面**——而 M08 的同类职责（`TaskAccessGuard`）就在 `application` 层。**判据**：**「组合外部判定」属于应用层，「纯规则」才属于领域层。** |

> ⚠️ **`TestCaseStepsPolicy` 这一条的判据值得单独记下**：
> 一个「只有纯函数」的规则**不等于**「应该做成领域服务」。
> 若这条规则是某个值对象 / 聚合的**不变式**，
> 它就应当**在构造器里**，因为那是唯一「调用方无法绕过」的位置。
> 做成服务会让不变式变成约定——**而约定会被违反，且不报错**。

---

## 11. 仓储接口

| 仓储 | 关键方法 | 备注 |
|---|---|---|
| `TestCaseRepository` | `findById(tenantId, id)` / `save` / `updateWithVersion` / `list(...)` / `countByRequirement` / `countByProject` / `existsByCode` | **不提供 `delete`**（用例无删除，只有归档 —— 与 M07/M08 同） |
| `TestCaseStepRepository` | `replaceAll(testCaseId, steps)` / `findByTestCase` / `countByTestCase` | **`replaceAll` 是唯一写方法**（整组替换） |
| `TestCaseVersionRepository` | `append(version)` / `findLatest(testCaseId)` / `findByTestCase(page)` / `findByVersionNo(testCaseId, no)` | **`append` 是本仓储唯一的写方法**（不可变） |
| `TestSuiteRepository` | `findById` / `save` / `updateWithVersion` / `findSubtree(prefix)` / `updatePathPrefix(...)` / `countCasesInSuite(id)` | `countCasesInSuite` 供删除前的确认提示（§4.2） |
| `TestProjectRepository` | `findById` / `save` / `updateWithVersion` / `listByProject` | |
| `TestCaseAttachmentRepository` | `findById` / `save` / `delete` / `findByTestCase` | 有 `delete`（附件是物理删除或软删，见 `03-database-design.md`） |
| `TestCaseChangeLogRepository` | `append(log)` / `findByTestCase(page)` | **只有追加**（不可变） |
| `TestCaseTagRepository` | `replaceAll(testCaseId, labelIds)` / `findByTestCase` | |
| `TestCaseLinkRepository` | `findById` / `save` / `delete` / `findByTestCase` | 外部链接 |

> **`TestCaseVersionRepository.append` 的签名**里**没有 `update`** ——
> 与 M07 的 `RequirementChangeLogRepository` 同：
> **用接口的形状强制不可变，而不是靠约定**（`01-module-design.md` §1.1）。

---

## 12. 领域事件

### 12.1 发布（10 个）

| # | 事件 | 触发 |
|---|---|---|
| 1 | `TestProjectCreatedEvent` | 新建测试项目 |
| 2 | `TestSuiteCreatedEvent` | 新建套件 |
| 3 | `TestSuiteMovedEvent` | 移动套件（含子树） |
| 4 | `TestCaseCreatedEvent` | 新建用例 |
| 5 | `TestCaseUpdatedEvent` | 更新用例基本信息 |
| 6 | `TestCaseStepsReplacedEvent` | 整体替换步骤 |
| 7 | `TestCaseStatusChangedEvent` | 状态流转 |
| 8 | `TestCaseVersionCreatedEvent` | **生成新版本**（关键变更） |
| 9 | `TestCaseLinkedEvent` | 关联需求 / 任务变更 |
| 10 | `TestCaseAttachmentAddedEvent` | 登记附件元数据 |

> **与 M08 的 13 个相比更少**，因为：本模块没有评论（§19 未列）、
> 没有工时（§19 未列）、只有一个状态机（M08 有两个类型分支）。

### 12.2 订阅（**0 个**）

与 M08 的 D9 同一判断，理由见 `01-module-design.md` §4.7。

> ⚠️ **本行原文写的是「已核实：M07 / M08 的事件契约里都没有承诺 M09 订阅任何事件」
> —— 这句话是错的，已于 2026-09-27 更正。**
>
> 实际核对结果（`06-event-contract.md` §1.1 / §1.2 的完整论证）：
>
> | 上游 | 是否承诺 M09 订阅 | 原文位置 |
> |---|---|---|
> | **M07** | **是，承诺了三次** | `Nexora_Requirement/06-event-contract.md` 第 71 / 227 / 597 行，**最明确的一处在第 615 行**：「建议：……**M09 订阅 `RequirementCompletedEvent`**」 |
> | **M06** | **是**（性质相同） | `Nexora_Project/06-event-contract.md` §3.2 的 ASCII 图「→ M09 测试用例：同上」+ 表格「它是 M07/M08/**M09**『项目归档后内容只读』这条规则的**唯一触发源**」 |
> | M08 | **否** | M08 §4.1 的六行表里**没有 M09**（M08 的转向是正确的：它要求 M09 自己声明，而不是替 M09 决定） |
>
> **为什么会写错**：只查了 M08（M08 确实没承诺），
> **就认为另一份（M07）也是空的**。
> 更正它的成本是**一条 `grep`**：`grep -rn "M09" docs/modules/Nexora_Requirement/`。
>
> **两处承诺的关闭结论**（详见 `06-event-contract.md` §1.1 / §1.2）：
> - **M07 的 `RequirementCompletedEvent`**：**不订阅**。理由：§19 明列不实现测试执行 →
>   M09 **没有「回归测试」这个对象可以触发**；且 M19 会独立订阅该事件。
> - **M06 的 `ProjectArchivedEvent`**：**不订阅**。理由：M09 的「容器归档 ⇒ 内容只读」
>   是**读时判定**（写前查 `isProjectWritable` + 本地测试项目状态），
>   **不是事件驱动的批量更新**——**M06 那条表述的方向反了**（不是 M06 推、M09 收，
>   而是 M09 拉、M06 答）。**这是 M06 的设计错误，不是 M09 的实现选择**
>   （登记为 `06-event-contract.md` 的 P-EVT-1 与 P-EVT-3）。

### 12.3 载荷的**三条**禁令（**照抄 M07 的 `06-event-contract.md` §3.4 并收缩**）

事件的载荷里**不得**包含：

1. **用例正文**（`precondition` / `expectedResult` / **步骤内容**）——
   这些可能含客户数据与**测试账号密码**（`01-module-design.md` §10.4 同一禁令）
2. **`snapshot`（jsonb）的任何内容**
3. **跨模块实体的全文**（如关联需求的 `title`）—— 只带 `requirementId`

**可以带**：`tenantId` / `testCaseId` / `code` / `status`（**`String`**）/
`projectId` / `testProjectId` / `testSuiteId` / 变更字段名清单 / `stepCount` /
`versionNo` / `targetId` / `fileName`（附件的元数据，**唯一一处例外**）。

> ⚠️ **本节原把 `title`（截断）列在「可以带」里，已于 2026-09-30 删除**。
> 它与 `06-event-contract.md` §3.4 直接冲突——后者把 `title` 列入
> **「四个看起来应该带但刻意不带」** 的字段（理由沿用 M08 §3.4：
> 「事件的定位是『通知发生了什么』，不是『传输数据』」），
> 且 §3.1 的载荷清单里**没有** `title`。
>
> **为什么以 `06-event-contract.md` 为准**：该文件是事件的**权威契约**
> （§3.1 逐字列出每个事件的载荷字段），而本节是**原则性说明**。
> 两处给出不同答案时，实现按 §3.1 走。
>
> **这条更正的价值**：一处**「两处文档都提到了同一个字段，但结论相反」**的不一致——
> 若留在这里，实现者读到 §12.3 会以为 `title` 可以带，
> 而读到 §3.4 又以为不能带。**两处都不是错的「措辞」，而是两个不同的决定。**

### 12.4 事件的包与可见性

- 包：`com.nexora.testcase.domain.event`
- **事件类必须是 `public`**（跨模块订阅方要能引用）
- 但**事件类里的字段类型不得是本模块的领域类型**（如 `TestCaseStatus` 枚举）——
  **用 `String`**，理由与 `TaskSnapshot.status` 用 `String` 同：
  「订阅方因为本模块加了一个枚举值而编译失败」是不必要的耦合

---

## 13. 值对象约束汇总

| 值对象 | 约束 | 库层是否表达 |
|---|---|:---:|
| `TestCaseCode` | `^TC[0-9]{6,12}$` | ✅ |
| `TestSuite.name` | 1–128，同父下唯一 | ✅（长度）/ ✅（唯一，需 `parent_id` 参与） |
| `StepNo` | `>= 1` | ✅ |
| `VersionNo` | `>= 1` | ✅ |
| `SuitePath` | `^/(\d+/)+$` | ✅ |
| `TestCase.title` | 1–256 | ✅ |
| `TestCase.precondition` / `expectedResult` / `description` | ≤ 20 000 | ✅ |
| `TestCaseStep.action` / `testData` / `expectedResult` | ≤ 2 000 | ✅ |
| `TestCaseVersion.snapshot` | `jsonb_typeof = 'object'` **且 ≤ 1 MB** | ✅ |
| `TestCaseAttachment.fileSize` | `>= 0` | ✅ |
| `TestCaseAttachment.uploadStatus` | 三取值 | ✅ |
| **`TestCaseStatus` 流转合法性** | 6 合法 / 10 非法 | ❌ **领域服务** |
| **`ACTIVE` 至少 1 步** | 跨表 | ❌ **领域服务**（§2.4.1） |
| **关联目标可写 / 同项目** | 跨模块 | ❌ **领域服务 + Facade**（§9.1.2） |

---

## 14. 待评审确认（本稿新增的判断；`01-module-design.md` §14 的 P1–P10 不重复）

| # | 判断 | 依据强度 | 若判反的代价 |
|---|---|---|---|
| **D25** | `TestCase.expectedResult`（用例级）与 `TestCaseStep.expectedResult`（步骤级）**并存** | 中高（§19 把「测试步骤」与「预期结果」列成两项，但没说预期结果是哪一级的） | 若只保留一级，是**删除一列**（向后兼容） |
| **D26** | `DRAFT → DEPRECATED` **非法** | 中（§3.2 的语义论证） | 加上它是**向后兼容**的 |
| **D27** | `ARCHIVED → ARCHIVED` 报 **`TEST_CASE_STATUS_TERMINAL`** 而非 `NO_CHANGE` | 中高（§3.3 第 10 行的论证） | 改错误码，**低代价** |
| **D28** | `TestCase.currentVersionNo` **落列**（冗余于 `MAX(version_no)`） | 中（性能 vs 一致性的取舍） | 若不定列，改成每次聚合查询 |
| **D29** | **采用复合外键** `(test_suite_id, test_project_id)`，且删除套件**由应用层两步走**（不用 `ON DELETE SET NULL`） | 中（§2.4.2 的冲突说明） | 若放弃，回落成 M07/M08 的单列外键 + 领域服务 |
| **D30** | 关联的 `PATCH` **区分「字段缺失」与「字段为 `null`」** | 中高（§9.1.3 的论证） | 若统一成「缺失即清空」，会误清空另一列 |
| **D31** | `TestCaseStep.testData` **独立一列**（而非塞进 `action`） | 中（§19 的「测试步骤」在实践中含输入数据） | 若不需要，是**删除一列** |
| **D32** | `TestSuite` 有 `sortOrder` 但**不做拖拽** | 中高（§5.3 的取舍表） | 加拖拽是**新增功能**，不改数据模型 |
| **D33** | `TestCase` 上**不建** `stepCount` 列 | 高（派生值不落列，M07/M08 同） | 若必须落，要加同步 + 巡检 |
| **D34** | `TestProject` **只有两态**（`ACTIVE` / `ARCHIVED`） | 中高（§4.2 的论证） | 加状态是向后兼容的 |
| **D35** | 归档 `TestProject` **不批量改用例状态** | 中高（§4.3 的论证） | 若批量改，**不可逆**（取消归档时无法还原） |
| **D36** | `TestCaseVersion` 的 `snapshot` **不含** `testSuiteId` / `id` / 附件 | 中高（§7.2 的论证） | 若含，会有「还原出指向错误套件的用例」 |
