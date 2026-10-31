# Nexora_Task 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）、
> §15（M05 的高危操作清单）、§56（数据隔离策略）、§57（Secrets）
> 同层：`02-domain-model.md`（领域服务与状态机）、`03-database-design.md`（索引与约束）、
> `04-api-contract.md`（错误码与降级）、`05-permission-matrix.md`（§12 测试清单）、
> `06-event-contract.md`（事件）、`07-ui-pages.md`（前端）
> 上游：`Nexora_Requirement/09-test-plan.md`（**格式基准**）、
> `docs/modules/Nexora_Task/00-scope.md` §5（**10 条必须避免的坑 —— 本文件的 §7 逐条落实**）
> 状态：设计稿。**这是验收的依据**（00-scope §六）

---

## 1. 测试分层

| 层 | 工具 | 覆盖什么 | 本模块的规模预估 |
|---|---|---|---|
| **单元** | JUnit 5 + AssertJ（无 Spring 容器） | 领域服务、值对象、策略、状态机 | ~95 个用例 |
| **集成** | `AbstractIntegrationTest`（`@SpringBootTest` + Testcontainers PostgreSQL，`@Tag("integration")`）+ MockMvc | 仓储、SQL 条件、库层约束、并发、事务、API、降级 | ~110 个用例 |
| **架构** | ArchUnit（`@Tag("architecture")`）+ `ApplicationModules.verify()` | 模块边界、分层、注解完整性 | ~18 条规则 |
| **E2E** | **当前无框架**（见 §5） | 核心流程 | **本阶段收缩为「登记在案」**（决策 **D135**，见 §5.2） |

**CI 门禁顺序**（§50）：Lint → Compile → Unit Test → Architecture Test → Integration Test → Frontend Test → **E2E Smoke** → Build。
**任一失败禁止合并。**

> **门禁的可执行事实（`.github/workflows/ci.yml`，已核对，与 M07 的 §1 同源）**：
> `Lint`（Checkstyle + ESLint + Prettier）→ `Compile` → `Unit Test`（`-DexcludedGroups=integration`）→
> `Architecture Test`（`-Dgroups=architecture`）→ `Integration Test`（`-Dgroups=integration`，Testcontainers）→
> `Frontend Test`（Vitest + typecheck）→ `Build`。
>
> **两处必须写进 M08 测试类的事实**：
> 1. **标签决定 CI 是否跑你的测试**：单元测试类**不得**打 `integration` 标签；
>    集成测试类必须继承 `AbstractIntegrationTest`（它带 `@Tag("integration")`，且 `@Tag` 会被子类继承）；
>    架构测试类必须打 `@Tag("architecture")`。**打错标签 = 测试在 CI 里被静默跳过**。
> 2. **`E2E Smoke` 目前是占位 job**：`e2e-smoke` 的 `if` 是
>    `github.event_name == 'workflow_dispatch'`，**不在 `needs` 链上** →
>    §50 的门禁链**当前缺最后一环**（平台级缺口，不是 M08 的，§5.2）。

### 1.1 本模块的测试重点与其它模块不同

| 模块 | 测试重心 | 为什么 |
|---|---|---|
| M05 Audit | 不可变性与不丢 | 审计表只增不改 |
| M06 Project | 数据范围 → SQL 条件的翻译 | 翻译错了就是越权 |
| M07 Requirement | 状态机穷举 + 层级与环检测 | 非法组合有 48 种 |
| **M08 Task** | **① 状态机的穷举**（7 个状态 → 49 种组合，**合法 11 条 / 非法 38 条**）；**② 「先校验状态、再产生副作用」的顺序**；**③ 层级与环检测**（照抄 M07，但多了「跨类型允许、跨项目禁止」）；**④ `allowedActions` 与后端判定的**一致性**（O-25 的核心）；**⑤ 关联需求 / 标签的**跨模块校验**（M07 未做过的「写前校验别的模块的可写性」）；**⑥ 工时的数值与日期约束**（`(0,24]` + 不晚于今天） | ① 7 个状态共 **49 种有序组合**，非法 **38 种**——**「跳步能生效」是 M05 已经踩过的坑**；② 顺序错了会「先改了数据再报错」；③ 层级的尾斜杠误判会**拒绝合法移动**；④ **O-25 的根因就是前端与后端判定不一致**，M08 必须用测试锁住「后端放行 ⇒ `allowedActions` 里有它」；⑤ 「校验别的模块的可写性」是本模块新引入的跨模块模式，它的 fail-closed 方向必须被测试锁住；⑥ 工时的两个约束**一个在库层、一个在应用层**（`03-database-design.md` §5.3），两边都要测 |

> **一句话**：M05 的测试重点是「数据不丢」，M06 是「数据不越界」，
> M07 是「状态不越界、层级不成环」，**M08 是「状态不越界 + 跨模块校验的方向正确 + 前后端判定一致」**。

### 1.2 与 `05-permission-matrix.md` §12.1 的关系（**不重复**）

`05-permission-matrix.md` §12.1 已定义 **26 条**权限相关的自动化测试，§12.2 定义 **8 条**手工验证。
**本文档不重复这 26 条**，只做两件事：

| 本文档做什么 | 在哪 |
|---|---|
| 把 26 条**按测试层归位**（哪几条是架构测试、哪几条是集成测试），并给出**用例编号** | §3.10 / §4.2 的「来源」列 |
| 补充 26 条**之外**的测试（状态机、层级、跨模块校验、编码、协作痕迹、并发、查询计划、降级、前端） | §2 / §3 / §5 |

> **纪律**：两份清单若出现不一致，**以 `05-permission-matrix.md` §12.1 为准**
> （它是权限矩阵的验收标准）。本文档的编号是**执行顺序的编号**，不是新的真相来源。

---

## 2. 单元测试（用例 1–95）

### 2.1 `TaskStatusPolicy`（**本模块最核心的用例集**，用例 1–42）

**为什么这是最核心的**：状态机是本模块**唯一一个组合问题**——
7 个状态共 **49 种有序组合**（7 × 7，含自环），其中**合法 11 条、非法 38 条**，
而 `02-domain-model.md` §3.4 明确要求「**先校验状态，再产生副作用**」。
**状态机的正确性无法靠 code review 保证**——只能靠穷举。

> **一个必须先算清的账**：`02-domain-model.md` §3.2 的流转表是 **11 行**，
> 且**每一行就是一条边**（第 5–7 行与第 11 行是分开的，`cancel` 是一个动作但走 4 条边）。
> 因此 **11 行 = 11 条边**，非法组合 = 49 − 11 = **38 种**。
> **这与 M07 不同**：M07 的表是「11 行但第 11 行是一个 `from` 集合」，展开后 16 条边。
> **不要把 M07 的算法照搬到 M08** —— 本稿的表已经是展开形态。

#### 2.1.1 合法边（11 条，逐条一个用例）

| # | from | to | 动作 | `taskType` | 断言 |
|---|---|---|---|---|---|
| 1 | `TODO` | `IN_PROGRESS` | `start` | 任意 | 允许；**不改任何时间戳** |
| 2 | `IN_PROGRESS` | `REVIEW` | `submit-review` | 任意 | 允许；不改任何时间戳 |
| 3 | `REVIEW` | `DONE` | `complete` | 任意 | 允许；返回的 `ChangeSet` 含 `completedAt` |
| 4 | `REVIEW` | `IN_PROGRESS` | `request-changes` | 任意 | 允许；**要求 `reason` 非空** |
| 5 | `TODO` | `CANCELLED` | `cancel` | 任意 | 允许；写 `cancelledAt` + `cancelledReason` |
| 6 | `IN_PROGRESS` | `CANCELLED` | `cancel` | 任意 | 同上 |
| 7 | `REVIEW` | `CANCELLED` | `cancel` | 任意 | 同上 |
| 8 | `DONE` | `VERIFIED` | `verify` | **`BUG`** | 允许；写 `verifiedAt` + `verifiedByEmployeeId` |
| 9 | `DONE` | `REOPENED` | `reopen` | **`BUG`** | 允许；**清空 `completedAt`**；写 `reopenedAt` + `reopenReason` |
| 10 | `REOPENED` | `IN_PROGRESS` | `start` | **`BUG`** | 允许；**保留 `reopenedAt`**（历史事实） |
| 11 | `REOPENED` | `CANCELLED` | `cancel` | **`BUG`** | 允许；写 `cancelledAt` + `cancelledReason` |

> **两个容易被误实现的不对称**：
> - **`REVIEW → CANCELLED` 是合法的，但 `DONE → CANCELLED` 是非法的**（用例 21）；
> - **`DONE` 对 `BUG` 不是终态**（可以 `verify` / `reopen`），但对非 Bug 是终态。

#### 2.1.2 非法组合（参数化测试，38 种，用例 12–19）

按**源状态**分组。每个源状态的「非法目标集合」= 7 个状态 − 该状态的合法目标（**含自环**）：

| # | 源状态 | 合法目标数 | 非法目标（逐一断言） | 非法数 |
|---|---|---|---|---|
| 12 | `TODO` | 2（`IN_PROGRESS`/`CANCELLED`） | **`DONE`（跳步）**、`TODO`(自环)、`REVIEW`、`REOPENED`、`VERIFIED` | **5** |
| 13 | `IN_PROGRESS` | 2（`REVIEW`/`CANCELLED`） | **`DONE`（跳步）**、`TODO`、`IN_PROGRESS`(自环)、`REOPENED`、`VERIFIED` | **5** |
| 14 | `REVIEW` | 3（`DONE`/`IN_PROGRESS`/`CANCELLED`） | `TODO`、`REVIEW`(自环)、`REOPENED`、`VERIFIED` | **4** |
| 15 | `DONE` | 2（`VERIFIED`/`REOPENED`，**仅 Bug**） | `TODO`、`IN_PROGRESS`、`REVIEW`、`DONE`(自环)、**`CANCELLED`** | **5** |
| 16 | `CANCELLED` | **0（终态）** | **全部 7 个**（含自环） | **7** |
| 17 | `REOPENED` | 2（`IN_PROGRESS`/`CANCELLED`，**仅 Bug**） | `TODO`、`REVIEW`、`DONE`、`REOPENED`(自环)、`VERIFIED` | **5** |
| 18 | `VERIFIED` | **0（终态）** | **全部 7 个**（含自环） | **7** |
| | | | **合计** | **38** |

#### 2.1.3 四条必须单独命名断言的边界（用例 19–22）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 19 | `TODO → DONE`（跳步） | 任务 `status = TODO`，`taskType = TASK` | 调 `complete` | **拒绝**，`TASK_STATUS_TRANSITION_INVALID`。这是最常见的跳步 |
| 20 | `TODO → REVIEW`（跳步） | 同上 | 调 `submit-review` | **拒绝** |
| 21 | `DONE → CANCELLED` | 任务 `status = DONE` | 调 `cancel` | **拒绝**。**对照用例 7（`REVIEW → CANCELLED` 允许）**——两者不对称，必须成对断言 |
| 22 | **非 Bug 的 `DONE → VERIFIED`** | 任务 `status = DONE`，`taskType = TASK` | 调 `verify` | **拒绝**，错误码是 **`TASK_VERIFY_ONLY_FOR_BUG`**（**不是** `TASK_STATUS_TRANSITION_INVALID`）—— `02-domain-model.md` §3.6 |

#### 2.1.4 `isTerminal()` 的全局一致性（用例 23–26）

| # | 用例 | 断言 |
|---|---|---|
| 23 | `TaskStatus.isTerminal()` 对 `DONE` / `CANCELLED` / `VERIFIED` 为 `true` | 逐条断言 |
| 24 | 对 `TODO` / `IN_PROGRESS` / `REVIEW` / `REOPENED` 为 `false` | 逐条断言 |
| 25 | **`isTerminal()` 不接收 `taskType` 参数** | 反射断言方法签名只有一个 `this` —— 防止有人「为了 Bug 特殊化」而加参数 |
| 26 | **终态集合与 `03-database-design.md` 的 `idx_task_due` 的 `WHERE` 一致** | 断言 `NOT IN ('DONE','CANCELLED','VERIFIED')` 恰好是「非终态集合」的补 |

