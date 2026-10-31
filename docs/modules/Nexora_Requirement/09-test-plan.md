# Nexora_Requirement 测试计划

> 依据：实施文档 §49（测试策略）、§50（CI 质量门禁）、§52（Definition of Done）、
> §15（M05 的高危操作清单）、§56（数据隔离策略）、§57（Secrets）
> 同层：`02-domain-model.md`（领域服务与状态机）、`03-database-design.md`（索引与约束）、
> `04-api-contract.md`（错误码与降级）、`05-permission-matrix.md`（§12 测试清单）、
> `06-event-contract.md`（事件）、`07-ui-pages.md`（前端）
> 上游：`Nexora_Project/09-test-plan.md`（格式基准）
> 状态：设计稿

---

## 1. 测试分层

| 层 | 工具 | 覆盖什么 | 本模块的规模预估 |
|---|---|---|---|
| **单元** | JUnit 5 + AssertJ（无 Spring 容器） | 领域服务、值对象、策略、状态机 | ~130 个用例 |
| **集成** | `AbstractIntegrationTest`（`@SpringBootTest` + Testcontainers PostgreSQL，`@Tag("integration")`）+ MockMvc | 仓储、SQL 条件、库层约束、并发、事务、API、降级 | ~130 个用例 |
| **架构** | ArchUnit（`@Tag("architecture")`）+ `ApplicationModules.verify()` | 模块边界、分层、注解完整性 | ~16 条规则 |
| **E2E** | **当前无框架**（见 §5） | 核心流程中的「创建需求」一步 | **本阶段收缩为「登记在案」**（决策 **D135**，见 §5.2） |

**CI 门禁顺序**（§50）：Lint → Compile → Unit Test → Architecture Test → Integration Test → Frontend Test → **E2E Smoke** → Build。
**任一失败禁止合并。**

> **门禁的可执行事实（`.github/workflows/ci.yml`，已核对）**：
> `Lint`（Checkstyle + ESLint + Prettier）→ `Compile` → `Unit Test`（`-DexcludedGroups=integration`）→
> `Architecture Test`（`-Dgroups=architecture`）→ `Integration Test`（`-Dgroups=integration`，Testcontainers）→
> `Frontend Test`（Vitest + typecheck）→ `Build`。
>
> **两处必须写进 M07 测试类的事实**：
> 1. **标签决定 CI 是否跑你的测试**：单元测试类**不得**打 `integration` 标签；集成测试类必须继承
>    `AbstractIntegrationTest`（它带 `@Tag("integration")`，且 `@Tag` 会被子类继承）；
>    架构测试类必须打 `@Tag("architecture")`。**打错标签 = 测试在 CI 里被静默跳过**。
> 2. **`E2E Smoke` 目前是占位 job**：`e2e-smoke` 的 `if` 是 `github.event_name == 'workflow_dispatch'`，
>    **不在 `needs` 链上**。即 §50 的门禁链**当前缺最后一环**——这是平台级缺口，不是 M07 的（§5.2）。

### 1.1 本模块的测试重点与其它模块不同

| 模块 | 测试重心 | 为什么 |
|---|---|---|
| M03 IAM | 权限判定的**纯函数**正确性 | 判定是纯函数，可以大量单测覆盖 |
| M04 System | **缓存失效**与配置的层级合并 | 配置是热路径，缓存与失效是主要缺陷源 |
| M05 Audit | **不可变性**与**不丢** | 审计表只增不改，且有降级路径 |
| M06 Project | **① 数据范围 → SQL 条件的翻译**；② 并发下的不变式；③ 部门路径前缀匹配的边界 | M06 是第一个真正接入数据范围的模块，翻译错了就是**越权** |
| **M07 Requirement** | **① 状态机的穷举**（8 个状态 → 64 种组合，**合法 16 条 / 非法 48 条**）；**② 「先校验状态、再产生副作用」的顺序**；**③ 层级与环检测**（`path` 前缀判定的尾斜杠）；**④ 可见性委托的正确性**（不是自己实现）；**⑤ 编码序列的并发不重号** | ① 8 个状态、16 条合法边——**非法组合有 48 种**，而「跳步能生效」是 M05 已经踩过的坑；② 顺序错了会「先改了数据再报错」，M05 的教训是**靠约定保证顺序不可靠**；③ `path` 前缀判定误判会**拒绝合法移动**（与 M06 的失败方向相反）；④ M07 的可见性完全依赖 M06，**委托的边界必须被测试锁住**；⑤ `requirement_seq` 是唯一一个「并发写同一行」的场景 |

> **一句话**：M05 的测试重点是「数据不丢」，M06 是「数据不越界」，**M07 是「状态不越界、层级不成环」**。

### 1.2 与 `05-permission-matrix.md` §12.1 的关系（**不重复**）

`05-permission-matrix.md` §12.1 已经定义了 **22 条**权限相关的自动化测试，§12.2 定义了 **14 条**手工验证。
**本文档不重复这 22 条**，只做两件事：

| 本文档做什么 | 在哪 |
|---|---|
| 把 22 条**按测试层归位**（哪几条是架构测试、哪几条是集成测试），并给出**用例编号** | §4.2 的「来源」列 + §3.7 / §3.13 |
| 补充 22 条**之外**的测试（状态机、层级、编码、评论附件、并发、查询计划、降级、前端） | §2 / §3 / §5 |

> **纪律**：两份清单若出现不一致，**以 `05-permission-matrix.md` §12.1 为准**（它是权限矩阵的验收标准）。
> 本文档的编号是**执行顺序的编号**，不是新的真相来源。

---

## 2. 单元测试

### 2.1 `RequirementStatusPolicy`（**本模块最核心的用例集**）

**为什么这是最核心的**：状态机是本模块**唯一一个组合问题**——
8 个状态共 **64 种有序组合**（8 × 8，含自环），其中**合法 16 条、非法 48 条**，
而 `02-domain-model.md` §3.3 明确要求「**先校验状态，再产生副作用**」。
**状态机的正确性无法靠 code review 保证**——只能靠穷举。

> **一个必须先算清的账**：`02-domain-model.md` §3.2 的流转表是 **11 行**，
> 但**第 11 行是一个 `from` 集合**（6 个状态 → `CANCELLED`），展开后是 **6 条边**。
> 因此「11 行」≠「11 条边」：**合法边是 16 条**，非法组合是 **48 种**（64 − 16）。
> **本稿初稿把 48 算成了 45（漏了 3 种）**——这个错误本身就是「必须穷举、不要手算」的实证。

#### 2.1.1 合法边（11 行 / **展开 16 条**，逐行一个用例）

| # | from | to | 动作 | 断言 |
|---|---|---|---|---|
| 1 | `DRAFT` | `SUBMITTED` | `submit` | 允许；返回的 `ChangeSet` 含 `submitted_at` 的变更 |
| 2 | `SUBMITTED` | `REVIEWING` | `start-review` | 允许 |
| 3 | `SUBMITTED` | `APPROVED` | `approve` | 允许（**跳过过程状态 `REVIEWING` 是合法的**，见用例 21） |
| 4 | `SUBMITTED` | `REJECTED` | `reject` | 允许；要求 `reject_reason` 非空 |
| 5 | `REVIEWING` | `APPROVED` | `approve` | 允许 |
| 6 | `REVIEWING` | `REJECTED` | `reject` | 允许 |
| 7 | `REJECTED` | `SUBMITTED` | `resubmit` | 允许；**清空 `reject_reason`** |
| 8 | `APPROVED` | `IN_PROGRESS` | `start` | 允许 |
| 9 | `IN_PROGRESS` | `DONE` | `complete` | 允许；要求子需求都 `DONE`/`CANCELLED`（用例 79） |
| 10 | `DONE` | `IN_PROGRESS` | `reopen` | 允许；**清空 `completed_at`** |
| 11 | **`DRAFT` / `SUBMITTED` / `REVIEWING` / `REJECTED` / `APPROVED` / `IN_PROGRESS`** | `CANCELLED` | `cancel` | 允许（**6 条边，逐条参数化**）；写 `cancelled_at` + `cancelled_reason`；`IN_PROGRESS` 时可 `cascadeCancel` |

> **第 11 行是 6 条边**（这是 `02-domain-model.md` §3.2 的原样形态），因此
> **11 行 = 10 + 6 = 16 条合法边**。
>
> **两个容易被误实现的不对称**：
> - `APPROVED → CANCELLED` 与 `IN_PROGRESS → CANCELLED` **是合法的**（已批准/在做也能取消），
>   但 **`DONE → CANCELLED` 是非法的**（见用例 23）；
> - `DONE` **不是终态**（它可以 `reopen` 回 `IN_PROGRESS`）——**只有 `CANCELLED` 是终态**。

#### 2.1.2 非法组合（**参数化测试，48 种**）

按**源状态**分组。每个源状态的「非法目标集合」= 8 个状态 − 该状态的合法目标（**含自环**）：

| # | 源状态 | 合法目标数 | 非法目标（逐一断言） | 非法数 |
|---|---|---|---|---|
| 12 | `DRAFT` | 2（`SUBMITTED`/`CANCELLED`） | **`APPROVED`（跳步）**、`DRAFT`(自环)、`REVIEWING`、`REJECTED`、`IN_PROGRESS`、`DONE` | **6** |
| 13 | `SUBMITTED` | 4 | `DRAFT`、`SUBMITTED`(自环)、`IN_PROGRESS`、`DONE` | **4** |
| 14 | `REVIEWING` | 3 | `DRAFT`、`SUBMITTED`、`REVIEWING`(自环)、`IN_PROGRESS`、`DONE` | **5** |
| 15 | `REJECTED` | 2 | `DRAFT`、`REJECTED`(自环)、`REVIEWING`、`APPROVED`、`IN_PROGRESS`、`DONE` | **6** |
| 16 | `APPROVED` | 2 | `DRAFT`、`SUBMITTED`、`REVIEWING`、`REJECTED`、`APPROVED`(自环)、`DONE` | **6** |
| 17 | `IN_PROGRESS` | 2 | `DRAFT`、`SUBMITTED`、`REVIEWING`、`REJECTED`、`APPROVED`、`IN_PROGRESS`(自环) | **6** |
| 18 | `DONE` | 1（`IN_PROGRESS`） | `DRAFT`、`SUBMITTED`、`REVIEWING`、`REJECTED`、`APPROVED`、`DONE`(自环)、**`CANCELLED`** | **7** |
| 19 | `CANCELLED` | **0（终态）** | **全部 8 个**（含自环） | **8** |
| | | | **合计** | **48** |

**其中 4 条要单独命名断言**（它们是「跳步」这个概念的精确边界）：

| # | 用例 | 断言 |
|---|---|---|
| 20 | **`DRAFT → APPROVED`（跳步）** | 抛 `REQUIREMENT_STATUS_TRANSITION_INVALID`（409）。**这是 M05 踩过的坑的回归测试**——`02-domain-model.md` §3.3 的「把 ④ 提到 ② 之前」那一行 |
| 21 | **`SUBMITTED → APPROVED` 是合法的（反例）** | **不能**把它当成跳步拒绝。因此「不允许跳步」这句话必须精确表述为「**不允许绕过 `APPROVED` 直接进入执行态**」（`SUBMITTED → APPROVED` 是正常路径，跳过的只是过程状态 `REVIEWING`，**没有绕过任何校验**） |
| 22 | **`APPROVED → DONE`（跳过执行）** | 非法。**跳过 `IN_PROGRESS` 意味着「没开始就完成了」** |
| 23 | **`DONE → CANCELLED`** | 非法（**必须先把 `DONE` 重开为 `IN_PROGRESS` 才能取消**）。这条最容易写错——「已完成」直觉上像是终态，实际上不是 |
| 24 | **`CANCELLED → 任何状态`** | 非法（**取消不可逆**）。8 条全测 |
| 25 | **非法组合的错误码是 409 而非 403** | 断言 `getHttpStatus() == 409`。**这条保护 `05-permission-matrix.md` §6.2 的顺序 ④ 在 ⑤ 之前**（若顺序反了，非法状态会先被项目角色判定拦成 403，用户看到错误的提示） |
| 26 | **非法组合不产生任何副作用** | 断言：调用失败后，聚合对象的 `status` / `submitted_at` / `approved_at` **全部未变**，且 `pullEvents()` 返回**空列表**。**这是「先校验后副作用」最直接的断言** |

> **用例 26 是本节最重要的用例**：它把「**先校验状态再产生副作用**」这句话
> 从「实现约定」变成了「**可执行的不变式**」。M05 的教训（`Nexora_Audit/02-domain-model.md:129/133`）
> 是「跳步意味着没校验就删了」——**只有断言「失败后状态未变」才能真正防住它**。
>
> **48 种非法组合的实现方式**：用 `@ParameterizedTest` + `@MethodSource` 提供
> 「(from, to, 期望错误码)」的三元组，**穷举 64 种组合**（16 期望成功 + 48 期望 409），
> 而不是手写 48 个 `@Test`。**本稿初稿把 48 手算成了 45（漏了 3 种）——
> 这就是「必须用穷举而不是手算」的实证。**

