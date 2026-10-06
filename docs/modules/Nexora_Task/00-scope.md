# Nexora_Task　M08　范围与待决事项

> **状态**：**设计阶段的第 0 步** —— 先定范围与待决项，再写 9 份设计文档，最后编码。
> **依据**：实施文档 §18「M08 Task / Issue」；开发顺序第 9 步。
> **本文件的作用**：把「编码前必须定的事」一次性摊开。
> M07 的经验是：**待决项在编码后才发现，代价是返工**；
> 在编码前集中提出来，代价只是回答几个问题。

---

## 一、模块边界

### 纳入（实施文档 §18）

**Task**
创建 · 分配 · 优先级 · 状态 · 截止日期 · 标签 · 评论 · 附件 · 子任务 · 工时 · 关联需求

**Issue**
Bug · Incident · Improvement · Technical Debt

**状态机**
```
TODO ─▶ IN_PROGRESS ─▶ REVIEW ─▶ DONE
  └────────┴───────────┴──────▶ CANCELLED
```
Bug 额外两条：`REOPENED`（DONE 之后重新打开）、`VERIFIED`（确认修复）

### 不纳入

| 项 | 归属 | 说明 |
|---|---|---|
| **TestCase / 测试套件 / 测试目录树** | **M09** | 实施文档 §19 是独立模块，**不要混进来** |
| 迭代 / 里程碑 | M06 | 已实现，M08 只**引用**它们 |
| 工时统计报表 | M13 Report | M08 只记录工时明细 |

---

## 二、模块命名（需拍板）

实施文档 §18 的标题是「**M08 Task / Issue**」，而 AGENTS.md 要求模块对外名称统一为
`Nexora_<模块名称>`。两种取法：

| 方案 | 模块名 | 理由 | 代价 |
|---|---|---|---|
| **A（建议）** | `Nexora_Task` | 与 M07 的 `Nexora_Requirement` 同构（都是「主实体名」）；Task 是主实体，Issue 是其一种类型 | 名称没体现 Issue |
| B | `Nexora_WorkItem` | 更准确覆盖两者 | 引入新词汇，与实施文档不一致 |
| C | `Nexora_TaskIssue` | 字面覆盖 | 双实体命名，后续引用冗长 |

**建议 A**：把 Issue 建模为 **Task 的一种类型**（`task_type = BUG / INCIDENT / ...`），
而不是两个并列聚合 —— 理由见下节。

**请回**：`A` / `B` / `C`

---

## 三、核心建模决策

### D1　Issue 是 Task 的类型，还是独立聚合？

**建议：Task 的一种类型**（`task_type`）。

理由：
- 实施文档把两者放在**同一个模块**（§18），且字段高度重叠（标题/状态/优先级/
  负责人/截止/评论/附件/标签全都一样）
- 状态机只差两条（Bug 的 `REOPENED` / `VERIFIED`），
  **用「状态机按类型分支」表达比复制两个聚合更不容易漂移**
- M07 的经验：`Requirement` 用 `requirement_type` 区分 STORY/SUBTASK 等，
  **没有为每种类型建一个聚合**

**但要注意**：若 Issue 未来会分化出完全不同的字段（如 Incident 的「影响范围」「故障等级」），
那么「类型」建模会让 `Task` 表变宽。**这是可接受的**（M04 的自定义字段能兜底）。

**请回**：`同意` / `反对（说明理由）`

### D2　数据库 schema

**建议：`project`** —— 与 M06/M07 一致。

依据：`V1__init_schemas.sql` 的 `project` 注释写的是「项目、需求、任务、缺陷、测试用例（M06-M09）」
—— **任务与缺陷本来就在 `project` 里**。M08 落进去不新增 schema，**零迁移成本**。

> **这条让 O-14 对 M08 变成「不用等」**：无论 O-14 最终怎么定 M05，
> M06–M09 用 `project` 是 V1 里已经写明的，**M08 按它做不会错**。

**请回**：`同意` / `改用别的`

### D3　子任务 vs 关联需求

实施文档同时列了「子任务」与「关联需求」，**两者性质不同**：

| 关系 | 性质 | 实现 |
|---|---|---|
| **子任务** | **层级**（父子） | 物化路径，**照抄 M07 的 `RequirementPath`** |
| **关联需求** | **引用**（多对多？一对一？） | 需定 |

**待定**：一个 Task 能关联几个需求？一个需求能被几个 Task 关联？
**建议**：多对多（一个需求通常拆成多个任务；一个任务偶尔服务多个需求），
用中间表 `task_requirement_link`。

**请回**：`多对多` / `多对一` / `一对一`