#### 2.1.5 `Transition` 的 `equals` / `hashCode`（**M07 最贵的陷阱**，用例 27–30）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 27 | `new Transition(TODO, DONE).equals(new Transition(TODO, DONE))` | — | — | **`true`** |
| 28 | `new Transition(TODO, DONE).equals(new Transition(DONE, TODO))` | — | — | **`false`**（方向敏感） |
| 29 | `Set.of(new Transition(TODO, DONE)).contains(new Transition(TODO, DONE))` | — | — | **`true`**。**★ 这是最关键的一条**：`record` 的默认 `equals` 若被误改（例如加了字段但没改 `equals`），这条会变 `false`，而**表现是「拒绝所有状态流转」** |
| 30 | `hashCode` 对 `(TODO, DONE)` 两次调用相同 | — | — | **相同** |

#### 2.1.6 状态机与类型的交叉（用例 31–34）

| # | 用例 | 断言 |
|---|---|---|
| 31 | `allowedTargets(TODO, TASK)` 与 `allowedTargets(TODO, BUG)` **相同** | 类型只影响 `DONE` 的出边 |
| 32 | `allowedTargets(DONE, BUG)` = `{VERIFIED, REOPENED}` | — |
| 33 | `allowedTargets(DONE, TASK)` = **空集** | 非 Bug 的 `DONE` 是终态 |
| 34 | `allowedTargets(VERIFIED, BUG)` = **空集** | `VERIFIED` 是终态 |

#### 2.1.7 额外前置条件（用例 35–42）

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 35 | `cancel` 缺 `reason` | — | `TASK_REASON_REQUIRED` |
| 36 | `reopen` 缺 `reason` | — | `TASK_REASON_REQUIRED` |
| 37 | `request-changes` 缺 `reason` | — | `TASK_REASON_REQUIRED` |
| 38 | `complete` **带了** `reason` | — | **拒绝**（不接受该字段；防止「把理由塞进不该有的动作」） |
| 39 | `cancel` 的 `reason` 全是空白 | — | `TASK_REASON_REQUIRED`（去空白后为空） |
| 40 | `verify` 时 `verifiedBy == assignee` | `requireDistinctVerifier = true` | `TASK_VERIFY_SAME_AS_ASSIGNEE` |
| 41 | `verify` 时 `verifiedBy == assignee`，但**配置关闭** | `requireDistinctVerifier = false` | **允许**（配置生效） |
| 42 | **治理者** `verify` 且 `verifiedBy == assignee` | 治理者 | **仍然拒绝**（四眼不豁免，`01-module-design.md` §4.4.4） |

### 2.2 `TaskPath`（用例 43–52）

| # | 用例 | 输入 | 断言 |
|---|---|---|---|
| 43 | 格式校验：`/12/45/` | — | 合法 |
| 44 | 格式校验：`/12/45`（**无尾斜杠**） | — | **非法**（`TASK_PATH_INVALID`） |
| 45 | 格式校验：`12/45/`（**无首斜杠**） | — | 非法 |
| 46 | 格式校验：`/0/` | — | **合法**（两步插入的中间态，`03-database-design.md` §3.5） |
| 47 | 格式校验：`//` | — | 非法 |
| 48 | **`depth()` 0-based**：`/12/` → `depth() == 0` | — | **0**（根 = 0） |
| 49 | **`depth()` 0-based**：`/12/45/` → `depth() == 1` | — | **1** |
| 50 | **`depth()` 0-based**：`/12/45/67/` → `depth() == 2` | — | **2** |
| 51 | **尾斜杠防误命中**：`new TaskPath("/12/45/").contains(new TaskPath("/12/450/"))` | — | **`false`**。**★ 这是 00-scope §5 坑 #4 的核心断言** |
| 52 | 自身：`/12/45/` contains `/12/45/` | — | **`true`** |

> **用例 51 的关键**：`/12/45/` 与 `/12/450/` 是**兄弟节点**（父都是 `/12/`）。
> 若 `path` 写成 `/12/45`（无尾斜杠），`startsWith` 会把 `/12/450/` 判成子树——
> **而这是静默的**（不是报错，是「移动时多改了一棵树」）。
> **链式测试（`/12/45/` vs `/12/45/67/`）测不出这个 bug**（`01-module-design.md` §2.2.4 的说明）。

### 2.3 `TaskHierarchyPolicy`（用例 53–66）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 53 | 父任务不存在 | `parentId = 99999` | 校验 | `TASK_PARENT_NOT_FOUND` |
| 54 | 父任务不可见 | 父在不可见项目 | 校验 | `TASK_PARENT_NOT_FOUND`（**不是** 403） |
| 55 | **父任务不同项目** | 父在项目 B，子在项目 A | 校验 | `TASK_PARENT_CROSS_PROJECT` |
| 56 | 父任务 = 自身 | `parentId = id` | 校验 | `TASK_PARENT_SELF` |
| 57 | **产生环（直接）** | A 是 B 的父，把 A 的父设为 B | 校验 | `TASK_PARENT_CYCLE` |
| 58 | **产生环（间接）** | A→B→C，把 A 的父设为 C | 校验 | `TASK_PARENT_CYCLE` |
| 59 | 移到根 | `parentId = null` | 校验 | 允许（`depth = 0`） |
| 60 | 深度超限（子） | 移到 `depth = 2` 的节点下 | 校验 | `TASK_DEPTH_EXCEEDED` |
| 61 | **深度超限（含子树）** | 待移动的子树自身有 1 层，目标父 `depth = 2` | 校验 | `TASK_DEPTH_EXCEEDED`（**子树也要算**） |
| 62 | 深度刚好到上限 | 目标父 `depth = 1`，子树 1 层 | 校验 | **允许**（`depth` 最多到 2） |
| 63 | **跨类型父子允许** | 父 `TASK`，子 `BUG` | 校验 | **允许**（`02-domain-model.md` §4.5 D5a） |
| 64 | 兄弟节点的前缀不误判 | 已有 `/12/45/`，移动另一个到 `/12/` | 校验 | 允许，且**不影响** `/12/45/` 下的节点 |
| 65 | 移动后 `depth` 增量的计算 | 从 `depth=0` 移到 `depth=1` 的父下 | 校验 | 增量 = `+1`（含整棵子树） |
| 66 | 目标父是自身的后代 | A 的子树里有 B，把 A 移到 B 下 | 校验 | `TASK_PARENT_CYCLE` |

### 2.4 `TaskCodePolicy`（用例 67–70）

| # | 用例 | 输入 | 断言 |
|---|---|---|---|
| 67 | 生成 1 | `nextSeq = 1` | `TASK000001`（6 位零填充） |
| 68 | 生成 123456 | `nextSeq = 123456` | `TASK123456` |
| 69 | 生成 1000000（超 6 位） | `nextSeq = 1000000` | `TASK1000000`（**7 位，不截断**，`03-database-design.md` 的 `ck_task_code_format` 允许 `{6,12}`） |
| 70 | 生成的编码匹配 `ck_task_code_format` | — | 正则 `^TASK[0-9]{6,12}$` **通过** |

**落点**：`TaskCodePolicyTest`（2026-10-30 补，7 个方法）。⚠️ 此前 `TaskCodePolicy`
**零测试引用**（全仓 `grep -rln TaskCodePolicy backend/modules/Nexora_Task/src` 只命中 main），
这 4 条一直是「文档写了、代码没测」。除 67–70 外另补 3 条本表未列但同源的风险点：

| 补 | 用例 | 断言 | 为什么值得测 |
|---|---|---|---|
| 70b | 超过 12 位（`1000000000000`） | 抛 `NexoraException`，错误码 `TASK_CODE_INVALID` | 上限是**显式失败**而非静默截断；截断会让两个不同序号生成同一编码，唯一约束到插入时才炸 |
| 70c | 租户标识原样透传给序号端口 | 端口收到的 `tenantId == 42` | 串号**不违反任何约束**（编码允许跨租户重复），只表现为「A 租户的编号出现在 B 租户」 |
| 70d | 序号端口为空 | 构造即 `NullPointerException` | 不留到运行期 NPE |

**变异验证**（生产代码 `TaskCodePolicy` 无净改动，逐次定向回改）：

| 变异 | 打红的用例 |
|---|---|
| `SEQUENCE_WIDTH 6 → 5` + `nextTaskSeq(tenantId) → nextTaskSeq(tenantId + 1)` | 67、70c、70（3 红） |
| 仅保留 `.substring(0, 6)`（宽度已回改 6） | 69、70b（2 红）—— 截断把 13 位序号也「合法化」，静默吞掉上限拒绝 |
| 宽度 5 + `.substring(0, 6)` 同时存在 | 5 红（67/70/70c 抛 `StringIndexOutOfBounds`，69/70b 断言失败） |

### 2.5 `TaskType` / `TaskStatus` 枚举（用例 71–78）

| # | 用例 | 断言 |
|---|---|---|
| 71 | `TaskType.isIssue()` 对 `BUG`/`INCIDENT`/`IMPROVEMENT`/`TECHNICAL_DEBT` 为 `true` | 逐条 |
| 72 | `TaskType.isIssue()` 对 `TASK` 为 `false` | — |
| 73 | `TaskType.supportsVerification()` 只对 `BUG` 为 `true` | **`INCIDENT` 为 `false`**（决策 D25） |
| 74 | `TaskType` 的取值集合 == 库层 `ck_task_type` 的 `IN` 列表 | **逐字比对**（读迁移文件解析，或断言字符串集合相等） |
| 75 | `TaskStatus` 的取值集合 == 库层 `ck_task_status` 的 `IN` 列表 | 同上 |
| 76 | `UploadStatus` 的取值集合 == `ck_task_attachment_status` 的 `IN` 列表 | 同上 |
| 77 | `ChangeType` 的取值集合 == `ck_task_change_log_type` 的 `IN` 列表 | 同上 |
| 78 | `AsRole` 的取值集合 == `ck_task_change_log_as_role` 的 `IN` 列表 | 同上（含 `GOVERNOR`） |

> **用例 74–78 是「枚举 ↔ 库层 CHECK 一一对应」的断言**。
> **这是 00-scope §5 坑 #5 在 M08 的落点之一**（见 §7 坑 #5 的完整说明）。

**落点**：`TaskEnumConsistencyTest`（15 项），2026-10-30 补。

**74–78 的实现方式**：**读迁移文件解析**，不是抄一份常量。
用 `getResourceAsStream("/db/migration/task/V800…")` 读原文，按约束名截出
`IN (...)`（截到下一个 `CONSTRAINT` 为止，避免吃进后面的约束），提取 `'XXX'`
与 `Enum#name()` 集合比对。**抄副本只能测「枚举 == 我抄的那份」，迁移改了副本没改照样全绿。**

**只比集合不比顺序**：`IN (...)` 是集合语义，`('BUG','TASK')` 与 `('TASK','BUG')` 等价。

**为什么这条守卫值钱**：给枚举加值忘了改 SQL → 编译通过、单测全绿，
直到**第一次真实插入**才被 `ck_task_type` 拒绝，而那是 500 不是 400。

**变异验证**（三处同时打坏，各打各的）：

| 变异 | 打红 |
|---|---|
| `V800` 的 `ck_task_type` 去掉 `'INCIDENT'` | 74（集合不符） |
| `TaskType.isIssue()` 改成 `this != BUG` | 71（BUG 判成非 Issue）、72（TASK 判成 Issue） |
| `TaskType.supportsVerification()` 改成 `this == BUG \|\| this == INCIDENT` | 73（INCIDENT）、73b（恰好一个） |

共 **5 红**；恢复后 `git status` 对 `src/main` 零差异（V800 字节级还原，否则 Flyway 会报 checksum mismatch）。


### 2.6 `WorkHours` / `EstimatedHours`（用例 79–86）

| # | 用例 | 输入 | 断言 |
|---|---|---|---|
| 79 | `WorkHours(0)` | — | 拒绝（`> 0`） |
| 80 | `WorkHours(0.01)` | — | 允许 |
| 81 | `WorkHours(24)` | — | 允许（**边界含**） |
| 82 | `WorkHours(24.01)` | — | 拒绝 |
| 83 | `WorkHours(-1)` | — | 拒绝 |
| 84 | `EstimatedHours(0)` | — | 允许 |
| 85 | `EstimatedHours(10000)` | — | 允许（**边界含**） |
| 86 | `EstimatedHours(10000.01)` | — | 拒绝 |

