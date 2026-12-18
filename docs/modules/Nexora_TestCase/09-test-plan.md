# Nexora_TestCase 测试计划

## 执行控制面新增验收清单（2026-12-18）

- Provider 配置缺失、外部服务不可用：本地轮次不应伪造成功，状态与审计保持一致。
- Webhook HMAC 签名正确性、时间戳重放窗口、常量时间比较。
- `tenant_id + event_id` 重复事件幂等；非法事件不能提前消耗幂等键。
- Provider、租户、外部运行 ID 必须绑定；跨租户回调拒绝。
- Webhook 明细按 `externalItemId` 或 `testCaseId` 映射当前轮次；未知、重复或不一致明细拒绝。
- 外部状态归一化到本地 TestRun 状态，结果归一化到 `TestRunItemResult`。
- 执行/取消权限、审计动作和租户查询隔离。
- 架构守卫：生产代码只允许唯一 `HttpTestProvider` 实现；不允许主应用执行脚本或加载外部代码。


> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）、
> §15（高危操作清单）、§56（数据隔离策略）、§57（Secrets）、§19（M09 TestCase）
> 同层：`02-domain-model.md`（领域服务与状态机）、`03-database-design.md`（索引与约束）、
> `04-api-contract.md`（错误码与降级）、`05-permission-matrix.md`（§12 测试清单）、
> `06-event-contract.md`（事件与幂等）、`07-ui-pages.md`（前端）
> 上游：`Nexora_Task/09-test-plan.md`（**格式基准**）、
> `docs/modules/Nexora_TestCase/00-scope.md` §5（**15 条必须避免的坑 —— 本文件的 §7 逐条落实**）
> 状态：设计稿。**这是验收的依据**（00-scope §六）

---

## 1. 测试分层

| 层 | 工具 | 覆盖什么 | 本模块的规模预估 |
|---|---|---|---|
| **单元** | JUnit 5 + AssertJ（无 Spring 容器） | 领域服务、值对象、策略、状态机、版本策略 | ~78 个用例 |
| **集成** | `AbstractIntegrationTest`（`@SpringBootTest` + Testcontainers PostgreSQL，`@Tag("integration")`）+ MockMvc | 仓储、SQL 条件、库层约束、并发、事务、API、降级、**jsonb 往返** | ~112 个用例 |
| **架构** | ArchUnit（`@Tag("architecture")`）+ `ApplicationModules.verify()` | 模块边界、分层、注解完整性、**Facade 形状守卫** | ~26 条规则 |
| **前端** | Vitest + Testing Library | 权限常量、动作按钮、树与表、降级、契约 | ~24 个用例 |
| **E2E** | **当前无框架**（见 §5.2） | 核心流程及外部执行联调 | **Runner/Agent 尚未实现；控制面契约与 Webhook 可做集成验证** |

**CI 门禁顺序**（§50）：Lint → Compile → Unit Test → Architecture Test → Integration Test → Frontend Test → **E2E Smoke** → Build。
**任一失败禁止合并。**

> **门禁的可执行事实（`.github/workflows/ci.yml`，已核对，与 M07/M08 的 §1 同源）**：
> `Lint`（Checkstyle + ESLint + Prettier）→ `Compile` → `Unit Test`（`-DexcludedGroups=integration`）→
> `Architecture Test`（`-Dgroups=architecture`）→ `Integration Test`（`-Dgroups=integration`，Testcontainers）→
> `Frontend Test`（Vitest + typecheck）→ `Build`。
>
> **两处必须写进 M09 测试类的事实**：
> 1. **标签决定 CI 是否跑你的测试**：单元测试类**不得**打 `integration` 标签；
>    集成测试类必须继承 `AbstractIntegrationTest`（它带 `@Tag("integration")`，且 `@Tag` 会被子类继承）；
>    架构测试类必须打 `@Tag("architecture")`。**打错标签 = 测试在 CI 里被静默跳过**。
> 2. **`E2E Smoke` 目前是占位 job**：`e2e-smoke` 的 `if` 是
>    `github.event_name == 'workflow_dispatch'`，**不在 `needs` 链上** →
>    §50 的门禁链**当前缺最后一环**（平台级缺口，不是 M09 的，§5.2）。

### 1.1 本模块的测试重点与其它模块不同

| 模块 | 测试重心 | 为什么 |
|---|---|---|
| M05 Audit | 不可变性与不丢 | 审计表只增不改 |
| M06 Project | 数据范围 → SQL 条件的翻译 | 翻译错了就是越权 |
| M07 Requirement | 状态机穷举 + 层级与环检测 | 非法组合有 48 种 |
| M08 Task | 状态机穷举（49 种）+ 跨模块写前校验的方向 + 前后端判定一致 | O-25 / O-32 / O-41 |
| **M09 TestCase** | **① 状态机穷举（4 态 → 16 种组合，合法 6 / 非法 10）**；**② jsonb 往返（本模块必测，与 M07/M08 不同）**；**③「内容不变不发事件」的三个落点**（含**不产生版本**）；**④ 版本表与 `current_version_no` 的一致性**；**⑤ 跨模块写前校验的两个方向**（M07 需求 + M08 任务，**双向 fail-closed**）；**⑥ 后端 `allowedActions` ⇒ 前端按钮可点**（坑 #9，**13 个动作全部要有 `ACTION_META`**） | ① 4 个状态共 **16 种有序组合**，非法 **10 种**，且**有两条拒绝规则的优先级**（终态先于无变化，`02-domain-model.md` §3.3 第 10 行）；② **M04 踩过「jsonb 列用 varchar 写 → 静默拒绝」**（坑 #5），而 M07/M08 都没有 jsonb 列 —— **M09 是本项目里第一个「有 jsonb 列且必须专门测它」的模块**；③ 「内容不变不发事件」有**三个落点**（04 §4.6 / 06 §5.1），漏一个就会**用噪声淹没订阅方**，而 M09 的订阅方尚未出现 → **漏了要等到 M13 交付才暴露**；④ `current_version_no` 与 `MAX(version_no)` 的一致性**是本模块新增的一致性检查**（03 §11.2）；⑤ M07/M08 都只是**被**校验方，**M09 是第一个同时向两个上游写入的模块**；⑥ M09 的 `allowedActions` 有 **13 个动作**（M08 只有 9 个），**漏配 `ACTION_META` 的静默故障面更大** |

> **一句话**：M05 的测试重点是「数据不丢」，M06 是「数据不越界」，
> M07 是「状态不越界、层级不成环」，M08 是「跨模块校验的方向正确」，
> **M09 是「jsonb 往返 + 版本一致性 + 不产生噪声事件 + 双向跨模块校验」**。

### 1.2 与 `05-permission-matrix.md` §12.1 的关系（**不重复**）

`05-permission-matrix.md` §12.1 已定义 **28 条**权限相关的自动化测试，§12.2 定义 **9 条**手工验证。
**本文档不重复这 28 条**，只做三件事：

| 本文档做什么 | 在哪 |
|---|---|
| 把 28 条**按测试层归位**（哪几条是架构测试、哪几条是集成测试），并给出**用例编号** | §3.10 / §4.2 的「来源」列 |
| 补充 28 条**之外**的测试（状态机、版本、jsonb、跨模块校验、树、编码、并发、查询计划、事件、降级、前端） | §2 / §3 / §5 |
| 落实 00-scope §5 的 **15 条坑** | §7 |

> **纪律**：两份清单若出现不一致，**以 `05-permission-matrix.md` §12.1 为准**
> （它是权限矩阵的验收标准）。本文档的编号是**执行顺序的编号**，不是新的真相来源。
>
> ⚠️ **本模块的编号范围比 M08 小**（M08 到 248），
> 因为 M09 的状态机只有 4 态（M08 有 7 态）、**没有评论与工时**、
> **没有两个类型分支**（M08 的 Bug 有 `REOPENED`/`VERIFIED`）。
> **但 M09 多了一整块「版本与 jsonb」的测试**（M08 完全没有）。

---

## 2. 单元测试（用例 1–78）

### 2.1 `TestCaseStatusPolicy`（**状态机穷举**，用例 1–26）

**为什么这是最核心的**：状态机是**唯一一个组合问题** ——
`4 状态 × 4 状态 = 16` 种组合，**必须逐个断言**。

| # | 用例 | 断言 |
|---|---|---|
| 1–6 | **6 条合法流转**（`02-domain-model.md` §3.2 的 #1–#6） | 逐个断言 `canTransit(from, to) == true` |
| 7 | `DRAFT → ACTIVE` **有步骤时**允许 | `steps.total >= 1` 且每步有 `expectedResult` → `true` |
| 8 | `DRAFT → ACTIVE` **0 步时**拒绝 | → `TEST_CASE_STEPS_REQUIRED` |
| 9 | `DRAFT → ACTIVE` **有步骤但某步 `expectedResult` 为空**拒绝 | → `TEST_CASE_STEPS_REQUIRED`（**这一条最容易漏**） |
| 10 | `DEPRECATED → ACTIVE` 0 步时拒绝 | → `TEST_CASE_STEPS_REQUIRED` |
| 11–20 | **10 条非法组合**（`02-domain-model.md` §3.3） | 逐个断言错误码 |
| 21 | **`ARCHIVED → ARCHIVED` 报 `TEST_CASE_STATUS_TERMINAL`**（**不是 `NO_CHANGE`**） | **判定顺序：先终态、再无变化** |
| 22 | `DRAFT → DRAFT` 报 `TEST_CASE_STATUS_NO_CHANGE` | 非终态的无变化 |
| 23 | `ACTIVE → ACTIVE` 报 `NO_CHANGE` | — |
| 24 | `DEPRECATED → DEPRECATED` 报 `NO_CHANGE` | — |
| 25 | **`DRAFT → DEPRECATED` 非法**（**且错误消息给出两条出路**） | `message` 含「激活」或「归档」（`02-domain-model.md` §3.6 第 1 行） |
| 26 | `isTerminal()` 只对 `ARCHIVED` 为 `true` | 遍历 4 态 |

> **★ 用例 9 与用例 21 是本节的「易漏点」**：
> - **用例 9**：「至少 1 个步骤」这条前置条件**有两个子条件**（步骤数 ≥ 1 **且** 每步有 `expectedResult`）。
>   只断言前者的测试**会漏掉后者**（而后者是「写了步骤但没写预期结果」这个**最常见的用户错误**）
> - **用例 21**：`ARCHIVED → ARCHIVED` 报哪个错误码，取决于**判定顺序**。
>   `02-domain-model.md` §3.3 明确「**先判终态，再判无变化**」——
>   若实现顺序反了，用户对已归档用例点「归档」会收到「状态未变化」，
>   而**真实原因是它已被封存**（坑 #10：消息必须指向真实原因）
>
> **落点**：这两条都要写成**独立用例**，不能合并进「参数化测试的循环」——
> 合并后失败信息只说「第 N 个组合失败」，而**看不出是哪条规则顺序错了**。

### 2.2 `SuitePath`（用例 27–40，**照抄 M07/M08 的 `Path` 用例**）

| # | 用例 | 断言 |
|---|---|---|
| 27 | `new SuitePath("/12/").depth()` | **`0`**（根） |
| 28 | `new SuitePath("/12/45/").depth()` | **`1`** |
| 29 | `new SuitePath("/12/45/67/").depth()` | **`2`** |
| 30 | `new SuitePath("/12/45/").contains(new SuitePath("/12/45/67/"))` | **`true`**（父子） |
| 31 | **`new SuitePath("/12/45/").contains(new SuitePath("/12/450/"))`** | **`false`**（**兄弟，坑 #4**） |
| 32 | `new SuitePath("/12/45/").contains(new SuitePath("/12/45/"))` | `true`（自身） |
| 33 | `appendChild(45L)` 的结果 | `/12/45/` |
| 34 | `parent()` 对 `/12/45/67/` | `/12/45/` |
| 35 | `parent()` 对 `/12/` | **`null`**（根没有父） |
| 36 | 尾斜杠恒存在（`toString()` 以 `/` 结尾） | — |
| 37 | 非法路径（不以 `/` 开头 / 不以 `/` 结尾 / 空段）抛异常 | — |
| 38 | `isDescendantOf` 对**自身**返回 `false`（与 `contains` 区分） | — |
| 39 | 路径长度上限（`03-database-design.md` 的 `varchar(512)`） | 超长抛异常 |
| 40 | **`replacePrefix(old, new)` 的结果**（用于「移动套件」时重写子树的 path） | 前缀替换后**尾斜杠仍在** |

> **★ 用例 31 必须用「兄弟」编号（45 vs 450）**：M07 的教训是
> **「链式测试测不出尾斜杠缺失」** —— `/12/45/` vs `/12/45/67/`（父子）
> 在「有尾斜杠」与「无尾斜杠」两种实现下**都通过**；
> 只有 `/12/45/` vs `/12/450/`（兄弟）才能暴露（`00-scope.md` §5 坑 #4）。
>
> **★ 用例 40 是 M09 特有的**（M07/M08 的 `Path` 没有 `replacePrefix`，
> 因为它们的树不支持「移动」）—— 见 §3.3 的 `SuiteTreePolicy`。

### 2.3 `SuiteTreePolicy`（用例 41–54，**M09 新增，M07/M08 没有**）

**为什么 M09 需要它**：**套件树支持「移动」**（`07-ui-pages.md` §4.2.2），
而 M07/M08 的树**不支持移动**（需求树只增不迁、任务树的父子是创建时定的）。

| # | 用例 | 断言 |
|---|---|---|
| 41 | 移动套件到**自己的子树**里 → 拒绝 | `TEST_SUITE_CYCLE_DETECTED`（见用例 45） |
| 42 | 移动套件到**自身** → 拒绝 | 同上 |
| 43 | 移动套件到**当前父**（无变化）→ 拒绝（或幂等） | **本稿判定：拒绝** `TEST_SUITE_MOVE_NO_CHANGE`（见下） |
| 44 | 移动套件到**另一个测试项目的套件**下 → 拒绝 | `TEST_SUITE_CROSS_PROJECT` |
| 45 | **子树规模超上限（如 1000 节点）→ 拒绝** | `TEST_SUITE_TOO_LARGE`（见下） |
| 46 | 移动的**深度**超过 `maxDepth` → 拒绝 | `TEST_SUITE_MAX_DEPTH_EXCEEDED` |
| 47 | 合法的移动 → 允许 | — |
| 48 | 移动后**子树的 `path` 全部被重写** | 逐节点断言 |
| 49 | 移动后**子树的 `depth` 全部被重算** | 逐节点断言 |
| 50 | 移动后**受影响节点数**正确（用于 `TestSuiteMovedEvent.affectedCount`） | — |
| 51 | 同父下重名 → 拒绝 | `uk_test_suite_name`（库层 + 应用层） |
| 52 | **移动后是否允许同父重名**？（移动可能撞名） | **本稿判定：拒绝**（`TEST_SUITE_NAME_CONFLICT`） |
| 53 | 根套件的 `parent_id` 为 `null` | — |
| 54 | 根套件之间允许重名吗？ | **`uk_test_suite_root_name`**（`03-database-design.md` §3.6）→ **不允许** |

> **★ 用例 41 与用例 45 是 M09 特有的两个「不能靠库层表达」的约束**：
>
> | # | 约束 | 为什么库层表达不了 |
> |---|---|---|
> | 41 | **移动不能成环** | 库层的 `ck_test_suite_path_prefix`（子 path 必须以父 path 开头）**能**抓到「子树内部的节点被移到自己下面」这种**直接**环，但抓不到「A 移到 A 的孙子下面」这种需要比较**移动前**状态的环 |
> | 45 | **子树规模上限** | 库层无法表达「一次操作影响的行数上限」。**这个上限的目的是防止一次移动锁住整张表**（`03-database-design.md` §11.1） |
>
> **★ 用例 43「移动到当前父」的处理，必须写清理由**：
> 它**既不是错误也不是有效的操作**。**本稿判定：拒绝，但用专门的错误码**
> （`TEST_SUITE_MOVE_NO_CHANGE`，对应 `06-event-contract.md` §5.1 的
> 「内容不变不发事件」—— 若允许这种移动，就会**发一个什么都没变的事件**）。
> **这与 `04-api-contract.md` §3.5 的二次确认要求配合**：
> 用户看到「移动」对话框时，当前父是**默认选中**的 → 直接提交就会得到这个错误 ——
> **因此前端应当禁用「当前父」选项**，而不是让用户提交后收到错误。
>
> **★ 用例 52「移动后撞名」是一个真实的存在性问题**：
> 套件名在同父下唯一（`uk_test_suite_name`）。把 A 移到 B 下面时，
> **B 下面可能已有一个同名的 A'** → 库层的唯一约束会**抛异常**（不是一个友好错误）。
> **因此必须在应用层先查一次**（否则用户收到 500 或一个数据库约束错误，
> 而不是「该层级下已有同名套件」）。