#### 2.1.3 状态与副作用的对应（**逐条断言字段**）

| # | 动作 | 断言 |
|---|---|---|
| 27 | `submit` / `resubmit` | ① `submitted_at` 被写、`status = SUBMITTED`；② **要求 `project_id` 非空**（否则 409）；③ `resubmit` 额外**清空 `reject_reason`** 并刷新 `submitted_at` |
| 28 | `approve` / `reject` | ① `approve`：`approved_at` 被写、`status = APPROVED`；② `reject`：`reject_reason` 被写且非空、`status = REJECTED`；③ **`reject` 后 `approved_at` 仍为 `null`**（驳回不等于批准过） |
| 29 | `complete` / `reopen` | ① `complete`：`completed_at` 被写、`status = DONE`；② `reopen`：`completed_at` **被清空**；③ **`reopen` 后 `approved_at` 保持不变**（重开不撤销批准） |
| 30 | `cancel` | `cancelled_at` + `cancelled_reason` 被写、`status = CANCELLED`；**`completed_at` 保持 `null`**（`DONE → CANCELLED` 非法，因此该组合不出现） |

### 2.2 `RequirementReviewPolicy`（四眼原则）

**为什么单列**：四眼原则是 M07 **唯一的「身份例外」**（`05-permission-matrix.md` §6.6），
而例外没有测试覆盖就会在重构中扩散。

| # | 用例 | 断言 |
|---|---|---|
| 31 | **创建者不能批准自己的需求** | 创建者 = 当前操作人 → 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` |
| 32 | **治理者也不豁免** | `ALL` 数据范围的 `TENANT_ADMIN` 批准**自己提的**需求 → 403（`05-permission-matrix.md` §6.6 的回归测试） |
| 33 | 负责人不是创建者时可以批准 | 当前操作人 ≠ 创建者 → 允许 |
| 34 | **负责人也是创建者时不能批准** | 同一人既是创建者又是负责人 → 403。**判据是「创建者」，不是「负责人」** |
| 35 | **唯一例外：创建者已离职 + 二次确认** | 创建者的员工档案已离职（`EmployeeSnapshot.status == "RESIGNED"`，或 `active == false`）+ `confirmed = true` + `asGovernor` → 允许。**⚠️ 原写 `EmployeeSnapshot.resigned = true`——该字段不存在**，见本节末尾的查证修正注 |
| 36 | 例外通道缺 `confirmed` | → 428（需要二次确认），**不是 403** |
| 37 | 例外通道缺 `asGovernor` | → 403（只有治理者能走例外通道） |
| 38 | **创建者不是员工（`created_by` 是账号，员工 id 为空）** | 无法判定是否离职 → **按「不能走例外通道」处理**（保守）。断言 403。**这是一个真实的坑**（`created_by` 是账号标识空间，`creator_employee_id` 才可能是空） |
| 39 | 例外通道的审计标记 | 断言审计 `detail` 含 `"asRole": "GOVERNOR"`；变更记录的 `as_role = 'GOVERNOR'` |
| 40 | `RequirementReviewPolicy` 是**纯函数** | 断言该类不依赖 Spring / MyBatis（架构测试，见 §4.1 规则 4） |
| 41 | 非治理者不能走例外通道 | `ALL` 之外的数据范围 → 403 |
| 42 | **四眼原则只作用于 `approve`** | `reject` / `cancel` **不受**四眼限制（自己提的需求可以自己取消）。断言这些动作在「创建者 = 操作人」时**成功** |

> **⚠️ 2026-09-21 查证修正（用例 35 的字段名写错了）**：用例 35 原写
> `EmployeeSnapshot.resigned = true`——**该字段不存在**。
> 一手依据：`backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java:38-53`
> 的字段为 `id, tenantId, organizationId, userId, employeeNo, name, email, phone, positionId,
> **status**, **active**, hiredAt, **resignedAt**, primaryDepartmentId, primaryDepartmentPath`
> ——**没有 `resigned`**（只有 `resignedAt`）。
> 另：`EmployeeStatus.java:23-34` 的枚举为 **`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`**
> ——**没有 `INACTIVE`**（`02-domain-model.md:518` / `:534`、`05-permission-matrix.md:583` 也写了这个不存在的取值）。
>
> **✅ 正确写法**：`EmployeeSnapshot.status == "RESIGNED"`（或语义更直接的 **`!EmployeeSnapshot.active`**）。
>
> **⚠️ 为什么这条必须认真改（这是「静默失效」型缺陷）**：
> `status` 的类型是 `String`（`EmployeeSnapshot.java:48`）而不是枚举，因此
> **`"INACTIVE"` 与 `"RESIGNED"` 在类型上等价——写错编译通过**；
> 若测试不断言该分支，运行时**例外通道永远不触发**，
> 需求被**永久卡在评审环节**，且**没有任何错误提示**。
> 而「创建者已离职 + 无人可批」正是这个例外通道唯一要解决的场景。
> **用例 35/38 已核对为「可实现」**（`findEmployee` 确实返回 `status` / `active`），
> 只需把条件写对。完整核对记录见 `10-open-questions.md` §6 E2。

### 2.3 `RequirementPath`（**尾斜杠 + 环检测**）

> `02-domain-model.md` §2.6 明确要求本节存在（「这也是为什么两条都要有专门的测试（`09-test-plan.md` §2.3）」）。

| # | 用例 | 输入 | 断言 |
|---|---|---|---|
| 43 | **祖先判定：真祖先** | `/12/45/` vs `/12/45/78/` | `isAncestorOf` = `true` |
| 44 | **祖先判定：编号相邻（不是祖先）** | `/12/45/` vs `/12/450/` | `isAncestorOf` = **`false`**。**这是本模块最容易写错的一处**——若没有尾斜杠，`/12/45` 是 `/12/450` 的前缀，会误判为祖先，**把一个合法的移动拒绝掉** |
| 45 | **祖先判定：自己不是自己的祖先** | `/12/45/` vs `/12/45/` | `false` |
| 46 | 祖先判定的反向 | `/12/45/78/` vs `/12/45/` | `false`（后代不是祖先） |
| 47 | 兄弟之间 | `/12/45/` vs `/12/46/` | `false` |
| 48 | 前缀冲突的另一组 | `/1/5/` vs `/1/50/` | `false`（**与 M06 的 `department_path` 用同一组数字**，便于对照） |
| 49 | 格式校验：合法 | `/1/`、`/1/2/`、`/1/2/3/` | 构造成功 |
| 50 | 格式校验：非法 | `1/2/`（缺首斜杠）、`/1/2`（缺尾斜杠）、`//1/`、`/a/1/`、`/1//`、空串、`null` | 抛 `REQUIREMENT_PATH_INVALID` |
| 51 | 长度上限 | 513 字符的合法格式路径 | 抛 `REQUIREMENT_PATH_INVALID` |
| 52 | `depth()` | `/1/` → 0；`/1/2/` → 1；`/1/2/3/` → 2 | 逐条断言 |
| 53 | `parentPath()` | `/1/2/3/` → `/1/2/`；`/1/` → `null` | 逐条断言 |
| 54 | `root(selfId)` | `root(45)` → `/45/` | — |
| 55 | `childOf(parent, selfId)` | `childOf(/12/, 45)` → `/12/45/` | — |
| 56 | **`relativeTo` 的前置校验** | `relativeTo` 一个非祖先路径 | 抛 `IllegalArgumentException` |

> **为什么 43–48 六条要一起写**：它们构成一个**最小完备集**——
> 少了 44 或 48，「尾斜杠」这个 bug 完全测不出来；少了 45，「自己移动到自己」会绕过环检测。

### 2.4 `RequirementHierarchyPolicy`（六项校验）

`02-domain-model.md` §8.2 的 `checkMove` 有 **6 项校验**，每项一个用例组：

| # | 校验 | 用例 | 断言 |
|---|---|---|---|
| 57 | ① 不能成为自己的父 | `moving.id == newParentId` | `REQUIREMENT_HIERARCHY_SELF_PARENT`（409） |
| 58 | ② 新父不能在子树内（环） | `moving.path.isAncestorOf(newParent.path)` | `REQUIREMENT_HIERARCHY_CYCLE`（409） |
| 59 | ② 的直接子代 | 把 A 移到 A 的直接子 B 下 | 同上 |
| 60 | ② 的深层后裔 | 把 A 移到 A 的孙 C 下 | 同上。**必须测深层**——只测直接子代会漏掉「路径前缀匹配只匹配一层」的误实现 |
| 61 | ② 的合法情形 | 把 A 移到**兄弟**下 | 允许（不能因为「有 `parent_id`」就一律拒绝） |
| 62 | ③ 新父深度 + 1 ≤ `maxDepth` | 把需求移到 `depth = 2` 的节点下 | `REQUIREMENT_TREE_DEPTH_EXCEEDED`（409） |
| 63 | ③ 的边界（恰好允许） | 把需求移到 `depth = 1` 的节点下（结果 `depth = 2`） | 允许 |
| 64 | ④ **移动后的子树最深层**不超限 | `moving` 自己 `depth = 0` 但有 2 层后代，移到 `depth = 1` 下 → 最深层变 3 | `REQUIREMENT_TREE_DEPTH_EXCEEDED`（409）。**这是最容易漏的一条**——只看 `moving.depth` 会通过 |
| 65 | ④ 的边界 | 同上但后代只有 1 层 | 允许 |
| 66 | ⑤ 跨项目禁止 | 把项目 A 的需求移到项目 B 的父下 | `REQUIREMENT_HIERARCHY_CROSS_PROJECT`（409） |
| 67 | ⑤ 的边界 | 同一项目内移动 | 允许 |
| 68 | ⑥ 新父的子需求数上限 | 新父已有 `maxChildren` 个子需求 | `REQUIREMENT_CHILDREN_EXCEEDED`（409） |
| 69 | ⑥ 的边界 | 新父有 `maxChildren - 1` 个 | 允许 |
| 70 | 移到根（`newParentId = null`） | 任何 `depth` 的需求 | 允许；新 `depth = 0`、新 `path = /{id}/` |
| 71 | **校验失败不抛异常** | 6 种失败各一条 | 返回 `HierarchyCheckResult.fail(code, msg)`，**不抛异常**（`02-domain-model.md` §8.2 的设计要求：4 种失败原因对应不同错误码） |
| 72 | **校验顺序** | 同时违反②与③ | 断言返回**②** 的码（环优先于树深）。**理由**：环的提示更具体、更容易理解 |
| 73 | 配置项 `requirement.tree.max-depth` | 配为 `3` | 允许 4 层；`depth BETWEEN 0 AND 2` 的**库层 CHECK 会拒绝** → 断言**领域层先拒绝**（不能靠库层兜底，否则用户看到 500 而不是 409） |
| 74 | 配置项 `requirement.children.max-count` | 配为 `1` | 第二个子需求被拒 |
| 75 | `maxDepth` 为 `0` 的退化配置 | 配为 `0` | 任何子需求都被拒（**配置错误不应导致无限层**） |
| 76 | `requireSameProject` 的独立入口 | 直接调用（不经 `checkMove`） | 断言行为一致（**同一规则不能有两套实现**） |

### 2.5 `RequirementCodePolicy`（编码生成）

| # | 用例 | 断言 |
|---|---|---|
| 77 | 格式 | `REQ` + 6 位序号，如 `REQ-000123`；正则 `^REQ-\d{6}$` |
| 78 | 租户内递增 | 同一租户连续创建 3 条 → `REQ-000001` / `REQ-000002` / `REQ-000003` |
| 79 | 跨租户独立 | 租户 A 与租户 B 各自从 `000001` 开始 |
| 80 | **不跳号** | 创建失败（事务回滚）后，下一个成功的编码**接着用**被回滚的那个号还是**跳号**？→ **断言当前设计的实际行为**，并把结论写进 `03-database-design.md` §4 的说明 |
| 81 | 序号超过 999999 | 断言不产生 `REQ-1000000`（7 位）；行为需明确定义（扩展位数 / 抛错）——~~**需查证：本稿未定义该边界**~~ **✅ 已查证（2026-09-21）：项目确实未规定该边界**（实施文档 §17 只列业务能力，全文无「需求编码 / 编码规则 / 序号」的任何规定）。**⚠️ 建议选「扩展位数」**（`REQ-1000000` 合法）——定长不是任何文档的要求，而「写满即拒绝新建」在生产上不可接受（一个租户达到 100 万需求就彻底不能用，且没有自助恢复路径）。**本用例在编码前必须从「调查型」改为正式断言**（§8 D140 已要求）。详见 `10-open-questions.md` §4.7 与 §8 A3 |
| 82 | 编码的唯一性由库层保证 | 直接插入重复 `code` → 唯一约束冲突（`uk_requirement_code`） |
| 83 | 编码**不接受前端传入** | 请求体里带 `code` → 被忽略（或 400）。断言**前端无法指定编码** |
| 84 | 从模板创建时的编码 | 与普通创建一致（走同一条路径，**不能有两套生成逻辑**） |
| 85 | `RequirementCode` 值对象的格式校验 | `REQ-1` / `req-000001` / `REQ-0000011` → 全部抛错 |
| 86 | 编码在快照里的形态 | `RequirementSnapshot.code` 是**字符串**（不是值对象）——跨模块契约只用基础类型 |