**落点**：`WorkHoursTest`（18 项）、`EstimatedHoursTest`（19 项），2026-10-30 补。
此前两个值对象**零测试引用**（`grep -rl WorkHours\|EstimatedHours .../src/test` 无结果）。

除 79–86 外，两个类各补 4 组本表未列但同源的风险点：

| 补 | 用例 | 为什么值得测 |
|---|---|---|
| 79b | 归一在**校验之前**：`0.004` 归零后被拒、`24.004` 归一后等于上限被接受、`24.005` 归一后超限被拒 | 顺序反过来（先校验再归一）这三条结论全变；且「先校验原始值」会让 `0.004` 溜进库、被 `ck_task_work_log_hours` 拒绝 → 500 |
| 79c | 精度按 `HALF_UP`：`1.005 → 1.01`、`1.009 → 1.01` | 写成 `RoundingMode.DOWN` 会与库层 `numeric(5,2)` 的舍入不一致，同一笔工时在领域层与库层读到两个值 |
| 84b | `EstimatedHours` 的下限是**闭**区间（`0` 合法） | `0` = 「不需要工作量」，`null` = 「未填写」；把 `0` 也拒掉会让用户无法表达前者 |
| 84c | `EstimatedHours(-0.004)` 归一成 `0.00` 后**被接受**（记录现状） | 归一在校验之前的副作用；落库是 `0.00` 不产生脏数据，故不改实现，只钉住行为防止「顺手调换顺序」被当成重构 |

**变异验证**（生产代码无净改动，逐次定向回改）：

| 变异 | 打红的用例 |
|---|---|
| `WorkHours`：`<= 0` → `< 0` 且 `> MAX` → `>= MAX`（开闭反转） | 4 红：`0` 被放行、`24` 被拒、`0.004` 放行、`24.004` 被拒 |
| `WorkHours`：`HALF_UP` → `DOWN` | 3 红：`1.005`/`1.009` 少进位、`24.005` 因此绕过上限 |
| `EstimatedHours`：`MIN < 0` → `<= 0` | 3 红：`0` 被误拒，连带「零是合法值」「极小负值归零」 |

### 2.6.1 ⚠️ 用例 85 暴露的真缺陷：`10000` 存不进库（已修，V803）

**85 通过只证明领域层放行，它不知道列宽。** 原 `V800` 把列写成 `numeric(6,2)`
（整数部分 4 位，最大 9999.99），而 `ck_task_estimated_hours` 与 `EstimatedHours`
都允许 **10000**：

```text
select 10000::numeric(6,2);
ERROR:  numeric field overflow
DETAIL:  A field with precision 6, scale 2 must round to an absolute value less than 10^4.
```

于是 `POST /api/v1/tasks` 带 `estimatedHours: 10000` 的表现是
**领域层通过 → 插入时溢出 → 500**（不是 400，也不是「值不合法」）。

**修复**：新增 `V803__task_estimated_hours_precision.sql` 加宽为 `numeric(7,2)`
（容量 99999.99，业务边界仍由 CHECK 的 `<= 10000` 决定）。**不改 CHECK、不改领域层上限**——
理由见 `03-database-design.md` §1.3。`V800` 保持原样（迁移不可改）。

**回归守卫（两条，成对）**：

| 用例 | 钉住什么 |
|---|---|
| `TaskPersistenceIntegrationTest#预估工时上限可落库` | 库层存得进、读回 `10000`、标度仍 2 位 |
| `TaskApiIntegrationTest#预估工时上限可通过接口写入` | 用户看到的是 **201** 而不是 500 |

**变异验证**：把 `nexora_test` 的列临时改回 `numeric(6,2)` → 两条同时红
（API 那条报「创建任务失败：状态=500」），改回 `numeric(7,2)` 后转绿。

**同类问题全仓扫描结论**：仓库里只有 4 处 `numeric` 列 ——
M03 的 `estimated_hours`（已修）与 `hours numeric(5,2)`（CHECK `<= 24`，够用）、
M11 的 `cpu_usage_pct numeric(5,2)`（CHECK `BETWEEN 0 AND 100`，需 3 位，够用）与
`load1/5/15 numeric(8,2)`（无上界约束）、M12 的 `numeric(20,4)`（16 位整数）。
**只有 M03 这一处是「约束允许的值超出列容量」**。

### 2.7 `TaskLinkPolicy`（用例 87–92）

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 87 | 关联需求不存在 | — | `TASK_REQUIREMENT_NOT_FOUND` |
| 88 | 需求与任务**不同项目** | — | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 89 | 需求的 `projectId` 为 `null`（M07 草稿） | — | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 90 | 需求**不可写** | `isRequirementWritable` 返回 `false` | `TASK_REQUIREMENT_READ_ONLY` |
| 91 | 关联数超上限 | 传 21 个 id（上限 20） | `TASK_REQUIREMENT_LIMIT_EXCEEDED` |
| 92 | 标签不属于该项目 | — | `TASK_LABEL_NOT_IN_PROJECT` |

### 2.8 `TaskWorkLogPolicy`（用例 93–95）

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 93 | `workDate` 是**明天** | — | `TASK_WORK_LOG_DATE_IN_FUTURE` |
| 94 | `workDate` 是**今天** | — | 允许（**边界含**） |
| 95 | `employeeId` 不是本租户在职员工 | — | `TASK_ASSIGNEE_NOT_FOUND` |

**落点**：`TaskWorkLogPolicyTest`（14 项），2026-10-30 补。此前该类只作为**协作者**
出现在 `TaskWorkLogEmployeeLookupTest` 里（`new TaskWorkLogPolicy(new BigDecimal("24"))`），
自身零直接测试。

**为什么这三条只能在领域层测**：「日期不能晚于今天」**没有库层兜底** ——
CHECK 里写 `CURRENT_DATE` 会变成非 IMMUTABLE 表达式，`pg_dump` 恢复时失败
（`03-database-design.md` §5.3 Q10）。**本类就是唯一防线**，漏了就是脏数据进库且无人报错。
`today` 由调用方传入（纯函数）正是为了让「明天/今天/昨天」可确定性断言、不跨零点偶发失败。

除 93–95 外另补 5 组：

| 补 | 用例 | 为什么值得测 |
|---|---|---|
| 93b | 后天、明年同样被拒 | 防止实现写成「只判 +1 天」 |
| 94b | 昨天允许 | 补录是正常需求；写成「必须等于今天」会误伤 |
| 95b | 在职允许 | 与 95 成对，否则取反也全绿 |
| 96b | **配置上限真的生效**：策略 8 小时 → 工时 9 被拒、8 放行 | 若 `requireValid` 忘了读 `maxHoursPerEntry`（直接和常量 24 比），这条才会红 |
| 96c | 构造期拒绝越界配置（`0`/负/`24.01`/`30`） | 配 0 等于「任何工时都不合法」；配 30 与库层 CHECK 脱钩，失败推迟到插入时变成 500 |

**变异验证**（三处同时打坏，共 5 红）：

| 变异 | 打红 |
|---|---|
| `workDate.isAfter(today)` → `!workDate.isBefore(today)` | `今天允许`、`上限闭边界`、`配置上限生效`（后两条用「今天」做日期，被日期错误抢先） |
| `compareTo(maxHoursPerEntry)` → `compareTo(DEFAULT_MAX_HOURS_PER_ENTRY)`（忽略配置） | `配置上限生效` |
| `if (!employeeActive)` → `if (employeeActive)` | `不在职被拒`、`在职允许` |

⚠️ 第一条的**连带污染**值得记住：所有用 `TODAY` 的用例都会一起红，
看起来像「配置上限没生效」，实际是日期判断错了 —— 读失败信息要读到错误码，不能只看用例名。

---

## 3. 集成测试（用例 96–205）

**全部继承 `AbstractIntegrationTest`**（`@SpringBootTest` + `@ActiveProfiles("integration")` +
`@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`），
用 MockMvc + **真实登录态**（M03 的会话）+ **真实租户头**。

### 3.1 编码序列的并发不重号（用例 96–98）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 96 | 单线程连续创建 10 个 | — | 串行创建 | 编码为 `TASK000001` … `TASK000010`，**连续无跳号** |
| 97 | **并发创建 20 个** | — | 20 个线程同时创建 | **20 个编码互不相同**；且 `max(seq) - min(seq) + 1 == 20`（**不跳号**） |
| 98 | 创建失败后回滚，序号也回滚 | 在事务内创建后抛异常 | — | `task_seq.next_seq` **未前进**（`ON CONFLICT ... RETURNING` 在同一事务内回滚，M07 的 D48） |

### 3.2 库层约束（用例 99–112）

| # | 用例 | 违反的约束 | 断言 |
|---|---|---|---|
| 99 | `tenant_id = 0` | `ck_task_tenant_positive` | 插入失败 |
| 100 | `project_id = 0` | `ck_task_project_positive` | 插入失败 |
| 101 | `title = '   '` | `ck_task_title_not_blank` | 插入失败 |
| 102 | `code = 'TASK1'`（不足 6 位） | `ck_task_code_format` | 插入失败 |
| 103 | `task_type = 'FEATURE'` | `ck_task_type` | 插入失败 |
| 104 | `status = 'OPEN'` | `ck_task_status` | 插入失败 |
| 105 | `path = '/12/45'`（无尾斜杠） | `ck_task_path_format` | 插入失败 |
| 106 | `parent_id = 5` 但 `depth = 0` | `ck_task_depth_parent` | 插入失败 |
| 107 | `parent_id = NULL` 但 `depth = 1` | `ck_task_depth_parent` | 插入失败 |
| 108 | `depth = 3` | `ck_task_depth_range` | 插入失败 |
| 109 | `status = 'CANCELLED'` 但 `cancelled_at = NULL` | `ck_task_cancelled_consistency` | 插入失败 |
| 110 | `status = 'CANCELLED'` 有 `cancelled_at` 但 `cancelled_reason = NULL` | `ck_task_cancelled_reason` | 插入失败 |
| 111 | `status = 'DONE'` 但 `completed_at = NULL` | `ck_task_completed_consistency` | 插入失败 |
| 112 | `status = 'VERIFIED'` 但 `verified_at = NULL` | `ck_task_verified_consistency` | 插入失败 |

**★ 两条 M08 特有的库层约束（用例 113–116）**：

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 113 | **`task_type = 'TASK'` + `status = 'VERIFIED'`** | — | **插入失败**（`ck_task_verified_only_for_bug`）。`02-domain-model.md` §2.4 第 1 条 |
| 114 | **`task_type = 'INCIDENT'` + `status = 'REOPENED'`** | — | **插入失败**（同一约束）。**`INCIDENT` 不支持验证链路**（决策 D25） |
| 115 | `task_type = 'BUG'` + `status = 'VERIFIED'` | 有 `verified_at` + `verified_by_employee_id` | **成功**（约束不误伤） |
| 116 | `status = 'REOPENED'` 但 `reopen_reason = NULL` | — | 插入失败（`ck_task_reopened_consistency`） |

**★ `reopened_at` 的单向蕴含（用例 117–118）**：

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 117 | `status = 'IN_PROGRESS'` 但 `reopened_at` **非空**（`REOPENED → IN_PROGRESS` 之后的合法状态） | `reopened_at` 保留 | **成功**（**单向蕴含**不误伤历史事实，`03-database-design.md` §3.1 的说明） |
| 118 | `status = 'CANCELLED'` + `reopened_at` 非空 + `cancelled_at` 非空 + 理由齐全 | 从 `REOPENED` 取消 | **成功** |