**落点核实（2026-10-30）**：

| 用例 | 状态 |
|---|---|
| 41、42、44、46、47、51 | ✅ 已有：`TestSuiteHierarchyPolicyTest`（注意**类名与本节标题不同** —— 实现叫 `TestSuiteHierarchyPolicy`，不是 `SuiteTreePolicy`；本节标题是设计期命名） |
| 43（移到当前父 → `TEST_SUITE_MOVE_NO_CHANGE`） | ✅ **2026-11-02 已落地**：错误码进 `TestCaseErrorCode`、`checkMove` 的 ①' 条、`04-api-contract.md` §3.5 的 `move` 错误表；单测 `TestSuiteHierarchyPolicyTest#移动到当前父被拒` + 成对锚点 `#根套件提升为根被拒`（防「只判 `newParentId != null`」漏掉根套件）；前端 `TestSuiteMoveDialog` **候选里排除当前父** + 根套件时「提升为根」禁用 |
| 45（子树规模上限 → `TEST_SUITE_TOO_LARGE`） | ✅ **2026-11-02 已落地**：新增仓储方法 `subtreeSize(tenantId, rootPath)`（**节点数，含自己**，与 `subtreeHeight` 是两个口径）；`checkMove` 的 ①'' 条；上限默认 **1000**（`TestSuiteHierarchyPolicy.DEFAULT_MAX_SUBTREE_SIZE`，**纯应用层参数**，库层无约束）；集成测试 `TestCasePersistenceIntegrationTest#批量重写子树路径与深度` 里补了「A 子树=2」与「叶子 height=0 但 size=1」的成对锚点 |
| 48、49、50（子树 path/depth 重写、affectedCount） | ✅ 2026-10-30 补：`TestCasePersistenceIntegrationTest#批量重写子树路径与深度`（直击那段批量 SQL） |
| 52（移动后撞名） | ✅ 已实现，但**错误码是 `TEST_SUITE_NAME_DUPLICATED`**（本行写的 `TEST_SUITE_NAME_CONFLICT` 不存在） |
| 53、54（根套件 `parent_id` 为 null、根层重名） | ✅ 已实现：`checkRoot` + `uk_test_suite_root_name` |

> ✅ **2026-11-02 更新：43/45 已落地**（原写「不是测试缺口，是设计意向未落地……本轮不动」）。
>
> 落地的实际改动：新增两个错误码 + `checkMove` 加 `movingSubtreeSize` 参数 +
> 仓储加 `subtreeSize` + 前端移动对话框排除当前父 + 两个成对锚点。
>
> **两处判据的要点**（都是「不能用便宜的近似替代」）：
> - **43**：不能只判 `newParentId != null` —— 根套件「移到根」时两边**都是 null**，
>   漏判会把它当成合法移动（变异验证：加上 `!= null` 后 `根套件提升为根被拒` 立刻红）。
> - **45**：不能拿 `subtreeHeight` 当规模 —— 扁平子树高度是 0，
>   用它判会让「999 个节点的扁平子树」全部通过
>   （集成测试里那条「叶子 height=0 但 size=1」就是钉这个的）。

#### 48/49/50 的落点（2026-10-30 补）

`TestCasePersistenceIntegrationTest#批量重写子树路径与深度` —— **直击那段批量 SQL**
（`TestSuiteRepositoryImpl#updatePathPrefix`，用原生 `jdbcTemplate` 而非实体赋值）。

| 用例 | 断言 |
|---|---|
| 48 | 后代 `path` = 新前缀 + 自身 id + `/` |
| 49 | 后代 `depth` 按 `depthDelta` 重算（漏了它 → path 对、depth 错，`SuitePath.depth()` 与列 `depth` 不一致，环检测与树深校验全部失效） |
| 50 | `affectedCount` = 1（只有 1 个后代） |
| 48b | **被移动节点自身不被批量更新**（`excludeId` 生效，它由 `moveTo` + `updateWithVersion` 单独更新） |
| 48c | 旧父、新父、兄弟都不被波及 |

**变异验证**：

| 变异 | 打红 |
|---|---|
| `AND id <> ?` → `AND id <> ? - 1`（永不排除自身） | `affectedCount` 1 → 2 |
| `depth = depth + ?` → `depth = depth + (? * 0)` | `depth` 3 → 2 |

⚠️ 这两处变异都**只让测试红、不影响任何编译**，正是这段 SQL 的危险之处：
移动照样「成功」，只是树结构或深度被悄悄改坏。

### 2.4 `TestCaseVersionPolicy`（用例 55–66，**M09 特有，本项目新增**）

**为什么需要它**：版本生成策略是**本模块独有的领域逻辑**
（M07 的 `requirement_version` 是 M07 的；M09 的判据不同 —— 见 `00-scope.md` §3.4 D4）。

| # | 用例 | 断言 |
|---|---|---|
| 55 | 改 `title` → **不生成版本** | `shouldCreateVersion(changeSet) == false` |
| 56 | 改 `description` → **不生成版本** | `false` |
| 57 | **改 `precondition` → 生成版本** | `true` |
| 58 | **改 `expectedResult` → 生成版本** | `true` |
| 59 | **替换步骤 → 生成版本** | `true` |
| 60 | **同时改 `title` 与 `precondition` → 生成版本** | `true`（**任一**关键字段变即生成） |
| 61 | `ChangeSet` 为空 → **不生成版本** | `false`（坑 #12 的落点之一） |
| 62 | `current_version_no` 的递增：从 0 → 1 | — |
| 63 | 版本号的**连续性**（1, 2, 3…） | 逐次断言 |
| 64 | `snapshot` 的内容 == 版本生成时的完整用例状态 | 逐字段比对（含 `steps`） |
| 65 | `snapshot` **不含** `version`（乐观锁字段）与审计字段 | 见下 |
| 66 | 快照大小的**上限判定** | 超过上限 → `TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE` |

> **★ 用例 65 必须写清理由**：快照应当**只含内容，不含元数据**。
>
> | 若快照含 `version`（乐观锁） | 后果 |
> |---|---|
> | 查看历史版本时看到一个「当时的乐观锁值」 | **它没有任何意义**（乐观锁是「当前」的概念），但用户会**以为自己看到了一个有意义的版本号** |
> | 快照含 `updatedAt` / `updatedBy` | 与**版本自己的 `createdAt` / `createdBy` 冲突** —— 两个时间戳，用户不知道哪个是「这个版本什么时候产生的」 |
>
> **写法**：快照 = `{ title, description, precondition, expectedResult, priority, steps: [...] }`
> —— **只有内容字段**。**「这个版本什么时候产生、谁产生的」由 `test_case_version` 自己的审计字段回答。**
>
> **★ 用例 66 的「上限」是一个真实存在的风险**：快照是 **jsonb**，
> 而步骤内容 + 前置条件 + 预期结果**每项上限 20 000 字符**（`03-database-design.md`）。
> 理论最大快照 = 20k×3 + 20k×N（N 个步骤）→ **可能达到 MB 级**。
> **本稿的处置**：设一个上限（如 256 KB），超过则**拒绝生成版本并明确报错**，
> 而不是让 PostgreSQL 接受一个巨大的 jsonb（`04-api-contract.md` §2.1.5 已登记该错误码）。

### 2.5 `TestCaseCodePolicy` / `TestSuiteOrderPolicy`（用例 67–72，**照抄 M07/M08**）

| # | 用例 | 断言 |
|---|---|---|
| 67 | `TC` + 6–12 位数字的格式 | `TestCaseCode.of("TC000123")` 通过 |
| 68 | 非法格式（`TC-1` / `tc000123` / `TC0001`） | 抛异常 |
| 69 | 编码的**段数**与 `03-database-design.md` 的 CHECK 一致 | — |
| 70 | 编码**不含测试项目 id**（是全局序列） | 见下 |
| 71 | 套件树的**同级排序**（`path ASC` 前序） | — |
| 72 | 用例列表的**固定排序**（`04-api-contract.md` §1.5） | 后端不接受客户端排序 |

> **★ 用例 70 必须写清理由**：`testcase_seq` 是**全局序列**
> （`03-database-design.md` §4.3，`ON CONFLICT ... RETURNING`），
> 而**不是「每个测试项目自己的序号」**。
> **理由**：编码是**跨项目展示**的（用例池 `04-api-contract.md` §4.3 会列出多个项目的用例）
> → 若编码按项目局部递增，**用户会在池视图里看到两个 `TC000001`** →
> 他会以为「这两个是同一条用例」或「页面出 bug 了」。
> **断言方式**：`TestCaseCodePolicy` 的测试要断言「编码的生成**不依赖 `projectId`**」
> （传入任意 `projectId` 都得到同一格式）。

**落点**：`TestCaseCodePolicyTest`（18 项），2026-10-30 补。此前 `TestCaseCodePolicy`
与 `TestCaseCode` **零测试引用**（`grep -rl` 在 `src/test` 下无命中）。

**69 的实现方式**：**读迁移文件**取正则，不抄副本。从
`V901__test_case_core.sql` 的 `CHECK (code ~ '^TC[0-9]{6,12}$')` 里提取，
与 `TestCaseCode.pattern()` 比对。抄副本只能测「我抄得对」。

**70 的断言方式**：结构上 `next(long tenantId)` **没有 `projectId` 参数**；
行为上再钉一次 —— 同一序号、不同租户 → 完全相同的编码文本。

除 67–70 外另补 6 组：

| 补 | 用例 | 为什么值得测 |
|---|---|---|
| 68b | `null` / 空白 → `NexoraException`（不是 NPE） | 空白串会先过 `isBlank` 再被拒；若漏了会走到正则里抛 NPE |
| 70b | `next(t) == TestCaseCode.of(seq)` 逐字相同 | 类注释的**硬约束 ②**：格式化只在一处。若策略里再写一份 `String.format`，两份会各自演化而**编译器不会发现** |
| 70c | `of(1000000) == TC1000000` 且 `!= TC100000` | 截断会与 100000 撞码，唯一约束到插入时才炸 |
| 70d | `of(1000000000000)`（13 位）→ 拒绝 | 上限是**显式失败**而非静默截断 |
| 70e | `of(0)` / `of(-1)` → 拒绝 | **`0` 尤其危险**：`%06d` 会生成 `TC000000`，完全匹配格式，放行就产生一条「序号 0」的用例，而序列表里没有这个号 |
| 70f | 端口为空 → 构造即 NPE | 不留到运行期 |

**变异验证**（三处同时打坏，共 4 红）：

| 变异 | 打红 |
|---|---|
| `TestCaseCode` 正则 `{6,12}` → `{6,}` | `超十二位被拒`、`非法编码被拒`（13 位那条）、`与库层正则逐字一致` |
| `of(seq)` 的 `seq <= 0` → `seq < 0` | `非正序号被拒`（`0` 那条） |
| `V901` 的库层正则 `{6,12}` → `{6,16}` | `与库层正则逐字一致` |

⚠️ 第三个变异必须**字节级还原** `V901`，否则 Flyway 下次启动报 `checksum mismatch`。

### 2.6 枚举一致性（用例 73–78，**照抄 M08 的「枚举 ↔ CHECK 一一对应」**）

| # | 用例 | 断言 |
|---|---|---|
| 73 | `TestCaseStatus` 的取值集合 == 库层 CHECK 的 `IN` 列表 | **逐个比对**（若有人加枚举值没改 CHECK，写入会被库层拒绝 → 这条让它在 CI 就可见） |
| 74 | `TestProjectStatus` 的取值集合 == 库层 CHECK | — |
| 75 | `TestCaseChangeType`（**若存在**）的取值集合 == 库层 CHECK | ⚠️ **见下** |
| 76 | `AttachmentKind`（若有）的取值集合 == 库层 CHECK | — |
| 77 | 枚举的 `isTerminal()` 与库层「终态集合」的一致性 | `ARCHIVED` |
| 78 | **`TestCaseStatus` 只有 4 个值**（防止有人「顺手加了 `REVIEWING`」） | `values().length == 4` |

> **★ 用例 75 的「若存在」必须写清**：`04-api-contract.md` §9.4 记载了
> **「变更记录不提供 `changeType` 筛选」**（**O-41 的教训** ——
> 契约说「可选」而实现是「非空即 400」）。

**落点**：`TestCaseEnumConsistencyTest`（9 项），2026-10-30 补。

**「若存在」已核实（两处命名与本节不同）**：

| 本节写法 | 实际 |
|---|---|
| `TestCaseChangeType`（若存在） | 类名是 **`ChangeType`**，库层 `ck_test_case_change_log_type` **确实存在**（7 个值，含 `VERSION`） |
| `AttachmentKind`（若有） | 类名是 **`UploadStatus`**，库层 `ck_test_case_attachment_status` 存在（3 个值） |

**73–76 的实现方式**：与 M03 同型 —— `getResourceAsStream` 读 `V900`/`V901`/`V903`，
按约束名截出 `IN (...)`（截到下一个 `CONSTRAINT`），提取 `'XXX'` 与 `Enum#name()` 比对。
**抄副本只能测「我抄得对」。** `ck_test_case_change_log_type` 的 `IN` 列表是**跨行**的，
解析器用 `[^)]*` 跨行匹配。

除 73–78 外另补 3 组：

| 补 | 用例 | 为什么值得测 |
|---|---|---|
| 77b | 「终态」与「可编辑」是**两个独立判断**：`DEPRECATED` 不是终态但可编辑 | 合成一个判断会给 `DEPRECATED` 加「过时所以不能改」，于是「给过时用例补一句为什么过时」变成不可能 |
| 77c | `isEffective()` 只有 `ACTIVE` | 覆盖率统计只引用生效用例；多一个会让统计虚高 |
| 77d | `requiresStepsToActivate()` 只有 `ACTIVE` | 判据挂在状态上而不是边上，`DEPRECATED → ACTIVE` 同样要求「至少 1 步且每步有预期结果」 |

**变异验证**（两处同时打坏，共 3 红）：

| 变异 | 打红 |
|---|---|
| `V901` 的 `ck_test_case_status` 去掉 `'DEPRECATED'` | 73 |
| `TERMINAL = Set.of(ARCHIVED)` → `Set.of(ARCHIVED, DEPRECATED)` | 77、77b |

⚠️ `V901` 必须**字节级还原**，否则 Flyway 报 `checksum mismatch`。
> **M09 的处置是「要么不做、要么做全」**（`00-scope.md` §5 坑 #11）：
> **本稿选择「不做」** → 若库层有 `change_type` 列，它是**内部的分类字段**，
> **不出现在任何 API 参数里**。
> **因此用例 75 的断言是**双向**的**：
> ① 枚举取值集合 == CHECK 列表（内部一致性）；
> ② **`TestCaseChangeType` 不出现在任何 `@RequestParam` / DTO 字段里**（见 §4 的架构测试）。

---

## 3. 集成测试（用例 79–190）

### 3.1 编码序列的并发不重号（用例 79–81，**照抄 M07/M08**）

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 79 | **并发创建 20 条用例** | 20 个线程各提交一次 | **20 个不同的编码**（无重复） |
| 80 | 编码**连续**（不跳号，或允许跳号但有单调性） | — | 后创建的编码 > 先创建的 |
| 81 | **跨测试项目的编码不冲突** | 两个测试项目各创建 1 条 | 两个编码不同（证明序列是全局的，用例 70 的集成侧） |

> **★ 为什么这条测试必须用真实并发**：`testcase_seq` 用
> `INSERT ... ON CONFLICT ... RETURNING`（`03-database-design.md` §4.3）——
> 它是**唯一**能保证「并发下不重号」的写法。
> **单线程测试测不出「用了序列但没加锁」的实现**（那种实现单线程完全正常）。

### 3.2 库层约束（用例 82–100，**逐条覆盖 `03-database-design.md` 的 CHECK**）