### 2.6 `RequirementPriorityValidator` 与 `RequirementCustomFieldValidator`

| # | 用例 | 断言 |
|---|---|---|
| 87 | 优先级取自 M04 字典 | 传合法字典项 → 通过 |
| 88 | 优先级传非法值 | 传不在字典里的值 → `REQUIREMENT_PRIORITY_INVALID`（400） |
| 89 | **M04 不可用时的优先级校验** | 字典取不到 → **按「拒绝」处理还是「放行」**？→ 本稿选择 **拒绝**（写路径必须失败，`04-api-contract.md` §1.7.2）。断言 503 |
| 90 | 优先级为空 | 允许（可空字段） |
| 91 | 自定义字段：定义存在 + 值合法 | 通过 |
| 92 | 自定义字段：定义不存在 | 拒绝 |
| 93 | 自定义字段：类型不匹配（数字字段传文本） | 拒绝 |
| 94 | 自定义字段：必填字段缺失 | 拒绝 |
| 95 | 自定义字段：**整体替换语义** | 先写 `{1: "a", 2: "b"}`，再写 `{1: "c"}` → 结果是 `{1: "c"}`（字段 2 **被删除**）。**这是 `CustomFieldWriteFacade.replaceValues` 的语义**，M07 必须与之一致 |
| 96 | 自定义字段：**空 map 表示不修改**（2026-10-28 修正） | 写 `{}` / `null` → 不写库、不推进 `version`、不触发必填校验；已有取值**保持不变**。原稿写「空 map 表示清空」，会绕过必填并删光取值，与用例94矛盾。要清空某字段，提交该字段的空白值 |
| 97 | 自定义字段：**拒绝文本中的凭据形态** | 按01 §9、02 §9.7及现实现，M07对string/text做敏感形态检测，命中返回 `REQUIREMENT_CUSTOM_FIELD_SENSITIVE`，错误不回显取值；普通描述不因裸关键词被拒 |
| 98 | 自定义字段：M04 不可用时**写失败** | 断言 503（不是静默跳过） |
| 99 | 自定义字段：M04 不可用时**读降级** | 详情接口的 `customFields` 为 `null`/`[]` + `degradations` |
| 100 | `entityType` 取值 | 断言 M07 传给 M04 的 `entityType` **恒为 `"requirement"`**（`02-domain-model.md` D42：小写单数模块短名，与 M06 的 `"project"` 同构） |

#### 2.6.1 优先级纯判定实现对照（2026-10-28）

`RequirementPriorityValidatorTest` 直接覆盖用例87/88/90及编码身份边界：优先级null放行，
非null时null/空字典拒绝为 `REQUIREMENT_PRIORITY_INVALID`；忽略null元素/null编码，
可在末尾找到匹配项；只按code精确匹配，不将label/value、大小写折叠或前缀当作匹配；
允许当前字典中格式合法的自定义code，逐次按传入字典判定，不缓存上次结果。
所有快照使用启用项，不为未明确的停用项新写入策略定规则。

参数化展开12条初跑通过。反向验证临时将 `item.code()` 改为 `item.label()`：
编译成功并执行12条，4 failures、1 error（合法编码被误拒，且同标签错误编码被误放行）；
随后恢复code匹配，生产源码与Git基线无差异。该错误注入只证明字段混用可被检测，
不代表已对所有实现变异或字典服务故障完成穷举。

用例89的503属于应用层/适配器测试：`RequirementCommandService` 在非空优先级写入时
先检查字典门面可用，再加载当前租户的PRIORITY列表。纯校验器拿到null列表只表示没有匹配项，
不能把它当成服务不可用的证明。已有省略priority的创建API用例不经过本校验器，不能替代直接断言。
本次不验证字典租户加载、平台回落、历史读降级或真实数据库写入。

后续核实边界（本次不改变行为）：M04门面返回含停用项，当前M07只校验code存在；
新写入是否必须拒绝停用项需明确契约，本轮未改。

**门面调用失败已补齐**（2026-10-28）：原先适配器只把「Bean 缺席」映射为 503，
门面存在但调用抛异常时会退化成 500。现按 04 §1.7.2 补齐——
写路径（`dictionaryItems`、`requireCustomFieldDefinitions`、`replaceCustomFieldValues`）
在捕获 `DataAccessException` 时返回 503；读路径（`dictionaryLabel`、`customFieldDefinitions`、
`customFieldValues`）降级为空，不让详情页整页失败。
⚠️ 只捕具体基础设施异常：项目禁止 `catch RuntimeException`（checkstyle IllegalCatch），
业务异常与编程错误原样上抛，避免把「值填错了」误报成「服务挂了」。
新增 `SystemFacadeAdapterErrorTranslationTest`（9 条）覆盖两个方向；
两轮变异（撤字典翻译、撤写路径定义翻译）各 1 failure。
停用字典项的新写入规则仍待契约明确，不在本轮扩大。

**降级记录未覆盖运行期失败（已知局限，待决策）**：`SystemFacadeAdapter.degradations()`
目前只按「门面 Bean 是否存在」判定，因此上述读路径在 `DataAccessException` 下
虽已降级为空，却**不会**出现在响应的 `degradations` 里——前端看到的是
「没有字段/没有标签」而收不到提示，与 04 §1.7 要求的「带 degradations」不完全一致。
补齐它需要请求级降级收集（每次调用是否失败是运行期事实，无法由无状态的适配器事后回答），
属于新机制引入，本轮不擅自决定；当前实现已在代码注释中如实标注该局限。

#### 2.6.2 自定义字段纯判定实现对照（2026-10-28）

本轮用户确认保留现实现、同步文档：用例97旧“不做敏感值检测”与01 §9、02 §9.7及生产代码相反，
已改为string/text凭据形态拒绝、错误不回显；不修改生产规则。测试仅使用合成样本。
`RequirementCustomFieldValidatorTest` 直接断言字段归属、空定义/标识、未知字段、启用必填、
停用必填可省略但不得写非空值、4096长度边界、类型解析、小数上下界、两种选项结构与坏配置拒绝、
多选逐项判定、引用正数格式/端口路由与租户主键透传、端口异常传播、敏感形态拒绝和固定安全错误消息。
参数化展开58条，初跑及审查强化后均绿；可编译变异关闭必填拒绝后1 failure，
关闭凭据形态拒绝后14 failures；在错误消息追加合成原值后14 failures（均58条执行、0 errors）。
每轮单独变异、不混合归因；全部临时改动已撤销，生产目录与Git基线无差异。

本轮不固定坏decimal validation的放行行为、重复定义的优先级或server引用可用性；
server现分支拒绝只作为现状断言，不声称M10未交付（该类注释已过期），也不在此接线。
不声称覆盖用例95/96的真实替换落库、98/99的503/读降级或100的应用调用参数。

**空集合语义已在第八十四轮修正**（2026-10-28）：`RequirementCustomFieldService#replaceValues`
与 M06 的 `ProjectCustomFieldService#replaceValues` 对 `null`/空 `values` 直接返回——
不写库、不推进版本、不触发必填校验；要清空某字段须提交该字段的空白值。
原先的「空 map = 清空全部」会绕过必填并删光取值，与用例94自相矛盾。
回归见 `RequirementCustomFieldEmptyValuesIntegrationTest`（4 条）与
`ProjectCustomFieldEmptyValuesIntegrationTest`（3 条），断言真实库副作用。

`validateValues` 仍保留「空集合免校验」的早退，这与新语义一致（空集合表示不提交取值，
不是「提交了空值」）；它不再是一条绕过路径。

### 2.7 `RequirementAccessPolicy`（项目角色 + 治理者）

> **注意**：`05-permission-matrix.md` §12.1 的 22 条覆盖了**端到端**的权限行为。
> 本节只覆盖**纯函数**部分（可单测的判定逻辑），**不重复**那 22 条。

| # | 用例 | 断言 |
|---|---|---|
| 101 | 角色等级比较 | `OWNER(3) ≥ MEMBER(2) ≥ VIEWER(1)`，与 M06 的 `PROJECT_ROLE_LEVELS` **同序** |
| 102 | `ALL` 数据范围 → 隐式 `OWNER` | 治理者规则（继承 M06 的 D78） |
| 103 | `ALL` 之外的数据范围 | 不加权（必须真的在项目成员里） |
| 104 | 项目角色不足 | 返回失败（由命令服务翻译成 403） |
| 105 | **`projectRoleOf` 返回 `String` 而非枚举** | 断言 M07 按字符串处理（M06 的 D61：跨模块契约不用枚举）。**M07 不得自己定义一份项目角色枚举** |
| 106 | 未知角色字符串（M06 将来加了新角色） | 按最低权限处理（**fail-closed**），而不是抛异常 |
| 107 | 可见性三分支的输入形态 | `unrestricted` / 有集合 / `truncated` 三种 → 判定结果符合 `05-permission-matrix.md` §7.3 的表 |
| 108 | `selfEmployeeId` 为 `null` | 判定不产生「`= NULL`」条件（`05-permission-matrix.md` §7.6 的坑） |
| 109 | 治理者标记 | `asGovernor = true` 只在 `ALL` 数据范围时为真 |
| 110 | 治理者的写操作告警 | 断言产生 `WARN` 日志（`05-permission-matrix.md` §6.5） |
| 111 | 归档项目的判定 | 归档 → 写操作返回 `REQUIREMENT_PROJECT_ARCHIVED`（409） |
| 112 | 归档项目的读操作 | 允许（读放行） |
| 113 | 状态与角色同时不满足 | 断言返回**状态**的码（409），不是角色的码（403）——`05-permission-matrix.md` §12.1 #14 |
| 114 | **`RequirementAccessPolicy` 是纯函数** | 不依赖 Spring / MyBatis / `DataScopeSnapshot` |

### 2.8 值对象与 `ChangeSet`

| # | 用例 | 断言 |
|---|---|---|
| 115 | `RequirementStatus` 的 8 个取值 | 与 `02-domain-model.md` §2.3 完全一致；**不多不少** |
| 116 | `RequirementType` 的 3 个取值与 `depth` 对应 | `EPIC`/`STORY`/`SUBTASK`；`02-domain-model.md` §2.4 明确**不强制**「`EPIC` 必须 `depth = 0`」——断言这条**不强制** |
| 117 | `RequirementTitle` | 非空白、≤ 256 字符；**只有空白字符**的标题被拒 |
| 118 | `RequirementPriority` 的取值来源 | 来自 M04 字典，**不是硬编码枚举** |
| 119 | `ChangeSet` 的字段级 diff | 「优先级 中 → 高」产生一条 `change_type = FIELD`、`field_name = priority`、`old_value`/`new_value` 正确的记录 |
| 120 | `ChangeSet` 的**空变更** | 更新时提交的内容与原值完全相同 → **不产生任何变更记录**（不是产生一条「无变化」的记录） |
| 121 | `ChangeSet` 的状态变更 | 产生 `change_type = STATUS` |
| 122 | `ChangeSet` 的层级变更 | 产生 `change_type = HIERARCHY` |
| 123 | `ChangeSet` 的关联变更 | 产生 `change_type = LINK`（关联项目 / 任务 / 用例） |
| 124 | **`ChangeSet` 不记录自定义字段的值** | `02-domain-model.md` §6.1 明确「不存自定义字段的值」——断言 `field_name` 不含 `cf_*` |
| 125 | `old_value` / `new_value` 的长度上限 | 超过 512 字符 → 截断（并记录被截断的标记），**不抛异常** |
| 126 | `RequirementChangeLog` **只追加** | 断言该类**没有** `update` / `delete` 方法（反射断言）。`02-domain-model.md` §6.2 的要求 |
| 127 | `RequirementChangeLog` 的不可变性 | 构造后所有字段无 setter |
| 128 | 评论的一级回复聚合 | `COALESCE(parent_comment_id, id)` 的分组正确（回复挂在根评论下） |
| 129 | 附件的 `storage_key` 校验 | 传 URL（`http://` / `https://` 开头）→ 拒绝。`02-domain-model.md` §5.2 的要求 |
| 130 | 模板的两个部分唯一索引语义 | 租户级模板（`project_id IS NULL`）同名 → 冲突；项目级模板同名 → 冲突；**一个租户级 + 一个项目级同名 → 允许** |

### 2.9 「先校验状态，再产生副作用」的顺序测试（**本模块独有的测试形态**）

> 这一节是**方法论**：M05 的坑不是「某个方法写错了」，而是「**顺序靠约定**」。
> 因此本节测的不是行为，而是**顺序本身**。