### 3.3 树与索引（用例 119–130）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 119 | **两步插入后 `path` 末段 = `id`** | — | 创建根任务后回读 | `path == '/' + id + '/'`。**★ `03-database-design.md` §3.5 的不变式只能靠两步插入保证** |
| 120 | **根任务的 `depth = 0`** | — | 创建根任务后回读 | `depth == 0`。**★ 00-scope §5 坑 #2** |
| 121 | **子任务的 `depth = 1`** | 在根下建子 | 回读 | `depth == 1` |
| 122 | **孙任务的 `depth = 2`** | 在子下建孙 | 回读 | `depth == 2` |
| 123 | **孙任务的 `path`** | 同上 | 回读 | `/<root>/<child>/<grandchild>/` |
| 124 | **子树查询能查到子树** | 建 1 根 + 2 子 + 1 孙 | `GET .../tasks/tree?rootTaskId=<root>` | 返回 **4 个节点**。**★ 00-scope §5 坑 #3（方向写反会静默空集）** |
| 125 | **兄弟节点不误命中** | 建 `/1/45/` 与 `/1/450/` | 查 `/1/45/` 的子树 | **只返回 `/1/45/` 那棵**，不含 `/1/450/`。**★ 00-scope §5 坑 #4** |
| 126 | **EXPLAIN 断言 1：子树查询走索引** | 建 1000 个任务 | `EXPLAIN ANALYZE ... WHERE path LIKE '/1/%'` | `Bitmap Index Scan on idx_task_path`（**不是 `Seq Scan`**）。实现说明见下 |
| 127 | **EXPLAIN 断言 2：任务池走 `idx_task_tenant_status`** | 同上 | `EXPLAIN ANALYZE ... WHERE tenant_id=? AND status=? ORDER BY updated_at DESC` | `Index Scan using idx_task_tenant_status`（**不是** `idx_task_project`） |
| 128 | **EXPLAIN 断言 3：项目内列表不排序** | 同上 | `EXPLAIN ANALYZE ... WHERE tenant_id=? AND project_id=? AND status=? ORDER BY updated_at DESC` | **没有 `Sort` 节点** |
| 129 | 移动后**子树批量更新** | 建 3 层树 | 移动中层节点到另一根 | 整棵子树的 `path` 前缀已替换、`depth` 已增量更新 |
| 130 | 移动后**兄弟不受影响** | 建两个兄弟子树 | 移动其中一个 | 另一个的 `path` **完全不变** |

> **EXPLAIN 断言的实现说明**（用例 126–128）：测试数据量小（< 1000 行）时
> PostgreSQL 可能选择 `Seq Scan`。**两条可行的做法**：
> ① 插入足够多的行（≥ 1000）后 `ANALYZE`；
> ② 在测试事务里 `SET LOCAL enable_seqscan = off`，然后断言计划里出现目标索引名。
> **本稿建议 ②**（快且稳定），但**必须同时断言「索引名正确」**——
> 只断言「不是 Seq Scan」无法发现「用错了索引」（用例 127 就是为了区分
> `idx_task_tenant_status` 与 `idx_task_project`）。

### 3.4 **四类必测集成测试**（用例 131–150，**00-scope §5 的要求**）

> 这四类是本文件被明确要求的：**「写入可查」「跨租户隔离」「敏感值不外泄」「状态机跳步被拒」**。

#### 3.4.1 第一类：**写入可查**（用例 131–137）

**目的**：写接口返回 2xx **不等于**数据真的落库了。
「写入可查」= 「**写 → 用独立的读请求（新事务）读回来 → 断言内容一致**」。

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 131 | 创建任务后立刻 `GET` 详情 | `POST /tasks` → `GET /tasks/{taskId}` | 标题/类型/优先级/截止/预估工时**逐字段一致** |
| 132 | `PATCH` 后立刻 `GET` | 改标题 → `GET` | 新标题；`version` **+1** |
| 133 | 状态流转后立刻 `GET` | `start` → `GET` | `status = IN_PROGRESS`；`version` +1 |
| 134 | **登记工时后立刻 `GET` 列表** | `POST /work-logs` → `GET /work-logs` | 新记录在列表里；`totalHours` **含新值** |
| 135 | **整体替换关联后立刻 `GET`** | `PUT /requirements` → `GET /requirements` | 关联集合 == 请求体；且详情里的 `actualHours` / `labelIds` 也一致 |
| 136 | **添加评论后立刻 `GET` 列表** | `POST /comments` → `GET /comments` | 新评论在列表里；`total` +1 |
| 137 | **登记附件后立刻 `GET` 列表** | `POST /attachments` → `GET /attachments` | 新附件在列表里；`fileName` / `fileSize` / `storageKey` 一致 |

> **★ 用例 134–137 覆盖「从属资源的写入可查」**——
> 它们各有独立的表，写入路径与主表不同（`03-database-design.md` §4/§5）。

#### 3.4.2 第二类：**跨租户隔离**（用例 138–143）

**目的**：A 租户的数据，B 租户**查不到、改不了、也删不掉**。

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 138 | 跨租户读详情 | 租户 1 建任务；租户 2 登录 | `GET /tasks/{taskId}`（带 `X-Tenant-Id: 2`） | **404** `TASK_NOT_FOUND` |
| 139 | 跨租户改任务 | 同上 | `PATCH /tasks/{taskId}`（租户 2） | **404** |
| 140 | 跨租户状态流转 | 同上 | `POST /tasks/{taskId}/start`（租户 2） | **404** |
| 141 | 跨租户查评论 / 附件 / 工时 | 同上 | 三个 `GET` | **404**（**不是空列表**——空列表会泄露「这个 id 存在」） |
| 142 | 跨租户的任务池不互相污染 | 租户 1 有 3 个任务，租户 2 有 5 个 | 各自的 `GET /tasks` | 各看到自己的（`total` 分别是 3 / 5） |
| 143 | **同 `code` 在不同租户下可共存** | 租户 1 与租户 2 都创建第一个任务 | 两次 `POST` | **都成功**，两个任务的 `code` 都是 `TASK000001`（`uk_task_code` 是 `(tenant_id, code)`） |

> **★ 用例 141 的「404 而不是空列表」很关键**：
> 返回空列表等于告诉攻击者「这个 id 存在，只是你没权限」——
> 而 `04-api-contract.md` §2.3 的设计是「`TASK_NOT_FOUND` 同时表示不存在与不可见」。
> **子资源的接口必须遵守同一条**。

#### 3.4.3 第三类：**敏感值不外泄**（用例 144–148）

**目的**：库层有内容禁令的字段（`02-domain-model.md` §7.3、`01-module-design.md` §10.4）
**不得**出现在不该出现的地方。

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 144 | **`storageKey` 不出现在变更记录里** | 创建带附件的任务 → 改标题 → 查变更记录 | 所有 `oldValue` / `newValue` **不含** `storageKey` 的值 |
| 145 | **任务描述正文不出现在变更记录里** | 建任务（描述 5000 字）→ 改描述 → 查变更记录 | `oldValue` / `newValue` **不含**描述正文（长度 ≤ 512 且不等于描述） |
| 146 | **评论正文不出现在变更记录里** | 加评论 → 查变更记录 | 不含评论内容 |
| 147 | **`cancelledReason` / `reopenReason` 不出现在事件载荷里** | 取消任务（带理由）→ 捕获 `TaskCancelledEvent` | 事件的 `toString()` **不含**理由文本（`06-event-contract.md` §3.4 禁令 1） |
| 148 | **`TaskCommentAddedEvent` 不含评论正文** | 加评论（正文含特殊标记）→ 捕获事件 | 事件字段里**没有**该标记 |

> **★ 用例 147–148 的实现方式**：用 `@MockitoBean` 替换 `ApplicationEventPublisher`
> （或用一个测试用的 `@ApplicationModuleListener` 捕获事件），
> 然后断言 `event.toString()` / 各字段**不含**敏感文本。
> **这是「事件载荷禁令」唯一可自动化的验证方式**。

#### 3.4.4 第四类：**状态机跳步被拒**（用例 149–156）

**目的**：不只是「返回 4xx」，而是「**数据未被修改**」。

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 149 | `TODO → DONE`（跳步） | `status = TODO`，`version = 0` | `POST /complete` | **409** `TASK_STATUS_TRANSITION_INVALID`；**且回读 `status` 仍为 `TODO`、`version` 仍为 `0`** |
| 150 | `TODO → REVIEW`（跳步） | 同上 | `POST /submit-review` | 409；**数据未变** |
| 151 | `IN_PROGRESS → DONE`（跳步） | `status = IN_PROGRESS` | `POST /complete` | 409；**数据未变** |
| 152 | `CANCELLED → *`（终态） | `status = CANCELLED` | `POST /start` | 409；**数据未变** |
| 153 | `VERIFIED → *`（终态） | Bug `status = VERIFIED` | `POST /reopen` | 409；**数据未变** |
| 154 | 非 Bug 的 `DONE → VERIFIED` | `taskType = TASK`，`status = DONE` | `POST /verify` | 409 `TASK_VERIFY_ONLY_FOR_BUG`；**数据未变** |
| 155 | **跳步被拒后 `task_change_log` 无新行** | 记录变更记录条数 | 跳步请求 | 条数**不变**（**这是「先校验状态、再产生副作用」的直接验证**） |
| 156 | **跳步被拒后无事件发布** | 捕获事件 | 跳步请求 | **零个事件** |

> **★ 用例 149–156 的核心是「回读数据未变」**。
> **只断言「返回 409」是不够的**——`02-domain-model.md` §3.4 的 8 步顺序若被写反
> （先改数据再校验），接口仍会返回 409，但**数据已经脏了**。
> **用例 155（变更记录条数不变）是最强的断言**：变更记录是「副作用」的直接痕迹。

### 3.5 **持久化层：含特殊类型列的写入**（用例 157–172，**明确要求**）

> **00-scope §5 坑 #5 的完整落点。**
> **M08 没有 jsonb / 数组 / `inet` 列**（`03-database-design.md` §2.4），
> 因此本节的落点是 **枚举列 + 数值列 + 日期/时间列**，以及**「故意写错类型」的负例**。

#### 3.5.1 枚举列的写入（用例 157–162）

| # | 用例 | 列 | 步骤 | 断言 |
|---|---|---|---|---|
| 157 | 写入 `task_type = 'BUG'` | `varchar(16)` + CHECK | 创建 Bug | 成功；回读 `task_type == 'BUG'` |
| 158 | 写入 `task_type = 'TECHNICAL_DEBT'`（**最长的取值，14 字符**） | 同上 | 创建 | 成功；**回读一致**（验证 `varchar(16)` 够用） |
| 159 | 写入 `status = 'IN_PROGRESS'` | 同上 | 流转 | 成功；回读一致 |
| 160 | 写入 `priority`（M04 字典的 code） | `varchar(32)` | 创建 | 成功；回读一致 |
| 161 | 写入 `upload_status = 'READY'` | 附件表 | 登记附件 | 成功；回读一致 |
| 162 | 写入 `as_role = 'GOVERNOR'` | 变更记录表 | 治理者操作 | 成功；回读一致 |

#### 3.5.2 数值列的精度往返（用例 163–166）

| # | 用例 | 列 | 步骤 | 断言 |
|---|---|---|---|---|
| 163 | `estimated_hours = 8.5` | `numeric(7,2)` | 创建 | 回读 **`8.5`**（`BigDecimal`，`compareTo == 0`） |
| 164 | `estimated_hours = 0.01`（最小正数） | 同上 | 创建 | 回读 `0.01`（**不丢精度**） |
| 165 | `hours = 3.75` | `numeric(5,2)` | 登记工时 | 回读 `3.75` |
| 166 | **`hours` 的求和精度** | 同上 | 登记 `0.1` + `0.2` | `totalHours` 的 `BigDecimal.compareTo(new BigDecimal("0.3")) == 0`（**不是 `double` 的 0.30000000000000004**） |

> **★ 用例 166 是「为什么用 `BigDecimal` 而不是 `double`」的验证**。
> `02-domain-model.md` §2.2.5 与 `04-api-contract.md` §13.3 都要求 `BigDecimal`。

#### 3.5.3 日期与时间列的写入（用例 167–170）

| # | 用例 | 列 | 步骤 | 断言 |
|---|---|---|---|---|
| 167 | `due_date = '2026-09-30'` | `date` | 创建 | 回读 ISO 字符串 `"2026-09-30"`（**无时区偏移**） |
| 168 | `work_date = '2026-09-23'` | `date` | 登记工时 | 回读 `"2026-09-23"` |
| 169 | `completed_at`（`timestamptz`） | 同上 | 完成 | 回读 ISO-8601 **带 `Z`**（UTC） |
| 170 | 四个时间戳的**时区一致性** | `timestamptz` | 完成 → 重新打开 | `reopened_at > completed_at`（**同一时区基准**） |

#### 3.5.4 **故意写错类型**的负例（用例 171–172）