| # | 用例 | 断言 |
|---|---|---|
| 82 | `uk_test_case_code` 违反 → 抛异常 | 相同编码插两次 |
| 83 | `ck_test_case_title_not_blank` | 空 title 被库层拒绝 |
| 84 | `ck_test_case_step_no_positive` | `step_no = 0` 被拒 |
| 85 | `uk_test_case_step_no` | 同一用例下 `step_no` 重复被拒 |
| 86 | `ck_test_case_version_no_positive` | `version_no = 0` 被拒 |
| 87 | **`uk_test_case_version_no`** | 同一用例下版本号重复被拒 |
| 88 | `ck_test_suite_path_format`（`^/(\d+/)+$`） | 非法路径被拒 |
| 89 | **`ck_test_suite_depth_parent`**（`depth` 与 `parent_id` 的双向蕴含） | 见下 |
| 90 | `ck_test_suite_path_prefix`（子 path 必须以父 path 开头） | 违反被拒 |
| 91 | `uk_test_suite_name`（同父同名） | 违反被拒 |
| 92 | `uk_test_suite_root_name`（同测试项目下的根同名） | 违反被拒 |
| 93 | `ck_test_project_name_not_blank` | — |
| 94 | **`ck_test_case_attachment_storage_key_not_url`** | `storageKey` 是 URL → 被拒（照抄 M07/M08） |
| 95 | 外键：`test_case.test_project_id` 指向不存在的测试项目 | 被拒 |
| 96 | 外键：`test_suite.test_project_id` 跨测试项目 | 被拒 |
| 97 | **`test_case_attachment` 的跨租户插入**（带错误的 `tenant_id`） | 被拒或查询不可见 |
| 98 | `ck_test_case_status` 的 `IN` 列表 == 枚举（用例 73 的库层侧） | — |
| 99 | `ck_test_case_change_log` 的字段约束 | — |
| 100 | **审计字段的 `NOT NULL`**（`created_at` / `created_by`） | — |

> **★ 用例 89 的「双向蕴含」是 M09 从 M08 学到的**（`03-database-design.md` §3.2）：
> `depth = 0 ⟺ parent_id IS NULL` 与 `depth > 0 ⟺ parent_id IS NOT NULL`
> —— **两个方向都要有约束**。
> 若只写「`depth` 是 0 时 `parent_id` 必须为空」，那么
> **「`depth` 是 3 但 `parent_id` 为空」这个矛盾状态可以通过**（它会破坏 `path` 的语义）。
> **因此用例 89 要构造两个方向的违反各一次。**

### 3.3 树与索引（用例 101–118）

| # | 用例 | 断言 |
|---|---|---|
| 101 | **创建根套件后回读** | `depth == 0`、`parent_id == null`、`path` 形如 `/12/` |
| 102 | 创建子套件 | `depth == 1`、`path` 形如 `/12/45/`（**父 id 在前**） |
| 103 | 创建孙套件 | `depth == 2` |
| 104 | **子树查询能查到子树**（坑 #3） | 建 1 根 + 2 子 + 1 孙 → 查根 → **返回 4 个节点** |
| 105 | **兄弟节点不误命中**（坑 #4） | 建 `/1/45/` 与 `/1/450/` → 查 `/1/45/` → **只返回 45 那棵** |
| 106 | 树按 `path ASC` 返回（前序） | — |
| 107 | **`EXPLAIN`：取最新一版** | 走 `idx_test_case_version_latest`；**不得出现 `Sort`**（`03-database-design.md` §7.2 第 1 条） |
| 108 | **`EXPLAIN`：某需求下的用例** | 走 `idx_test_case_by_requirement`；**不得 `Seq Scan`**（§7.2 第 2 条） |
| 109 | **`EXPLAIN`：某套件的子树** | 用得上 `LIKE 'prefix%'`（验证 `varchar_pattern_ops`）（§7.2 第 3 条） |
| 110 | 套件列表的 `caseCount`（`04-api-contract.md` §3.2） | **只发 1 次 SQL**（**不是 N+1**）—— 见下 |
| 111 | 用例列表的 `total`（带全部筛选参数） | 200（不是 500）；`total` 是数字且 ≥ `items.size()`（坑 #1） |
| 112 | **移动套件后，子树的 `path` / `depth` 全部正确** | 逐节点回读 |
| 113 | **移动套件后，受影响节点数 == `affectedCount`** | — |
| 114 | 删除套件（**两步走**，`03-database-design.md` §3.3） | 用例的 `test_suite_id` 被置空（**不级联删除**）；套件被删 |
| 115 | **删除套件后用例仍在**（P-REF-1 的验收） | 用例数不变；它们出现在「未分组」 |
| 116 | `deletion-impact` 的数字与实际删除结果一致 | — |
| 117 | 深度超限（`maxDepth`） | 创建第 N+1 层被拒 |
| 118 | 两个测试项目下的同名套件**互不冲突** | — |

> **★ 用例 110 的「N+1」是 M09 的特有风险**（`04-api-contract.md` §3.2 已明令禁止）：
> 测试项目列表要显示「每个测试项目有多少用例」（`caseCount`）。
> **最省事的实现是对每个测试项目发一次 `COUNT`** —— 列表 20 行就是 20 次查询。
> **断言方式**：用 datasource 代理 / `P6Spy` **统计 SQL 条数**，
> 断言「1 个测试项目列表请求 ≤ 3 条 SQL」（允许：主查询 + count + 可能的一次 join）。
> **M04/M06 已有先例**（`01-module-design.md` §13 的对齐检查引用了它）。

### 3.4 **jsonb 往返**（用例 119–126，**★ 本模块必测，M07/M08 都没有**）

> **00-scope §5 坑 #5 原文**：「**jsonb 列用 `varchar` 写 → PostgreSQL 静默拒绝**」
> —— M04 的 `options` / `validation` 从交付起就是坏的（**功能写不进、无报错**）。
> `00-scope.md` 明确写了「**本模块必测**（`test_case_version.snapshot`）」。