### D4　工时怎么记

实施文档只写「工时」二字。**需定**：

| 方案 | 说明 |
|---|---|
| **A（建议）** | **工时明细**（谁、哪天、几小时、备注）—— 可汇总出任何报表 |
| B | 只在 Task 上存一个「预估/实际工时」数字 |

**建议 A**：M13 Report 要从这里出数据；B 会把汇总能力锁死。

**请回**：`A` / `B`

---

## 四、可直接复用的既有机制（**不要再实现一遍**）

> AGENTS.md：**同一规则、状态机、权限判定、配置读取逻辑只能有一个可信实现。**

| 机制 | 来源 | 怎么用 |
|---|---|---|
| **可见性判定** | M06 `ProjectVisibilityFacade` | **完全复用**，不要在 M08 里自己算 |
| **治理者规则（数据范围 ALL = 项目 OWNER）** | M06 决策 D78 + 本轮新增的 `governor` 标记 | 复用；**注意前端要拿到 `governor` 才能正确放开按钮**（O-25 的教训） |
| **`CommandSupport`**（二次确认 + 审计） | Core | 写操作走它 |
| **`Result` / `PageResult` / `Degradation`** | Core | 读接口在依赖不可用时返回 `degradations` |
| **`allowedActions`** | M07 的做法 | 详情接口直接返回「当前状态允许的流转」，**前端不必维护状态机副本** |
| **物化路径 + `depth`** | M07 `RequirementPath` | 子任务层级照抄；**注意 M07 踩过 `depth()` 差 1 的坑** |
| **乐观锁 `version`** | M07 | 状态流转必须带 `version` |
| **`TenantContextInterceptor`** | M03（本轮新增） | 租户从请求头进上下文，**不要自己解析** |
| **平台级接口先例** | M05 `/audit/platform/*`、M03 `/iam/platform/*` | 若 M08 需要跨租户能力，用**独立路径**，不给现有接口加 `tenantId` 参数 |

---

## 五、从 M06/M07 继承的「必须避免」清单

这些是前七个模块真实踩过的，**每一条都值得在 M08 的测试计划里写一条断言**：

| # | 坑 | 断言方式 |
|---|---|---|
| 1 | 静默 SQL 错误：`count` 复用带 `ORDER BY` 的包装器 → 500 | 统计类接口用**真实的前端入参**测（M05 的 O-26） |
| 2 | 物化路径 `depth()` 差 1 | 断言根 = 0、子 = 1（M07） |
| 3 | 前缀查询方向写反 → 静默空集 | 断言「能查到子树」（M05） |
| 4 | 尾斜杠缺失 → 相邻编号误命中 | 构造**兄弟**节点测（M07 的教训：链测不出来） |
| 5 | jsonb 列用 varchar 写 → PostgreSQL 静默拒绝 | 含 jsonb/数组/枚举的列要专门测写入 |
| 6 | 权限点没登记进 `IamPermissionCatalog` → 无人持有 | 断言「每个权限点至少被一个内置角色持有」 |
| 7 | 契约里的路由没注册 | 路由注册测试 |
| 8 | **前端漏传必需头** | **真实浏览器验证**（curl 会掩盖） |
| 9 | **界面挡住后端允许的操作** | 断言「后端放行 ⇒ 界面按钮可点」 |
| 10 | 错误消息指向错误的字段 | 断言消息内容（M07 的 O-27） |

---

## 六、下一步

本文件回答完后，按 AGENTS.md 补齐 9 份设计文档：

```
01-module-design.md     02-domain-model.md      03-database-design.md
04-api-contract.md      05-permission-matrix.md 06-event-contract.md
07-ui-pages.md          08-reference-projects.md 09-test-plan.md
```

**M07 的经验**：这 9 份里，**`04-api-contract.md` 与 `09-test-plan.md` 的价值最高**
——前者是编码的输入，后者是验收的依据；
`05-permission-matrix.md` 要在编码前定，否则权限点会漏登记。

---

## 七、需要你回的（汇总）

| # | 问题 | 建议 |
|---|---|---|
| 1 | 模块命名 | `Nexora_Task`（A） |
| 2 | Issue 是否建模为 Task 的类型 | 是 |
| 3 | schema | `project` |
| 4 | 关联需求的关系 | 多对多 |
| 5 | 工时 | 明细表（A） |

**其中 3 与 O-14 相关** —— 但**不影响 M08 开工**：V1 里 `project` 的注释
本就写了「任务、缺陷」，M08 按它做不会错。

---

## 八、⚠️ 更正：既有骨架已把 Task / Issue / TestCase 建成**三个独立模块**