> **这是坑 #5 的**本质**：Java 类型与列类型不匹配时，写入会失败或静默出错。**

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 171 | **绕过仓储，直接用 JDBC 往 `estimated_hours` 写一个非数值字符串** | `UPDATE project.task SET estimated_hours = 'abc' WHERE id = ?` | PostgreSQL **抛异常**（`invalid input syntax for type numeric`）。**证明库层不是「静默接受」** |
| 172 | **绕过仓储，往 `path` 写一个不符合格式的值** | `UPDATE ... SET path = 'abc'` | PostgreSQL **抛异常**（违反 `ck_task_path_format`）。**证明「库层是兜底」** |

> **★ 用例 171–172 的意义**：M08 没有 jsonb 列，因此**不能**照抄 M04/M06/M07 的
> 「jsonb 用 varchar 写 → PG 拒绝」的测试。**但同一族问题（类型不匹配）必须被覆盖**——
> 上面两条用**更贴近 M08 的列**（`numeric` 与 `varchar` + CHECK）覆盖了同一类风险。
>
> **★ 如果将来有人给 M08 加了 jsonb 列**，必须**同时**加：
> ① 实体上显式指定 `JsonbStringTypeHandler`（M04/M06/M07 各有副本，其 Javadoc 有完整的错误消息原文）；
> ② 一条「jsonb 往返」的集成测试（M07 的 `RequirementPersistenceIntegrationTest.jsonb往返` 是现成模板）。

### 3.6 「先校验状态、再产生副作用」的顺序（用例 173–178）

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 173 | 乐观锁冲突时**不改数据** | 两个请求带同一个 `version` | 并发 `PATCH` | 一个成功一个 409；**成功的那个数据正确，失败的那个数据未变** |
| 174 | 项目归档后写操作**不改数据** | 项目已归档 | `POST /start` | 409 `TASK_PROJECT_ARCHIVED`；**回读 `status` 未变、`version` 未变** |
| 175 | 层级校验失败**不改数据** | 目标是自身的后代 | `PUT /parent` | 409 `TASK_PARENT_CYCLE`；**回读 `path` / `depth` 未变** |
| 176 | 四眼失败**不改数据** | `verifiedBy == assignee` | `POST /verify` | 409；**回读 `status` 仍为 `DONE`、`verified_at` 仍为 `NULL`** |
| 177 | 关联校验失败**不改数据** | 传一个不可写的需求 | `PUT /requirements` | 409；**回读关联集合未变**（**整体替换必须是原子的**） |
| 178 | 二次确认缺失**不改数据** | 不带 `confirmed` | `POST /cancel` | 428；**回读 `status` 未变** |

### 3.7 跨模块校验的方向（用例 179–186）

> **M08 引入了 M07 没有的模式：「写前校验**别的模块**的可写性」。**
> **fail-closed 的方向必须被测试锁住。**

| # | 用例 | 前置 | 步骤 | 断言 |
|---|---|---|---|---|
| 179 | `isRequirementWritable` 返回 `false` → 拒绝写关联 | mock M07 返回 `false` | `PUT /requirements` | 409 `TASK_REQUIREMENT_READ_ONLY` |
| 180 | **M07 不可用（抛异常）→ 写关联拒绝（fail-closed）** | mock M07 抛异常 | `PUT /requirements` | **失败**（**不是「放行」**）。`02-domain-model.md` §9.1 第 5 条 |
| 181 | **M06 不可用 → 写任务拒绝** | mock M06 抛异常 | `POST /tasks` | 失败（fail-closed） |
| 182 | **M06 不可用 → 任务池返回空列表 + 降级**（**不是全部**） | mock `visibleProjects` 抛异常 | `GET /tasks` | `items == []` **且** `degradations` 含 `dependency: "project"`。**★ 若返回全部 = 越权** |
| 183 | M06 的 `labelsOf` 抛异常 → 详情降级 | mock | `GET /tasks/{taskId}` | `labels == []` + `degradations`；**但接口本身 200** |
| 184 | M06 的 `cyclesOf` 抛异常 → 看板降级 | mock | `GET .../board` | `cycle == null` + `degradations`；接口 200 |
| 185 | M07 抛异常 → 关联需求区块降级 | mock | `GET /tasks/{taskId}/requirements` | `items == []` + `degradations`；接口 200 |
| 186 | M04 的字典抛异常 → 优先级区块降级 | mock | `GET /tasks/{taskId}` | 优先级为空 + `degradations` |

> **★ 用例 182 是本节最重要的一条**：
> 「M06 不可用时返回空列表而不是全部」是 `04-api-contract.md` §1.7 第 1 条的核心。
> **反过来的话，一次跨模块故障会让每个租户看到别人的任务** —— 这不是降级，是越权。

### 3.8 `VisibleProjects` 的两个边界（用例 187–190）

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 187 | `unrestricted = true` + `projectIds = []` | 数据范围 `ALL` | 任务池返回**全部任务**（不加 `project_id` 条件） |
| 188 | **`unrestricted = false` + `projectIds = []`** | 数据范围 `SELF` 且**无任何可见项目** | 任务池返回 **`items == []`**。**★ 若返回全部 = 越权**（`05-permission-matrix.md` §7.3） |
| 189 | `unrestricted = false` + `truncated = true` | 可见项目被截断 | `items` 只含 `projectIds` 里的；**且 `degradations` 含截断提示** |
| 190 | `projectIds` 有 3 个，其中 1 个已归档 | — | 读接口仍返回该项目的任务（**归档只影响写**） |

### 3.9 事件（用例 191–196）

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 191 | 创建任务发 1 个 `TaskCreatedEvent` | 捕获事件 | 事件数 == 1；载荷含 `tenantId` / `taskId` / `projectId` / `taskType` / `code` |
| 192 | **`REVIEW → DONE` 发 2 个事件** | 捕获 | `TaskStatusChangedEvent` + `TaskCompletedEvent`。**★ 断言数量与种类**（`06-event-contract.md` §3.2.2） |
| 193 | **`PATCH` 但内容不变 → 发 0 个事件** | 捕获 | **零个** `TaskUpdatedEvent`（`06-event-contract.md` §5.1） |
| 194 | **整体替换关联但内容不变 → 发 0 个事件** | 捕获 | 零个 `TaskRequirementLinkedEvent` |
| 195 | 移动层级（3 个节点）**只发 1 个事件** | 捕获 | `TaskMovedEvent` 的 `affectedCount == 3` |
| 196 | **全部 13 个事件都带 `tenantId` 与 `occurredAt`** | 逐个触发 | 反射断言两个字段存在且非空（`06-event-contract.md` §3.6 后果 1：异步线程里 `TenantContext` 为空） |

### 3.10 权限（用例 197–205，**来源：`05-permission-matrix.md` §12.1 的 #16–#26**）

| # | 用例 | 来源 | 断言 |
|---|---|---|---|
| 197 | 无 `task:view` 时任务池 403 | §12.1 #16 | — |
| 198 | 无 `task:create` 时创建 403 | §12.1 #17 | — |
| 199 | `TENANT_MEMBER` 能读（200）、不能创建（403） | §12.1 #18 | — |
| 200 | `TENANT_MEMBER` 不能评论（403） | §12.1 #19 | — |
| 201 | 非项目成员（项目可见）能读（200） | §12.1 #20 | — |
| 202 | 非项目成员（项目可见）不能写（403） | §12.1 #21 | — |
| 203 | **治理者能写，详情返回 `governor: true`** | §12.1 #22 | **O-25 的核心** |
| 204 | **治理者的 `allowedActions` 非空** | §12.1 #23 | **O-25 的正面验证** |
| 205 | 归档项目下所有写返回 409 `TASK_PROJECT_ARCHIVED` | §12.1 #26 | — |

> **`05-permission-matrix.md` §12.1 的 #24 / #25（四眼原则）已在用例 40–42 / 176 覆盖**，
> 不重复编号。

---

## 4. 架构测试（用例 206–223）

**全部打 `@Tag("architecture")`。**

| # | 用例 | 来源 | 断言 |
|---|---|---|---|
| 206 | `ApplicationModules.verify()` 通过 | — | 模块依赖无环、无违规 |
| 207 | M08 **不依赖** M09 / M10–M23 | — | ArchUnit：`com.nexora.task..` 不依赖这些包 |
| 208 | 其它模块**只**依赖 `com.nexora.task.api` 与 `com.nexora.task.domain.event` | — | ArchUnit 规则 |
| 209 | `com.nexora.task.api` 标 `@NamedInterface("api")` | — | 注解存在 |
| 210 | `com.nexora.task.domain.event` 标 `@NamedInterface("events")` | — | 注解存在 |
| 211 | `domain` 层**不依赖** `adapter` / `infrastructure` | — | 分层规则 |
| 212 | `domain` 层**不依赖** Spring 的 Web 类型 | — | 无 `org.springframework.web..` |
| 213 | **M08 不依赖 M06 / M07 的 `domain` / `application` / `adapter` / `infrastructure`** | — | 只能依赖它们的 `api` 与 `domain.event` |
| 214 | **M08 不直接调用 M03 的 `IamQueryFacade.resolveDataScope`** | `05-permission-matrix.md` §1.1 | ArchUnit：`com.nexora.task..` 不引用 `IamQueryFacade`（**M08 的可见性完全走 M06**） |
| 215 | **每个 `@RequestMapping` 方法都有 `@RequiresPermission`** | §12.1 #11 | **无遗漏** |
| 216 | 注解值都在 15 个权限点里 | §12.1 #12 | **无拼写错误** |
| 217 | 注解的**数量分布**与 `05-permission-matrix.md` §5.2 一致 | §12.1 #13 | `task:view` 用 **13** 次等（⚠️ 2026-10-27 更正：原写 15，与 §5.2 的**全量对照表**（= 13）及代码实测（= 13）都不符；§5.2 是权威） |
| 218 | `task:verify` 没被误用成 `task:update` | §12.1 #14 | 断言 `verify` 端点上的注解值 |
| 219 | `GET /projects/{projectId}/issues` **有** `task:view` | §12.1 #15 | 防止易错点 1 |
| 220 | **路径参数名不在缩写黑名单里** | `04-api-contract.md` §1.10 | 扫描 `@PathVariable`，断言名字 ∉ `{tid,pid,cid,aid,wid,rid}` |
| 221 | **`TaskChangeLogRepository` 没有 `update` / `delete` 方法** | `02-domain-model.md` §11 | 反射断言方法名集合 |
| 222 | **`TaskQueryFacade` 没有写方法** | `06-event-contract.md` §7.2 | 反射断言方法名前缀 ∉ `{create,update,delete,save,assign,move}` |
| 223 | **M08 不定义任何 `issue:*` 权限点** | `05-permission-matrix.md` §3.3 | 扫描 `@RequiresPermission` 的值，断言无 `issue:` 前缀 |

---

## 5. 前端测试与 E2E

### 5.1 前端测试（用例 224–238）

**Vitest + Testing Library**（与 M07 一致）。

| # | 用例 | 断言 |
|---|---|---|
| 224 | `TASK_PERMISSIONS` 有 15 个常量 | `Object.keys(...).length === 15`（契约，`05-permission-matrix.md` §12.1 #4） |
| 225 | 常量的**拼写**与后端一致 | 逐条比对 |
| 226 | `taskModule.name === "task"` | — |
| 227 | `taskModule.order === 80` | — |
| 228 | `taskModule.projectTabs` 有 2 个，`order` 为 **5** 与 **25** | `05-permission-matrix.md` §11.5 |
| 229 | `taskModule.projectRoutes` 有 2 条 | — |
| 230 | `resolveProjectTabs(undefined)` **包含** M08 的 2 个 Tab | `resolveProjectTabs` 的降级是「全启用」 |
| 231 | `resolveProjectSubRoutes()` **包含** M08 的 2 条子路由 | — |
| 232 | **`TaskActionButtons` 只渲染 `allowedActions` 里的动作** | 传入 `allowedActions: ["start"]` → 只有 1 个按钮 |
| 233 | `TaskActionButtons` 在 `allowedActions` 为空时**不渲染任何按钮** | — |
| 234 | **`allowedActions` 含 `cancel` → 「取消」按钮可点**（**★ O-25 的核心断言，00-scope §5 坑 #9**） | `getByRole("button", {name: "取消"})` **未被 disabled** |
| 235 | 详情页 `governor: true` 时显示治理者提示 | 文案含「管理员身份（治理者）」 |
| 236 | 标签解析失败时显示「标签已删除」 | 传 `{ id: 8, deleted: true }` |
| 237 | `degradations` 非空时显示 `DegradationNotice` | — |
| 238 | `api.ts` 的 URL 拼接与契约一致 | 逐条比对路径与路径参数名 |