| # | 用例 | 断言 |
|---|---|---|
| 119 | **`snapshot` 写入后能读回，且内容逐字段相等** | 含 `title` / `description` / `precondition` / `expectedResult` / `priority` / `steps` |
| 120 | **`snapshot` 里的 `steps` 是 JSON 数组**（不是字符串） | 读回后 `snapshot.steps` 是 `List`，元素是对象 |
| 121 | **`snapshot` 含中文 / 特殊字符（`"` / `\` / emoji）** | 逐字符相等（**UTF-8 与转义**） |
| 122 | **`snapshot` 含 `null` 字段** | `testData: null` 原样读回（**不是 `""`，也不是字段消失**） |
| 123 | **用错误的 JDBC 类型写 `snapshot`**（故意用 `setString` 之外的方式绕过实体） | **PostgreSQL 抛异常**（证明库层**不是静默接受**） |
| 124 | `snapshot` 的大小上限（用例 66 的集成侧） | 超限时明确报错 |
| 125 | **同一条用例的多个版本的 `snapshot` 互不干扰** | 逐个比对 |
| 126 | `snapshot` 的**列类型是 `jsonb`**（不是 `text` / `varchar`） | 查 `information_schema.columns` 断言 `data_type == 'jsonb'` |

> **★ 用例 123 是本节的**核心**（`Nexora_Task/09-test-plan.md` §7 坑 #5 的处置方式）：
> 它**故意用错的类型写入**，断言 PostgreSQL **抛异常**。
> **这是唯一能证明「库层不是静默接受」的方式** ——
> 若只用实体写入（正常类型），**测不出「有人把 `TypeHandler` 删了会怎样」**。
>
> **★ 用例 126 是「列类型断言」—— 一条便宜但极有价值的守卫**：
> 它防的是「有人为了修某个问题把列从 `jsonb` 改成 `text`」
> （M01 曾经这么做过：**把列从 jsonb 降成了 text**，因为踩了同一个坑）。
> **降级成一个 `text` 列会让所有「按 JSON 查」的能力消失，而且没有任何测试会失败。**
>
> **★ M09 的 jsonb 用法与 M04 的关键差异**：
> | | M04 | M09 |
> |---|---|---|
> | 列 | `options` / `validation` | `test_case_version.snapshot` |
> | 写入频率 | 高（每次改自定义字段定义） | **低**（只在关键变更时生成版本） |
> | 读回频率 | 高（渲染表单） | 中（查看历史版本） |
> | **失败的表现** | 自定义字段功能**从交付起就是坏的** | 版本功能坏，**但用例本身能用**（不易被察觉） |
>
> **最后一行让 M09 的 jsonb 缺陷更隐蔽** —— 因为**用例的主流程不经过 `snapshot`**
> （创建 / 编辑 / 流转都不写版本表外的 jsonb）。
> **因此用例 119–126 不是「覆盖一个技术点」，而是「保证一个会静默失效的功能被验证」。**

### 3.5 **四类必测集成测试**（用例 127–150，**00-scope §5 的要求**）

`Nexora_Task/09-test-plan.md` §3.4 定义了四类必测（写入可查 / 跨租户隔离 / 敏感值不外泄 / 状态机跳步被拒）。
**M09 逐类落实**：

| 类 | 用例 | 断言 |
|---|---|---|
| **① 写入可查** | 127–136 | 每一类实体「创建后能按 id / 按列表查到」：测试项目 / 套件 / 用例 / 步骤 / 版本 / 标签关联 / 链接 / 附件 / 变更记录 / 关联（**10 类**） |
| **② 跨租户隔离** | 137–143 | 租户 A 创建的实体，租户 B 按 id 查 **404**（不是 403，不是 200）；列表**不含** A 的数据；`test_case_version` / `test_case_change_log` 同样 |
| **③ 敏感值不外泄** | 144–147 | 见下 |
| **④ 状态机跳步被拒** | 148–150 | 通过 HTTP 直接调 `archive`（跳过 `deprecate`）等 **10 种非法组合**（用例 11–20 的集成侧） |

> **★ ③ 敏感值不外泄在 M09 的三处具体落点**（`01-module-design.md` §10.4 的禁令）：
>
> | # | 落点 | 断言 |
> |---|---|---|
> | 144 | **`precondition` / `expectedResult` / 步骤内容不出现在日志里** | 创建一条 `precondition` 含 `password=xxx` 的用例 → 抓日志 → **断言 `xxx` 不出现在任何一行**（M04/M05 的先例：脱敏断言） |
> | 145 | **`snapshot`（jsonb）不出现在日志里** | 同上，含特殊标记的 `snapshot` |
> | 146 | **审计事件的载荷不含正文** | `06-event-contract.md` §2.4 的 17 个审计动作**只带 `testCaseId` / `title`**，不带正文 |
> | 147 | **`deletion-impact` 的响应不含**用例标题 / 正文（只含**计数**） | 断言响应体的字段名集合 == `{suiteCount, descendantSuiteCount, caseCount, exclusiveCaseCount, attachmentCount}` |
>
> **★ 用例 144 为什么用「测试账号密码」这个具体场景**：
> 用例的 `precondition`**经常写着测试账号与密码**（`01-module-design.md` §10.4 的原话）。
> **这不是假设的风险** —— 它是这个领域的**常态**。
> 因此 M09 必须**把「含密码的文本不落日志」写成一条断言**，
> 而这条断言的失败模式**极其隐蔽**（日志里有一行含密码，没人会注意到）。

### 3.6 **「内容不变不发事件」的三个落点**（用例 151–158）

> **来源**：`06-event-contract.md` §5.1 的「三个落点」表。

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 151 | `PATCH` 用例，**内容不变** | 提交与当前完全相同的字段 | **不发 `TestCaseUpdatedEvent`** |
| 152 | `PATCH` 用例，**只改 `title`** | — | 发 **1** 个 `TestCaseUpdatedEvent`；**不发** `TestCaseVersionCreatedEvent` |
| 153 | `PATCH` 用例，**改 `precondition`** | — | 发 **2** 个（`Updated` + `VersionCreated`）（`06-event-contract.md` §5.1 第 7 行） |
| 154 | **整体替换步骤但内容逐字相同** | 提交与当前相同的步骤数组 | **不发事件、不生成版本**（**这一条最容易漏**） |
| 155 | 整体替换步骤且内容不同 | — | 发 **2** 个（`StepsReplaced` + `VersionCreated`） |
| 156 | **关联需求（`requirementId` 从 456 改成 456）** | — | **不发 `TestCaseLinkedEvent`** |
| 157 | 关联需求（从 `null` 改成 456） | — | 发 1 个 |
| 158 | **一次流转产生的事件数量与种类** | `DRAFT → ACTIVE`（有步骤） | **恰好 1 个 `TestCaseStatusChangedEvent`**；**不另发** `TestCaseArchivedEvent`（`06-event-contract.md` §3.2.1） |

> **★ 测试事件的方式**：用 Spring 的 `@RecordApplicationEvents`（或一个测试用的监听器
> 收集事件到 `List`），**断言列表的大小与元素类型** ——
> **不要**只断言「事件类存在」。
> **落点**：`Nexora_Task/09-test-plan.md` §3.9 的同一做法。
>
> **★ 用例 158 的断言必须同时检查「数量」与「种类」**：
> 只检查数量会漏掉「发了两个不同的事件」；
> 只检查种类会漏掉「同一个事件发了两次」。
> **（`06-event-contract.md` §3.2.1 明确要求「一次流转产生的事件数量与种类」。）**
>
> **★ 为什么用例 154 最容易漏**：「整体替换步骤」是一个 **PUT**，
> 而 PUT 的常规语义是「无论内容是否变化，都是一次替换动作」。
> **因此实现者很自然会「PUT 就发事件」** ——
> 但 `06-event-contract.md` §5.1 明确要求「步骤内容逐字相同 → 不发、不生成版本」。
> **理由**：前端可能因为「用户点了保存但什么都没改」而发出这个 PUT；
> 若每次都发事件+生成版本，**一份稳定的用例会积累上百个完全相同的版本**。

### 3.7 **跨模块校验的两个方向（fail-closed）**（用例 159–174）

> **来源**：`00-scope.md` §4.2（写关联前必须校验目标可写）、`04-api-contract.md` §8。

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 159 | 关联**可写**的需求 | M07 的 `isRequirementWritable` 返回 `true` | 成功 |
| 160 | 关联**不可写**的需求（M06 项目已归档） | `false` | **409** `TEST_CASE_LINK_TARGET_NOT_WRITABLE`（⚠️ 2026-10-27 更正：原写 403，与 `04-api-contract.md` §2.2 的**错误码表**冲突；按「契约是权威」改为 409） |
| 161 | 关联**不可写**的任务 | M08 的 `isTaskWritable` 返回 `false` | **409**（**同一错误码**，文案区分）（⚠️ 同上更正） |
| 162 | **M07 门面不可用（抛异常）** | mock 抛异常 | **失败**（**fail-closed**，不是「跳过校验」） |
| 163 | **M08 门面不可用（抛异常）** | mock 抛异常 | **失败**（同上） |
| 164 | **M07 门面返回「查不到」** | `Optional.empty()` | **失败**（fail-closed） |
| 165 | 关联**别的项目**的需求 | 需求属于项目 B，用例属于项目 A | **409** `TEST_CASE_LINK_CROSS_PROJECT`（⚠️ 2026-10-27 更正：原写 400，与 `04-api-contract.md` §2.2 的**错误码表**（`= 409`）冲突；按「契约是权威」改为 409） |
| 166 | 关联**别的项目**的任务 | 同上 | **409**（**同一错误码**）（⚠️ 同上更正） |
| 167 | 关联**不存在的需求 id** | — | 404 |
| 168 | 关联**已归档**的需求 | `isRequirementWritable` 的语义 | 403（**与 160 同一路径**） |
| 169 | **解除关联不需要校验目标可写** | 需求已归档，解除关联 | **成功**（见下） |
| 170 | 解除关联后再关联其他 | — | — |
| 171 | **用例所属测试项目归档后，关联操作失败** | 本地 `isTestCaseWritable` | 403 `TEST_CASE_NOT_WRITABLE` |
| 172 | **用例所属 M06 项目归档后，关联操作失败** | M06 判定 | 403（**同一错误码**，文案区分 —— §3.8 用例 178） |
| 173 | 关联方向的**架构约束**：M09 只调 `isXxxWritable`，**不查目标实体的业务字段** | ArchUnit / 代码审查 | 见 §4 |
| 174 | **批量场景**：一次事务里连续关联两个目标，第二个失败 | — | **两个都不生效**（事务回滚） |

> **★ 用例 162/163/164 是本节的核心**：**fail-closed** 的意思是
> 「**依赖不可用时，拒绝写操作**」（而不是「跳过校验」）。
> **为什么必须这样**：若 M07 门面挂了就跳过校验，那么
> **一个本该被拒的关联会成功** —— 而它**不会报错**。
> **这与「读可降级、写必须失败」是同一条原则**（M07 的 `08-reference-projects.md` §5 的原文）。
> **断言方式**：mock 门面抛异常 / 返回空 → 断言**调用方收到 403/400**，
> **不是 200，也不是 500**（500 意味着「没接住异常」）。
>
> **★ 用例 169 是一个反直觉的判定，必须写清**：
> 「解除关联」**不需要**校验目标可写。理由：
> | 若解除关联也要求目标可写 | 后果 |
> |---|---|
> | 需求归档后，用户**无法解除**用例与它的关联 | 用户被锁在一个**错误的关联**里 —— 他能看到的只是「关联了一个归档的需求」，**改不掉** |
> | 与「归档 ⇒ 内容只读」的语义冲突 | 归档的**是需求**，不是「用例与需求的关联」。**用例本身仍然活跃**，它**有权清理自己与陈旧需求的关联** |
>
> **判据**：**「校验目标可写」的目的是「防止给一个已被封存的对象增加新的引用」**，
> 而**删除一个引用**不违反这个目的。
> **这与 M08 的「解除标签」同一方向**：M06 的标签被删后，
> 任务应当能**移除**这个标签（而不是被锁住）。

### 3.8 跨模块判定的一致性与 `allowedActions`（用例 175–182）

| # | 用例 | 断言 |
|---|---|---|
| 175 | `allowedActions` 的**13 个动作**与 `04-api-contract.md` §4.4.1 的规则**逐条一致** | 参数化：构造不同 `status` / `steps.total` / 关联状态的用例，断言 `allowedActions` 的集合 |
| 176 | **0 步的 `DRAFT` → `allowedActions` 不含 `activate`** | **坑 #9 的核心断言**（`steps.total >= 1` 的依赖） |
| 177 | **1 步的 `DRAFT` → 含 `activate`** | 与 176 成对 |
| 178 | **已归档（`ARCHIVED`）→ `allowedActions` 为空** | `02-domain-model.md` §3.2 的 #7 |
| 179 | **只读（测试项目归档）→ `allowedActions` 为空** | 本地判定 |
| 180 | **只读（M06 项目归档）→ `allowedActions` 为空** | M06 判定（**同一结果**） |
| 181 | **已关联需求 → 含 `unlinkRequirement` 且不含 `linkRequirement`** | 单值外键的两个方向 |
| 182 | `viewVersions` **总是**在 `allowedActions` 里 | 即使只读（**看历史不算写**） |

> **★ 用例 176 是本模块「坑 #9」的**后端**侧断言，
> 它与 `07-ui-pages.md` §5.3 的前端断言（`TestCaseActionButtons` 不渲染 `activate`）成对**。
> **两处都要有**：后端保证「不给出不允许的动作」，前端保证「不渲染没有的动作」。
>
> **★ 用例 182 的「总是」值得单独写**：
> `viewVersions` 是 `allowedActions` 里**唯一一个不受 `writable` 影响的动作**。
> 理由：**「看历史」不是写操作**（`04-api-contract.md` §9.2 的权限是 `testcase:view`）。
> **若实现者把它也加上 `writable` 条件**，那么「测试项目归档后用户在界面上看不到版本历史」——
> **而用例 182 会让这个错误在 CI 里暴露。**

### 3.9 事件（用例 183–186，**来源：`06-event-contract.md`**）

| # | 用例 | 断言 |
|---|---|---|
| 183 | **10 个事件类都是 `public`** | 反射断言 |
| 184 | **事件载荷不含领域类型** | 反射扫描字段类型，断言无 `com.nexora.testcase.domain.model..` |
| 185 | **事件载荷不含正文**（三条禁令的机械检查） | 断言字段名集合 ∉ `{description, precondition, expectedResult, snapshot, stepsContent, content}` |
| 186 | **`occurredAt` 在全部 10 个事件里都有**（订阅方做幂等键要用） | 反射断言 |

> **★ 用例 185 是「机械化的禁令检查」**：
> 禁令靠人记**一定会漏**（M08 的「`title` 看起来应该带但刻意不带」就是一个例子）。
> **把它写成反射断言**：扫描事件类的字段名，与一个**黑名单**比对。
> **黑名单的维护**：新增事件时，若字段名命中黑名单 → 测试失败 →
> 强迫作者**显式确认**（要么改名，要么把它从黑名单里移除并说明理由）。

### 3.10 权限（用例 187–190，**来源：`05-permission-matrix.md` §12.1 的 #19–#28**）

> **本节只做「归位 + 编号」**（§1.2 的分工），**不重复那 28 条的内容**。

| # | 用例 | 对应 §12.1 | 断言 |
|---|---|---|---|
| 187 | 无 `testcase:view` 时用例池返回 **403** | #19 | — |
| 188 | 无 `testcase:create` 时创建返回 **403** | #20 | — |
| 189 | `TENANT_MEMBER` 能读用例列表（200）、**不能**创建（403） | #21 | §4.4 的「默认更严」的端到端验证 |
| 190 | **M06 项目归档 ⇒ 所有写操作 403 `TEST_CASE_NOT_WRITABLE`**；**M09 测试项目归档 ⇒ 同上** | #28 | §6.2 的 ④a 与 ④b，**错误码相同**（文案区分） |

> **★ 190 必须测「两个归档来源」，且断言「错误码相同、文案不同」**：
> `02-domain-model.md` §4.3 与 `04-api-contract.md` §2.1 都要求
> **两个来源用同一个错误码** —— 因为**它们对调用方是同一件事**（「不可写」）。
> **若实现成两个错误码**，前端的错误处理要写两遍（而其中一遍很可能漏）。

---

## 4. 架构测试（用例 191–216）

**全部打 `@Tag("architecture")`。**

| # | 用例 | 来源 | 断言 |
|---|---|---|---|
| 191 | `ApplicationModules.verify()` 通过 | — | 模块依赖无环、无违规 |
| 192 | M09 **不依赖** M10–M23 | — | ArchUnit：`com.nexora.testcase..` 不依赖这些包 |
| 193 | 其它模块**只**依赖 `com.nexora.testcase.api` 与 `com.nexora.testcase.domain.event` | — | ArchUnit 规则 |
| 194 | `com.nexora.testcase.api` 标 `@NamedInterface("api")` | — | 注解存在 |
| 195 | `com.nexora.testcase.domain.event` 标 `@NamedInterface("events")` | — | 注解存在 |
| 196 | `domain` 层**不依赖** `adapter` / `infrastructure` | — | 分层规则 |
| 197 | `domain` 层**不依赖** Spring 的 Web 类型 | — | 无 `org.springframework.web..` |
| 198 | **M09 不依赖 M06 / M07 / M08 的 `domain` / `application` / `adapter` / `infrastructure`** | — | 只能依赖它们的 `api` 与 `domain.event` |
| 199 | **M09 不直接调用 M03 的 `IamQueryFacade.resolveDataScope`** | `05-permission-matrix.md` §1.1 | ArchUnit：不引用该类型（**可见性完全走 M06**） |
| 200 | **每个 `@RequestMapping` 方法都有 `@RequiresPermission`** | §12.1 #11 | **无遗漏**（方法数 == 带注解的方法数） |
| 201 | 注解值都在 **18 个权限点**里 | §12.1 #12 | **无拼写错误** + **格式合法**（见下） |
| 202 | 注解的**数量分布**与 `05-permission-matrix.md` §5.2 一致 | §12.1 #13 | ⚠️ **从注解上统计**（不硬编码数字） |
| 203 | `archive` 端点用 `testcase:archive`（**不是** `status:change`） | §12.1 #14 | 防易错点 2 |
| 204 | `PUT .../requirement` 用 `testcase:link:requirement` | §12.1 #15 | 防易错点 3 |
| 205 | `PUT .../links` 用 `testcase:link:replace`（**不是** `link:requirement`） | §12.1 #16 | 防易错点 4（§3.2 的命名陷阱） |
| 206 | `GET .../deletion-impact` 用 `testcase:suite:delete`（**不是** `view`） | §12.1 #17 | 防易错点 5（§5.5 的规则） |
| 207 | **路径参数名不在缩写黑名单里** | `04-api-contract.md` §1.10 | 扫描 `@PathVariable`，断言名字 ∉ `{tid,pid,cid,aid,wid,rid,tpid}` |
| 208 | **`TestCaseChangeLogRepository` 没有 `update` / `delete` 方法** | `02-domain-model.md` §11 | 反射断言方法名集合 |
| 209 | **`TestCaseVersionRepository` 没有 `update` / `delete` 方法**（**版本只追加**） | `03-database-design.md` §5.2 | 反射断言 |
| 210 | **`TestCaseQueryFacade` 没有写方法** | `06-event-contract.md` §7.2 | 反射断言方法名前缀 ∉ `{create,update,delete,save,link,archive}` |
| 211 | **`TestCaseQueryFacade` 的形状守卫**（`01-module-design.md` §11.3 的原则 2） | — | 反射断言方法签名集合 == 契约 §10.1 的清单 |
| 212 | `HttpTestProvider` 是唯一 `TestProvider` 实现 | `01-module-design.md` §4.8 | 架构扫描断言生产代码只有一个实现，且不包含脚本执行代码 |
| 213 | `TestRunService` 接入 `TestProvider` | `04-api-contract.md` §11.1 | 断言启动、取消路径均通过端口调用；禁止绕过 Provider |
| 214 | Webhook 安全与幂等 | `04-api-contract.md` §11.2 | 覆盖 HMAC、timestamp replay、`(tenantId,eventId)` 幂等、tenant/provider/externalRun/item 校验 |
| 215 | V906 执行表结构 | `03-database-design.md` / V906 | 覆盖执行关联唯一性、外部明细标识和租户事件幂等 |
| 214 | **Webhook 安全与幂等** | `04-api-contract.md` §11.2 | HMAC、timestamp replay、`(tenantId,eventId)` 幂等及 tenant/provider/externalRun/item 校验 |
| 215 | **V906 执行表结构** | `04-api-contract.md` §11.2 | 执行关联唯一性、外部明细标识、租户事件幂等 |
| 216 | **`TestCaseChangeType` 不出现在任何 `@RequestParam` / DTO 字段里** | `04-api-contract.md` §9.4（**O-41**） | **坑 #11 的守卫**（「要么不做、要么做全」） |
| 215 | M09 **不定义任何 `test:` / `suite:` / `case:` 前缀的权限点** | `05-permission-matrix.md` §3.4 | 扫描注解值，断言全部以 `testcase:` 开头 |
| 216 | **M09 的代码里没有硬编码的后端错误消息副本** | **坑 #14** | 见下 |

> **★ 用例 201 与 M08 的差异**：M08 的 216 只判「在 15 个权限点里」。
> **M09 的 201 必须同时校验「格式合法」与「在 18 个清单里」**：
> **`@RequiresPermission` 的值只是一个字符串** —— 若权限点**没被注册**，
> `PermissionCode` 的构造**不会被执行**，因此**格式错误不会被发现**
> （`Nexora_Task/09-test-plan.md` §7 坑 #6 的原话：「若它没被注册，
> `@RequiresPermission` 的值只是一个字符串，**不会校验格式**」）。
> **落点**：用例 201 要**逐个调用 `PermissionCode.of(value)`**（这会校验格式）
> **并且**断言值在 18 个清单里。
>
> **★ 用例 202 的「从注解上统计」是本会话的一条纪律**（`05-permission-matrix.md` §5.2 的注记）：
> 我在写 `05-permission-matrix.md` §5.2 时，把 `testcase:view` 的「使用次数」
> **手工数出了两个不同的值（10 与 13）**。
> **因此：§5.2 的表**不是断言的来源**，而是预期值的快照**；
> 用例 202 必须**用 Spring 的 `RequestMappingHandlerMapping` + 反射读注解**来统计，
> **并与 §5.2 的表比对** —— 若不一致，**要么是表错了、要么是代码错了**，
> 而**两个数字都写进测试的硬编码**只会让错误固化。
>
> **★ 用例 212–215 是执行控制面的实现边界与安全守卫**（`00-scope.md` §5 坑 #13 的落点）：
> `TestProvider` 是**按实施文档原样定义的空接口**（用户已拍板）。
> 它**没有实现、没有调用方** —— 这正是 M08 O-37「存在但零调用方的方法」的形态。
> **处置方式（`00-scope.md` §3.6 D6）**：
> ① 在接口的 Javadoc 里**显式写明**「本阶段无实现，由 M19/M14 交付时实现」；
> ② **用测试断言它**（用例 212/213）—— 这样它的「空」是**被声明的、被检查的**
> 空，而不是**被遗忘的**空。
> **★ 若将来有人给它加了一个实现**，用例 212 会失败 → 强迫作者**显式更新文档**
> （把「无实现」改成「有实现」，并更新 `00-scope.md`）。
>
> **★ 用例 216 是坑 #14 的落点，必须写清做法**：
> M07 的 O-33 是「**前端硬编码了后端错误消息的 47 条副本**」→
> 后端改文案，界面不变。
> **M09 的守卫测试**：扫描 `frontend/src/modules/testcase/` 下的所有文件，
> 断言**没有**字符串字面量等于后端错误码的 `message`（或包含其关键片段）。
> **实现方式**：把 `04-api-contract.md` §2.1 的错误码清单里的 `message` 关键片段
> 提取成一个数组，**逐个断言它不出现在前端源码里**。
> ⚠️ **这个测试有一个已知的脆弱性**：它会误报「前端文档注释里引用了消息」。
> **处置**：只扫描**字符串字面量**（AST 或正则匹配 `"..."` / `'...'`），
> **不扫描注释** —— 这正是本会话学到的「`grep` 的结果必须回到原文确认它出现在什么位置」。

---

## 5. 前端测试与 E2E

### 5.1 前端测试（用例 217–240）

**Vitest + Testing Library**（与 M07/M08 一致）。

| # | 用例 | 断言 |
|---|---|---|
| 217 | `TESTCASE_PERMISSIONS` 有 **18** 个常量 | `Object.keys(...).length === 18`（契约，§12.1 #4） |
| 218 | 常量的**拼写**与后端一致 | 逐条比对 §12.1 #5 |
| 219 | `testcaseModule.name === "testcase"` | — |
| 220 | `testcaseModule.order === 100` | — |
| 221 | **`testcaseModule.projectTabs` 是 `undefined`** | **M09 不贡献 Tab**（§1.3 / P-PERM-3） |
| 222 | **`testcaseModule.projectRoutes` 是 `undefined`** | 同上 |
| 223 | **`REGISTERED_MODULES` 包含 `testcase`** | — |
| 224 | **`ACTION_META` 的键集合 == 契约的 13 个动作** | **坑 #9 的核心断言**（§4.4.1 的第 4 条规则） |
| 225 | **`TestCaseActionButtons` 只渲染 `allowedActions` 里的动作** | 传 `["activate"]` → 只有 1 个按钮 |
| 226 | `allowedActions` 为空时**不渲染任何按钮** | — |
| 227 | **`allowedActions` 含 `archive` → 「归档」按钮可点**（**★ 坑 #9**） | `getByRole("button", {name: "归档"})` **未被 `disabled`** |
| 228 | **0 步的 `DRAFT` → 无「激活」按钮**（§3.8 用例 176 的前端侧） | `queryByRole` 返回 `null` |
| 229 | 详情页 `governor: true` 时显示治理者提示 | 文案含「管理员身份（治理者）」 |
| 230 | **`writable: false` 时显示只读提示** | 文案含「归档」 |
| 231 | 标签解析失败时显示「标签已删除」 | 传 `{ id: 8, deleted: true }` |
| 232 | `degradations` 非空时显示 `DegradationNotice` | — |
| 233 | **关联区块在降级时仍显示已关联的 id** | `07-ui-pages.md` §6.3 第 4 条 |
| 234 | **`SuiteDeletionImpactDialog` 在拿不到 `deletion-impact` 时禁用确认按钮** | §4.2.3（**不可逆操作不能在没有完整信息时执行**） |
| 235 | **`TestCaseStepsEditor` 删除一行后 `stepNo` 立即重排** | 断言提交的 payload 的 `stepNo` 是 `1..n` |
| 236 | **`PUT .../steps` 成功后 `allowedActions` 被重新拉取** | §6.5（`activate` 依赖 `steps.total`） |
| 237 | **选中套件后右表重新请求**（不是前端过滤） | mock `api.ts`，断言第二次调用了带 `testSuiteId` 的接口 |
| 238 | **选中一个套件时，请求参数不含「前端过滤」的痕迹** | 断言 `total` 来自响应（不是 `items.length`） |
| 239 | **池页的两步加载：②的并发数 ≤ 5** | §4.1.1 的硬约束 |
| 240 | `api.ts` 的 URL 拼接与契约一致（含**逐接口的分页字段名**） | 28 个读端点逐个比对；**断言 `items` / `records` 各归其位**（`07-ui-pages.md` §8 第 12 条） |

> **★ 用例 224 是 M09 新增的守卫**（`07-ui-pages.md` §4.4.1 的第 4 条规则）：
> **M09 的 `allowedActions` 有 13 个动作**（M08 只有 9 个，且全是流转），
> **漏配 `ACTION_META` 的后果是「该动作永远不显示」** —— 静默故障。
> **断言方式**：从契约文档（或一个共享常量）得到 13 个动作，
> 断言 `Object.keys(ACTION_META)` **恰好**是这 13 个（**不允许多、不允许少**）。
> **「不允许多」也有意义**：多出来的键说明**契约里删掉了某个动作而前端没删**。
>
> **★ 用例 237 与 238 是「不做前端过滤」的守卫**（`07-ui-pages.md` §4.2.1）：
> 用例 237 断言「重新请求」，用例 238 断言「`total` 来自响应」。
> **两者缺一不可**：237 保证「会请求」，238 保证「不自己数」。

### 5.2 E2E（**本阶段收缩为「登记在案」**）

| 项 | 结论 |
|---|---|
| 框架 | **当前无**（`.github/workflows/ci.yml` 的 `e2e-smoke` 是占位 job，`if` 为 `workflow_dispatch`，**不在 `needs` 链上**） |
| 本阶段 | **不做**（与 M07/M08 的 §5.2 一致） |
| **手工验证的替代** | `05-permission-matrix.md` §12.2 的 **9 条手工验证** + §7 坑 #8 的「真实浏览器验证」 |
| 登记 | 决策 **D165**（与 M07/M08 同编号含义）：E2E 框架是**平台级缺口**，不是 M09 的 |

> **★ 但有一条必须做**：00-scope §5 坑 #8 要求「**真实浏览器验证**」（curl 会掩盖漏传必需头）。
> 因此 M09 的**交付前手工验证清单**（§7 坑 #8）是**必须执行的**，
> 而不是「等 E2E 框架」。
>
> **环境限制说明**：本机是 **Windows**，`agent-browser` 技能**不支持 Windows**
> （系统提示原文：「⚠️ agent-browser 目前不支持 Windows 系统 请使用 macOS 或 Linux」）。
> **因此真实浏览器验证必须在 macOS / Linux 环境执行**（或人工在浏览器里点）。
> **这一点必须写进交付检查清单**，否则「坑 #8 的验证」会被静默跳过。

### 5.3 前端契约测试（**M09 强化，因为无真实调用方**，用例 241–244）

> **为什么 M09 要专门强化契约测试**（`08-reference-projects.md` §6.1）：
> **M09 是 P1 里第一个「交付后立刻没有调用方」的模块** ——
> 它的 Facade 好不好用**无法被使用检验**，因此**契约测试是主要的替代手段**。

| # | 用例 | 断言 |
|---|---|---|
| 241 | **前端 `api.ts` 的 34 个端点与契约逐条对齐** | 方法 + 路径 + 路径参数名三者全比对（`Nexora_Task/09-test-plan.md` §5.1 用例 238 的强化版：**34 个都用 `it.each` 参数化**） |
| 242 | **前端的 TypeScript 类型与契约的响应体字段一致** | 用一个「契约样本 JSON」逐个赋给前端类型（编译期 + 运行期字段名断言） |
| 243 | **`TestCaseQueryFacade` 的方法签名与契约 §10.1 一致** | Java 侧：反射断言（用例 211 的详细版） |
| 244 | **契约里的路由全部注册**（路由注册测试） | **坑 #7 的落点** —— 见 §7 |

> **★ 用例 242 的「契约样本 JSON」是本稿的一个建议做法**：
> 从 `04-api-contract.md` 的响应示例里**手工抄一份**（或让文档生成它），
> 用它构造一个前端类型的实例。
> **它抓的是「后端加了字段而前端类型没加」与「后端改了字段名而前端没改」** ——
> **这两种情况在「无调用方」的模块里会静默存在**（M09 尤其危险）。

### 5.4 降级通道（**M09 的后端修好了但前端丢了**，用例 245–248）

> **这一节存在的理由**：§1.7.4（后端）与 §1.7.5（前端）分两次才补齐。
> 第 99 轮把 `degradations` 送到了 9 个读端点的**响应**里，
> 而前端一直用 `api.get`（只返回 `data`）——**降级在客户端这一层被丢掉**，
> 后端测试全绿、用户仍然看到「优先级显示成 `P1`」而没有任何解释。
> 这类「两层各自都绿、合起来是断的」只能靠**跨层断言**抓。

| # | 用例 | 断言 |
|---|---|---|
| 245 | **9 个读端点能读到 `degradations`**（`api.test.ts`，10 项） | 参数化断言 9 个方法都返回信封且 `.degradations` 有值；**同时**断言套件树仍用 `api.get`（返回的 `data` 上没有 `degradations` 这一层）——**两个方向都钉住** |
| 246 | **降级文案按 `impact` 分派**（`testcase-format.test.ts`，7 项） | 每一类影响的文案**互不相同**且各含 姓名/标签/需求/任务/优先级/可见；同一 `dependency|impact` 只提示一次；未知影响退回 `hint`、无 `hint` 时给兜底（不抛不空）；**角色降级刻意返回 `null`**（§6.3 第 2 条） |
| 247 | **提示条严重程度分级**（`TestCaseDegradationNotice.test.tsx`，6 项） | `VISIBLE_SCOPE_UNAVAILABLE` → 错误级（且**不是**「部分信息暂时不可用」）；其余 → 中性；两类同时 → 2 条且错误级在前；重复 → 合并成 1 条；**只有角色降级 → 0 条** |
| 248 | **页面真的接线了**（`TestCasePoolPage.test.tsx`，3 项） | 给 hook 喂「空列表 + `VISIBLE_SCOPE_UNAVAILABLE`」→ 页面上**同时**出现错误级提示**与**空态文案；无降级时 0 条提示 |

**★ 为什么 248 不能省**：245–247 全绿时，把页面里那行 `<TestCaseDegradationNotice />` 删掉，
测试**依然全绿**（组件测试只测组件，api 测试只测 api）。248 是唯一会因此变红的用例 ——
实测：移除接线后 248 的 3 项中 **2 项转红**，恢复后转绿。

**★ 为什么 245 要断言「套件树不带」**：只断言「该带的带了」时，
把**所有**读方法统一成 `getEnvelope` 也能通过。而那样做会让调用方多一层 `.data`，
还暗示这里有降级 —— 两个方向一起断言才钉得住「按控制器实际情况分流」这条规则。

### 5.5 「可见项目被截断」的端到端闭环 + 清单守卫（用例 249–252，2026-10-31 第一百五十三轮）

> **这一节存在的理由**：`truncatedDegradation()` 早就写好了、**零调用方**；
> 前端连 `impact` 常量都没有。两端各自「看起来都在」，合起来**没有任何提示** ——
> 池视图只覆盖一部分项目，而界面上「只看到一部分」与「系统里只有这些」完全一样。
> 这是 245–248 那条教训的**第二形态**：上一轮修的是「后端送了、前端丢了」，
> 这一轮是「后端压根没送」。

| # | 用例 | 断言 |
|---|---|---|
| 249 | **截断必须产生降级**（`TestCaseTruncatedScopeDegradationTest`，4 项） | ① `truncated=true` 时 `guard.listVisibleProjects()` 的 `projectIds` 仍是部分集合（降级不改变查询条件）**且** `degradations()` 含 `VISIBLE_SCOPE_TRUNCATED`；② `truncated=false` 时**不得**出现（反向对照）；③ 治理者（`all()`）不得出现；④ **项目内列表走的 `visibleProjectIds()` 不得出现**（那里没有「被收窄」这回事） |
| 250 | **前端认得这个 `impact`**（`testcase-format.test.ts`，+2 项） | ① 加入「每一类影响文案互不相同」的清单（7 条 → 7 条互不相同）；② 专属用例断言文案含「只覆盖其中一部分项目」「「项目」筛选器」，**且不含「与我相关」**（后端 `hint` 原句与本模块行为不符，前端不得复述） |
| 251 | **页面真的显示出来**（`TestCasePoolPage.test.tsx`，+1 项） | 给 hook 喂「空列表 + `VISIBLE_SCOPE_TRUNCATED`」→ 页面上出现中性提示，且文案是「只覆盖其中一部分项目」；**不得**出现「与我相关」 |
| 252 | **清单守卫**（`frontend/src/guard/degradation-impact-parity.test.ts`，6 项） | 后端 `IMPACT_*` / `*_IMPACT` 常量 ↔ 前端 `DEGRADATION_IMPACTS` **双向比对**；每模块条数快照（TestCase **10**）；解析有效性下限（五模块合计 32 条） |

**★ 为什么 252 不能省**：249–251 只证明「这一条通了」。**同一类缺陷在 M09/M08/M06/M07
上各出现一次（共四次）**，每次都是手工补清单，而补完之后**没有任何东西阻止第五次** ——
各模块的单测只断言「给定这 N 个 `impact` 时有 N 条不同文案」，它不知道后端会不会发第 N+1 个。
252 把**清单本身**放进守卫，双向 + 数量快照；**实测**：把前端常量删掉一个，
它精确报出「`Nexora_TestCase` 会下发这些 impact，而前端 testcase 的清单里没有：…」。

**★ 249 的坑：必须有请求上下文**。降级记录走 `DegradationCollector`（请求级属性），
非 HTTP 线程里 `record` 是**空操作** ⇒ 不挂 `ServletRequestAttributes` 的话，
这个测试**怎么改都不红**（假绿）。这与 `MEMORY` 里「后台线程无请求上下文」同源，
只是方向相反：那里是缺陷，这里是测试必须先造出那个上下文。

**变异验证（本轮的 2 次，均已实跑）**：

| # | 变异 | 结果 |
|---|---|---|
| 1 | 去掉 `TestCaseAccessGuard#listVisibleProjects()` 里的 `DegradationCollector.record(...)` | 249 **恰好 1 项红**（其余 3 项绿 —— 证明红的是「截断没上报」这一条，不是整个类崩） |
| 2 | 前端删掉 `DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED` | 252 报「`Nexora_TestCase` 会下发这些 impact，而前端 testcase 的清单里没有：VISIBLE_SCOPE_TRUNCATED」。⚠️ 这次不是人为变异，而是**先写守卫**：守卫的第一版就是在「前端还没有这个常量」的状态下跑的 —— 它自己把缺陷报了出来，之后才动手修 |