| # | 用例 | 断言 |
|---|---|---|
| 131 | 非法状态下的 `approve` | ① 聚合的 `status` **未变**；② `approved_at` **未变**；③ `pullEvents()` 为**空**；④ 返回的 `ChangeSet` 为**空**（或方法直接抛异常，不返回） |
| 132 | 非法状态下的 `cancel` | 同上四条。**取消是「最容易先改后校验」的一个**（因为它写 2 个字段） |
| 133 | 四眼原则失败时 | ① `status` 未变；② `approved_at` 未变；③ 无事件；④ **不写变更记录** |
| 134 | 层级校验失败时的 `move` | ① `parent_id` / `path` / `depth` **全部未变**；② **后代的 `path` 未被改动**（这是最危险的一处——批量前缀替换若在环检测之前执行，整棵子树的 `path` 会被改坏）；③ 无事件 |
| 135 | 乐观锁失败（`version` 不匹配）时 | ① 聚合未变；② 无事件；③ 无审计；④ 无变更记录。**「持久化之后才写审计」的直接断言**（`02-domain-model.md` §3.3 的 ⑦ 在 ⑤ 之后） |
| 136 | **副作用失败时不产生「假审计」** | 让持久化抛异常 → 断言审计**没有**落库。**这是 M05 的教训在 M07 的落地**（审计不可变，无法撤销） |

> **为什么 136 必须存在**：`02-domain-model.md` §3.3 的「把 ⑦ 提到 ⑤ 之前 → 事务回滚时审计已落库（**假审计**）」。
> 这条测试的价值在于：它**不测业务逻辑**，只测**编排顺序**——
> 而顺序错了以后，业务逻辑的测试**全都是绿的**。

### 2.10 枚举 ↔ 库层 CHECK 一致性（2026-10-30 新增，落点 `RequirementEnumConsistencyTest`，9 项）

> **为什么这一类要有独立守卫**：给枚举加一个值、忘了改 SQL —— **编译通过、单测全绿**，
> 直到第一次真实写入才被库层拒绝，而那是 **500 不是 400**。
> 这是 `00-scope` §5 坑 #5「Java 类型 ↔ 列类型不匹配」在 M07 的落点。

| # | 用例 | 断言 |
|---|---|---|
| 137 | `RequirementType` == `ck_requirement_type` | 集合相等 |
| 138 | `RequirementStatus` == `ck_requirement_status` | 集合相等（8 个值） |
| 139 | `AttachmentStatus` == `ck_requirement_attachment_status` | 集合相等 |
| 140 | `ChangeType` == `ck_requirement_change_log_type` | 集合相等 |
| 141 | **模板表的 `default_type`** == `ck_requirement_template_type` | 同一个枚举的**第二处落列**，只测主表会漏 |
| 142 | ★ **四眼原则**：`requiresApprovalStamp()` 的集合 == `ck_requirement_approved_required` 的 `NOT IN` 列表 | 且恰好 `{APPROVED, IN_PROGRESS, DONE}` |
| 143 | 终态只有 `CANCELLED`（`DONE` **不是**终态，可 reopen） | `filter(isTerminal)` 恰好一个 |
| 144 | 只读状态是 `DONE` 与 `CANCELLED` | 评论/附件仍可查看 |
| 145 | `isPostDraft()` 对 `DRAFT` 为 false，其余 true | 「提交后必须有关联项目」的判据 |

**142 是本组最有价值的一条**：库层的 `NOT IN (...)` 与领域层的
`requiresApprovalStamp()` 表达同一条四眼规则，**两边一旦漂移，四眼原则静默失效**：

| 漂移方向 | 后果 |
|---|---|
| 库层多一个状态、枚举没跟 | 那个状态可以经**未经批准**的路径进入，库层也不拦 |
| 枚举多一个状态、库层没跟 | 领域层要求批准时间但库层不校验，某条写路径漏填就进库了 |

两种漂移都**不会让任何编译或单测失败**。

**实现方式**：`getResourceAsStream` 读 `V700`/`V701`/`V702`，按约束名截出
`IN (...)`（`NOT IN` 同样被 `IN\s*\(` 匹配）到下一个 `CONSTRAINT`，提取 `'XXX'`
与 `Enum#name()` 比对。**抄副本只能测「我抄得对」。**

**变异验证**（两处同时打坏，共 2 红）：

| 变异 | 打红 |
|---|---|
| `V700` 的 `ck_requirement_type` 去掉 `'SUBTASK'` | 137 |
| `V700` 的 `ck_requirement_approved_required` 加上 `'REVIEWING'` | 142 |

⚠️ 141（模板）**没有**跟着红 —— 它读的是 `V702`，这正好证明**每条守卫各读各的文件**，
不会被同模块的另一个文件「顺带满足」。`V700` 必须**字节级还原**（Flyway checksum）。

---

## 3. 集成测试

### 3.1 数据库策略

| 项 | 做法 |
|---|---|
| 基类 | `AbstractIntegrationTest`（`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`） |
| 数据库 | Testcontainers PostgreSQL（**与生产同版本**） |
| 迁移 | Flyway 在容器启动时执行 `V700`–`V702`（**测试不手工建表**——否则「迁移脚本写错了但测试是绿的」） |
| 事务 | 默认 `@Transactional`（每个用例回滚）；**并发用例例外**（见 §3.8，必须手工清理 + `@Timeout`） |
| 租户上下文 | 用 `TenantContext` 的测试工具方法设置；**每个用例显式设置**（不依赖上一个用例的残留） |
| 可见性 | 集成测试里 **stub 掉 M06 的 `ProjectVisibilityFacade`**（`@MockitoBean`），因为 M07 不实现可见性 |

> **第 6 条是 M07 集成测试与 M06 最大的不同**：M06 的集成测试要真的造部门树与成员关系；
> **M07 的可见性完全由 M06 决定**，因此 M07 的测试只需「给定可见项目集合 → 断言过滤正确」。
> **这既是好处（测试更简单）也是风险（委托的边界没有被真实数据验证）**——
> 因此 `05-permission-matrix.md` §12.2 的手工验证清单里有 3 条真实的可见性场景（#6/#7/#8），
> **它们是集成测试无法替代的**（见 §7 的说明）。

### 3.2 状态机的端到端（**11 行流转表逐行**）

| # | 用例 | 断言 |
|---|---|---|
| 137–147 | 11 行合法流转各一条（第 11 行的 6 条取消边展开为 6 个子断言） | HTTP 200/201；响应里的 `status` 正确；**数据库里的 `status` 与时间戳字段**都正确（不只看响应） |
| 148 | 非法边（挑 6 条代表性的） | 409 `REQUIREMENT_STATUS_TRANSITION_INVALID`；**数据库未被改动** |
| 149 | **每次状态流转都写一条变更记录** | `requirement_change_log` 里 `change_type = STATUS` 的记录数 +1，且 `as_role` 正确 |
| 150 | **每次状态流转都写一条审计** | 审计表里有对应动作的记录（走 `CommandSupport.audit`，**不是**事件） |
| 151 | **状态流转发布领域事件** | 断言 `@ApplicationModuleListener` 在 `AFTER_COMMIT` 后收到（用 `@ApplicationModuleTest` 或 `ApplicationEvents` 收集器） |
| 152 | **事务回滚时事件不发布** | 在事务内制造异常 → 断言**没有**事件（`AFTER_COMMIT` 的直接验证） |

### 3.3 `path` 前缀匹配与环检测（**正确性关键**）

| # | 用例 | 数据构造 | 断言 |
|---|---|---|---|
| 153 | 树视图按 `path` 排序 | 建 3 层树 | `ORDER BY path` 得到的顺序是**先序**（父在子前、兄弟按 id） |
| 154 | **编号相邻的子树不互相污染** | 用 `5` / `50` / `51` / `500` 造 id（**与 M06 同一组数字**） | 查 `5` 的子树**不包含** `50` 的后代。**这是尾斜杠 bug 的端到端版本** |
| 155 | 移动后后代 `path` 全部更新 | 移动一个有 7 个后代的节点 | 7 个后代的 `path` 前缀都变了；**没有残留** |
| 156 | 移动后的树序仍正确 | 同上 | `ORDER BY path` 仍为先序 |
| 157 | **移动的原子性** | 让前缀替换的第二步失败（注入异常） | 整棵树**回到移动前**（`path` 全部未变） |
| 158 | 环检测（直接子代） | 把 A 移到 A 的子 B 下 | 409 `REQUIREMENT_HIERARCHY_CYCLE`；**A 与所有后代的 `path` 未变** |
| 159 | 环检测（深层后裔） | 把 A 移到 A 的孙 C 下 | 同上 |
| 160 | 环检测（自己） | 把 A 移到 A 自己下 | 409 `REQUIREMENT_HIERARCHY_SELF_PARENT` |
| 161 | 合法的同层移动 | 把 A 移到兄弟下 | 200；`path` 与 `depth` 正确 |
| 162 | **移动的 `affectedDescendants` 计数** | 移动一个有 7 个后代的节点 | 响应里 `affectedDescendants = 7`（`05-permission-matrix.md` §12.2 #12 的验收点） |
| 163 | 移到根 | 把一个 `depth = 2` 的节点移到根 | `parent_id = NULL`、`path = /{id}/`、`depth = 0` |
| 164 | 树视图的节点数保护 | 造 > 阈值（默认 2000）节点的树 | 返回 `maxDepth = 0` 的顶层 + `degradations`（`04-api-contract.md` §3.4） |
| 165 | **`path` 的末段等于自身 id** | 创建 / 移动后 | `substring(path FROM '/(\d+)/$')` == `id`。**库层无法校验这条（`02-domain-model.md` §2.8），因此必须由集成测试兜住** |
| 166 | `depth` 与 `path` 段数一致 | 所有创建的节点 | `depth == 段数 - 1` |
| 167 | `depth = 0` ⟺ `parent_id IS NULL` | 边界数据 | 库层 CHECK 生效 |
| 168 | 两步插入的中间态不可见 | 在第一步与第二步之间（`/0/` 占位）查询 | **不可见**（同一事务内，外部读不到）。断言无「`path = /0/`」的记录被外部读到 |

### 3.4 查询计划断言（`EXPLAIN`）

| # | 用例 | 断言 |
|---|---|---|
| 169 | 需求池列表（可见项目集合） | `project_id = ANY(...)` 走 `idx_requirement_project`；**不出现 `Seq Scan`** |
| 170 | 需求池列表（`unrestricted`） | 走 `idx_requirement_tenant_status`（**`03-database-design.md` §6 自检时补的索引**） |
| 171 | 项目内列表 | 走 `idx_requirement_project` |
| 172 | 按 `path` 取子树 | 走 `idx_requirement_path`（`varchar_pattern_ops`），**不出现 `Seq Scan`** |
| 173 | 按 `parent_id` 取子代 | 走 `idx_requirement_parent` |
| 174 | 「我负责的 / 我提的」（降级路径） | 走 `idx_requirement_owner` / `idx_requirement_creator` |
| 175 | 到期提醒 | 走 `idx_requirement_due` |
| 176 | 评论 / 附件 / 变更记录按需求查 | 走各自的 `*_req` 索引 |
| 177 | **`EXPLAIN` 断言的边界** | 只断言**计划节点的类型与行数上限**，**不断言完整文本**（不同 PostgreSQL 小版本会变） |
| 178 | 租户隔离的查询计划 | `tenant_id` 条件**必须在**（断言 SQL 里含 `tenant_id = ?`，且计划里用到它） |
| 179 | `EXPLAIN` 用例的标签 | 标记为 `integration`（与其它集成测试一起进 CI）。**理由**：作为手工检查项会永远不被执行 |
| 180 | 大 `path` 前缀的代价 | 造 1000 个节点的树，查根的子树 → 断言行数在预期范围（防止「前缀匹配退化成全表」） |
| 181 | 部分唯一索引生效（模板） | `EXPLAIN` 或直接插入冲突 → 断言唯一约束生效 |
| 182 | 索引不被遗漏 | 断言 `pg_indexes` 里存在 `03-database-design.md` §6.1 列出的**全部 15 个索引**（含 2 个 `UNIQUE INDEX`）——**元数据断言，防止迁移脚本漏写** |

### 3.5 跨租户隔离（**安全关键**）

| # | 用例 | 断言 |
|---|---|---|
| 183 | 租户 A 查不到租户 B 的需求 | 列表为空；按 id 直接查 → **404**（不是 403） |
| 184 | 租户 A 不能改租户 B 的需求 | 404（**不是 403**——不泄露「存在」这一事实） |
| 185 | 租户 A 不能给租户 B 的需求加评论 | 404 |
| 186 | 租户 A 不能把需求移到租户 B 的需求下 | 404（**不是 409 跨项目**——先判可见性，再判层级。**顺序与 `05-permission-matrix.md` §6.2 一致**） |
| 187 | 编码序列跨租户独立 | 两租户各自的 `REQ-000001` 互不冲突 |
| 188 | 模板跨租户隔离 | 租户 A 看不到租户 B 的租户级模板 |
| 189 | **所有查询都带 `tenant_id`** | 静态断言：`requirement` 包的 Mapper XML / 注解里，**每一条 `SELECT` 都含 `tenant_id`**（白名单显式列出例外，**当前为空**） |
| 190 | 库层兜底 | 直接以另一个 `tenant_id` 插入 → 成功（库层没有租户级 RLS），但**应用层查不到**。**断言这一点并写进文档**——说明「租户隔离靠应用层 + 测试，不靠库层」 |