### 5.2 E2E（**本阶段收缩为「登记在案」**）

| 项 | 结论 |
|---|---|
| 框架 | **当前无**（`.github/workflows/ci.yml` 的 `e2e-smoke` 是占位 job，`if` 为 `workflow_dispatch`，**不在 `needs` 链上**） |
| 本阶段 | **不做**（与 M07 的 §5.2 一致） |
| **手工验证的替代** | `05-permission-matrix.md` §12.2 的 **8 条手工验证** + 本文件 §7 坑 #8 的「真实浏览器验证」 |
| 登记 | 决策 **D135**（与 M07 同编号含义）：E2E 框架是**平台级缺口**，不是 M08 的 |

> **★ 但有一条必须做**：00-scope §5 坑 #8 要求「**真实浏览器验证**」（curl 会掩盖漏传必需头）。
> 因此 M08 的**交付前手工验证清单**（§7 坑 #8）是**必须执行的**，
> 而不是「等 E2E 框架」。
>
> **环境限制说明**：本机是 **Windows**，`agent-browser` 技能**不支持 Windows**
> （系统提示原文：「⚠️ agent-browser 目前不支持 Windows 系统 请使用 macOS 或 Linux」）。
> **因此真实浏览器验证必须在 macOS / Linux 环境执行**（或人工在浏览器里点）。
> **这一点必须写进交付检查清单**，否则「坑 #8 的验证」会被静默跳过。

### 5.3 降级通道打通到界面（用例 249–256，2026-10-31 补）

**为什么单开一节**：用例 237（「`degradations` 非空时显示 `DegradationNotice`」）
只覆盖了**组件**，覆盖不到**通道**。通道上有三个各自独立的环节，
任一环节断掉时其余环节的用例都仍然全绿：

```text
后端 Result.success(data, degradations())  →  api-client  →  api.ts 的方法  →  页面接线  →  用户看见
       ↑ 用例 249 的集成侧已有                          ↑ 用例 249      ↑ 用例 253–255
```

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 249 | 详情**能拿到** `degradations` | `taskApi.detail(5)` 返回 `{data, degradations, traceId}`；`result.degradations` 含 `PROJECT_READ_FAILED` | `api.test.ts` |
| 250 | 11 个 `impact` **各有专属文案** | `it.each` 逐条断言关键词；**并且** 11 条文案互不相同；**并且** 没有一条含「影响标识」（= 没有一条落到兜底） | `task-format.test.ts` |
| 251 | 同一 `dependency`+`impact` **只出一句** | 传两条相同记录 → 文案里该关键词只出现 1 次 | `task-format.test.ts` |
| 252 | 不认识的 `impact` **保留原始标识** | 传 `FUTURE_IMPACT` → 文案含 `FUTURE_IMPACT`，且**不猜**它的含义 | `task-format.test.ts` |
| 253 | 无降级时**不渲染提示条** | `queryAllByRole("alert")` 长度为 0 | `TaskDetailPage.test.tsx` |
| 254 | `project` + `DEPENDENCY_UNAVAILABLE` → **错误级** | 恰好 1 条 `alert`，文案含「项目服务暂时不可用」；**并且**任务标题仍然渲染（降级不是错误） | `TaskDetailPage.test.tsx` |
| 255 | `organization` + `EMPLOYEE_READ_FAILED` → **中性** | 恰好 1 条 `alert`，含「部分信息暂时不可用」与「姓名」 | `TaskDetailPage.test.tsx` |
| 256 | **变异：删掉页面那一行接线** | 移除 `<TaskDegradationNotice />` → **只有** 253–255 中的 2 项转红，`api.test.ts` 37 项**仍全绿** | 手工变异 |

**变异验证（4 次，4 红）**：

| 变异 | 结果 |
|---|---|
| M1 移除 `<TaskDegradationNotice degradations={degradations} />` | 2 红（254 / 255），253 绿——符合预期：没降级时本来就不该有提示 |
| M2 `query.data?.data` → `query.data`（信封当载荷） | 3 红（`task.labels.length` 崩） |
| M3 `api.getEnvelope` → `api.get`（丢掉 `degradations`） | 1 红（249） |
| M4 `degradations={degradations}` → `degradations={undefined}` | 2 红（254 / 255） |

> **★ 三个必须记住的坑**
>
> **① `can: () => false` 会让所有条数断言 off-by-one。**
> 详情页在**无查看权限**时会渲染一条「你没有查看任务的权限」`<Alert>`
> （`TaskDetailPage.tsx` 末尾）。页面用例的桩若写成 `can: () => false`，
> 那条提示恒定存在，于是 253 报「expected 1 to have a length of 0」、
> 254 报「expected 2 to have a length of 1」——**报错指向 `length` 而不是缺接线**，
> 极易误判成「降级条没接上」。桩应为 `can: (p) => p === "task:view"`。
> 无权限态由页面自己的用例覆盖，不该混进降级用例。
>
> **② 断言「互不相同」不够，还要断言「都不是兜底」。**
> 兜底文案里带 `dependency` 名（`依赖「project」发生了降级…`），
> 因此 11 条兜底彼此也互不相同——只比 `new Set(texts).size` 会**假绿**。
> 必须同时断言 `texts.filter(t => t.includes("影响标识")).toEqual([])`。
>
> **③ 这条缺陷在 `tsc` 眼里是「类型完全正确」的。**
> `useTaskDetail` 的返回类型由 `queryFn: () => taskApi.detail(taskId)` **推断**而来。
> 当 `detail` 写成 `api.get<TaskDetail>` 时，`query.data` 的类型就是 `TaskDetail`，
> 于是 `task.labels.length` 在**编译期完全合法**——`npm run typecheck` 全绿，
> 只有运行到那一行才抛 `Cannot read properties of undefined (reading 'length')`。
> 换句话说是：**类型跟着错误的假设一起错了，类型检查因此抓不到它**。
> 结论：**这条只能靠页面级用例抓**，`tsc` 与 `lint` 都无能为力。

### 5.4 「可见项目被截断」：文档写了、前端写了、后端**从来没发过**（用例 257–260，2026-10-31 第一百五十三轮）

**为什么 §5.3 抓不到它**：§5.3 守的是「后端送了、前端丢了」。
这一轮的病是**后端压根没送** —— 而 249（`api.test.ts`）喂的是**构造出来的** `degradations`，
250（`task-format.test.ts`）喂的是**手写的** `impact`，两者都不会因为
「后端从不发这条」而变红。`VISIBLE_SCOPE_TRUNCATED` 就是这样一个孤儿：
契约 §1.7 的表里有它、`task-format.ts` 有它的专属文案、`TaskDegradationNotice` 有
「按项目筛选」的按钮 —— **三处都写了，后端一处都没发**。

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 257 | **截断必须产生降级** | `truncated=true` → `guard.listVisibility().truncated()` 为真 **且** `guard.degradations()` 含 `VISIBLE_SCOPE_TRUNCATED` | `TaskTruncatedScopeDegradationTest` |
| 258 | **反向对照：未截断 / 治理者不得出现** | `truncated=false` 与 `VisibleProjects.all()` 两种情形下 `degradations()` 都**不含**它 | `TaskTruncatedScopeDegradationTest` |
| 259 | **详情路径不得出现** | `guard.visibility()`（详情走这条）在 `truncated=true` 时**不**记录 —— 详情页没有「列表被收窄」这回事 | `TaskTruncatedScopeDegradationTest` |
| 260 | **清单守卫**（跨前后端） | 后端 `IMPACT_*` / `*_IMPACT` ↔ 前端 `DEGRADATION_IMPACTS` 双向比对 + 条数快照（Task **11**） | `frontend/src/guard/degradation-impact-parity.test.ts` |

**变异验证（1 次，1 红）**：去掉 `TaskAccessGuard#listVisibility()` 里的
`DegradationCollector.record(...)` → 257 **恰好 1 项红**（258/259 本来就断言「不出现」，
所以保持绿）—— 这正是「反向对照」的价值：它证明红的是**该红的那一条**。

> **★ 两个坑**
>
> **① 必须有请求上下文，否则测试「怎么改都不红」。**
> 降级记录走 `DegradationCollector`（请求级属性），非 HTTP 线程里 `record` 是**空操作**。
> 单元测试必须先 `RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(
> new MockHttpServletRequest()))`，否则 `degradations()` 永远是空列表 —— 这是假绿。
>
> **② 为什么放在守卫层测，而不是适配器层。**
> 适配器的 `truncatedDegradation()` **一直是对的**，它只是**没人调用**。
> 适配器测试证明不了「有没有调用方」；只有从 `listVisibility()` 走一遍、
> 再看 `degradations()` 里有没有它，才证明这条链通了。
> **判据：零调用方的方法，其单元测试全绿也不能说明任何事。**

---

## 6. 覆盖率与门禁

| 项 | 要求 |
|---|---|
| 行覆盖（`domain` 包） | ≥ 90% |
| 行覆盖（`application` 包） | ≥ 80% |
| 行覆盖（整体） | ≥ 75% |
| **领域服务（`domain.service`）** | **≥ 95%**（状态机与层级必须穷举） |
| Checkstyle | **0 违规** |
| Controller 行数 | ≤ 300 |
| Service 行数 | ≤ 500 |
| 前端 typecheck | 0 错误 |
| 前端 lint | 0 错误 |

**新增的测试类清单（预估）**：

```text
单元：
  TaskStatusPolicyTest                 （用例 1–42）
  TaskPathTest                         （用例 43–52）
  TaskHierarchyPolicyTest              （用例 53–66）
  TaskCodePolicyTest                   （用例 67–70）✅ 2026-10-30 已补（7 个方法）
  TaskEnumConsistencyTest              （用例 71–78）✅ 2026-10-30 已补（15 个方法，读迁移文件解析）
  TaskHoursTest                        （用例 79–86）
  TaskLinkPolicyTest                   （用例 87–92）
  TaskWorkLogPolicyTest                （用例 93–95）✅ 2026-10-30 已补（14 个方法）

集成：
  TaskPersistenceIntegrationTest       （用例 96–130、157–172）
  TaskApiIntegrationTest               （用例 131–156、173–205）
  TaskDegradationIntegrationTest       （用例 179–190）
  TaskEventIntegrationTest             （用例 191–196）

架构：
  TaskArchitectureTest                 （用例 206–223）✅ 2026-10-27 已补（11 个方法覆盖 18 条）

前端：
  task-module.test.ts                  （用例 224–231）
  TaskActionButtons.test.tsx           （用例 232–234）
  task-detail-page.test.tsx            （用例 235–237）
  task-api-contract.test.ts            （用例 238）
```

---

## 7. **00-scope §5 的 10 条坑：逐条落点**（**本文件的验收核心**）

> 00-scope §5 的原文：「这些是前七个模块真实踩过的，**每一条都值得在 M08 的测试计划里写一条断言**」。
> **本节逐条回答「M08 怎么测这一条」**，并指向具体的用例编号。

### 坑 #1　静默 SQL 错误：`count` 复用带 `ORDER BY` 的包装器 → 500

| 项 | 内容 |
|---|---|
| **原坑** | M05 的 O-26：`count(...)` 复用了带 `ORDER BY` 的包装器，MyBatis-Flex 换成 `COUNT(*)` 后保留 `ORDER BY` → PostgreSQL 拒绝 → 500 |
| **M08 有同类风险的地方** | **两处**：① 任务池的 `total`（`PageSlice.total`）；② 工时列表的 `totalHours`（`SUM(hours)`）。**它们与列表查询共用条件构造器** |
| **本模块怎么测** | **用例 239–241**（见下） |
| **断言方式** | **用真实的前端入参测**（不是手写的理想参数） |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 239 | **任务池带全部筛选参数 + 分页** | `GET /tasks?projectId=1&status=TODO&taskType=BUG&assigneeEmployeeId=88&reporterEmployeeId=77&dueBefore=2026-12-31&pageNumber=1&pageSize=20` | **200**（不是 500）；`total` 是**数字**且 ≥ `items.size()` |
| 240 | **工时列表的 `totalHours`** | `GET /tasks/{taskId}/work-logs`（含 ≥ 2 条工时） | 200；`totalHours` == 各条 `hours` 之和 |
| 241 | **看板的 `total`（带 `cycleId`）** | `GET /projects/{id}/tasks/board?cycleId=5&assigneeEmployeeId=88` | 200；`total` 正确 |