**⚠️ 一个刻意没做的变异**：把后端 `hint` 改回「已按「与我相关」过滤」。
它**不会**让 250 ② 变红 —— 因为该断言测的是「前端不复述 `hint`」，
而不是「后端 `hint` 写对没写对」。`hint` 的正确性由 `04-api-contract.md` §1.7.6 的表格
与人工核对负责，**不要**指望用例 250 替你守它（这正是本仓反复出现的
「断言选错了对象」）。

---

## 6. 覆盖率与门禁

| 项 | 要求 |
|---|---|
| 行覆盖（`domain` 包） | ≥ 90% |
| 行覆盖（`application` 包） | ≥ 80% |
| 行覆盖（整体） | ≥ 75% |
| **领域服务（`domain.service`）** | **≥ 95%**（状态机与版本策略必须穷举） |
| **`TestSuiteTreePolicy` / `TestCaseVersionPolicy`** | **≥ 95%**（M09 的两块新逻辑） |
| Checkstyle | **0 违规** |
| Controller 行数 | ≤ 300 |
| Service 行数 | ≤ 500 |
| 前端 typecheck | 0 错误 |
| 前端 lint | 0 错误 |

**新增的测试类清单（预估）**：

```text
单元：
  TestCaseStatusPolicyTest              （用例 1–26）
  SuitePathTest                         （用例 27–40）
  SuiteTreePolicyTest                   （用例 41–54）⚠️ 实际类名 `TestSuiteHierarchyPolicyTest`：41/42/44/46/47/51/52/53/54 已覆盖；43/45 未实现，见 §2.3
  TestCaseVersionPolicyTest             （用例 55–66）
  TestCaseCodePolicyTest                （用例 67–72）✅ 2026-10-30 已补（18 个方法；67–70 已落地，71–72 是排序、属集成层）
  TestCaseEnumConsistencyTest           （用例 73–78）✅ 2026-10-30 已补（9 个方法，读迁移文件解析）

集成：
  TestCasePersistenceIntegrationTest    （用例 79–126，含 jsonb 往返）
  TestCaseApiIntegrationTest            （用例 127–190）
  TestCaseCrossModuleIntegrationTest    （用例 159–174，**M09 新增的测试类**）
  TestCaseEventIntegrationTest          （用例 151–158、183–186）
  TestCaseProjectIsolationIntegrationTest（用例 137–143）

架构：
  TestCaseArchitectureTest              （用例 191–216）

前端：
  testcase-module.test.ts               （用例 217–224）
  TestCaseActionButtons.test.tsx        （用例 225–228）
  testcase-detail-page.test.tsx         （用例 229–233）
  SuiteDialogs.test.tsx                 （用例 234）
  TestCaseStepsEditor.test.tsx          （用例 235–236）
  TestCaseWorkspace.test.tsx            （用例 237–238）
  testcase-pool.test.tsx                （用例 239）
  testcase-api-contract.test.ts         （用例 240–242）
```

**需要一并补的其它模块测试**（见 §9）。

---

## 7. **00-scope §5 的 15 条坑：逐条落点**（**本文件的验收核心**）

> 00-scope §5 的原文：「这些是前八个模块真实踩过的。**M09 的测试计划里每一条都要有落点**」。

### 坑 #1　静默 SQL 错误：`count` 复用带 `ORDER BY` 的包装器 → 500

| 项 | 内容 |
|---|---|
| **原坑** | M05 的 O-26：`count(...)` 复用了带 `ORDER BY` 的包装器，MyBatis-Flex 换成 `COUNT(*)` 后保留 `ORDER BY` → PostgreSQL 拒绝 → 500 |
| **M09 有同类风险的地方** | **三处**：① 用例列表的 `total`；② 测试项目列表的 `total` + `caseCount`（**N+1 风险**）；③ 版本列表的 `total` |
| **本模块怎么测** | **用例 111（用例列表）+ 110（`caseCount` 不是 N+1）** |
| **断言方式** | **用真实的前端入参测** |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 111 | **用例列表带全部筛选参数 + 分页** | `GET /test-projects/{id}/test-cases?testSuiteId=101&status=ACTIVE&priority=P1&labelId=10&keyword=x&page=1&pageSize=20` | **200**（不是 500）；`total` 是**数字**且 ≥ `items.size()` |
| 110 | **测试项目列表的 `caseCount`** | `GET /projects/{id}/test-projects`（≥ 3 个测试项目） | 200；`caseCount` 正确；**SQL 条数 ≤ 3** |

> **★ 为什么用「真实前端入参」**：O-26 的复现测试原文就是**真实参数**。
> **手写一个理想参数（只传 `page`）测不出这个 bug** ——
> 因为 `ORDER BY` 只有在**排序字段存在**时才被拼进 wrapper。

### 坑 #2　物化路径 `depth()` 差 1

| 项 | 内容 |
|---|---|
| **原坑** | M07：`depth()` 的 0-based 语义算错（差 1） |
| **本模块怎么测** | **用例 27–29（单元）** + **用例 101–103（集成）** |
| **断言方式** | **断言根 = 0、子 = 1** |

| # | 用例 | 断言 |
|---|---|---|
| 27 | `SuitePath("/12/").depth()` | **`0`** |
| 28 | `SuitePath("/12/45/").depth()` | **`1`** |
| 29 | `SuitePath("/12/45/67/").depth()` | **`2`** |
| 101 | **创建根套件后回读** | `depth == 0` |
| 102 | 创建子套件后回读 | `depth == 1` |
| 103 | 创建孙套件后回读 | `depth == 2` |

> **★ 为什么单元 + 集成都要测**：单元测的是**算法**，集成测的是
> **「两步插入时 `depth` 有没有被写对」**（`03-database-design.md` §3.4：
> `path` 在第 1 步插入时还不知道自己的 id，**必须两步** —— 第 1 步插、第 2 步回填 `path` 与 `depth`）。
> **M09 的两步插入与 M07/M08 略有不同**：套件的 `path` 首段是**测试项目的子树**，
> 因此 `path` 的长度与 `test_project_id` 的位数有关 —— **一个容易算错的地方**。

### 坑 #3　前缀查询方向写反 → 静默空集