### 3.6 可见性委托（三分支）

| # | 用例 | 断言 |
|---|---|---|
| 191 | `unrestricted = true` | 返回本租户全部需求；**无 `degradations`** |
| 192 | 有可见项目集合（非空） | 只返回这些项目下的需求；分页 `total` 与 `items.size()` 一致（**若在 Java 里过滤，`total` 会是全量**） |
| 193 | 可见项目集合为**空** | 返回空列表；**无 `degradations`**（这不是降级，是「确实没有可见项目」）。**注意与用例 197 的区别** |
| 194 | `truncated = true` | 返回可见集合内的需求 + `degradations`（提示「可见项目过多，已截断」） |
| 195 | 项目内列表（`/projects/{pid}/requirements`） | **不调用可见性门面**（项目已确定可见）；**永不降级** |
| 196 | 项目内列表访问不可见项目 | 404（**在进入 M07 之前就被 M06 的守卫拦掉**） |
| 197 | **M06 不可用时的降级** | stub 门面抛异常 → 列表**只含「我提的 / 我负责的」** + `degradations`（**不是空列表，也不是全部**）。`05-permission-matrix.md` §12.1 #7 |
| 198 | M06 不可用时的**写操作** | 503（**不降级**）。`04-api-contract.md` §1.7.2 |
| 199 | M06 不可用时的详情接口 | 404（详情需要一个确定的 `project_id`，无法降级） |
| 200 | **`visible-project.limit` 的边界** | 可见项目数恰好等于 / 大于 / 小于阈值 → `truncated` 的取值正确 |

### 3.7 并发：同一需求的并发状态流转（乐观锁）

| # | 用例 | 断言 |
|---|---|---|
| 201 | 两个线程同时 `approve` 同一需求 | **一个成功，一个 409 `REQUIREMENT_CONCURRENT_MODIFICATION`** |
| 202 | 并发失败方的副作用 | ① 无变更记录；② 无审计；③ 无事件 |
| 203 | 并发下**只有一条**变更记录 | 断言 `requirement_change_log` 里 `STATUS` 记录数为 **1**（不是 2） |
| 204 | 读-改-写的典型竞态 | 两个线程分别改 `title` 与 `priority`（不同字段）→ **仍有一个失败**（乐观锁保护整行，不是字段级）。**断言这一点并写进文档**（用户会问「我改的字段不一样为什么冲突」） |
| 205 | 并发测试的写法 | **不用 `@Transactional`**（事务会让两个线程看不到彼此）；手工清理 + `@Timeout` |
| 206 | 乐观锁与 `version` 列 | 断言 `version` 每次成功更新 +1；失败时不变 |

### 3.8 编码序列的并发（`requirement_seq`）

| # | 用例 | 断言 |
|---|---|---|
| 207 | 10 个线程并发创建需求 | **10 个编码互不相同**，且序号连续（或按 `03-database-design.md` §4 定义的「不跳号」语义） |
| 208 | 并发下不产生重复编码 | 唯一约束 `uk_requirement_code` 未被触发（若被触发，说明 `ON CONFLICT DO UPDATE ... RETURNING` 写错了） |
| 209 | 序列行的锁竞争 | 断言**不出现死锁**（`requirement_seq` 是单行热点） |
| 210 | 事务回滚后的序列行为 | 回滚 → 下一个编码的取值符合 `03-database-design.md` §4 的定义（**不跳号** 或 **跳号**，必须与文档一致） |
| 211 | 序列行的初始化 | 首次创建时 `requirement_seq` 行不存在 → 断言 `INSERT ... ON CONFLICT` 的路径生效 |
| 212 | 跨租户并发 | 两租户并发创建 → 各自的序列独立递增 |

### 3.9 库层约束（安全兜底）

| # | 用例 | 断言 |
|---|---|---|
| 213 | `uk_requirement_code` | 重复编码 → 唯一约束冲突 |
| 214 | `(parent_id IS NULL) = (depth = 0)` | 违反 → CHECK 冲突 |
| 215 | `depth BETWEEN 0 AND 2` | 插 `depth = 3` → CHECK 冲突 |
| 216 | `requirement_type IN (...)` | 插非法类型 → CHECK 冲突 |
| 217 | `requirement_status IN (...)` | 插非法状态 → CHECK 冲突 |
| 218 | `status ≠ DRAFT ⟹ project_id IS NOT NULL` | 插 `SUBMITTED` 且 `project_id IS NULL` → CHECK 冲突 |
| 219 | `status = REJECTED ⟹ reject_reason IS NOT NULL` | 违反 → CHECK 冲突 |
| 220 | `status = CANCELLED ⟺ cancelled_at IS NOT NULL` | 双向都测 |
| 221 | `status = DONE ⟺ completed_at IS NOT NULL` | 双向都测 |
| 222 | `status ∈ {APPROVED, IN_PROGRESS, DONE} ⟹ approved_at IS NOT NULL` | 违反 → CHECK 冲突；**并断言反向不成立**（`approved_at` 非空但状态是 `REJECTED` 是允许的——驳回后重提的场景） |
| 223 | **`ON DELETE CASCADE`（模块内）** | 删需求 → 评论 / 附件 / 变更记录一并删除。**断言这一点，并写清「这是模块内唯一允许级联的地方」** |
| 224 | **不建跨模块外键** | 断言 `requirement` 表**没有**指向 `project.project` 的外键（跨模块不建外键是架构基线）。**这条要能被测试发现**——因为「顺手加个外键」看起来完全合理 |

### 3.10 API 层测试（MockMvc）

| # | 用例 | 断言 |
|---|---|---|
| 225 | 创建需求（最小请求体） | 201；响应含 `id` / `code` / `status = DRAFT` / `version = 0` |
| 226 | 创建需求（完整请求体） | 201；全部字段落库 |
| 227 | 创建需求（缺必填） | 400 + 字段级错误信息 |
| 228 | 创建需求（标题超长） | 400 |
| 229 | 需求池列表 | 200；**`PageResult` 的字段名是 `records`**（连同 `page` / `pageSize` / `total`）——见 `04-api-contract.md` §1.1 与 §14 的 D60（**2026-09-26 更正**：原写「字段名是 `items`」是错的，把应用层内部类型 `PageSlice` 当成了线上形状） |
| 230 | 分页参数边界 | `page = 0` / `pageSize = 0` / `pageSize = 1000` → 按契约处理（不是 500） |
| 231 | 详情响应字段 | 含 `allowedActions` / `myRole` / `asGovernor` / `version` / `canReview`（**D99 要求补的字段**） |
| 232 | **`allowedActions` 与后端判定一致** | 对同一需求、不同身份，断言 `allowedActions` 与「实际调用各端点是否 200」**完全一致**。**这条防止「前端显示可点，点了 403」** |
| 233 | `canReview` 的正确性 | 创建者自己 → `false`；其他人 → `true`；治理者对自己提的 → `false` |
| 234 | 更新需求（乐观锁） | 带正确 `version` → 200；带过期 `version` → 409 |
| 235 | 移动需求（高危） | 200；响应含 `affectedDescendants` |
| 236 | **不提供删除接口** | `DELETE /requirements/{id}` → 405（**不是 404**，也不是 200）。`04-api-contract.md` §3.6 |
| 237 | 9 个状态流转端点 | 逐个断言「一个动作一个端点」（不是 `PATCH /status` 的通用端点） |
| 238 | 评论 / 附件 / 变更记录的子资源 | 各自的 201/200/404 |
| 239 | 自定义字段的整体替换 | `PUT` 语义（不是 `PATCH`）；响应回显替换后的完整集合 |
| 240 | 模板的 CRUD | 201/200/204；两个部分唯一索引的冲突 → 409 |
| 241 | 响应包裹 | 每个响应都是 `Result<T>` 形状（`code` / `message` / `data` / `traceId` / `degradations`） |
| 242 | `degradations` 的位置 | **在响应级，不在分页级**（`04-api-contract.md` §1.1） |
| 243 | 错误响应 | `code` / `message` / `traceId` 齐备；**`data` 为 `null`**（~~需查证：`Result.failure` 是否支持 `data`，见 §10 Q1~~ **✅ 已查证（2026-09-21）：`Result.failure` 的第 3 个构造参数硬编码 `null`（`Result.java:133-137`）→ 本断言当前成立，可转为正式断言**。但注意：`04-api-contract.md` D68 原计划「错误响应带 `data`」**无法实现**，若改为「独立读接口」方案则本用例需同步改写，见 `10-open-questions.md` §6 E4） |
| 244 | 项目内需求接口的路径守卫 | `GET /projects/12/requirements` **读放行**；禁用 `project` 模块 → 该路径的**写方法** 503（**由 project 的守卫拒绝**，`05-permission-matrix.md` §12.1 #22） |
| 245 | 项目内接口的模块守卫归属 | 断言 `/api/v1/requirements/**` 由 `requirement` 的守卫管；`/api/v1/projects/{pid}/requirements/**` **同时**经过 `project` 与 `requirement` 的守卫 |
| 246 | 路由注册 | 断言全部端点已注册（沿用 M06 的 `RouteRegistrationTest` 形态） |

### 3.11 降级矩阵（**逐依赖逐接口**）

| # | 用例 | 依赖不可用 | 断言 |
|---|---|---|---|
| 247 | M02（员工姓名）不可用 | 详情 / 列表 | `ownerName` 为 `#88` 形态 + `degradations` |
| 248 | M04（自定义字段）不可用 | 详情**读** | `customFields` 为 `null`/`[]` + `degradations` |
| 249 | M04（字典）不可用 | 列表**读** | `priorityLabel` 为 `null` + `degradations` |
| 250 | M04 不可用 | **写**（含自定义字段 / 优先级） | **503，不降级** |
| 251 | M06（可见性）不可用 | 需求池**读** | 「我相关的」+ `degradations` |
| 252 | M06 不可用 | **写** | **503** |
| 253 | **M03 不可用** | 任何接口 | **不降级**——权限判定失败即 403/503。**这是唯一一个没有降级的依赖**（`04-api-contract.md` §1.7.1） |
| 254 | 多个依赖同时不可用 | 列表 | `degradations` 含**多条**（不是只有第一条） |
| 255 | 降级字段的前端显示 | — | 见 §7.1（前端测试） |
| 256 | 降级**不改变 HTTP 状态码** | 读接口降级 | 仍返回 200（不是 206/503） |
| 257 | **降级的方向** | M06 不可用 | 断言结果是「我相关的」而**不是**「全部」（越权）也**不是**「空」（像丢数据） |
| 258 | 模块禁用 vs 依赖不可用 | 两者对比 | 模块禁用 → 写 503 `MODULE_DISABLED`、读放行；依赖不可用 → 读降级、写 503 `*_DEPENDENCY_UNAVAILABLE`。**两种 503 的 `code` 不同** |

### 3.12 评论 / 附件 / 变更记录

| # | 用例 | 断言 |
|---|---|---|
| 259 | 添加评论 | 201；`parent_comment_id` 为 `null` |
| 260 | 回复评论 | 201；`parent_comment_id` 指向根评论 |
| 261 | **回复的回复被规范到同一根** | 对一条回复再回复 → 断言 `parent_comment_id` **仍是根评论的 id**（不是回复的 id）。`02-domain-model.md` §4.3 |
| 262 | 评论列表的分组顺序 | 根评论按时间正序；回复挂在根下 |
| 263 | 删除评论（软删除） | `deleted_at` 被写；**列表里不出现**；**变更记录里仍能查到「曾评论过」** |
| 264 | 删除他人评论 | 需要 `requirement:comment:delete`；无权限 → 403 |
| 265 | 登记附件 | 201；`storage_key` 落库；**`pending` 索引场景**（`03-database-design.md` 的 `idx_requirement_attachment_pending`） |
| 266 | 附件的状态机 | 上传中 → 已就绪 → 删除；非法迁移被拒 |
| 267 | 附件的 `storage_key` 拒绝 URL | 传 `https://...` → 400 |
| 268 | 变更记录的分页 | 200；按时间**倒序**（最新的在前） |
| 269 | 变更记录的可见性 | 不可见的需求 → 变更记录也 404（`01-module-design.md` §4.6.1） |
| 270 | 变更记录与审计是两套数据 | 一次更新 → 断言**变更记录有 1 条 + 审计有 1 条**（不是「只写一处」） |

---

## 4. 架构测试

### 4.1 模块边界（`RequirementArchitectureTest`，与 `OrganizationArchitectureTest` 同构）