> **★ 为什么用「真实前端入参」**：O-26 的复现测试原文就是「跨 7 天统计窗口」的**真实参数**。
> **手写一个理想参数（只传 `pageNumber`）测不出这个 bug** ——
> 因为 `ORDER BY` 只有在**排序字段存在**时才被拼进 wrapper。

### 坑 #2　物化路径 `depth()` 差 1

| 项 | 内容 |
|---|---|
| **原坑** | M07：`depth()` 的 0-based 语义算错（差 1） |
| **本模块怎么测** | **用例 48–50（单元）** + **用例 120–123（集成）** |
| **断言方式** | **断言根 = 0、子 = 1** |

| # | 用例 | 断言 |
|---|---|---|
| 48 | `TaskPath("/12/").depth()` | **`0`** |
| 49 | `TaskPath("/12/45/").depth()` | **`1`** |
| 50 | `TaskPath("/12/45/67/").depth()` | **`2`** |
| 120 | **创建根任务后回读** | `depth == 0` |
| 121 | 创建子任务后回读 | `depth == 1` |
| 122 | 创建孙任务后回读 | `depth == 2` |

> **★ 为什么单元 + 集成都要测**：单元测的是**算法**，集成测的是
> **「两步插入时 `depth` 有没有被写对」**（`03-database-design.md` §3.5：
> `depth` 在第 1 步就要写对，因为它与 `parent_id` 有双向蕴含约束）。

### 坑 #3　前缀查询方向写反 → 静默空集

| 项 | 内容 |
|---|---|
| **原坑** | M05：`LIKE` 的方向写反（`'%prefix%'` 而不是 `'prefix%'`），**不报错，只是返回空** |
| **本模块怎么测** | **用例 124（集成）** + **用例 126（EXPLAIN）** |
| **断言方式** | **断言「能查到子树」** |

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 124 | **子树查询能查到子树** | 建 1 根 + 2 子 + 1 孙 | `GET .../tasks/tree?rootTaskId=<root>` 返回 **4 个节点** |
| 126 | **EXPLAIN 断言** | 1000 行 | 计划里有 `idx_task_path`（**说明用了前缀索引**；方向写反则用不上任何索引，因为 `'%x%'` 无法用 btree） |

> **★ 用例 124 的关键是「非空」**：方向写反的表现是**空集**（不是异常）。
> 因此断言必须是「返回了 4 个节点」而不是「返回了 200」。
> **用例 126 的 EXPLAIN 是第二重保险**：即使数据量小导致返回恰好非空，
> 索引使用情况也能暴露方向问题。

### 坑 #4　尾斜杠缺失 → 相邻编号误命中

| 项 | 内容 |
|---|---|
| **原坑** | M07：`path` 少了尾斜杠，`/1/5` 会命中 `/1/50/`。**链式测试测不出来** |
| **本模块怎么测** | **用例 51（单元）** + **用例 125（集成）** |
| **断言方式** | **构造兄弟节点测** |

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 51 | `TaskPath("/12/45/").contains(TaskPath("/12/450/"))` | — | **`false`** |
| 125 | **兄弟节点不误命中** | 建 `/1/45/` 与 `/1/450/` 两棵子树 | 查 `/1/45/` 的子树 → **只返回 `/1/45/` 那棵**（不含 `/1/450/`） |

> **★ 为什么必须用兄弟节点**：M07 的原文教训是「链测不出来」——
> `/12/45/` vs `/12/45/67/`（**父子**）在两种实现下都通过；
> 只有 `/12/45/` vs `/12/450/`（**兄弟**）才能暴露。
> **用例 125 用 45 与 450 这两个编号构造兄弟**（父都是 1）。

### 坑 #5　jsonb 列用 varchar 写 → PostgreSQL 静默拒绝

| 项 | 内容 |
|---|---|
| **原坑** | M04/M06/M07：`varchar` 不能隐式转 `jsonb`，写入直接失败（错误消息：`column "..." is of type jsonb but expression is of type character varying`）。**M01 因此把列从 jsonb 降成了 text** |
| **M08 的事实** | **M08 没有任何 jsonb / 数组 / `inet` 列**（`03-database-design.md` §2.4，与 M07 的 `requirement` 主表一致） |
| **本模块怎么测** | **用例 74–78（枚举 ↔ CHECK 一一对应）** + **用例 157–162（枚举列写入）** + **用例 163–170（数值/日期列写入）** + **用例 171–172（故意写错类型的负例）** |
| **断言方式** | **含 jsonb/数组/枚举的列要专门测写入** |

**本节的完整说明（因为「M08 没有 jsonb」是一个需要解释的事实）**：

| 问题 | 回答 |
|---|---|
| M08 为什么没有 jsonb 列？ | M08 没有任何「形状随数据变化」的字段：标签是引用（`label_id`）、关联需求是引用（`requirement_id`）、自定义字段由 M04 存、附件元数据是固定 5 个字段（照抄 M07）。**不为覆盖一个测试项而给生产表加一个永远为空的列** |
| 那这个坑在 M08 是「不适用」吗？ | **不是「不适用」，而是「换了形式」**。坑的本质是「**Java 类型与列类型不匹配时没有被发现**」。M08 的同类风险在：**枚举列**（`varchar` + `CHECK`）与**数值/日期列**（`numeric` / `date` / `timestamptz`） |
| 具体怎么覆盖？ | ① **用例 74–78**：断言「枚举取值集合 == 库层 CHECK 的 `IN` 列表」（**若有人给枚举加了值却没改 CHECK，写入会被库层拒绝，而这条断言让它在 CI 里就可见**）；② **用例 157–162**：枚举列的实际写入往返；③ **用例 163–170**：`numeric` 的精度往返（`0.1 + 0.2 == 0.3`）、`date` 无时区、`timestamptz` 带 `Z`；④ **用例 171–172**：**故意用 JDBC 写错类型**，断言 PostgreSQL **抛异常**（证明库层不是静默接受） |
| 如果将来给 M08 加了 jsonb 列怎么办？ | **必须同时**加：① 实体上显式指定 `JsonbStringTypeHandler`（M04/M06/M07 各有副本）；② 一条「jsonb 往返」的集成测试（M07 的 `RequirementPersistenceIntegrationTest.jsonb往返` 是现成模板，**M08 不重复实现 TypeHandler**） |

### 坑 #6　权限点没登记进 `IamPermissionCatalog` → 无人持有

| 项 | 内容 |
|---|---|
| **原坑** | 只加 `@RequiresPermission` 而没同步 `IamPermissionCatalog` → 「权限点注册了但没人有」，**不报错** |
| **本模块怎么测** | **用例 206–223（架构）** 中的 **#215–#217** + **`05-permission-matrix.md` §12.1 的 #6–#10** |
| **断言方式** | **断言「每个权限点至少被一个内置角色持有」** |

| # | 用例 | 断言 |
|---|---|---|
| 6（权限清单） | **每个权限点至少被一个内置角色持有** | 遍历 15 个权限点，断言在 7 个内置角色的授权里**至少出现一次** |
| 7 | `PLATFORM_ADMIN` 持有全部 15 个 | **这是三处改动里唯一会主动报错的** |
| 8 | `TENANT_OWNER` / `TENANT_ADMIN` 持有全部 15 个 | 通过 `TENANT_COMMON_CROSS` 的 `"task:"` |
| 9 | `TENANT_MEMBER` 持有**恰好 1 个** | 断言 `task:create` / `task:update` / `task:cancel` **不**被持有 |
| 10 | `ORG_*` 持有 **0 个** | — |
| 216 | 注解值都在 15 个权限点里 | 反向：**没有「注解里写了但没登记」的权限点** |

> **★ 用例 6 与 216 是一对**：
> 6 防「权限点定义了但没人持有」（**静默**）；
> 216 防「注解写了但权限点没定义」（**这个反而会报错**，因为 `PermissionCode` 的构造会抛异常 ——
> 但前提是那个权限点真的被注册了；若它没被注册，`@RequiresPermission` 的值只是一个字符串，
> **不会校验格式**）。
>
> **★ 因此 216 必须同时校验「格式合法」与「在 15 个清单里」**。

### 坑 #7　契约里的路由没注册

| 项 | 内容 |
|---|---|
| **原坑** | 契约文档里写了端点，但代码里没有对应的 `@RequestMapping`（或注册在错的路径） |
| **本模块怎么测** | **用例 242–244** |
| **断言方式** | **路由注册测试** |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 242 | **35 个端点的路由都存在** | 遍历 `04-api-contract.md` §12 的 35 行 | 对每个「读」端点发一个请求，断言**不是 404**（可以是 400/403/404-业务错误码，但**不能是 Spring 的 `NoHandlerFound`**） |
| 243 | **`/api/v1/projects/{projectId}/issues` 已注册** | `GET` | **不是 404**。**★ 这是 `04-api-contract.md` §1.4 的易错点**（它「看起来像 M06 的路径」） |
| 244 | **`ModuleGuardInterceptor` 覆盖三组路径** | 禁用 `task` 模块后发 `POST` | 三组路径的写请求**都返回 `MODULE_DISABLED`**；`GET` 仍 200 |

> **★ 用例 242 的实现方式**：用 Spring 的 `RequestMappingHandlerMapping`
> 拿到全部注册的映射，**与契约的 35 行做集合比对**（比「逐个发请求」更快更准）。
> 两者都要做：前者保证「注册了」，后者保证「路径前缀与拦截器都对」。

### 坑 #8　前端漏传必需头

| 项 | 内容 |
|---|---|
| **原坑** | M06/M07：前端漏传 `X-Tenant-Id`（或只在登录请求上带），**curl 会掩盖**（因为 curl 手动带了头） |
| **本模块怎么测** | **真实浏览器验证**（**必须执行**） |
| **断言方式** | **真实浏览器验证** |

**M08 的交付前手工验证清单（必须逐条执行）**：

| # | 步骤 | 期望 |
|---|---|---|
| 1 | **登录** → 打开 `/tasks` | 任务池正常加载（**不是 400/401**） |
| 2 | 打开 `/projects/:id/board` | 看板正常加载 |
| 3 | 打开 `/projects/:id/issues` | 缺陷列表正常加载 |
| 4 | **创建任务**（真实提交表单） | 成功，跳转到详情 |
| 5 | **状态流转**（点「开始」） | 成功，状态变 `IN_PROGRESS` |
| 6 | **登记工时** | 成功，`totalHours` 更新 |
| 7 | **添加评论** | 成功，列表出现 |
| 8 | **关联需求**（多选后保存） | 成功，Toast 提示 `added` / `removed` |
| 9 | **挂标签** | 成功，标签显示 name/color（**说明标签接口的租户头也传对了**） |
| 10 | **切到另一个租户**（若有账号） | 看不到上一个租户的任务 |

> **★ 环境限制（必须记录）**：本机是 **Windows**，`agent-browser` **不支持 Windows**。
> **因此这条验证必须在 macOS / Linux 上做**（或用人工浏览器）。
> **若无法执行，必须在交付说明里写明「坑 #8 未验证」**——
> **不能假装验证过了**（这正是 00-scope 说的「curl 会掩盖」）。
>
> **对价**：M07 的 O-23 / O-24 已经修好了「租户头统一注入」
> （`api-client` 统一注入、`degradations` 下沉到共享客户端）。
> **M08 只要用共享的 `api-client`（不自己写 fetch），这个坑的风险就大幅降低** ——
> **因此本节的验证重点是「有没有绕过共享客户端」**（`04-api-contract.md` §1.7 的
> `api.getEnvelope`）。

### 坑 #9　界面挡住后端允许的操作

| 项 | 内容 |
|---|---|
| **原坑** | M06/M07 的 O-25：后端允许、界面挡住（根因是前端自己算了一套判定，且拿不到 `governor`） |
| **本模块怎么测** | **用例 234（前端单元）** + **用例 203–204（集成）** + **手工验证** |
| **断言方式** | **断言「后端放行 ⇒ 界面按钮可点」** |