| 项 | 内容 |
|---|---|
| **原坑** | M05：`LIKE` 的方向写反（`'%prefix%'` 而不是 `'prefix%'`），**不报错，只是返回空** |
| **本模块怎么测** | **用例 104（集成）** + **用例 109（EXPLAIN）** |
| **断言方式** | **断言「能查到子树」** |

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 104 | **子树查询能查到子树** | 建 1 根 + 2 子 + 1 孙 | `GET /test-projects/{id}/test-cases?testSuiteId=<root>` 返回 **4 个节点**（**若按「选中套件含后代」的语义**） |
| 109 | **EXPLAIN 断言** | 1000 行 | 计划里有 `idx_test_suite_path_pattern`（**说明 `varchar_pattern_ops` 生效**；方向写反则用不上索引） |

> **★ 用例 104 的关键是「非空」**：方向写反的表现是**空集**（不是异常）。
> 因此断言必须是「返回了 4 个节点」而不是「返回了 200」。

### 坑 #4　尾斜杠缺失 → 相邻编号误命中

| 项 | 内容 |
|---|---|
| **原坑** | M07：`path` 少了尾斜杠，`/1/5` 会命中 `/1/50/`。**链式测试测不出来** |
| **本模块怎么测** | **用例 31（单元）** + **用例 105（集成）** |
| **断言方式** | **构造兄弟节点测** |

| # | 用例 | 前置 | 断言 |
|---|---|---|---|
| 31 | `SuitePath("/12/45/").contains(SuitePath("/12/450/"))` | — | **`false`** |
| 105 | **兄弟节点不误命中** | 建 `/1/45/` 与 `/1/450/` 两棵子树 | 查 `/1/45/` 的子树 → **只返回 45 那棵** |

> **★ M09 的「移动」让这个坑的风险更高**：M09 的 `replacePrefix`（用例 40）
> 在移动时要**重写子树的 path**。
> **若尾斜杠处理错了**，一次移动会把 `/1/45/67/` 写成 `/1/450/67/`
> （把 `45` 的子节点移到了 `450` 下面）—— **而它不会报错**。
> **因此用例 40 必须断言「重写后的 path 的段数与移动前相同」。**

### 坑 #5　jsonb 列用 `varchar` 写 → PostgreSQL 静默拒绝

| 项 | 内容 |
|---|---|
| **原坑** | M04 的 `options` / `validation` 是 jsonb，但持久化层用 varchar 写 → PostgreSQL 静默拒绝 → **功能从交付起就是坏的** |
| **M09 的事实** | ⚠️ **M09 有 jsonb 列**（`test_case_version.snapshot`）—— **与 M07/M08 不同** |
| **本模块怎么测** | **用例 119–126（§3.4 的完整小节）** |
| **断言方式** | **往返 + 故意写错类型的负例 + 列类型断言** |

> **★ 这是 M09 与 M07/M08 最大的测试差异**（`00-scope.md` §5 原文：
> 「**本模块必测**（`test_case_version.snapshot`）」）。
> **M07/M08 的对应章节都写着「M08 没有 jsonb 列」并解释了「不是不适用，而是换了形式」**；
> **M09 是真的有 jsonb 列** —— 因此**用例 119–126 逐条执行，不做替代变通**。
>
> **★ 用例 126（列类型断言）是必做的**：它防的是「有人为了修某个问题把列从 `jsonb` 改成 `text`」
> （M01 曾经这么做过）。**降级成 `text` 会让「按 JSON 查」的能力消失，且没有测试会失败。**

### 坑 #6　权限点没登记进 `IamPermissionCatalog` → 无人持有

| 项 | 内容 |
|---|---|
| **原坑** | 只加 `@RequiresPermission` 而没同步 `IamPermissionCatalog` → 「权限点注册了但没人有」，**不报错** |
| **本模块怎么测** | **用例 200–202（架构）** + **`05-permission-matrix.md` §12.1 的 #6–#10** |
| **断言方式** | **断言「每个权限点至少被一个内置角色持有」** |

| # | 用例 | 断言 |
|---|---|---|
| 6（权限清单） | **每个权限点至少被一个内置角色持有** | 遍历 18 个权限点，断言在 7 个内置角色的授权里**至少出现一次** |
| 7 | `PLATFORM_ADMIN` 持有全部 18 个 | **这是三处改动里唯一会主动报错的** |
| 8 | `TENANT_OWNER` / `TENANT_ADMIN` 持有全部 18 个 | 通过 `TENANT_COMMON_CROSS` 的 `"testcase:"` |
| 9 | `TENANT_MEMBER` 持有**恰好 1 个** | 断言 `testcase:create` / `testcase:update` / `testcase:archive` **不**被持有 |
| 10 | `ORG_*` 持有 **0 个** | **`IamPermissionCatalogTest` 第 130–135 行的断言必须扩展**（`05-permission-matrix.md` §8.2） |
| 200 | 每个 `@RequestMapping` 方法都有 `@RequiresPermission` | **无遗漏** |
| 201 | 注解值都在 18 个权限点里 **且格式合法** | **无拼写错误** |

> **★ 用例 6 与 201 是一对**：
> 6 防「权限点定义了但没人持有」（**静默**）；
> 201 防「注解写了但权限点没定义」。
> **★ 201 必须同时校验「格式合法」**（§4 的说明）。

### 坑 #7　契约里的路由没注册

| 项 | 内容 |
|---|---|
| **原坑** | 契约文档里写了端点，但代码里没有对应的 `@RequestMapping`（或注册在错的路径） |
| **本模块怎么测** | **用例 244（见 §5.3）** + **本节的用例 245–247** |
| **断言方式** | **路由注册测试** |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 244 | **34 个端点的路由都存在** | 用 `RequestMappingHandlerMapping` 拿全部映射，与契约的 34 行做**集合比对** | 集合相等 |
| 245 | **`/api/v1/test-cases/{testCaseId}` 已注册** | `GET` | **不是 404**。**★ 这是 `04-api-contract.md` §1.4 的易错点**（M09 有**双路径**：`/test-cases/*` 与 `/test-projects/*/test-cases`） |
| 246 | **`/api/v1/projects/{projectId}/testcases`（注意是 `testcases` 不是 `test-cases`）已注册** | `GET` | **不是 404**。**★ 这是 `04-api-contract.md` §6 第 14 行** —— 它与第 13 行的 `/test-projects/{testProjectId}/test-cases` **长得很像但语义不同**（一个是「项目内全部用例」、一个是「某个测试项目下的用例」） |
| 247 | **`ModuleGuardInterceptor` 覆盖全部路径组** | 禁用 `testcase` 模块后发 `POST` | **全部写请求返回 `MODULE_DISABLED`**；`GET` 仍 200 |

> **★ 用例 246 是 M09 特有的「形近路径」风险**：
> | 路径 | 语义 |
> |---|---|
> | `/api/v1/projects/{projectId}/testcases`（**无连字符**） | 「某 M06 项目下**全部**测试项目的用例」 |
> | `/api/v1/test-projects/{testProjectId}/test-cases`（**有连字符**） | 「某个**测试项目**下的用例」 |
> | `/api/v1/test-cases/{testCaseId}` | 「单条用例」 |
>
> **三条路径都以 `test-case` 或 `testcase` 开头** —— **手写路由注册极容易写错一个**，
> 而**写错的表现是 404 或「查到了不该查的」**。
> **因此用例 244 的集合比对是必需的**（比逐个 `GET` 更准）。

### 坑 #8　前端漏传必需头

| 项 | 内容 |
|---|---|
| **原坑** | M06/M07：前端漏传 `X-Tenant-Id`（或只在登录请求上带），**curl 会掩盖** |
| **本模块怎么测** | **真实浏览器验证**（**必须执行**） |
| **断言方式** | **真实浏览器验证** |

**M09 的交付前手工验证清单（必须逐条执行）**：

| # | 步骤 | 期望 |
|---|---|---|
| 1 | **登录** → 打开 `/testcases` | 池页正常加载（**不是 400/401**）；**注意：本页发多个请求**（§4.1.1 的两步加载）→ 断言**每个**请求都带了租户头 |
| 2 | 打开 `/testcase-projects/:id` | 套件树 + 用例表都加载 |
| 3 | **创建测试项目**（真实提交表单） | 成功 |
| 4 | **创建套件**（在树上） | 成功，树刷新 |
| 5 | **移动套件**（拖拽或菜单） | 成功，树的层级变化 |
| 6 | **创建用例**（含 3 个步骤） | 成功，跳转到详情 |
| 7 | **激活用例**（`DRAFT → ACTIVE`） | 成功，状态变 `ACTIVE`；**版本列表新增 1 条** |
| 8 | **改 `precondition`** | 成功；**版本列表**新增 1 条（关键变更） |
| 9 | **改 `title`** | 成功；**版本列表不新增**（非关键变更） |
| 10 | **关联一个需求**（单值） | 成功，卡片显示需求标题 |
| 11 | **关联一个任务** | 成功 |
| 12 | **挂标签** | 成功，标签显示 name/color（**说明 M06 的标签接口租户头也传对了**） |
| 13 | **添加附件元数据** | 成功（**无下载按钮**） |
| 14 | **删除套件**（先看影响预览） | 弹出预览 → 勾选 → 删除成功；**用例仍在**（回到「未分组」） |
| 15 | **切到另一个租户**（若有账号） | 看不到上一个租户的测试项目与用例 |

> **★ 第 1 条的「本页发多个请求」是 M09 特有的**（池页的两步加载，§4.1.1）：
> **M07/M08 的页面只发 1 个主请求**，而 M09 的池页发 1 + N 个。
> **若前端只在「第一个请求」上带了租户头**（一个可能的实现疏漏），
> **后面的 N 个会 400** —— 而**页面看起来「部分加载了」**（项目名出来了、测试项目没出来），
> **这种半加载状态非常容易被误判成「空数据」**。
> **因此第 1 条必须断言「每个请求都带租户头」。**
>
> **★ 环境限制（必须记录）**：本机是 **Windows**，`agent-browser` **不支持 Windows**。
> **因此这条验证必须在 macOS / Linux 上做**（或用人工浏览器）。
> **若无法执行，必须在交付说明里写明「坑 #8 未验证」** ——
> **不能假装验证过了**。
>
> **对价**：M07 的 O-23 / O-24 已修好「租户头统一注入」
> → **M09 只要用共享的 `api-client`（不自己写 fetch），这个坑的风险就大幅降低** ——
> **因此本节的验证重点是「有没有绕过共享客户端」**
> （尤其是池页的**并发批量请求**，那是 M07/M08 都没有的场景）。

### 坑 #9　界面挡住后端允许的操作

| 项 | 内容 |
|---|---|
| **原坑** | M06/M07 的 O-25：后端允许、界面挡住（根因是前端自己算了一套判定，且拿不到 `governor`） |
| **本模块怎么测** | **用例 224–228（前端）** + **用例 175–182（集成）** + **手工验证** |
| **断言方式** | **断言「后端放行 ⇒ 界面按钮可点」** |

| # | 用例 | 断言 |
|---|---|---|
| 224 | **`ACTION_META` 的键 == 契约的 13 个动作** | **M09 新增的守卫**（§5.1 的说明） |
| 225 | `TestCaseActionButtons` 只渲染 `allowedActions` 里的动作 | 传 `["activate"]` → 只有 1 个按钮 |
| 226 | `allowedActions` 为空时**不渲染任何按钮** | — |
| 227 | **`allowedActions` 含 `archive` → 「归档」按钮可点** | **`not.toBeDisabled()`** |
| 228 | **0 步 → 无「激活」按钮** | — |
| 175 | 13 个动作与契约规则逐条一致 | 参数化 |
| 176 | **0 步的 `DRAFT` → `allowedActions` 不含 `activate`** | **后端侧的核心断言** |
| 182 | `viewVersions` **总是**在 `allowedActions` 里 | 即使只读 |

**★ 这条坑的完整对价（三个层次）**：

| 层次 | M09 的做法 |
|---|---|
| **契约层** | 详情接口返回 `allowedActions`（**后端算**，含 `steps.total` 的判定）+ `governor` |
| **前端层** | `TestCaseActionButtons` **只渲染 `allowedActions`**，**不判断状态、不判断 `governor`、不判断 `myRole`**（`07-ui-pages.md` §4.4.1 的四条硬规则） |
| **测试层** | 用例 224–228（前端）+ 用例 175–182（后端） |

**手工验证（`05-permission-matrix.md` §12.2 的第 4 条）**：
治理者登录 → **写按钮可见**（O-25 的验收）。

> **★ 用例 227 的写法很关键**：它断言的是「**可点**」而不是「存在」。
> O-25 的根因是「按钮存在但被 `disabled`」——
> **只断言 `getByRole` 能找到按钮是不够的**，必须断言 `not.toBeDisabled()`。

### 坑 #10　错误消息指向错误的字段

| 项 | 内容 |
|---|---|
| **原坑** | M07 的 O-27（消息没提 `parentProvided`）；M08 的 O-32（员工不可加入项目的消息） |
| **本模块怎么测** | **用例 248–254** |
| **断言方式** | **断言消息内容** |

| # | 用例 | 步骤 | 断言 |
|---|---|---|---|
| 248 | **`DRAFT → DEPRECATED` 的消息给出两条出路** | — | `message` **含「激活」或「归档」**（`02-domain-model.md` §3.6 第 1 行） |
| 249 | **无步骤提交的消息点明「步骤」与「预期结果」** | 0 步，`activate` | `message` **含「步骤」** 且 **含「预期结果」** |
| 250 | **终态流转的消息点明「已归档」** | `ARCHIVED`，`activate` | `message` **含「归档」**，并**给出出路**（「新建一条用例」） |
| 251 | **关联不可写的消息点明「目标不可修改」** | 关联归档的需求 | `message` **含「不可修改」**（而不是「权限不足」） |
| 252 | **跨项目关联的消息点明「同一项目」** | 关联别的项目的需求 | `message` **含「同一项目」**（**与 251 不同的消息**，`05-permission-matrix.md` §12.2 的第 8/9 条） |
| 253 | **关联任务的失败消息点明「任务」**（不是「需求」） | 关联不可写的任务 | `message` **含「任务」** |
| 254 | **`deletion-impact` 的消息含具体数字** | 删除套件 | `message` / 响应**含子套件数与用例数**（不是「删除失败」） |

> **★ 用例 251 / 252 必须断言「两条消息不同」**：
> `05-permission-matrix.md` §12.2 的第 8 与第 9 条手工验证分别期望
> 「关联目标当前不可修改」与「只能关联本项目的需求或任务」。
> **若实现成同一句话，这两条手工验证就失效了** ——
> 而**「同一个笼统消息」正是坑 #10 的形态**。
> **断言方式**：同时断言**包含的关键词**与**两条消息不相等**。
>
> **★ 用例 253 是 M09 特有的**：M09 **同时**关联需求与任务
> （`04-api-contract.md` §8.1 / §8.2）。
> **若关联任务的失败消息说「需求」**，用户会**去检查需求**（而问题在任务上）——
> **这正是坑 #10 的原话「消息指向错误的字段」。**
> **实现纪律**：两条错误路径要**共用同一个错误码**（`TEST_CASE_LINK_TARGET_NOT_WRITABLE`）
> **但传不同的文案参数**（「需求」/「任务」）。
>
> **★ 一条实现纪律**：**消息由后端拼，前端原样显示**（`07-ui-pages.md` §8 第 11 条）。
> 前端自己拼消息会让这条断言失效。

### 坑 #11　契约说「可选」、实现是「非空即 400」

| 项 | 内容 |
|---|---|
| **原坑** | M08 的 O-41：契约与实现不一致 |
| **本模块怎么测** | **用例 214（架构）** + **用例 255–256** |
| **断言方式** | **契约与实现逐字对齐；「要么不做、要么做全」** |

| # | 用例 | 断言 |
|---|---|---|
| 214 | **`TestCaseChangeType` 不出现在任何 `@RequestParam` / DTO 字段里** | **M09 选择「不做」** → 断言它**完全不出现** |
| 255 | **契约里列出的每个查询参数，实现都接受** | 遍历 `04-api-contract.md` 的查询参数清单，逐个发请求，断言**不是 400**（参数被接受） |
| 256 | **实现接受的每个查询参数，契约都列了** | 反向：扫描 Controller 的 `@RequestParam`，断言都在契约里 |

> **★ M09 的处置**（`00-scope.md` §5 坑 #11 的原文：
> 「本模块的 `changeType` 类筛选**要么不做、要么做全**」）：
> **本稿选择「不做」** —— 变更记录不提供 `changeType` 筛选
> （`04-api-contract.md` §9.4 已登记理由）。
> **因此用例 214 的断言是「完全不出现」**，而不是「实现与契约一致」——
> **「不做」也需要一条守卫测试**，否则有人会「顺手加一下」（那正是 O-41 的由来）。
>
> **★ 用例 255 / 256 是**双向**的**：
> 255 防「契约写了但实现没做」；256 防「实现做了但契约没写」。
> **只做 255 会漏掉「实现偷偷多接受了一个参数」** ——
> 而那个参数**会成为一个事实上的契约**（有人会用它）。