> ⚠️ **2026-10-27 核实**：本类**长期不存在**（`ModuleArchitectureTest` 只有 5 条**全平台通用**规则，
> 不含本模块的分层纪律与跨模块禁令）⇒ **已补上** `RequirementArchitectureTest`，
> **10 条全绿**、**红验证已做**。下方清单即其规则来源。

| # | 规则 | 断言 |
|---|---|---|
| 271 | 其它模块只能依赖 `requirement.api` 与 `requirement.domain.event` | `noClasses().that().resideInAPackage("com.nexora..").and().resideOutsideOfPackage("com.nexora.requirement..").should().dependOnClassesThat(requirement 内部实现)` |
| 272 | 领域层不得依赖框架 | `requirement.domain..` 不得依赖 Spring / MyBatis |
| 273 | `api` 包不得依赖领域实体 | 只能暴露快照（`RequirementSnapshot` 等） |
| 274 | 领域层不得依赖适配层 | 依赖倒置 |
| 275 | 控制器不得触达持久化层 | 不得依赖 Entity / Mapper |
| 276 | 持久化层不得依赖 Web 层 | — |
| 277 | **M07 不得依赖 M02 的内部实现** | 只能依赖 `organization.api` 与 `organization.domain.event` |
| 278 | **M07 不得依赖 M03 的内部实现** | 只能依赖 `iam.api` 与 `core.security`（`PermissionChecker` 端口）。**特别断言不得依赖 `iam.infrastructure`**（`IamPermissionCatalog` 在 `infrastructure` 包内，**M07 绝不能引用它**——它是 M03 的内部实现） |
| 279 | **M07 不得依赖 M04 的内部实现** | 只能依赖 `system.api`（`CustomFieldFacade` / `CustomFieldWriteFacade`） |
| 280 | **M07 不得依赖 M05** | 审计走端口（`AuditEventPublisher`），不需要认识 M05 |
| 281 | **M07 不得依赖 M08 / M09** | 依赖方向禁止（`01-module-design.md` §1） |
| 282 | **M07 只能依赖 `project.api`** | 不得依赖 `com.nexora.project.domain` / `application` / `adapter`。**这是 M07 与 M06 之间唯一的通道** |
| 283 | `requirement.domain.event` 的 `package-info` 有 `@NamedInterface("events")` | 静态断言（读注解） |
| 284 | `requirement.api` 的 `package-info` 有 `@NamedInterface("api")` | 同上 |
| 285 | `ApplicationModules.verify()` 通过 | 由 M00 的 `NexoraModulithTest` 覆盖（`com.nexora.requirement..` 已在 `ModuleArchitectureTest` 的平台核心反向依赖清单里） |
| 286 | 循环依赖 | `ModuleArchitectureTest.模块之间不得存在循环依赖`（M00 已有）会覆盖 |

### 4.2 注解完整性（**沿用 M06 的防线，对应 `05-permission-matrix.md` §12.1 的用例 1/2**）

| # | 规则 | 断言 | 来源 |
|---|---|---|---|
| 287 | **每个控制器方法都有 `@RequiresPermission`** | 遍历 `com.nexora.requirement.adapter.input.web` 下所有 `@RestController` 的 `@RequestMapping` 方法，断言方法或类上有该注解。**白名单显式列出「确实不需要」的方法——当前为空** | `05-permission-matrix.md` §12.1 #1 |
| 288 | **注解与文档一致** | 硬编码「方法签名 → 权限点」的期望表（`05-permission-matrix.md` §5.2 的 **31 行**），逐条比对。不一致就红 | §12.1 #2 |

```text
漏写 @RequiresPermission 的后果：
  接口无保护 → 任何登录用户可访问 → **静默越权**
  不报错、不告警、无日志
```

> **白名单为空**这个事实本身就是断言：它表达「M07 没有任何不需要权限的接口」。
> 若将来要加公开接口，必须**显式修改白名单**，而修改白名单会在 code review 中被看见。
>
> **用例 288 的期望表就是 `05-permission-matrix.md` §5.2 的机器可读版本**。
> 两份表并存是刻意的：文档给人看（含理由），测试给 CI 看（只有事实）。
> **不一致时必须改代码或改文档，而不允许改测试**——这条要写进测试类的 Javadoc。

### 4.3 **M07 不解析 `DataScopeSnapshot`**（本模块最重要的架构约束）

| # | 规则 | 断言 | 来源 |
|---|---|---|---|
| 289 | M07 不得引用 `com.nexora.iam.api.DataScopeSnapshot` | `noClasses().that().resideInAPackage("com.nexora.requirement..").should().dependOnClassesThat().haveFullyQualifiedName("com.nexora.iam.api.DataScopeSnapshot")` | `05-permission-matrix.md` §12.1 #20 |
| 290 | M07 不得引用 `DataScopeResolver` | 同上（连 M03 的解析器也不能碰） | 同上 |
| 291 | M07 不得定义「可见性解析」类 | 断言 `com.nexora.requirement..` 下**不存在**类名匹配 `.*Visibility.*Resolver` / `.*DataScope.*` 的类型 | `01-module-design.md` D2（「同一规则只能有一个可信实现」） |
| 292 | M07 必须通过 `ProjectVisibilityFacade` 取可见项目 | 断言 `requirement.application..` 依赖 `com.nexora.project.api.ProjectVisibilityFacade`（**正向断言**，不只是「禁止依赖别的」） | `01-module-design.md` D2 |

> **用例 291 是「禁止重复实现」的可执行化**：
> 只写「不得引用 `DataScopeSnapshot`」是不够的——有人可以自己写一个
> 「从 `IamQueryFacade` 拿角色、再自己推可见性」的类，**绕过了 289 却重复了实现**。
> 291 把「不得有第二份可见性实现」变成了一条**类名层面的断言**。

### 4.4 不发 `PermissionDeniedEvent`

| # | 规则 | 断言 | 来源 |
|---|---|---|---|
| 293 | M07 不得引用 `com.nexora.iam.domain.event.PermissionDeniedEvent` | `noClasses().that().resideInAPackage("com.nexora.requirement..").should().dependOnClassesThat().haveFullyQualifiedName(...)` | `05-permission-matrix.md` §12.1 #19 |

**理由**：拒绝的审计埋点只有一处（`PermissionCheckerImpl.require`）。
M07 若发该事件，会造成同一拒绝落两条审计（`05-permission-matrix.md` §10.2）。

### 4.5 订阅方相关（M07 订阅 0 个）

| # | 规则 | 断言 |
|---|---|---|
| 294 | **M07 不存在事件订阅包** | 断言 `com.nexora.requirement.adapter.input.event` 包**不存在**（或为空）。`06-event-contract.md` §4：M07 订阅 0 个事件——**「不订阅」这件事本身要被测试锁住**，否则将来有人加订阅时不会有人问「为什么之前不订阅」 |
| 295 | M07 不得引用 M05 的审计订阅相关类型 | 断言不依赖 `com.nexora.audit.domain.event..` |
| 296 | 事件载荷只含基础类型与快照 | 断言 `requirement.domain.event..` 下的 record 组件类型不含领域实体（沿用 `06-event-contract.md` §3.2 的四条禁令） |

### 4.6 审计走端口（不依赖 M05）

| # | 规则 | 断言 |
|---|---|---|
| 297 | M07 通过 `AuditEventPublisher` 端口写审计 | 断言 `requirement.application..` 依赖 `com.nexora.core..AuditEventPublisher`，**不依赖** `com.nexora.audit..` |
| 298 | 审计调用点数量与文档一致 | 断言 `CommandSupport.audit(` 的调用点数量 == `01-module-design.md` §10 的 **19** 个动作（元数据断言，防止漏写审计）。**注意动作数 ≠ 接口数**（19 动作 / 31 接口，见 §10 的说明） |
| 299 | 高危动作带 `highRisk = true` | 断言 `requirement.move` / `requirement.approve` / `requirement.cancel` / `requirement.approve-as-governor` 四个动作的 `audit` 调用第 5 个参数为 `true` |

---

## 5. E2E 测试

### 5.1 M07 在 §49 的 E2E 链中的位置

§49 的核心流程是：

```text
登录 → 创建企业 → 创建项目 → **创建需求** → 创建任务 → 创建测试用例
→ 添加服务器 → 发现资源 → 创建 Pipeline → 构建 → 发布 → 查看日志 → 查看监控
```

**M07 负责第 4 步**（`创建需求`）。它在链中的位置决定了 M07 的 E2E **不能独立存在**：
它需要 M01（企业）、M02（组织人员）、M03（登录）、M06（项目）都已交付。

### 5.2 明确不做的 E2E（**这是本阶段的一处收缩，必须写清**）

| 事实（已核对） | 结论 |
|---|---|
| `frontend/package.json` **无 Playwright / Cypress**，只有 `vitest` | **项目当前没有 E2E 框架** |
| `.github/workflows/ci.yml` 的 `e2e-smoke` job 是**占位**：`if: github.event_name == 'workflow_dispatch'`，**不在 `needs` 链上**，内容只有 `echo` | §50 的门禁链**当前缺最后一环** |

**因此本稿的选择**（决策见 §9）：

| 方案 | 内容 | 本稿 |
|---|---|---|
| A | **本阶段不做 E2E**，M07 的 E2E 用例**登记在案**（本节的 3 条），待平台引入 Playwright 后实现 | ✅ |
| B | M07 自己引入 Playwright | ❌（为**一个模块**引入 E2E 框架，会让其它模块要么跟着引入、要么各自一套） |
| C | 用 Vitest 写「伪 E2E」（`jsdom` 里跑路由 + 打桩 API） | ⚠️ 部分采纳：见 §7.1（前端测试范围），但**不称为 E2E** |

**登记在案的 3 条 E2E 用例**（实现时直接取用）：

| # | 用例 | 覆盖 |
|---|---|---|
| E1 | 登录 → 建企业 → 建项目 → **创建需求 → 提交 → 批准** → 断言状态为 `APPROVED` | 主流程（§49 的第 4 步） |
| E2 | 用 `TENANT_MEMBER` 登录 → 需求池只读 → 「创建需求」按钮不可用且**提示可读** | 只读旅程（`05-permission-matrix.md` §12.2 #1） |
| E3 | 用 `TENANT_ADMIN` 批准**自己提的**需求 → 失败且提示说清「不能评审自己创建的需求」 | **M07 独有的验收点**，也是最容易被误认为 Bug 的一处 |

> **E3 的价值最高**：它是唯一一条「**期望失败**」的 E2E——
> 四眼原则的提示文案错了不会让测试红（因为测试期望就是失败），
> 但用户会以为系统坏了。因此 E3 的断言必须包含**提示文案的关键词**。

### 5.3 前端降级通道（用例 300–309，2026-10-31 补）

**为什么单开一节**：`describeDegradations` 与 `RequirementDegradationNotice`
在 2026-10-31 之前**一条测试都没有**。没有测试的代价是具体的：
函数只认 2 个 `impact`，而适配器实发 8 个，其余 6 个全部落到兜底分支，
把 `PROJECT_READ_FAILED` 这样的内部标识直接显示给用户 —— **不报错、不崩溃，
所以没人发现**。

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 300 | `undefined` / `[]` → `null` | — | `requirement-format.test.ts` |
| 301–308 | **8 个 `impact` 各有专属文案** | `it.each` 逐条断言关键词 | 同上 |
| 309 | **8 条互不相同** | `new Set(texts).size === 8` | 同上 |
| 310 | **★ 8 条都不是兜底** | 没有一条含「影响标识」 | 同上 |
| 311 | 同一 `dependency + impact` 只出一句 | 关键词只出现 1 次 | 同上 |
| 312 | 去重键是 `dependency\|impact` 而不是单独的 `impact` | 同 impact 不同 dependency → 2 句 | 同上 |
| 313 | 不认识的 `impact` 保留原始标识 | 含 `SOMETHING_NEW` 与「影响标识」 | 同上 |
| 314 | `hint` 非空附在句末、空串不渲染空括号 | — | 同上 |
| 315 | 多条降级按顺序拼接 | — | 同上 |
| 316 | 详情页：无降级时 0 条 `alert` | — | `RequirementDetailPage.test.tsx` |
| 317 | 详情页：`VISIBLE_SCOPE_UNAVAILABLE` → 1 条提示，详情仍渲染 | — | 同上 |
| 318 | 详情页：`EMPLOYEE_READ_FAILED` → 中性提示且点明「姓名」 | — | 同上 |

**变异验证（8 次，8 红）**：

| 变异 | 结果 |
|---|---|
| M1 删掉 `PROJECT_READ_FAILED` 分支 | 3 红 |
| M2 删掉 `EMPLOYEE_READ_FAILED` 分支 | 4 红 |
| M3 把 `EMPLOYEE_READ_FAILED` 的分支接到 `PRIORITY_LABEL_READ_FAILED` 上（错位） | 5 红 |
| M4 丢掉 `hint` | 1 红 |
| M5 去掉去重 | 1 红 |
| M6 详情页不渲染提示条 | 2 红 |
| M7 详情页把信封当载荷用 | 3 红 |
| M8 详情页传 `undefined` 而不传 `degradations` | 2 红 |