**本文件初稿（第一至七节）是在没有查看既有骨架的情况下写的**，其中
「Issue 建模为 Task 的类型」（第三节 D1）**与既有骨架冲突**。核实结果：

```
backend/modules/ 下实际存在（含 pom.xml 与 package-info.java）：
  Nexora_Task      ← M08
  Nexora_Issue     ← 独立模块骨架
  Nexora_TestCase  ← 独立模块骨架（M09）
```

以及：
- `backend/Nexora_App/src/main/resources/application.yml:143-149`
  把 `task`（order 80）、`issue`（order 90）、`testcase` 依次注册为**独立模块**
- `backend/pom.xml:52` 声明 `<module>modules/Nexora_Issue</module>`
- 前端 `module-registry.ts` 的注释写明
  「`/projects/:id/board` 与 `/projects/:id/issues` 属于 **M08**」

**即：项目骨架早就决定「Task / Issue / TestCase 是三个独立模块」**，
且开发顺序第 9 步的原文就是「**Task / Issue / TestCase**」（三个并列）。

### 这推翻了我原来的建议

| | 我原来的建议（D1） | 既有骨架 |
|---|---|---|
| Issue | Task 的一种类型 | **独立模块 `Nexora_Issue`** |
| 模块数 | 1（`Nexora_Task`） | 3（Task / Issue / TestCase） |

**我建议的方向是错的** —— 理由（字段重叠、状态机只差两条）在纸面上成立，
但**既有骨架是更强的事实来源**（AGENTS.md 信源优先级第 1 条：当前仓库中的现有代码、
配置、测试、脚本）。而且改成独立模块的成本已经付过了（骨架、pom、application.yml 都在）。

### 更正后的建议

| # | 问题 | **更正后**的建议 |
|---|---|---|
| 1 | 模块命名 | `Nexora_Task`（M08 只做 Task；Issue 是 `Nexora_Issue`） |
| 2 | Issue 是否建模为 Task 的类型 | ~~**否** —— 独立模块 `Nexora_Issue`，两者可共享状态机与子任务/评论等机制~~ ⚠️ **此建议已被推翻（见下方 ✅ 后续）**：最终采用 **D1 —— Issue 是 Task 的一种类型（`task_type`）** |
| 3 | schema | `project`（不变） |
| 4 | 关联需求 | 多对多（不变） |
| 5 | 工时 | 明细表（不变） |

**待你拍板**：确认「Task / Issue / TestCase 三个独立模块」，
还是反过来改骨架（代价大，不建议）。

> ### ✅ 后续（2026-09-30）：**结论反了 —— `01-module-design.md` §4.1 决策 D1 才是最终裁决**
>
> 本节按「既有骨架是更强的事实来源」推成「**Issue 是独立模块**」，
> 而 M08 的 `01-module-design.md` **§4.1 决策 D1** 最终定为
> 「**Issue 是 Task 的一种类型（`task_type`），不是独立聚合**」，且**实现按 D1 落地**：
>
> | 证据 | 位置 |
> |---|---|
> | `TaskType` 含全部 4 种 Issue | `TASK, BUG, INCIDENT, IMPROVEMENT, TECHNICAL_DEBT` |
> | 后端有 Issue 端点 | `TaskProjectController` 的 `GET /projects/{id}/issues` |
> | 前端全覆盖 | `TASK_ISSUE_TYPES` + 4 个中文标签 + 4 种徽章配色 + `ProjectIssueListPage` |
>
> **因此 `Nexora_Issue` 骨架已被移除**（`backend/pom.xml` 的 `<module>` 与
> `dependencyManagement` 条目、`Nexora_App/pom.xml` 的依赖、`application.yml` 的注册、
> `ModuleArchitectureTest` 的包清单、目录本身）—— 见 `01-module-design.md` §4.8.5。
>
> ⚠️ **本节的推理错在哪**：它把「**骨架存在**」当成了「**骨架应该存在**」。
> 骨架是**开工前的占位**，不是**已作出的决定**；而「Issue 是否独立模块」这个决定，
> 恰恰是 M08 的设计要做的（§4.1 D1）。
> **「信源优先级第 1 条 = 既有代码」适用于「事实」，不适用于「尚未决策的设计」。**

> **我犯的错与 O-14 那次同类**：**没核实既有事实就下结论**。
> 这次是没查 `backend/modules/` 与 `application.yml`；
> 上次是没读 `V1__init_schemas.sql` 的注释。
> **两次都只需一条命令。**
> 教训：**写设计文档的第一步不是「想」，是「查仓库里已有什么」。**