### 坑 #12　事件发了但**零订阅者**

| 项 | 内容 |
|---|---|
| **原坑** | M08 的 O-37：事件发了但没有人订阅 |
| **M09 的事实** | ⚠️ **M09 的订阅方为零，且无上游承诺**（`06-event-contract.md` §3.3 已诚实登记：全部「未承诺」） |
| **本模块怎么测** | **用例 183–186（事件形状）** + **用例 257（订阅数守卫）** + **用例 151–158（不发噪声）** |
| **断言方式** | **断言事件形状 + 断言「不发无意义的事件」** |

| # | 用例 | 断言 |
|---|---|---|
| 183 | 10 个事件类都是 `public` | — |
| 184 | 事件载荷不含领域类型 | — |
| 185 | 事件载荷不含正文 | 字段名的黑名单比对 |
| 186 | `occurredAt` 全部都有 | — |
| 257 | **M09 声明订阅 0 个事件，且代码里没有 `@ApplicationModuleListener`** | 扫描 `com.nexora.testcase..`，断言**没有**该注解（**「说不订阅」必须与代码一致**） |

> **★ 与 M08 的差异**（`08-reference-projects.md` §6.1）：
> M08 的 §3.3 说它的订阅方**有明确的预期**（M19 / M13）。
> **M09 的这一预期更弱** —— **没有任何上游文档把 M13 / M19 写成 M09 事件的订阅方**。
> **因此 M09 的守卫测试重点不同**：
> - M08 的重点是「事件发了要有人接」（消费侧）
> - **M09 的重点是「事件形状正确 + 不发噪声」（生产侧）**
>
> **理由**：**既然订阅方还没出现，M09 能保证的只有「生产侧的质量」** ——
> ① 形状稳定（订阅方一到就能用）；② 不发噪声（订阅方不会被淹没）。
> **用例 257 保证「说 0 个订阅」与代码一致** —— 若有人加了一个 `@ApplicationModuleListener`，
> **它必须同时更新 `06-event-contract.md`**（否则文档说 0、代码有 1）。

### 坑 #13　「存在但零调用方」的方法

| 项 | 内容 |
|---|---|
| **原坑** | M08 的 O-37：存在但零调用方的方法 |
| **M09 的事实** | `TestProvider` 已结构化，唯一实现为 `HttpTestProvider`；`TestRunService` 已接入执行控制面；测试项目报告聚合已实现，Runner/Agent 仍未实现 |
| **本模块怎么测** | **用例 212–215（架构/集成安全守卫）** + **用例 211（Facade 形状）** |
| **断言方式** | **「空」必须被声明、被检查** |

| # | 用例 | 断言 |
|---|---|---|
| 212 | **`HttpTestProvider` 是唯一 `TestProvider` 实现** | 扫描生产代码实现数量为 1，且适配器不包含脚本执行逻辑 |
| 213 | **`TestRunService` 通过 `TestProvider` 接入启动/取消** | 断言执行与取消路径均调用端口，不绕过适配器 |
| 211 | **`TestCaseQueryFacade` 的形状 == 契约 §10.1** | 反射断言方法签名集合 |

> **★ 处置方式（`00-scope.md` §3.6 D6）**：
> ① **Javadoc 显式写明**「本阶段无实现，由 M19/M14 交付时实现」；
> ② **用测试断言它**（212 / 213）。
> **这样它的「空」是「被声明的、被检查的空」，而不是「被遗忘的空」。**
>
> **★ 用例 211 是 M09 的**主要**质量保证手段**（`08-reference-projects.md` §6.1）：
> **M09 是 P1 里第一个「交付后立刻没有调用方」的模块** ——
> 它的 Facade 好不好用**无法被使用检验**。
> **因此用「形状守卫」把契约钉住**，让 M13 交付时**契约已经不能被随意改**。

### 坑 #14　前端硬编码后端错误消息（47+ 条副本）

| 项 | 内容 |
|---|---|
| **原坑** | M07 的 O-33：前端硬编码了 47 条后端错误消息 → 后端改文案，界面不变 |
| **本模块怎么测** | **用例 216（架构）** + **用例 258** |
| **断言方式** | **扫描前端源码的字符串字面量** |

| # | 用例 | 断言 |
|---|---|---|
| 216 | **M09 的代码里没有硬编码的后端错误消息副本** | 从 `04-api-contract.md` §2.1 提取 `message` 关键片段，断言**不出现在前端源码的字符串字面量里** |
| 258 | **前端的错误提示都读 `error.message`** | 扫描前端的错误处理，断言**没有**「根据错误码映射到本地文案」的 `switch` / `Map` |

> **★ 用例 216 的一个已知脆弱性（必须写清）**：
> 它会误报「前端文档注释里引用了消息」。
> **处置**：只扫描**字符串字面量**（AST 或正则匹配 `"..."` / `'...'`），**不扫描注释** ——
> 这正是本会话学到的纪律：
> **「`grep` 的结果必须回到原文确认它出现在什么位置」**
> （本会话我曾在 M08 的 `V801` 上把**注释**当成**代码**，得出过错误结论）。
>
> **★ 用例 258 比 216 更强**：216 只防「消息文本的副本」，
> 而 258 防「**错误码到本地文案的映射表**」（那是同一问题的另一种形态 ——
> 后端改了消息的**长度或措辞**，映射表里的**旧版**仍被使用）。

### 坑 #15　更正一个判断时只改了显式提法，漏掉依赖该事实的其它表述

| 项 | 内容 |
|---|---|
| **原坑** | 本会话的 D60：更正后仍有 **5 处漏网**（含 `Nexora_Requirement/09-test-plan.md` 的用例 229 —— 照原文会写出**断言错误字段的测试**） |
| **根因** | 搜的是 `D60` 与 `items 不是 records` 这类**显式提法**，而漏掉的句式**既没提 D60 也没提 `records`** |
| **M09 怎么测** | **用例 259（文档一致性守卫）** |
| **断言方式** | **按「依赖的事实」搜，而不是按「编号或原句」搜** |

| # | 用例 | 断言 |
|---|---|---|
| 259 | **`04-api-contract.md` §6 的权限点数 == `05-permission-matrix.md` §3.1 的清单长度** | **18 == 18**（本会话已发现的错误：04 §6 原写 15） |

> **★ 本会话已经踩到了这个坑一次**（虽然是在文档层面而不是代码层面）：
> 「本会话的实际记录」：
> 1. `04-api-contract.md` §6 / §12 的「15 个权限点」是错的 → 实际 **18 个**
> 2. `02-domain-model.md` §12.2 的「已核实：M07/M08 都没有承诺 M09 订阅事件」是错的
>    → M07 承诺了**三次**（第 71 / 227 / 597 行，最明确在 615 行），M06 也承诺了
>
> **两次的根因都是「从一个方向的空结果推广到另一个方向」，且更正成本都只是一条 `grep`。**
>
> **★ 用例 259 的思路是「机械化的交叉引用检查」**：
> 它**不搜编号、不搜原句**，而是**直接比较两份文档里的同一个数量**。
> **扩展方向**：把这条测试做成一个**通用的一致性检查器**（列一张「同一事实在多份文档里的落点」的表，
> 逐个断言相等）—— 这正是 M09 的 `09-test-plan.md` 应当留下的**可复用资产**。
>
> **★ 但必须诚实说明它抓不到什么**：用例 259 只能抓**数字类**的不一致。
> M07 那次的错误是**语义类**的（「有没有承诺订阅」），
> **无法用「比较两个数字」发现**。**语义类的更正仍然要靠人**（按依赖的事实去搜）。
> **本条的价值是「把能机械化的部分机械化」，不是「解决了坑 #15」。**

---

## 8. 明确**不测试**的内容

| # | 不测 | 理由 |
|---|---|---|
| 1 | **测试项目报告聚合 / 查询** | 已实现 `GET /api/v1/test-projects/{testProjectId}/report`；验证租户隔离、项目可见性、全量轮次明细、重复执行计数、零明细通过率，以及 `runs` 按最新在前返回并保留多轮分布 |
| 2 | **Runner/Agent 脚本执行** | 外部执行服务尚未实现；主应用只测 HTTP 适配边界，不执行脚本 |
| 2 | **附件的文件内容上传 / 下载** | M19 Storage 未交付（M09 只登记元数据） |
| 3 | **版本回滚** | **§19 未要求**；版本表是**只追加**的（`03-database-design.md` §5.2） |
| 4 | **覆盖率计算** | **M13 Report** 的职责（`06-event-contract.md` §7.3 已给 M13 提警告） |
| 5 | **用例的拖拽排序** | **§19 未列**（`00-scope.md` §1.2；`01-module-design.md` §15 的收缩）。**注意：套件树的拖拽要测**（用例 41–54），用例列表的拖拽不测 |
| 6 | **用例评审流** | §19 未列（`TestCaseStatus` 只有 4 态，**不放 `REVIEWING`**，用例 78 已断言） |
| 7 | **项目详情页 Tab** | M09 **不贡献 Tab**（用例 221 / 222 已断言它是 `undefined`） |
| 8 | **通知 / 提醒** | **M19**（M09 只发事件） |
| 9 | **E2E（自动化）** | 无框架（§5.2）；**手工验证替代**（§7 坑 #8） |
| 10 | **性能压测** | §49 只要求「P95 响应时间」的**目标**，不要求压测。**索引使用情况由 EXPLAIN 断言覆盖**（用例 107–109） |
| 11 | **前端视觉回归** | 无框架 |
| 12 | **自定义字段的完整前端支持** | 与 M07/M08 同：后端支持（M04 提供），前端本阶段**只做展示** |
| 13 | **报告聚合与外部 Runner/Agent 行为** | 测试项目报告聚合已由 TestCase 模块提供；Runner/Agent 仍独立部署且尚未实现。继续测试 `HttpTestProvider` 的请求、签名、超时和错误边界 |

---

## 9. 需要一并补的其它模块测试

| # | 模块 | 要补什么 | 为什么 |
|---|---|---|---|
| 1 | **M03 IAM** | `IamPermissionCatalogTest` 的**第 4 条断言（第 130–135 行）必须扩展**：加 `\|\| code.startsWith("testcase:")` | **`ORG_*` 持有 0 个 `testcase:*` 这条（用例 10）否则无保护**（`05-permission-matrix.md` §8.2） |
| 2 | **M03 IAM** | 「平台管理员持有全部权限点」的断言**必须**覆盖 `testcase:` | 它是 M09 三处改动的**唯一主动报错点** |
| 3 | **M06 Project** | `ProjectQueryFacade.labelsOf` 的**契约测试** | M09 依赖它渲染标签（M08 已登记同一项） |
| 4 | **M07 Requirement** | `RequirementQueryFacade.isRequirementWritable` 的 **fail-closed 契约测试** | M09 的用例 162 / 164 会 mock 它；**M07 侧的「真的会 fail-closed」应当有测试** |
| 5 | **M08 Task** | `TaskQueryFacade.isTaskWritable` 的 **fail-closed 契约测试** | 同上（**M09 是第一个同时依赖两个上游可写性判定的模块**） |
| 6 | **前端** | `resolveProjectTabs` / `resolveProjectSubRoutes` 在「注入了 M09 模块」时的行为 | **M09 不贡献 Tab** → 断言这两个函数的**输出不变**（M09 的加入不应当改变 M07/M08 的 Tab 与路由） |
| 7 | **CI** | `e2e-smoke` job 的 `needs` 链 | 平台级缺口（§5.2）。**不是 M09 能修的**，但**应当登记** |
| 8 | **M07 / M08 的 `06-event-contract.md`** | **两处待更正**（`08-reference-projects.md` §4.3 的第 1、2 条） | M07 §8.2 的「建议 M09 订阅 `RequirementCompletedEvent`」应改为「M09 已明确不订阅」；M06 §3.2 的「M09 测试用例：同上」应改为「M09：不订阅，改为写时调 `isProjectWritable` + 本地测试项目状态判定」。**这不是测试，是文档更正** —— 但**应当由 M09 交付时一并做**（Task #350） |

> **★ 第 8 条不是「测试」而是「文档更正」，但它必须列在这里**：
> 因为 `05-permission-matrix.md` §12.1 的清单里**没有它**（那是权限清单），
> 而**如果不写在这里，它就会漏掉** —— 这正是坑 #15 的形态。
> **落点**：Task #350。

---

## 10. 编码前的检查项（**必须先做，再写代码**）

> ✅ **全部 11 项已于 2026-09-23 执行完毕**，结论见下表「核对结论」列。
> **其中 3 项与设计稿的预设有出入**（第 1、7、10 项），已在下文逐条说明；
> **其余 8 项与设计稿一致**，可直接进入编码。