> **★ 三个必须记住的点**
>
> **① 「文案互不相同」不够，还要「都不是兜底」。** 兜底文案里带 `dependency` 名，
> 多条兜底彼此也不相同；只比 `new Set(texts).size` 会假绿。
> 必须同时断言 `texts.filter(t => t.includes("影响标识"))` 为空。
> 这一条是本轮唯一能证明「6 个 impact 真的被接住了」的断言。
>
> **② 页面用例的 `can` 桩不能写成 `() => false`。** 详情页在缺权限时会额外渲染
> 「你没有查看需求的权限」的 `Alert`，于是所有条数断言 off-by-one，
> 报错指向 `length` 而不是缺接线（M08 第一百五十轮踩过）。
>
> **③ 「端点数 ≠ 缺口数」。** M07 有 18 个端点带 `degradations`、前端只有 5 个
> `getEnvelope`，相减得到 13 个「缺口」——**核对后一个都不缺**：
> 12 个是详情页的子资源或流转（降级同源），1 个前端根本没调用。
> 判据是「这个端点的降级会不会带来页面上**还没有**的信息」，
> 不是「两个数字是否相等」（M09 第一百四十九轮用比大小报出过 25 处假 GAP）。

### 5.4 「可见项目被截断」在需求池里从未上报（用例 319–322，2026-10-31 第一百五十三轮）

> **为什么 5.3 抓不到它**：5.3 全部是**前端**用例，喂的是**手写的** `degradations`。
> 「后端从不发这一条」在前端用例里永远看不出来 —— 而那正是本轮的缺陷：
> `truncatedDegradation()` 在本模块**只有一个调用点**（`treeDegradations`，
> 条件是**需求树节点数超限**），需求池列表的截断**静默**。

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 319 | **截断必须产生降级** | `truncated=true` → `guard.listVisibility().truncated()` 为真 **且** `guard.degradations()` 含 `VISIBLE_SCOPE_TRUNCATED` | `RequirementTruncatedScopeDegradationTest` |
| 320 | **反向对照** | `truncated=false` 与 `VisibleProjects.all()` 两种情形下都**不含**它 | 同上 |
| 321 | **项目内路径不得出现** | `guard.visibility()`（`projectRequirements` 与详情走这条）在 `truncated=true` 时**不**记录 —— 契约明确「项目内列表不受 `visible-project.limit` 影响」 | 同上 |
| 322 | **清单守卫**（跨前后端） | 后端 **9** 个 `impact` ↔ 前端 `DEGRADATION_IMPACTS` 双向 + 条数快照（8→9 见 §5.5） | `frontend/src/guard/degradation-impact-parity.test.ts` |

**变异验证（1 次，1 红）**：去掉 `RequirementAccessGuard#listVisibility()` 里的
`DegradationCollector.record(...)` → 319 **恰好 1 项红**（320/321 本就断言「不出现」）。

> **★ 坑：必须有请求上下文。** 降级记录走 `DegradationCollector`（请求级属性），
> 非 HTTP 线程里 `record` 是空操作 ⇒ 不挂 `ServletRequestAttributes` 的话，
> 这个测试**怎么改都不红**（假绿）。
>
> **★ 判据：零调用方的方法，其单元测试全绿不能说明任何事。**
> `truncatedDegradation()` 一直是对的、也一直被测试覆盖（如果有的话），
> 但它**没人调用**——只有从 `listVisibility()` 走一遍再看 `degradations()`
> 里有没有它，才证明这条链是通的。

---

### 5.5 两处「截断」共用一个 `impact`（用例 323–326，2026-11-01，O-67）

> **§5.4 修完之后仍然有第二个病**：`truncatedDegradation()` 有两个调用点，
> 一个说「可见项目过多」，一个说「树节点数超限」。两者**共用**
> `VISIBLE_SCOPE_TRUNCATED` ⇒ 需求树页面显示「你可见的项目过多」（没发生的事），
> 而给出的下一步动作「按项目筛选」在该页面**没有指涉对象**（本页已在一个项目内）。

| # | 用例 | 断言 | 落点 |
|---|---|---|---|
| 323 | **树截断发自己的 `impact`** | `treeDegradations(truncated=true)` → 恰好 1 条，`impact = TREE_TRUNCATED`，`dependency = requirement`，`hint` 含「逐层展开」且**不含**「按项目筛选」 | `RequirementTreeTruncationDegradationTest` |
| 324 | **★ 成对：两个 `impact` 必须不同** | `treeDegradations(...).impact != projectAdapter.truncatedDegradation().impact`，且后者 `== VISIBLE_SCOPE_TRUNCATED` | 同上 |
| 325 | **反向对照** | `truncated=false` 与 `tree == null` 都返回空列表 | 同上 |
| 326 | **前端文案不得互串** | `TREE_TRUNCATED` 的句子含「只返回顶层」「逐层展开」且**不含**「可见的项目过多」；`VISIBLE_SCOPE_TRUNCATED` 反之 | `requirement-format.test.ts` |

**变异验证（2 次，成对）**：

| 变异 | 期望 |
|---|---|
| `treeDegradations` 改回 `projectAdapter.truncatedDegradation()` | 323 / 324 **红**（324 是那条成对断言，专门防「两个常量恰好同值」的假绿） |
| 前端 `TREE_TRUNCATED` 分支删掉（落回兜底） | 326 **红**（兜底文案含「影响标识」，且不含「只返回顶层」） |

> **★ 为什么 324 不能省**：只断言「树发 `TREE_TRUNCATED`」时，如果哪天有人把
> `IMPACT_TREE_TRUNCATED` 的值也写成 `"VISIBLE_SCOPE_TRUNCATED"`，
> 323 会红但**判据仍指向错误方向**（看起来像常量没生效）。成对断言把
> 「两者必须不同」这件事本身钉住。
>
> **★ 顺带删掉的死依赖**：`RequirementHierarchyQueryService` 原先注入
> `ProjectFacadeAdapter` 只为发这条降级。拆开后它**零使用** ⇒ 连字段带构造参数
> 一起删（否则就是一个「注入了但没人用」的死依赖，正是 O-37 那类形态）。

---

## 6. 覆盖率与质量门禁（§50）

| 项 | 要求 | 说明 |
|---|---|---|
| **领域层（`domain`）行覆盖** | **≥ 90%** | 领域层是纯逻辑，可测且必须测 |
| **应用层（`application`）行覆盖** | ≥ 80% | 含编排与事务边界 |
| **适配层（`adapter`）行覆盖** | ≥ 70% | 含 DTO 映射等样板代码 |
| **整体行覆盖** | ≥ 80% | — |
| 架构测试（用例 271–299） | **100% 通过** | 任何一条失败禁止合并（§50） |
| 注解完整性（用例 287） | **100% 通过** | 同上 |
| 单元测试 | 全部通过 | — |
| 集成测试 | 全部通过 | — |
| **Checkstyle / Spotless** | 通过 | 沿用 M00–M06 的配置 |
| E2E Smoke | **本阶段不适用**（§5.2） | — |

**决策 D136（覆盖率门禁的数值）**：`domain ≥ 90%` 是**建议值**。

> **必须写明的事实（已核对）**：项目**未配置任何覆盖率门禁**——
> `backend/pom.xml` 里**没有 JaCoCo 插件**（`grep jacoco` 无结果），
> `frontend/package.json` 里**没有 coverage 脚本或阈值**（`grep coverage` 无结果）。
> 因此**不存在「现有配置」可沿用**（M06 的 `09-test-plan.md` §6 已查证同一事实）。
> **M07 不引入 JaCoCo**——若引入，建议作为**平台级基建**统一引入（否则 M07 一套、其它模块一套）。
> 本文档的数值在门禁落地前是**人工审查的参考**，不是 CI 断言。

---

## 7. 明确不测试的内容

| 不测试 | 理由 |
|---|---|
| M04 的自定义字段**定义管理**（增删改） | 属 M04，M07 只消费 |
| M03 的权限判定逻辑（`EffectivePermissionResolver`） | 属 M03。M07 只测「M07 的接口在给定权限集合下的行为」 |
| M06 的可见性解析（`ProjectVisibilityResolver`） | 属 M06。**M07 的测试里 `ProjectVisibilityFacade` 是 stub**（§3.1） |
| M02 的部门树维护 | 属 M02 |
| Spring 框架 / MyBatis-Flex 的行为 | 不是本项目的代码 |
| **前端组件的视觉细节**（颜色、间距） | §7 已规定基线。**但组件的「逻辑」要测**（§7.1） |
| **`path` 的生成算法本身** | 它由 M07 生成（不是消费别人的），因此**要测**——见用例 165/166。**这与 M06 相反**（M06 消费 M02 的 `department_path`，所以不测生成） |
| `EXPLAIN` 的具体计划文本 | 只断言**计划节点的类型与行数上限**（用例 177） |
| 乐观锁的**性能**（冲突率） | 需要真实并发压测环境，本阶段不具备 |

### 7.1 前端测试的范围（**沿用 M06 的 D141，M07 不重新决策**）

| 测 | 不测 |
|---|---|
| `REQUIREMENT_PERMISSIONS` 的常量值与后端一致 | 视觉快照（visual regression） |
| `PROJECT_ROLE_LEVELS` / `roleAtLeast` 与后端同序（**D102 上提后从 `@/app/permissions` 导入**） | 组件样式的具体 CSS |
| `RequirementActionBar` 的**动作显隐逻辑**（`allowedActions` → 按钮） | 第三方组件（shadcn/ui）的行为 |
| **`allowedActions` 的完整覆盖**：对后端返回的每种 `allowedActions` 组合，断言渲染出的按钮集合 | 网络层的重试策略 |
| 状态 → 中文文案 / 颜色 / 徽标的映射（8 个状态全覆盖） | 路由跳转的动画 |
| 降级响应的渲染（`degradations` → 文案映射） | — |
| 错误码 → 文案的映射（§6.2 的五个特有错误态） | — |
| **树视图的展开/折叠与节点计数**（纯逻辑） | 树视图的拖拽（D100：**不支持拖拽**） |
| Markdown 渲染的**转义**（D108：不做 HTML 注入） | Markdown 的排版效果 |
| 筛选状态与 URL 的同步（D105：`useSearchParams`） | — |

**理由**：前端的**安全边界是后端**（前端守卫只是体验）。
因此前端测试的重点是「**显示逻辑与后端契约一致**」，而不是「像素正确」。

> **M07 前端测试比 M06 多的一条**：**`allowedActions` 的完整覆盖**。
> 原因：M07 有 9 个状态流转动作，而「当前状态 + 当前身份 → 能做什么」
> 是**后端算出来的**（`allowedActions`）。若前端自己再算一遍，就会出现**两份判定逻辑**——
> 这正是「同一规则只能有一个可信实现」要禁止的。前端测试要断言的是
> 「**前端不自己判定，只渲染 `allowedActions`**」。

---

## 8. 需要一并补的其它模块测试（**跨模块遗漏**）

M07 的交付会暴露其它模块的测试缺口。**这些不是 M07 的测试，但必须与 M07 一起做**——
否则 M07 的 CI 会红，而红灯的原因在别的模块。

| # | 模块 | 需要补的测试 | 为什么 M07 会暴露它 |
|---|---|---|---|
| 1 | **M03** | `IamPermissionCatalogTest` 需要新增三条断言：① `TENANT_MEMBER` 持有 `requirement:view`；② `TENANT_ADMIN` 持有全部 15 个 `requirement:*`；③ **企业级角色（`ORG_*`）不持有任何 `requirement:*`** | 现有测试只断言 `noneMatch(code -> code.startsWith("system:"))`，**不检查 `requirement:`** → `05-permission-matrix.md` §4.4 的约束**没有测试保护** |
| 2 | **M03** | `IamPermissionCatalog` 的**前缀匹配机制**测试：`TENANT_COMMON_CROSS` 加 `"requirement:"` 后，新加一个 `requirement:foo` 是否自动被 `TENANT_ADMIN` 持有 | `05-permission-matrix.md` §8.2 的三处改动依赖这个机制。**若机制不是前缀匹配，改动会静默失效** |
| 3 | **M03** | `IamPermissionCatalog` 的 `crossModulePrefixes` 与 `ORG_*` 的**互斥性**测试 | §8.3 明确 `ORG_*` **不补** `requirement:`。若有人补了，**没有任何测试会红**——而这正是 §4.4 描述的「无效授予」 |
| 4 | **M06** | **`ProjectVisibilityFacade` 的测试**（新增门面） | M07 的用例 191–200 全部依赖它。M06 未提供则 M07 的 CI 红。**这是 M07 对 M06 的唯一硬依赖** |
| 5 | **M06** | `ProjectVisibilityFacade` 的 `truncated` 语义测试 | M07 的用例 194/200 依赖「截断时 `truncated = true`」的确切语义 |
| 6 | **M06** | **项目内路由的注册测试**（D103 的落地方案） | `07-ui-pages.md` D103 是**阻塞项**：M06 的 `routes.tsx` 子路由硬编码。若引入「路由贡献」机制，需要一条测试断言「贡献的路由确实被注册」 |
| 7 | **M04** | `CustomFieldWriteFacade.replaceValues` 的**整体替换语义**测试 | M07 的用例 95/96 依赖它。**M06 当时要求 M04 新增该 Facade，现在它已交付**——但「整体替换」这个语义**是否有测试锁住**需确认 |
| 8 | **M04** | `MenuCatalogContributor` 收集逻辑的测试 | M07 的侧栏项通过贡献机制注册。若收集逻辑未实现，M07 的菜单不出现且**不报错** |
| 9 | **M02** | `OrganizationQueryFacade.findEmployee` 在**员工已离职**时的返回 | M07 的用例 35/38（四眼原则的例外通道）依赖「能否拿到离职状态」。若 M02 不返回该信息，**例外通道无法实现** |
| 10 | **M05** | 一条「M05 不订阅业务事件」的回归测试 | M05 的 `06-event-contract.md` §6.2 要求修正 M02/M03/M04 的文档。**文档改不了，但可以加一条测试** |