| # | 用例 | 断言 |
|---|---|---|
| 234 | **`allowedActions` 含 `cancel` → 「取消」按钮可点** | `getByRole("button", {name: "取消"})` **未被 `disabled`** |
| 232 | `TaskActionButtons` 只渲染 `allowedActions` 里的动作 | 传入 `["start"]` → 只有 1 个按钮 |
| 233 | `allowedActions` 为空时**不渲染任何按钮** | — |
| 203 | **治理者能写，详情返回 `governor: true`** | 后端放行 |
| 204 | **治理者的 `allowedActions` 非空** | 后端算出的允许动作非空 |

**★ 这条坑的**完整对价**（三个层次）**：

| 层次 | M08 的做法 |
|---|---|
| **契约层** | 详情接口返回 `allowedActions`（**后端算**）+ `governor`（**O-25 的修复**） |
| **前端层** | `TaskActionButtons` **只渲染 `allowedActions`**，**不判断状态、不判断 `governor`、不判断 `myRole`**（`07-ui-pages.md` §4.2.1 的三条硬规则） |
| **测试层** | 用例 232–234（前端：按钮与 `allowedActions` 一致）+ 用例 203–204（后端：治理者放行且 `allowedActions` 非空） |

**手工验证（`05-permission-matrix.md` §12.2 的第 4 条）**：
治理者登录 → **写按钮可见**（O-25 的验收）。

> **★ 用例 234 的写法很关键**：它断言的是「**可点**」而不是「存在」。
> O-25 的根因是「按钮存在但被 `disabled`」——
> **只断言 `getByRole` 能找到按钮是不够的**，必须断言 `not.toBeDisabled()`。

### 坑 #10　错误消息指向错误的字段

| 项 | 内容 |
|---|---|
| **原坑** | M07 的 O-27：移动需求时错误消息没提 `parentProvided`（说了个不存在的字段） |
| **本模块怎么测** | **用例 245–248** |
| **断言方式** | **断言消息内容** |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 245 | **状态机跳步的消息含当前状态与允许的动作** | `POST /tasks/{id}/complete`（`status = TODO`） | `message` **含 `"TODO"`** 且 **至少含一个允许的动作名**（`start` 或 `cancel`）。`04-api-contract.md` §4.4 |
| 246 | **四眼原则的消息点明真正的原因** | `POST /verify`（`verifiedBy == assignee`） | `message` **含「负责人」**（而不是「权限不足」）。`04-api-contract.md` §4.3 |
| 247 | **非 Bug 的 `verify` 消息说明「类型没有验证环节」** | `taskType = TASK`，`POST /verify` | `message` **含「类型」或「验证」**（而不是通用的「状态流转非法」）。`02-domain-model.md` §3.6 |
| 248 | **归档项目的写操作消息说明「归档」** | 项目已归档，`POST /start` | `message` **含「归档」**（而不是「状态非法」） |

> **★ 用例 245–248 的纪律**：**断言消息内容**（不是只断言错误码）。
> M07 的 O-27 的修复方式就是「**断言消息内容**防止改回去」
> （`docs/CHECKLIST.md` 的 O-27 原文：「已改为点明真正缺的字段，并**断言消息内容**防止改回去」）。
>
> **★ 一条实现纪律**：**消息由后端拼，前端原样显示**（`07-ui-pages.md` §8 第 10 条）。
> 前端自己拼消息会让这条断言失效（因为断言的是后端的消息，而用户看到的是前端的）。

---

## 8. 明确**不测试**的内容

| # | 不测 | 理由 |
|---|---|---|
| 1 | **jsonb 列的往返** | M08 **没有 jsonb 列**（`03-database-design.md` §2.4）。该坑由 M04/M06/M07 的既有测试覆盖（§7 坑 #5 的完整说明） |
| 2 | **数组列 / `inet` 列** | 同上 |
| 3 | 工时**统计报表** | **M13 Report** 的职责（00-scope「不纳入」）。M08 只测「明细的增删改查」与 `totalHours` |
| 4 | TestCase 相关的任何东西 | **M09**（00-scope「不纳入」） |
| 5 | 迭代 / 里程碑的**管理** | **M06**（M08 只引用） |
| 6 | 通知 / 提醒 | **M19**（M08 只发事件） |
| 7 | 附件**文件内容**的存储与下载 | **M19 Storage** 未交付（M08 只存元数据） |
| 8 | E2E（自动化） | 无框架（§5.2）；**手工验证替代**（§7 坑 #8） |
| 9 | 性能压测 | §49 只要求「P95 响应时间」的**目标**，不要求压测。**索引使用情况由 EXPLAIN 断言覆盖**（用例 126–128） |
| 10 | 前端视觉回归 | 无框架 |

---

## 9. 需要一并补的其它模块测试

| # | 模块 | 要补什么 | 为什么 |
|---|---|---|---|
| 1 | **M03 IAM** | `IamPermissionCatalogTest` 的「平台管理员持有全部权限点」断言**必须**覆盖 `task:` | 它是 M08 三处改动的**唯一主动报错点**。**若它没覆盖，M08 的权限点漏登记会静默** |
| 2 | **M03 IAM** | 「每个权限点至少被一个内置角色持有」的断言（若还没有） | 00-scope §5 坑 #6 的平台级保证 |
| 3 | **M06 Project** | `ProjectQueryFacade.labelsOf` / `cyclesOf` 的**契约测试** | M08 依赖它们；M06 的 Javadoc 声明「供 M08」，但**是否有测试锁住**未知 → 建议补 |
| 4 | **M07 Requirement** | `RequirementQueryFacade.findByProject` / `isRequirementWritable` 的契约测试（**特别是 fail-closed**） | M08 的用例 179–180 会 mock 它们；**M07 侧的「真的会 fail-closed」应当有测试** |
| 5 | **前端** | `resolveProjectTabs` / `resolveProjectSubRoutes` 在「注入了 M08 模块」时的行为 | M07 交付时已有类似测试；M08 补充「两个模块同时贡献」的场景 |
| 6 | **CI** | `e2e-smoke` job 的 `needs` 链 | 平台级缺口（§5.2）。**不是 M08 能修的**，但**应当登记** |

---

## 10. 编码前的检查项（**必须先做，再写代码**）

| # | 检查 | 为什么 |
|---|---|---|
| 1 | **打开 M04 的 `CustomFieldFacade` 实现，确认 `entityType` 的取值**（`"TASK"` 还是 `"task"`） | `04-api-contract.md` §15 Q10 未确认 |
| 2 | **打开 M07 的一个事件文件，确认 `record` 的可见性与注解** | `06-event-contract.md` §10 Q11 未确认 |
| 3 | **打开 M06 的成员 / 迭代 / 标签 Controller，确认路径** | `07-ui-pages.md` §10 Q12 未确认 |
| 4 | **确认 `IamPermissionCatalogTest` 的具体断言** | `05-permission-matrix.md` §14 Q7 未确认 |
| 5 | **确认项目里没有既存的事件 outbox** | `06-event-contract.md` §10 Q12 未确认 |
| 6 | **确认实施文档 §45 是否允许「树视图不分页」** | `04-api-contract.md` §15 Q11 未确认 |
| 7 | **Plane 的 P1 / P2 查证** | `08-reference-projects.md` §6：**这两项若结论不同可能改设计** |
| 8 | **确认 `AbstractIntegrationTest` 与 `TestcontainersConfiguration` 的既有形态** | 集成测试的基类契约 |

---

## 11. 待评审确认

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D135** | E2E **不做**（与 M07 同编号含义）；用 8 条手工验证替代 | 接受（§5.2） |
| **D136** | **真实浏览器验证必须执行**（坑 #8），且**必须记录「未验证」而不是假装验证** | 接受（§7 坑 #8）；环境限制见该节 |
| **D137** | EXPLAIN 断言用 `SET LOCAL enable_seqscan = off` + 断言索引名 | 接受（§3.3） |
| **D138** | 单元测试覆盖 95 个用例、集成 110 个 —— 规模是否过大 | 接受（状态机 38 种非法组合是**穷举**，不可压缩） |
| **D139** | 坑 #5 的落点改为「枚举列 + 数值/日期列 + 故意写错类型的负例」 | 接受（§7 坑 #5）；**M08 没有 jsonb 列**，这是事实而不是回避 |
| **D140** | 用例 171–172 用**直接 JDBC** 绕过仓储来测库层兜底 | 接受（这是唯一能证明「库层不是静默接受」的方式） |
| **D141** | 消息内容断言（用例 245–248）是否过于脆弱 | 接受（O-27 的教训：**断言消息内容是防止改回去的唯一方式**） |
| **D142** | §9 的 6 条「其它模块的测试」是否纳入 M08 的交付 | **只登记，不代做**（跨模块改测试文件违反硬约束）；登记进 `docs/CHECKLIST.md` |

---

## 12. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-24**） |
|---|---|---|
| **Q1** | `AbstractIntegrationTest` 的注解组合？ | ✅ **已核对**（M07 的 `09-test-plan.md` §1）：`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")` |
| **Q2** | CI 的门禁链与标签规则？ | ✅ **已核对**（M07 的 §1，`.github/workflows/ci.yml`）：`Lint → Compile → Unit Test(-DexcludedGroups=integration) → Architecture Test(-Dgroups=architecture) → Integration Test(-Dgroups=integration) → Frontend Test → Build`；`e2e-smoke` 是占位 job（`if: workflow_dispatch`，**不在 `needs` 链上**） |
| **Q3** | 00-scope §5 的 10 条坑原文？ | ✅ **已核对**（`docs/modules/Nexora_Task/00-scope.md` 第 135–150 行）——§7 逐条对应 |
| **Q4** | M07 的状态机非法组合是 48 种吗？ | ✅ **已核对**（M07 的 `09-test-plan.md` §2.1.2）：8 个状态共 64 种组合，合法 16 / 非法 48。**M08 是 7 个状态共 49 种，合法 11 / 非法 38** |
| **Q5** | M07 的 `Transition` 陷阱的原文？ | ✅ **已核对**（M07 的 `02-domain-model.md` §2）：`record` 的默认 `equals` 会比较全部组件，若加了字段就会让 `Set.contains` 恒 `false` → **拒绝所有流转** |
| **Q6** | `JsonbStringTypeHandler` 在几个模块有副本？ | ✅ **已核对**（Grep）：`com.nexora.system` / `com.nexora.project` / `com.nexora.requirement` **各一份** |
| **Q7** | M07 有 `jsonb往返` 的集成测试吗？ | ✅ **已核对**（`backend/Nexora_App/target/surefire-reports/TEST-com.nexora.requirement.RequirementPersistenceIntegrationTest.xml` 里有 `testcase name="jsonb往返"`）。**M08 不需要它**（无 jsonb 列） |
| **Q8** | `Result.failure` 不带 `data` 对测试的影响？ | ✅ **已核对**（`04-api-contract.md` §1.1）：乐观锁冲突 / 状态机拒绝时**拿不到当前状态** → 测试**不能**断言「响应体里有最新版本号」。**因此用例 173 的断言是「回读数据未变」而不是「响应带版本号」** |
| **Q9** | `agent-browser` 支持 Windows 吗？ | ✅ **已核对**（系统提示原文）：「⚠️ agent-browser 目前不支持 Windows 系统 请使用 macOS 或 Linux」→ §7 坑 #8 的环境限制说明 |
| **Q10** | M07 是否也登记了「E2E 不做」？ | ✅ **已核对**（M07 的 `09-test-plan.md` §5.2：决策 D135「本阶段收缩为『登记在案』」） |
| **Q11** | M05 的 O-26 的复现测试形态？ | ✅ **已核对**（`docs/CHECKLIST.md` O-26）：「根因是 `count(...)` 复用了带 `ORDER BY` 的包装器……已拆出无排序的 `toConditionWrapper`。**并补了跨 7 天窗口的复现测试**」→ 用例 239 的「真实前端入参」的直接依据 |
| **Q12** | M07 的 O-27 的修复方式？ | ✅ **已核对**（`docs/CHECKLIST.md` O-27）：「已改为点明真正缺的字段，并**断言消息内容**防止改回去」→ 用例 245–248 的直接依据 |