| # | 检查 | 核对结论（**2026-09-23 实测**） |
|---|---|---|
| 1 | M04 的 `entityType` 取值 | ✅ **`"testcase"`**（小写单数模块短名）。**不是** `"TEST_CASE"`。<br>证据：既有三个调用方一致——M06 `ProjectCustomFieldValidator.ENTITY_TYPE = "project"`、M07 `RequirementCustomFieldValidator.ENTITY_TYPE = "requirement"`、M08 `SystemFacadeAdapter.ENTITY_TYPE = "task"`；`Nexora_Requirement/02-domain-model.md` D42 已把「小写单数模块短名」定为约定。M04 侧**不做校验**（`V403` 注释原文：「由业务模块约定。M04 不感知哪个模块在用」），因此**取值完全由 M09 决定，但必须服从 D42** |
| 2 | M07 / M08 事件 `record` 的可见性与注解 | ✅ **`public record XxxEvent(...)`**，**无 `@NamedInterface` 在 record 上**——导出注解打在 **`package-info.java`**（`@org.springframework.modulith.NamedInterface("events")`）。record 有**紧凑构造器做 `Objects.requireNonNull` 校验**，Javadoc 用 `@param` 逐个说明（含「为什么这个字段在这里」）。另：`06-event-contract.md` §3.4 的四条载荷禁令**在 M07 的 `package-info` 里逐条落实为表格**——M09 应照此形态 |
| 3 | M06 标签接口路径 | ✅ **`/api/v1/projects/{id}/labels`**（`ProjectLabelController`，`@RequestMapping` 在类上）。<br>`GET` 列表 / `POST` 创建 / `PATCH /{labelId}` 改名 / `DELETE /{labelId}`。权限点：读 = `project:view`，写 = `project:label:manage`。<br>**M09 只读它**（校验标签引用走 Facade，不走 HTTP） |
| 4 | `IamPermissionCatalogTest` 当前断言与行号 | ✅ **4 条测试**，第 6 条是「企业级角色不持有系统权限」。<br>**⚠️ 行号已漂移**：`05-permission-matrix.md` §8.2 写的是「第 130–135 行」，**实测现在是第 126–136 行**（`noneMatch` 在第 132–135 行）。<br>**实际断言串现有 4 个前缀**：`system:` / `project:` / `requirement:` / `task:` → **M09 要加第 5 个 `testcase:`**。<br>**另一处必须同步**：`PLATFORM_ADMIN` 的 `crossModulePrefixes`（第 143–155 行）——漏加 `"testcase:"` 会让「平台管理员持有全部权限点」**直接变红**（这是三处改动里唯一会主动报错的） |
| 5 | `frontend/src/modules/testcase/` 是否存在 | ✅ **不存在**。现有目录：`audit` / `iam` / `organization` / `project` / `requirement` / `system` / `task` / `tenant`。M09 需**新建** |
| 6 | 是否已有「输入名称确认」组件 | ⚠️ **没有完全对应的组件**。最接近的是 `frontend/src/components/dialog/confirm-dialog.tsx`，它支持 `destructive` 与 **`requireReason`（自由文本原因）**，**不支持「输入名称以确认」**（GitHub 式）。<br>**结论**：M09 若需要「输入套件名以确认删除」，**要么扩展现有 `ConfirmDialog` 加一个 `requirePhrase` 变体，要么在 M09 内新写**——**倾向扩展现有组件**（`07-ui-pages.md` §10 Q13 的落点），避免第三份确认弹窗实现 |
| 7 | `JsonbStringTypeHandler` 的副本位置 | ⚠️ **实际是 3 份，不是 4 份**（设计稿的预设需更正）：<br>① `com.nexora.project.adapter.output.persistence`（M06）<br>② `com.nexora.requirement.adapter.output.persistence`（M07）<br>③ `com.nexora.system.adapter.output.persistence`（M04）<br>**M08 没有这一份**——`TaskEntity` 的 Javadoc 原文：「**没有特殊类型列**：本表没有 `jsonb` / 数组 / `inet`（…§2.4），因此不需要 `TypeHandler`」。<br>**M09 会是第 4 份**（`08-reference-projects.md` P-REF-4 的「方案 A 上提到 Core」与「写第 4 份」二选一，见下） |
| 8 | `AbstractIntegrationTest` / `TestcontainersConfiguration` 形态 | ✅ 与设计稿逐字一致：`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`。<br>**补充两条实测事实**：① 容器默认用 `postgres:18`，本地无 Docker 时用 `-Dnexora.test.datasource=local`（用户本机 `bigdata-major` 容器已提供 5432，**不要另起容器**）；② **类级 `@Transactional` 会让原生 JDBC 用例失败**——断言「影响行数」的用例要加 `@Transactional(propagation = NOT_SUPPORTED)`（M07 踩过，见 `RequirementPersistenceIntegrationTest` 第 175–186 行的教训注释） |
| 9 | V900–V903 四个脚本内容 | ✅ `03-database-design.md` §3–§6 已给出**完整可执行的 DDL**（含全部 CHECK / 索引 / 注释）。**四处要特别留意**：① `testcase_seq` 在 **V901**（与 `test_case` 同脚本，§1.1 的「一处修正」）；② `test_suite` **不写**拒绝 `/0/` 的 CHECK（两步插入的合法中间态）；③ `test_case_version.snapshot` 是 **`jsonb`** + 两条约束（`jsonb_typeof = 'object'`、`octet_length <= 1MB`）；④ `test_case.(test_suite_id, test_project_id)` 是**复合外键**，**刻意不写 `ON DELETE SET NULL`** |
| 10 | QA Studio 的 P1 / P3 查证 | ✅ **已完成一手核对**（`prisma/schema.prisma` 原文）。<br>**P1（套件删除语义）**：QA Studio 用 **`onDelete: SetNull`** —— `suite TestSuite? @relation(..., onDelete: SetNull)`。**与 M09 的判定完全同向**（套件是分类不是容器，删套件不删用例）。**M09 的设计不需要改**；M09 之所以走「应用层两步」而非 `ON DELETE SET NULL`，是**复合外键下 `SET NULL` 会连 `test_project_id`（NOT NULL）一起置空导致语句失败**——这是 M09 特有的技术约束，与 QA Studio 的语义并不冲突。<br>**P3（版本生成时机）**：QA Studio **完全没有用例版本模型**——schema 里无任何 `Version` / `Revision` 模型，`TestCase` 只有 `createdAt` / `updatedAt`，另有一个通用 `AuditLog`（不是用例版本）。**因此「主流是手动还是自动」这个前提不存在** —— M09 的 `test_case_version`（关键变更自动生成版本）**不构成对主流做法的偏离**，D4 **维持原判**。<br>**附带查到的一条**（第 8 项之外）：QA Studio 的**设计期步骤是 `TestCase.steps Json?` 字段**（执行期才用独立表 `TestStepResult`）。M09 选独立表 `test_case_step`——**这已在 `08-reference-projects.md` §3.3 登记为 P-REF-2**，其理由（库层约束 + SQL 可判定的前置条件）**独立成立，不需要改** |
| 11 | 本机 PostgreSQL 已有 `project` schema | ✅ **已确认**（`docker exec bigdata-major psql -d nexora -c "\dn"`）：8 个业务 schema 全部存在，`project` schema 下有 17 张表（`project` / `requirement` / `task` / `requirement_seq` 等）。<br>**Flyway 当前版本 = `802`**（`public.flyway_schema_history` 最大记录：`802 | task link and worklog | success = t`）→ **M09 的 V900–V903 是纯追加，无版本冲突**。**V1 的 schema 注释逐字覆盖 M09**（`project` = 「项目、需求、任务、缺陷、**测试用例**（M06-M09）」），**M09 不新建 schema** |

### 10.1 三项偏离设计稿预设的处置

| # | 设计稿的预设 | 实测 | 处置 |
|---|---|---|---|
| 1 | `entityType` 可能是 `"TEST_CASE"` | **必须是 `"testcase"`**（D42 的约定） | **直接按 `"testcase"` 编码**。`04-api-contract.md` §14 的该项可结案 |
| 7 | `JsonbStringTypeHandler` 有 **4** 份副本 | 实际 **3** 份（M08 没有） | **不影响方案选择**，但**数字要改**：若写第 4 份则变 4 份；若上提 Core 则从 3 份减到 2 份 + 1 份 Core 版。**建议：上提 Core（方案 A）**——3 份之后第 4 份的边际成本已经不值 |
| 10 | P1/P3「若结论不同可能改设计」 | **两项都不改设计**（P1 同向、P3 前提不存在） | **结案**。`08-reference-projects.md` §3.1 的「与直觉相反」决策**得到一手证据支持** |

### 10.2 顺带核实（编码会用到，但不在 11 项里）

| 事实 | 核对结论 |
|---|---|
| `CommandSupport` 的三个方法签名 | ✅ `requireConfirmed(Boolean, String)` / `publish(ApplicationEventPublisher, List<Object>)` / `audit(AuditEventPublisher, String resourceType, String action, String resourceId, boolean highRisk, String detail)`。**全在 `com.nexora.core.application`**（不在模块内） |
| `CurrentOperatorResolver` | ✅ `com.nexora.core.security`，唯一方法 `String resolve()` |
| `ProjectQueryFacade.labelsOf` 是否有 `limit` | ✅ **没有** —— 签名是 `List<ProjectLabelSnapshot> labelsOf(long tenantId, long projectId)`。A-5 的疑问（「是否只为 M07/M08 加了 limit」）**答案是「没有加过 limit」** |
| `isProjectWritable` 在哪 | ✅ **在 `ProjectQueryFacade`**（第 91 行），**不在 `ProjectVisibilityFacade`**。签名 `boolean isProjectWritable(long tenantId, long projectId)`；**项目不存在也返回 `false`**。M09 的 ④a 判定要用它 |
| `VisibleProjects` 的形状 | ✅ `record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated)`，带 `all()` / `none()` 静态工厂；**构造器做防御性拷贝**（跨模块返回值必须不可变）。A-6 结案 |
| `Result.failure` 是否带 `data` | ✅ **有** —— `Result.failure(NexoraError, String message, T data)`（第 236 行），O-16 已修复。A-3 结案 |
| 前端 `PageResult<T>` 字段名 | ✅ **`records`**（+ `page` / `pageSize` / `total`），与 `04-api-contract.md` §1.2 一致。A-4 结案 |
| `@RecordApplicationEvents` 在本项目可用吗 | ✅ **可用**，已有先例：`TenantOwnerProvisioningIntegrationTest`（`@RecordApplicationEvents` + 方法参数 `ApplicationEvents events`）。**M09 测事件照抄这个形态**（Q9 结案） |
| SQL 条数统计（用例 110 依赖） | ⚠️ **项目里没有 P6Spy / datasource-proxy**（全仓 grep 无命中）。**因此不能用「统计 SQL 条数」断言 N+1**。**替代方案**：用 `EXPLAIN` 断言走索引（§7.2 的三条），或断言「查询次数」改用**测试用监听器 + 手动计数**。**该用例需按此调整**（Q10 结案，`01-module-design.md` §13 说的「M04/M06 已有先例」**与仓库现状不符**） |

### 10.3 编码顺序（据此定）

```
① 迁移脚本 V900–V903（检查项 #9 已就绪，DDL 可直接照抄）      ✅ 已完成
② 领域层（domain）—— 状态机 / 值对象 / 聚合 / 事件 / 仓储接口  ✅ 已完成（47 个源文件）
③ 持久化层（adapter/output/persistence）—— 含 JsonbStringTypeHandler（第 4 份或 Core 版）
④ api（对外契约：Facade / 快照 / TestProvider / api 错误码）
⑤ infrastructure（跨模块适配器 + TestCaseSettings + ModuleConfiguration）
⑥ 应用层（application）—— 命令 / 查询服务 / TestCaseAccessGuard
⑦ adapter/input/web（Controller + DTO）
⑧ M03 权限点登记（四处，见检查项 #4）
⑨ 测试（单元 / 集成 / 架构）
⑩ 前端模块
```

> ⚠️ **本顺序已于 2026-09-30 更正**：原稿把「应用层」排在「api + infrastructure」之前
> （`④ 应用层 → ⑤ api + infrastructure`），**那个顺序是错的** ——
> **应用层依赖 infrastructure 的适配器**（`TestCaseAccessGuard` 要用
> `ProjectFacadeAdapter` / `RequirementFacadeAdapter` / `TaskFacadeAdapter`），
> 先写应用层会得到一堆无法编译的引用。
>
> **依据**：M08 的实际落地顺序是 `api(#278) → infrastructure(#279) → application(#280)`，
> 而不是设计稿里的顺序。**既有代码的顺序优先于本稿的推测**（AGENTS.md 信源优先级第 1 条）。

> **⚠️ 第 ⑧ 步不是「最后收拾」**：`IamPermissionCatalog` 的 `PLATFORM_ADMIN` 前缀
> 漏加会在**构建时直接报错**（`IamPermissionCatalogTest` 红）。因此它必须在
> **首次提交前**完成，否则整条构建链断在测试阶段。
>
> **⚠️ 第 ③ 步（持久化层）可以推迟到第 ⑦ 步之后**：领域层只依赖**仓储接口**，
> 不依赖实现。因此 ③ 与 ④⑤⑥ 之间没有先后约束，
> 只要在**跑集成测试之前**完成即可。
> 唯一有硬约束的是 ④⑤ → ⑥（适配器先于应用层）。

---

## 11. 待评审确认（D165 起）

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D165** | E2E **不做**（与 M07/M08 同编号含义）；用 9 条手工验证替代 | 接受（§5.2） |
| **D166** | **真实浏览器验证必须执行**（坑 #8），且**必须记录「未验证」而不是假装验证** | 接受（§7 坑 #8）；环境限制见该节 |
| **D167** | EXPLAIN 断言用 `SET LOCAL enable_seqscan = off` + 断言索引名 | 接受（§3.3 用例 107–109） |
| **D168** | 单元测试 78 个、集成 112 个 —— 规模是否合适 | 接受（状态机 10 种非法组合 + jsonb 往返 + 版本策略是**必测**，不可压缩） |
| **D169** | **jsonb 往返测 8 条用例**（119–126），含「故意写错类型的负例」与「列类型断言」 | 接受（§3.4）；**M09 是本项目第一个真有 jsonb 列的模块** |
| **D170** | 用例 123（故意写错类型）**用直接 JDBC 绕过仓储** | 接受（唯一能证明「库层不是静默接受」的方式） |
| **D171** | 消息内容断言（用例 248–254）是否过于脆弱 | 接受（O-27 / O-32 的教训） |
| **D172** | **用例 251 / 252 要断言「两条消息不同」** | 接受（坑 #10 的强化） |
| **D173** | **用例 224（`ACTION_META` 的键 == 13 个动作）是 M09 新增的守卫** | 接受（§5.1）；M09 的动作比 M08 多 4 个且来源更杂 |
| **D174** | **用例 212 / 213（`TestProvider` 的死代码守卫）** | 接受（§4 的说明）；「说不订阅/无实现」必须与代码一致 |
| **D175** | **用例 257（断言代码里没有 `@ApplicationModuleListener`）** | 接受（坑 #12）；M09 声明订阅 0 个 |
| **D176** | **用例 216 / 258（前端不硬编码后端消息）只扫描字符串字面量，不扫描注释** | 接受（§7 坑 #14 的脆弱性说明） |
| **D177** | **用例 259（文档一致性守卫）只抓数字类不一致** | 接受（§7 坑 #15 的诚实说明：语义类仍需人） |
| **D178** | **用例 202 从注解上统计权限点使用次数**（不硬编码 §5.2 的数字） | 接受（`05-permission-matrix.md` §5.2 的注记：我手工数出过两个值） |
| **D179** | §9 的 8 条「其它模块的测试/文档更正」是否纳入 M09 的交付 | **第 1–6 条：只登记，不代做**（跨模块改测试文件违反硬约束）；**第 7–8 条：由 Task #350 处理** |
| **D180** | **M09 的验收额外包含「契约被钉住」类测试**（用例 211 / 241–243） | 接受（`08-reference-projects.md` §6.1：M09 无真实调用方） |

---

## 12. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-27**） |
|---|---|---|
| **Q1** | `AbstractIntegrationTest` 的注解组合？ | ✅ **已核对**（沿用 M07/M08 的 §1）：`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")` |
| **Q2** | CI 的门禁链与标签规则？ | ✅ **已核对**（沿用 M07/M08 的 §1，`.github/workflows/ci.yml`）：`Lint → Compile → Unit Test(-DexcludedGroups=integration) → Architecture Test(-Dgroups=architecture) → Integration Test(-Dgroups=integration) → Frontend Test → Build`；`e2e-smoke` 是占位 job（**不在 `needs` 链上**） |
| **Q3** | 00-scope §5 的 **15 条坑**原文？ | ✅ **已核对**（`docs/modules/Nexora_TestCase/00-scope.md` 第 390–420 行）—— §7 **逐条对应**（M08 是 10 条，M09 是 15 条：多了 jsonb 必测、契约与实现对齐、零订阅者、零调用方、前端硬编码消息、跨模块更正漏网） |
| **Q4** | M07 / M08 的状态机非法组合数？ | ✅ **已核对**：M07 是 8 态 64 组合（合法 16 / 非法 48）；M08 是 7 态 49 组合（合法 11 / 非法 38）；**M09 是 4 态 16 组合（合法 6 / 非法 10）** |
| **Q5** | M09 是否有 jsonb 列？在哪张表？ | ✅ **已核对**（`03-database-design.md` §2.4）：**有**，`project.test_case_version.snapshot`。**这是与 M07/M08 的关键差异**（它们的 §3.5 都写「没有 jsonb 列」） |
| **Q6** | `JsonbStringTypeHandler` 的副本位置？ | ⚠️ **需在编码前核实**（`08-reference-projects.md` §5.1 已列出 M04/M06/M07 的位置，**M08 的未逐文件核对**）→ 编码前检查项 #7 |
| **Q7** | M07 有 `jsonb往返` 的集成测试吗？ | ✅ **已核对**（`Nexora_Task/09-test-plan.md` §12 Q7）：有（`RequirementPersistenceIntegrationTest.jsonb往返`）→ **M09 可以照抄它的形态** |
| **Q8** | M03 的 `IamPermissionCatalogTest` 第 4 条的当前断言与行号？ | ✅ **已核对**（`05-permission-matrix.md` §14 Q7）：**4 条测试**，第 4 条在第 112–137 行，`noneMatch` 四个前缀 → **M09 必须扩展**（§8.2 / §9 第 1 条）。⚠️ **行号会漂移，编码前重新确认**（检查项 #4） |
| **Q9** | `@RecordApplicationEvents` 可用吗？（测事件） | ⚠️ **需在编码前核实**：Spring Boot 的测试支持（M08 的 §3.9 用了「测试用的监听器收集事件」，**未确认是否用 `@RecordApplicationEvents`**）→ 编码前检查项 |
| **Q10** | `P6Spy` / datasource 代理在本项目里怎么统计 SQL 条数？ | ⚠️ **需在编码前核实**（用例 110 依赖它）。`01-module-design.md` §13 说「M04/M06 已有先例」→ **打开 M04/M06 的测试找到具体做法** |
| **Q11** | `agent-browser` 支持 Windows 吗？ | ✅ **已核对**（系统提示原文）：「⚠️ agent-browser 目前不支持 Windows 系统 请使用 macOS 或 Linux」→ §7 坑 #8 的环境限制说明 |
| **Q12** | M09 的迁移脚本是否必须**新建 schema**？ | ✅ **已核对**（`03-database-design.md` §1.1）：**不新建** —— 表落在既有的 `project` schema（`V1__init_schemas.sql` 的注释已覆盖 M09，**且它是已应用的迁移，绝不修改**） |
| **Q13** | `Result.failure` 不带 `data` 对测试的影响？ | ✅ **已核对**（`Nexora_Task/09-test-plan.md` §12 Q8）：乐观锁冲突 / 状态机拒绝时**拿不到当前状态** → 测试**不能**断言「响应体里有最新版本号」→ **因此 §3.5 的「写入可查」断言用「回读数据」而不是「读响应」** |