> **第 1 与第 3 条是最高优先级的**：M07 的 `requirement:*` 权限点一旦注册，
> 「企业级角色不持有 `requirement:*`」这条约束若没有测试，
> 就会在某人「顺手给 `ORG_ADMIN` 加上 `requirement:view`」时被打破——
> 而那个改动**看起来完全合理**（「企业管理员应该能看本企业需求」），
> 实际是**无效授予**（`05-permission-matrix.md` §4.4：企业上下文在需求接口上恒为 0）。

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| **D123** | 状态机测试的写法 | **参数化测试穷举「8 状态 × 8 状态」的组合**（11 条合法 + 45 条非法） | 只测 11 条合法边（非法组合的错误码不会被锁住） |
| **D124** | 是否测「非法边不产生副作用」（用例 23/131–136） | **测**，且**独立成一节**（§2.9） | 不测（顺序错了以后业务测试全绿，**这正是 M05 的坑**） |
| **D125** | 「先校验后副作用」的验证方式 | **领域层单测断言「失败后聚合未变 + 无事件 + 无变更集」** + 集成测试断言「失败后库未变 + 无审计」 | 只在 code review 里要求（**靠约定保证顺序不可靠**） |
| **D126** | 层级环检测的用例集 | **6 条最小完备集**（真祖先 / 编号相邻 / 自己 / 反向 / 兄弟 / `/1/5/` vs `/1/50/`） | 只测「能检测到环」（编号相邻的误判完全测不出来） |
| **D127** | 是否测「移动的原子性」（用例 157） | **测**（注入异常，断言整棵树回到移动前） | 不测（批量前缀替换失败会留下**半更新的子树**，这是最难排查的一类数据损坏） |
| **D128** | `EXPLAIN` 断言是否进 CI | **进**（用例 169–182 标记为 `integration`） | 不进（作为手工检查项——但手工检查会永远不被执行） |
| **D129** | 索引元数据断言（用例 182） | **做**（断言 `pg_indexes` 里存在 `03-database-design.md` 列出的全部 **15 个** `CREATE INDEX` 语句对应的索引，含 2 个 `UNIQUE INDEX`） | 不做（迁移脚本漏写索引不会被发现，而漏索引**不报错**——`03-database-design.md` §7.1 的 `idx_requirement_tenant_status` 就是这样在评审阶段才被发现的） |
| **D130** | 是否测「不建跨模块外键」（用例 224） | **测**（断言 `requirement` 表无指向 `project.project` 的外键） | 不测（「顺手加个外键」看起来完全合理，且加了以后**功能测试全绿**） |
| **D131** | 可见性的测试方式 | **stub `ProjectVisibilityFacade`**（M07 不实现可见性）+ **3 条手工验证**（`05-permission-matrix.md` §12.2 #6/#7/#8） | 在 M07 的集成测试里造真实部门树（会让 M07 的测试依赖 M02 的完整能力，且**重复 M06 的测试**） |
| **D132** | 编码序列并发测试的强度 | **10 线程并发 + 断言编码不重号 + 断言不死锁** | 只测单线程递增（`requirement_seq` 是**唯一一个单行热点**，不测并发等于不测） |
| **D133** | 乐观锁并发测试的写法 | **不用 `@Transactional`**（否则两个线程看不到彼此）+ 手工清理 + `@Timeout` | 用 `@Transactional`（**测不出并发**——这是最容易写错的地方） |
| **D134** | 前端测试的范围 | **只测逻辑**（权限常量、角色比较、`allowedActions` 渲染、状态文案、降级渲染、错误码映射、URL 同步），不测视觉 | 视觉快照测试（收益低、维护成本高） |
| **D135** | **E2E 的范围** | **本阶段不做**（项目无 E2E 框架，CI 的 `e2e-smoke` 是占位）；**3 条用例登记在案**（E1–E3） | 为 M07 引入 Playwright（会让其它模块要么跟着引入、要么各自一套）／用 Vitest 写「伪 E2E」（可以，但**不称为 E2E**） |
| **D136** | 覆盖率门禁 | **沿用 M06 的 D143**（`domain ≥ 90%` 为**建议值**）；**M07 不引入 JaCoCo** | 为 M07 单独引入（会让 M07 一套、其它模块一套） |
| **D137** | 是否测「降级的方向」（用例 257） | **测**（断言是「我相关的」而不是「全部」/「空」） | 不测（降级路径是生产才走的，但它恰恰是「不报错」的路径） |
| **D138** | 是否测治理者告警（用例 110） | **测**（断言 `WARN` 日志） | 不测（告警会静默失效，而治理者是权力集中点） |
| **D139** | 是否做性能测试 | **不做**（除 §3.4 的 `EXPLAIN` 断言与用例 180 的行数上限） | 做（需要 JMeter/Gatling + 稳定环境，本阶段不具备） |
| **D140** | 是否允许「调查型测试」 | **允许**（例如用例 80/81 的「实际行为是什么」），但查证完成后**必须改为正式断言** | 不允许（会失去「把需查证项变成可重复证据」的能力） |

---

## 10. 需查证事项（与测试相关）

> **✅ 已全部查证（2026-09-21）**。结论见下表「查证结论」列，完整依据见 `10-open-questions.md` §4.6。

| # | 事项 | 影响 | 验证方式 | **查证结论（2026-09-21）** |
|---|---|---|---|---|
| **Q1** | `Result.failure(NexoraError, String)` 是否支持携带 `data`？ | 用例 243 的断言（错误响应的 `data` 是否为 `null`）。`04-api-contract.md` §1.2 已标为需查证 | 读 `com.nexora.core.common.response.Result` 的 `failure` 重载 | **【不支持】** `Result.java:133-137` 第 3 个构造参数**硬编码 `null`**，无带 `data` 的重载。<br>**✅ 用例 243 的「`data` 为 `null`」断言当前成立，可转为正式断言**（不再是「需查证」）。**⚠️ 但若采纳 D68 的改法（独立读接口），本用例需同步改写** |
| **Q2** | `@MockitoBean`（Spring Boot 4）还是 `@MockBean`？ | §3.1 的 stub 写法。**M06 的测试里用的是哪个？** | 读 M06 的 `OrganizationFacadeAdapterTest` / `ProjectControllerDegradationTest` 的注解 | **【`@MockitoBean`】** 全仓 `grep -rl "MockitoBean"` 命中**仅 1 个文件**：`backend/Nexora_App/src/test/java/com/nexora/project/ProjectVisibilityFacadeIntegrationTest.java:78`；**全仓 `@MockBean` 命中 0 处**。**M07 用 `@MockitoBean`** |
| **Q3** | M06 的 `RouteRegistrationTest` 是怎么写的？ | 用例 246 要沿用同一形态（**同一问题不能有两套测试写法**） | 读 `Nexora_Project/src/test/.../RouteRegistrationTest.java` | **【存在，且 M04/M05/M06 各一份同构实现】** `backend/modules/Nexora_Project/src/test/java/com/nexora/project/adapter/input/web/RouteRegistrationTest.java`（另有 `Nexora_Audit` / `Nexora_System` 同名文件）——「三份同名文件」即证明它是**跨模块的既定测试形态**，M07 照抄即可。<br>**核对边界**：本次只核对了**存在性与同构性**，未逐行阅读内容 |
| **Q4** | M02 的 `OrganizationQueryFacade.findEmployee` 是否返回**离职状态**？ | 用例 35/38（四眼原则的例外通道）能否实现 | 读 `EmployeeSnapshot` 的字段 | **【返回，用例可实现】** `EmployeeSnapshot.java:38-53` 含 `status`（`String`）与 `active`（`boolean`），`OrganizationQueryFacade.java:41` `Optional<EmployeeSnapshot> findEmployee(long, long)`。<br>**⚠️ 但 M07 引用的取值/字段名是错的**：`EmployeeStatus` 只有 `PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`（**无 `INACTIVE`**），且**无 `resigned` 字段**。**判定条件须改为 `status == "RESIGNED"` 或 `!active`**（见用例 35 的标注与 `10-open-questions.md` §6 E2） |
| **Q5** | M06 的 `ProjectVisibilityFacade` 是否会随 M07 交付而新增？`VisibleProjects` 的 `truncated` 语义？ | 用例 191–200 的全部断言依赖它的形状 | 读 `Nexora_Project` 的 `api` 包（~~**当前不存在**——这是 M07 对 M06 的新增要求，见 §8 #4/#5~~） | **【已新增（提交 `07d3404`）；`truncated` 语义已明确】** `ProjectVisibilityFacade.java` + `VisibleProjects.java`，与 M07 的假设**逐字一致**（`visibleProjects(long,long,int)` / `isProjectVisible(long,long,long)` / `record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated)`）。<br>**✅ `truncated` 语义**（`VisibleProjects.java:29-32`）：「`truncated = true` 时调用方**必须降级**，而不是当作完整集合」；`:21-26` 给出三形态表与各自应生成的条件。**用例 191–200 可直接按此断言** |
| **Q6** | 审计的 `CommandSupport.audit` 的第 5 个参数（`highRisk`）在 M06 的实际调用里是 `true` 的**数量与动作名** | 用例 299 的断言值 | 读 M06 的命令服务（`grep "audit(" -A2`） | **【共 6 处】** `ProjectCommandService.java:278` / `:339` / `:374`、`ProjectMemberCommandService.java:182` / `:217`、`ProjectOwnershipManager.java:182`。<br>**核对边界**：只统计了「参数值为 `true`」的出现次数，**未逐条抄录动作名**。<br>**⚠️ 建议**：用例 299 **不要照抄 6 这个数字**——M07 的动作集不同。改为断言「**调用点集合 == `01-module-design.md` 高危动作表列出的集合**」（集合断言会在新增高危动作时失败，形成真正的护栏） |
| **Q7** | M06 的集成测试里，`TenantContext` 与 `CurrentOperator` 是怎么设置的？ | §3.1 的「租户上下文」做法（**同一问题不能有两套写法**） | 读 `AbstractIntegrationTest` 的子类与 M03 的「已登录会话基类」 | **【`TenantContext.set(...)` + `finally { TenantContext.clear(); }`；`CurrentOperator` 用 `@MockitoBean`】** `ProjectVisibilityFacadeIntegrationTest.java:78` `@MockitoBean private CurrentOperatorResolver operatorResolver;`；`:134` / `:155` / `:174` / `:194` `TenantContext.set(String.valueOf(TENANT_ID));`，每处配 `:144` / `:162` / `:183` / `:202` `TenantContext.clear();`（`finally` 中）。<br>**注意**：`AbstractIntegrationTest` **是纯注解基类**（`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`），**不提供租户上下文设置**；其 Javadoc 提到「二者原有的 `@Transactional` 继续保留在子类上」——M07 照此把 `@Transactional` 写在子类 |

> **Q2/Q3/Q7 的共性**：它们都是「**M06 已经解决过一次的测试基建问题**」。
> M07 **不重新发明**——先读 M06 的做法，再沿用。
> 这与 `08-reference-projects.md` §0.1 的「不重复核对 Plane 源码」是**同一条纪律**：
> **同一件事不要做两次，否则会产生两套可能不一致的做法。**
>
> **✅ 2026-09-21 状态更新：Q1–Q7 全部查证完毕。**
> **Q2 / Q3 / Q7 可直接沿用 M06 的做法**（原判断正确）；
> **Q5 的依赖已交付且形状一致**（用例 191–200 可写）；
> **Q1 与 Q4 需要行动**：Q1 的断言可转正式（但 D68 的改法会影响它）；
> **Q4 虽然「可实现」，但 M07 引用的字段名是错的，必须改**（否则用例 35/38 会**静默失效**——见 §6 E2）；
> **Q6 建议改为集合断言**而非数字。
