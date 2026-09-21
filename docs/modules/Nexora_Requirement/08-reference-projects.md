# Nexora_Requirement 参考项目

> 依据：实施文档 §9（模块总表：M07 参考项目 Plane）、§17（M07 Requirement）、
> §52（DoD 的 `Reference Project` / `License Review` / `No Illegal Dependency`）、
> §53（开源项目参考规则）、§54（主要开源参考项目）
> 状态：设计稿

---

## 0. 两条前置说明（读本文档前必看）

### 0.1 本模块**不重复** M06 已经做过的 Plane 源码核对

| 项 | 事实 |
|---|---|
| §54 指定的参考项目 | **Plane**（`https://github.com/makeplane/plane`），License **AGPL-3.0** |
| **M06 已完成** | 2026-09-18 用**一手源码**核对 P1–P6。核对版本：分支 `preview`，路径 **`apps/api/plane/db/models/`**。结论见 `Nexora_Project/08-reference-projects.md` §3.2 与 `Nexora_Project/10-open-questions.md` §2.25 |
| **M07 的做法** | **直接引用 M06 的结论**（Project / Cycle / Module / View / Label / Member 六项），**不重复克隆与核对** |
| **M07 新增的需查证项** | **P7–P11**（§3.2）。它们全部指向 Plane 的**工作项（Issue）侧**模型——**M06 未覆盖**（M06 核对的是 Project 侧） |
| 本稿未做的事 | **未克隆 Plane 源码、未阅读 Issue 侧实现**（本地不存在 Plane 源码，见下） |

```text
已验证：本地无 Plane 源码
  g:/Code_Warehouse/ 下无 plane 目录
  /tmp/plane-ref 与 ~/plane-ref 均不存在（M06 核对后已按 §8 第 4 步删除）
  → 本稿无法做「读 Issue 侧源码 → 提炼模型」这一步
```

**为什么 M07 不重做一遍核对**（三条理由，不是「省事」）：

| # | 理由 |
|---|---|
| 1 | 同一份源码核对两次，会产出**两份可能不一致的结论**，而「哪一份是真的」没有判据。参考项目的结论必须是**单一可信来源**（与 AGENTS.md 的「同一规则只能有一个可信实现」同源） |
| 2 | M06 已经踩过路径的坑：**原文的 `apiserver/plane/db/models/` 已 404**（M06 的 `10-open-questions.md` E6），正确路径是 `apps/api/plane/db/models/`。M07 若从旧路径开始会**重犯同一个错** |
| 3 | M06 核对的对象（Project / Cycle / Module / View / Label / Member）与 M07 **没有交集**：M07 的参考面是**工作项侧**。因此「复用 M06 的结论」与「M07 自己需要查什么」是两件事，不冲突 |

> **纪律**：本文档中凡「Plane 内部如何实现」的陈述，若不在 M06 已核对的 P1–P6 之内，
> **一律标注为「需查证」**，不得作为实现依据。这与任务约束「事实存疑时明确标注需查证，不要编造」一致。

### 0.2 **Plane 没有「需求（Requirement）」这个实体** —— 本模块的参考面比 M06 窄得多

**这是本文档最重要的一句话。**

| | M06 Project | **M07 Requirement（本模块）** |
|---|---|---|
| §54 列出的 Plane 用途 | Project / Cycle / Roadmap / Project View —— **四个概念全部直接对应** M06 的实体 | **Issue** —— 只对应「工作项」这一层，**不对应「需求」这个业务语义** |
| 概念映射 | **一对一**：Project↔`project`、Cycle↔`project_cycle`、Module↔`project_milestone`、View↔`project_view` | **不成立**：Plane 的 Issue 同时覆盖本项目的 **M07 Requirement 与 M08 Task/Issue** 两个模块；Plane **没有**「需要评审才能立项的内部需求」这一概念 |
| Plane 能提供的 | 领域模型骨架 + 项目内信息架构 | **只有「工作项的通用能力」**：层级（`parent`）、评论、附件、活动流、状态分组、可保存视图 |
| Plane **不能**提供的 | — | ① 需求评审流程（谁能批、四眼原则、驳回后重提）② 需求确认（`APPROVED → IN_PROGRESS`）③ 需求变更记录（结构化 ChangeSet）④ 需求模板 ⑤ 需求 ↔ 项目 / 任务 / 测试用例的关联语义 ⑥ 需求编码（`REQ-000123`） |

**结论**：M07 的参考面是「**工作项通用能力**」的一个子集；**业务语义部分（评审、确认、变更、模板）必须由 §17 与本项目的约束独立推导，不存在可参考的开源先例**。

> **纪律（防止「表演式参考」）**：**不得**为了「显得参考了 Plane」而把 §17 没有的语义写进 M07。
> M06 已经以「§16 未要求」为由拒绝了 Plane 的 Estimate / Intake / Page / Analytics（M06 的 D128）；
> **M07 沿用同一判据**——§17 的 16 项业务是唯一的需求来源，Plane 只是**实现方式的旁证**。

---

## 1. 参考项目清单

| 参考 | License | 借鉴什么 | 明确不照搬什么 | 核对状态 |
|---|---|---|---|---|
| **Plane** | **AGPL-3.0** ⚠️ | 工作项的**通用能力**（`parent` 层级 / 评论 / 附件 / 活动流 / 状态分组）、**「一个工作项 = 一个详情页 + 属性区」的信息架构**、可保存视图的筛选模式 | **不复制任何代码 / SQL / CSS / 组件名**（§1.1.1）；不照搬项目级可配置状态；不照搬工作区级可配置类型；不照搬 Intake / Estimate | **Project 侧已核对**（M06 的 P1–P6）；**Issue 侧未核对**（P7–P11） |
| **Linear**（间接参考） | 专有（闭源） | 「需求池 / 收件箱」的**信息密度**与「键盘优先」的交互理念（**只作为设计判断的旁证，不作为参考项目登记**） | 不参考其任何实现（闭源，无法参考） | — |
| **Jira / OpenProject**（间接参考） | 专有 / GPL-3.0 | 「**工作项类型与工作流可配置**」这一问题的**反面案例**：可配置让「状态机的正确性」无法被静态保证 | 不照搬其可配置工作流（§3.5 第 3 条） | — |
| **Spring Modulith** | Apache-2.0 | `@ApplicationModuleListener` 的事务时机、`@NamedInterface` 的事件包导出（与 M05/M06 相同） | 不引入事件持久化（`06-event-contract.md` D96） | ✅ 已通过 Maven 依赖使用 |
| **MyBatis-Flex** | Apache-2.0 | `EXISTS` 半连接的构造、`jsonb` 类型处理 | — | ✅ 已在 M01–M06 使用 |
| **PostgreSQL 官方文档** | PostgreSQL License | `varchar_pattern_ops` 操作符类（`path` 前缀匹配）、部分唯一索引、`ON CONFLICT DO UPDATE ... RETURNING`（编码序列）、`WITH RECURSIVE`（树巡检） | 不使用 `pg_trgm`（第一阶段不需要，`03-database-design.md` §6.2） | ✅ 官方文档 |

> **「间接参考」这一列是刻意保留的**（沿用 M06 §1 的做法）：Linear（闭源）与 Jira（专有）
> **不适合登记为参考项目**（前者无源码可看，后者 License 与闭源 SaaS 不兼容），
> 但它们在**设计判断**上有价值（「别人怎么解这个问题、代价是什么」）。
> 单列并明确「不作为参考项目、不借鉴实现」——
> **避免「读了几篇对比文章就以为做了开源调研」这种自我欺骗**。

### 1.1 License Review（§52 的 DoD 项）

| 项目 | License | 是否可直接复制代码 | 说明 |
|---|---|---|---|
| **Plane** | **AGPL-3.0** | ❌ **绝对不可** | AGPL-3.0 是**最强 copyleft**：不仅「分发即开源」，还包括**网络服务条款**（§13）——通过网络提供服务也构成分发，必须向用户提供完整源码。**本项目是闭源 SaaS，二者根本不相容** |
| Linear | 专有 | ❌ | 闭源，无授权 |
| Jira | 专有 | ❌ | 闭源 |
| OpenProject | **GPL-3.0** | ❌ | 与闭源 SaaS 不兼容 |
| Spring Modulith | Apache-2.0 | ✅ | 通过 Maven 依赖使用，非代码复制 |
| MyBatis-Flex | Apache-2.0 | ✅ | 同上 |
| PostgreSQL 文档 | PostgreSQL License | ✅ | 只使用 SQL 语法与官方文档中的模式 |

#### 1.1.1 AGPL-3.0 的边界（**M07 的具体化**）

| 行为 | 是否允许 | **M07 的具体说明** |
|---|---|---|
| **阅读 Plane 的源码以理解其领域模型** | ✅ **允许** | 阅读不受版权限制。**这是 §7 动作清单的第 1 步**。M07 需要读的是 **Issue 侧**：`issue.py` / `state.py` / `comment.py` / `issue_attachment.py` / `issue_activity.py` / `issue_type.py`（路径为 `apps/api/plane/db/models/`，**具体文件名需在核对时确认**，见 P7–P11） |
| **借鉴概念与信息架构**（如「工作项可以自引用成树」「评论挂在工作项上」「详情页承载内容 + 讨论 + 附件 + 变更」） | ✅ **允许** | **思想与抽象不受版权保护**（copyright 保护表达，不保护思想）。这是 Plane 作为参考项目的合法价值所在 |
| **照抄其 API 路径与请求 / 响应形状** | ⚠️ **高风险** | 结构化的 API 契约**可能**构成受保护的表达。本稿的 API 形状一律由 `04-api-contract.md` **独立设计**（依据 §44 的 URL 约定 + §45 的响应包裹），**不参照 Plane 的 API** |
| **照抄其数据库表结构** | ⚠️ **高风险** | 同上。本稿的表结构由 `03-database-design.md` **独立设计**（依据 §17 的实体清单 + 本项目的多租户 / 双层隔离约束） |
| **复制代码片段（含前端组件、样式）** | ❌ **禁止** | 直接侵权 |
| **翻译其代码为 Java / TS** | ❌ **禁止** | 翻译是**演绎**，仍属侵权（且 AGPL 的传染性不因语言变化而消失） |
| **复制其 UI 截图 / 图标资源** | ❌ **禁止** | 资源文件同样受版权保护 |

**M07 特有的一条命名风险（必须写进 PR 描述）**：

本模块的表名 `requirement` / `requirement_comment` / `requirement_attachment` / `requirement_change_log` / `requirement_template` / `requirement_seq`
**全部来自 §17 的中文实体清单**（新建需求 / 需求评论 / 附件 / 需求变更记录 / 需求模板），
**与 Plane 无关**——Plane 里根本没有 `requirement` 这个词（§0.2）。

**特别提醒 `requirement_change_log`**：Plane 里最接近的概念是 `IssueActivity`
（~~**渲染用的 HTML 活动流**~~ **需查证**：M06 未核对 Issue 侧，本稿不知道 `IssueActivity` 的字段形态），
而本项目是**结构化 `ChangeSet`（字段级 before/after，可查询、可审计）**。
**两者同名不同物**：不能因为「都记录变更」就说「照搬了 Plane 的活动流」——
`01-module-design.md` §4.6 与 `06-event-contract.md` §2 已经论证过
「变更记录与审计是两件事、都要做」以及「审计走端口不走事件」，
`requirement_change_log` 是**本项目的独立设计**（其理由是「前端要渲染字段级对比视图」，与 Plane 无关）。

> **一条可操作的纪律（写进编码阶段的 code review 清单）**：
>
> **允许**：在 PR 描述里写「参考 Plane 的『工作项自引用成树』这一机制，本项目实现为 `parent_id` + `path` + `depth`」+ 自己的设计说明。
> **禁止**：在 PR 里粘贴任何来自 Plane 仓库的代码、SQL、CSS，或使用 Plane 特有的命名
> （如 `IssueLite` / `CycleIssue` / `IntakeIssue` / `IssueActivity` / `StateGroup`）。
>
> **命名层面的自律容易被忽视**：如果 M07 的类名与 Plane 高度相似，
> 即使实现独立，也会给「是否抄袭」的判断带来不必要的风险。

#### 1.1.2 是否引入 License 扫描工具（**沿用 M06 的 D132，M07 不重新决策**）

| 方案 | 内容 | 本稿选择 |
|---|---|---|
| 引入 `license-checker` / `mvn license` 插件 | 自动扫描依赖树中的 License，拒绝 copyleft | **本阶段不引入** |
| 人工清单（本文档 §1.1） | 每个参考项目登记 License + 允许行为 | ✅ |

**不引入的理由**（与 M06 完全相同）：本项目当前**不依赖任何 GPL/AGPL 的库**（依赖树是 Spring / MyBatis-Flex / Sa-Token / shadcn 系）。
扫描工具的价值在于「防止依赖树里混入 copyleft」，而当前的风险点是**「参考项目被误复制」**——
这**不是扫描工具能发现的**（复制的代码不会出现在依赖树里）。

> **M07 不重新决策这一条**：同一个决策在相邻模块反复决策，会产生两个可能不一致的结论。
> M07 **沿用 M06 的 D132**，只补充一条**本模块新增的检查项**（不引入工具，但引入一条人工规则）：
> **M07 的 PR 若出现 `plane` / `makeplane` 字样或 Plane 特有命名（§1.1.1 的清单）→ 拒绝合入。**

---

## 2. §53 要求的登记格式（本模块的填写）

```text
项目：Nexora（企业研发与运维一体化 SaaS）
模块：M07 Nexora_Requirement（需求管理）
参考项目：Plane
GitHub：https://github.com/makeplane/plane
License：AGPL-3.0

参考：
1. Domain   —— **仅参考「工作项的通用能力」**：工作项可自引用成树（`parent`）、
               状态分组、评论、附件、活动流（§3.1）。
               **不参考** Plane 的项目 / 迭代 / 里程碑 / 视图概念（它们属 M06）。
               **Plane 无「需求」实体**，本模块的业务语义（评审 / 确认 / 变更 / 模板）
               无开源先例可参考（§0.2）
2. UI       —— 「一个工作项 = 一个详情页 + 属性区」的信息架构；详情页承载
               「内容 / 讨论 / 附件 / 变更」四块；需求池与项目内列表是
               同一份数据的两个视角（§3.4）
3. API      —— **不参考**（API 形状由 §44 / §45 与本项目契约独立设计）
4. Workflow —— **不参考**（Plane 的工作流是项目级可配置的；本项目 §17 明确 8 态固定状态机，
               且要求「先校验状态再产生副作用」——可配置会让这一点无法被静态保证。§3.5 第 1/3 条）
5. Data Model —— **不参考**（表结构由 §17 实体清单 + 多租户 / 双层隔离约束独立设计；
               Plane 无 `tenant_id`、无「不建 organization_id」这类约束）

不采用：
1. 项目级可配置状态（Plane `State`）与工作区级可配置工作项类型（Plane `IssueType`）
2. 可配置工作流（「哪些状态可以到哪些状态」由配置决定）
3. 外部问题收件箱（Plane `Intake`）
4. HTML 活动流（Plane `IssueActivity`）—— 本项目用结构化 ChangeSet
5. 需求 → 任务的自动转换（跨模块写入）

原因：见 §3.5（每条都有具体理由，并写明「不照搬的代价」与「恢复条件」）
```

---

## 3. 从 Plane 借鉴的（**逐条标注可信度**）

### 3.1 领域概念的划分

| Plane 的概念 | 本项目 | 可信度 | 差异与理由 |
|---|---|---|---|
| **Issue**（工作项） | **拆成两个模块**：M07 `requirement` + M08 `task` / `issue` | 高 | **这是本模块最重要的分歧**（§0.2）。Plane 的 Issue 是一个实体承载所有粒度；本项目的 §17 与 §18 把它们分成两个模块——**因为「需要评审才能立项的内部需求」与「执行用的任务」在权限、状态机、生命周期上完全不同**（需求要评审、任务不要） |
| **Issue.parent**（自引用成树） | `requirement.parent_id` + `path`（物化路径）+ `depth` | 高 | **机制借鉴，实现不同**：Plane 用自引用外键（递归查询）；本项目额外物化 `path` 与 `depth`——**因为 M02 的部门子树已经踩过「递归 CTE 在列表页性能不可控」的坑**，`path` 前缀匹配可走索引（`03-database-design.md` §3） |
| **State**（项目级可配置状态） | **不做**，用 §17 的 8 态固定枚举 | 高 | Plane 的 State 是**每个项目可以有自己的状态列表**（且含 `group` 分组）。本项目**不采纳**：① §17 已明确 8 态；② M04 的 `sys_custom_status` 只有定义、无 Facade、无取值存储（M06 的 D7 已确立同一判断） |
| **IssueType**（工作区级可配置工作项类型） | **不做**，用固定 3 值 `RequirementType`（`EPIC` / `STORY` / `SUBTASK`） | 中 | 可配置的类型会让**「类型 ↔ `depth` 的对应关系」无法静态校验**——本项目的 `depth` 约束依赖类型固定（`02-domain-model.md`）。~~**需查证 P7**：Plane 是否真有 `IssueType`、其默认取值是否含 Epic~~ **已查证（P7，2026-09-21）**：Plane **确有** `IssueType`，且确为**工作区级**（`BaseModel` + `workspace` FK）；**「Epic」不是它的一个取值，而是一个布尔标记** `is_epic = BooleanField(default=False)`。**因此本行的结论（不做可配置类型）成立，但「Plane 有独立 Epic 实体」的隐含假设不成立**——详见 §3.2 的 P7 行与 §3.3 |
| **IssueComment** | `requirement_comment`（**一级回复**） | 高 | **差异**：本项目只支持**一级回复**（用 `COALESCE(parent_comment_id, id)` 聚合，`02-domain-model.md`）。~~Plane 的嵌套层级 **需查证**（P10）~~ **已查证（P10，2026-09-21）**：**Plane 支持嵌套**——`IssueComment.parent = ForeignKey("self", on_delete=CASCADE, null=True, blank=True)`，模型层**无层级限制**。**因此本项目的「一级回复」是主动收缩，不是跟随 Plane**。**理由**：多级嵌套评论在 UI 上无法表达，且「回复的回复」在讨论需求时没有额外价值。**补充**：Plane 的 `IssueComment` 只有 `edited_at` 时间戳 + `ChangeTrackerMixin`，**无独立编辑历史模型**——若本项目将来要做评论编辑历史，**没有可借鉴的实现** |
| **IssueAttachment** | `requirement_attachment`（**只存 `storage_key`**） | 高 | ~~**差异**：本项目**不存 URL**（`02-domain-model.md` §附件）。理由：存 URL 会把「文件存在哪」这一事实分散到数据库里，且 URL 会过期。Plane 是**存文件还是存链接** **需查证**（P11）~~ **已查证（P11，2026-09-21）**：**Plane 也「不存 URL」**——`IssueAttachment.asset` 是 Django `FileField`（存文件本身），存储路径由 `upload_to` 回调**隐式生成**（`{workspace.id}/{uuid4}-{filename}`），URL 由 `FileAsset.asset_url` **运行时拼出、不落库**。<br>**因此本行的定性应从「差异」改为「机制借鉴，实现不同」**：两者都「库里不存 URL」；区别只是**表达方式**（Plane 用存储后端 + `FileField`，本项目用显式的 `storage_key` 字符串列）。**理由仍成立**：显式 `storage_key` 让「文件存在哪」这一事实集中在应用层，且不绑定具体的存储后端实现 |
| **IssueLink**（工作项之间的关联） | **不做** | 中 | §17 只要求「需求关联项目 / 任务 / 测试用例」——那是**跨模块引用**（`project_id` / `task_id` / `test_case_id` 列），**不是同表工作项之间的关联**。Plane 的 IssueLink 的具体形态~~**需查证**~~（本稿不对它做断言，见 §3.2 的边界声明）——**不照搬的理由是「§17 只要求跨模块关联」，与 Plane 的做法无关** |
| **IssueActivity**（工作项活动流） | `requirement_change_log`（**结构化 `ChangeSet`**） | 中 | **同名不同物**（§1.1.1）。本项目的变更记录是**字段级 before/after**，可查询、可审计（`01-module-design.md` §4.6）。Plane 的活动流形态~~**需查证**~~（本文档的 P 清单未覆盖 `IssueActivity`，本稿不对它做任何断言）——**本项目的选择不依赖 Plane 的做法** |
| **Cycle**（时间盒迭代） | **不做**（属 M06 的 `project_cycle`） | 高 | §17 未要求需求挂迭代 |
| **Module**（问题分组） | **不做**（属 M06 的 `project_milestone`） | 高 | 同上 |
| **Label** | **不做** | 高 | §17 未要求需求标签。且 M06 的标签是**项目内私有**的（M06 的 D59），需求若要标签需重新设计唯一性约束与权限 |
| **View**（可保存的筛选） | **不做** | 高 | §17 未要求需求视图。M06 的 `project_view` 是**项目级**的，若需求也要视图，需明确「视图归属项目还是需求池」——本阶段不做 |
| **Intake**（外部问题收件箱） | **不做** | 高 | 需要「外部提交者」的身份模型，与本项目的租户模型冲突（M06 的 D128 已对 M06 做过同一判断，M07 沿用） |
| **Estimate**（估点） | **不做** | 高 | §17 未要求 |
| **Draft**（草稿工作项，独立表） | **不做独立实体** | 中 | 本项目的 `DRAFT` 是**状态**（`requirement_status` 的一个取值），不是另一张表。**理由**：草稿与正式需求共享全部字段与约束，独立成表会产生「草稿 → 正式」的跨表迁移（`02-domain-model.md`） |

### 3.2 M07 需要新查证的 5 处（**编码阶段的第一步**）

> **已查证（2026-09-21）**：已用 **Plane 官方仓库源码**核对（一手来源，**未使用任何博客或二手总结**）。
> **核对版本**：分支 `preview`，commit `02c19e1341d93141e8ad7b3278298adce208bafc`；
> 路径 `apps/api/plane/db/models/`、`apps/api/plane/api/serializers/`、`apps/api/plane/app/serializers/`、
> `apps/api/plane/api/views/`。
> **完整结论（含逐字引用与链接）见 `10-open-questions.md` §2。其中 P7 使本文档 §3.3 的一处断言失效**（见 §3.3）。
> **一处「无法核对」**：`IssueType` 的默认种子数据未穷举迁移文件确认，但不影响任何决策（见 `10-open-questions.md` §2.2）。

| # | 需查证 | 为什么 M07 关心 | 结论 | 依据（一手源码） |
|---|---|---|---|---|
| **P7** | Plane 是否有**独立的 Epic 实体**，还是只有 `Issue.parent` 自引用 + 可配置 `IssueType`？ | **直接决定 `01-module-design.md:301` 那句「与 Plane 的 Epic/Issue 两级 + 子 Issue 一致」是否成立**（§3.3） | **Plane 没有独立 Epic 实体。**「Epic」只是工作区级可配置 `IssueType` 上的布尔标记 `is_epic`；工作项层级**只有一条机制**：`Issue.parent` 自引用外键，**无层级数语义** → **`01-module-design.md:301` 的断言不成立**（§3.3 的第二分支，必须改写） | `db/models/` 31 个文件**无 `epic.py`**；`issue.py` 的 17 个模型类**无 `Epic`**，`parent = ForeignKey("self", ...)`，`type = ForeignKey("db.IssueType", ...)`（字段名是 `type`）；`issue_type.py`：`IssueType(BaseModel)` 含 `is_epic = BooleanField(default=False)`、`level = FloatField(default=0)`，另有 `ProjectIssueType(ProjectBaseModel)` 带 `level` |
| **P8** | Plane 的 `Issue.parent` 是否有**深度限制**？是否做**环检测**？ | 决定本项目的 3 层上限与 `path.isAncestorOf` 环检测**是「与 Plane 一致」还是「主动收缩」**（§3.3、D115） | **都没有。**（已核对的四层内）`parent` 只做「父项必须属于同一项目 / 同工作区」的**引用有效性**校验；**无 `depth` 字段、无深度限制、无环检测** → 本项目的 3 层与环检测是**主动收缩 / 主动加固**（D115 的表述现在有依据） | 模型层 `Issue.save()` 只做默认 state / `completed_at` / `strip_tags` / `sequence_id` / `sort_order`，**无 parent 逻辑**；`api/serializers/issue.py` 的 `validate()` 仅 `filter(workspace_id, project_id, pk=parent).exists()`；`app/serializers/issue.py` 的 `IssueCreateSerializer.validate()` 仅同项目存在性；`api/views/issue.py` 中 `parent` 只用于 `filter(parent=OuterRef("id"))` 子项计数。**边界**：未穷举 `utils/`、`bgtasks/`、`app/views/` 全文 |
| **P9** | Plane 的 `State` 的 **`group` 取值集合**是什么？「状态是否可跨 group 直接跳转」？ | 决定本项目「不允许跳步但允许 `SUBMITTED → APPROVED`」这一判断**是否有先例**（`02-domain-model.md` 的状态流转表） | **取值 6 个**：`backlog` / `unstarted` / `started` / `completed` / `cancelled` / `triage`。**Plane 不校验状态跨 group 跳转**——任意状态可直改 → 本项目的状态机**没有先例**，是主动加固 | `state.py`：`class StateGroup(models.TextChoices)` 恰为上述 6 值；`State.group = CharField(choices=StateGroup.choices, default=StateGroup.BACKLOG, max_length=20)`；`DEFAULT_STATES` 逐一对应该 6 个 group。序列化器侧只校验「state 属于当前项目」，**无 `state.group` 的读取与比较、无流转规则** |
| **P10** | Plane 的 `IssueComment` 是否支持**多级嵌套**？是否有编辑历史？ | 决定本项目「一级回复」是**收缩**还是**跟随**（§3.1 的 IssueComment 行） | **支持嵌套**（`parent` 自引用，模型层无层级限制）→ 本项目的「一级回复」是**收缩**，不是跟随。**编辑历史**：只有 `edited_at` 时间戳 + `ChangeTrackerMixin`，**无独立历史模型**（对比 `Issue` 有 `IssueDescriptionVersion`，Comment **没有**） | `issue.py`：`class IssueComment(ChangeTrackerMixin, ProjectBaseModel)` 含 `parent = ForeignKey("self", on_delete=CASCADE, null=True, blank=True, related_name="parent_issue_comment")`、`edited_at = DateTimeField(null=True, blank=True)`、`TRACKED_FIELDS = ["comment_stripped","comment_json","comment_html"]`；另 `attachments = ArrayField(URLField(), size=10, ...)`（**评论内附件是 URL 数组**，与 `IssueAttachment` 的 `FileField` 机制不同） |
| **P11** | Plane 的 `IssueAttachment` 是**存文件还是存链接**？是否有类似 `storage_key` 的概念？ | 决定本项目「只存 `storage_key`、不存 URL」的表述方式（§3.1 的 IssueAttachment 行） | **存文件本身（`FileField`），不存 URL。**「存储键」由 `upload_to` 回调**隐式生成**（`{workspace.id}/{uuid4}-{filename}`），**无独立 `storage_key` 列** → **与 M07 是同类思路（都「库里不存 URL」），不是「差异」**（§3.1 该行的定性需修正） | `issue.py`：`IssueAttachment(ProjectBaseModel)` 含 `asset = FileField(upload_to=get_upload_path, validators=[file_size])`；`asset.py`：`FileAsset(BaseModel)` 同为 `asset = FileField(upload_to=get_upload_path, max_length=800)`，含 `entity_type` / `entity_identifier` / `size` / `is_uploaded` / `storage_metadata`，并有**动态生成**的 `asset_url` 属性（URL **不落库**） |

> **这 5 处不是「为了完整而查」**：P7 影响**一处已写下的断言**（`01-module-design.md:301`），
> P8–P11 影响的是**决策的理由表述**。M06 的教训（E3/E6）证明：
> **理由写错比结论写错更危险**——结论错了会被测试发现，理由错了会让后续评审者**把主动收缩误认为「Plane 也这样」**，
> 从而在某个「统一规范」里被错误地放开。

**本文档中出现、但 P7–P11 未覆盖的 Plane 陈述（边界声明）**：

| 陈述 | 出现在 | 处理 |
|---|---|---|
| Plane 的 `IssueActivity` 是「渲染用的 HTML 活动流」 | §1.1.1、§3.1 | **已标注「需查证」**。**本项目的选择（结构化 `ChangeSet`）不依赖这一陈述**——它的理由是「前端要渲染字段级对比视图」+ M05 的审计可检索要求（`01-module-design.md` §4.6）。<br>**2026-09-21 补充核对**：`IssueActivity` **确为 `db/models/issue.py` 中的模型类**（`ProjectBaseModel` 子类），但**本次未逐字核对它的字段形态**——该陈述**仍为「未核对」**，不影响任何决策 |
| Plane 的 `IssueLink` 用于 blocked by / relates to | §3.1、§3.5 第 9 条 | **已标注「需查证」**。**不照搬的理由是「§17 只要求跨模块关联」**，与 Plane 的 `IssueLink` 具体形态无关。<br>**2026-09-21 补充核对**：`IssueLink` **确为 `db/models/issue.py` 中的模型类**（`ProjectBaseModel` 子类），同文件另有 `IssueRelation` 与 `IssueRelationChoices(models.TextChoices)`（关系类型的枚举，**未逐字核对取值**）——该陈述**仍为「未核对」**，不影响任何决策 |
| Plane 的 `Draft` 是「独立表」 | §3.1 的 Draft 行 | **本稿没有断言 Plane 的做法**——只说明「本项目不做独立实体，`DRAFT` 是状态」 |
| Plane 的 `IssueView` 细节 | §3.1 的 View 行 | **本稿只引用 M06 已核对的 P2 结论**（`IssueView(WorkspaceBaseModel)`、无顶层 `layout`），属**已核对** |

> **这张表的用途**：让评审者能一眼看出「本文档里哪些 Plane 陈述是有据的、哪些是无据的」。
> **无据的陈述必须能被删掉而不影响任何决策**——上表各行都满足这一点（已逐条说明「选择不依赖它」）。
> 这就是「不编造」的可操作定义：**不是「不写没有依据的话」，而是「没有依据的话不能成为决策的理由」**。
>
> **2026-09-21 状态更新**：**P7–P11 已全部查证**（§3.2，一手源码）；
> 上表两行（`IssueActivity` / `IssueLink`）**仍为未核对**——本次只确认了它们**存在**，
> 未核对字段形态，**故本文档对它们不做任何断言**（与 P7–P11 无关，见 `10-open-questions.md` §7）。

### 3.3 层级结构：**兑现 `01-module-design.md:301` 的引用**

`01-module-design.md:301` 写了一句：

> 「3 层已经能表达『方向 → 需求 → 执行项』| 与 Plane 的 Epic/Issue 两级 + 子 Issue 一致（`08-reference-projects.md` §3.3）」

**本稿必须诚实说明**：那句话是**在未核对 Plane Issue 侧源码的情况下写的**（M06 只核对了 Project 侧）。
它引用的正是本节，因此本节的任务是**把这个引用兑现或推翻**。

> **✅ 已兑现（2026-09-21）**：P7 的结论是**「Plane 无独立 Epic 实体」**——
> 见 §3.2 的 P7 行（一手来源：`db/models/` 无 `epic.py`；`issue_type.py` 的 `is_epic = BooleanField(default=False)`）。
> 因此走**下表第二分支**：`01-module-design.md:301` **必须改写**。
> **P8 补充**：Plane 的 `Issue.parent` **无深度限制**（即**无限层**），
> 这正印证了本节下面「为什么这个区分重要」的预判——**决策未被误锁死的前提是理由写对**。

**P7 的两种可能，以及各自需要改什么**：

| 若 P7 的结论是 | 则 `01-module-design.md:301` 的表述 | 需要改什么 |
|---|---|---|
| ~~Plane **有**独立 Epic 实体（或 `IssueType` 的默认取值含 Epic）~~ **【已排除】** | ~~**成立**（方向正确），但应精确化为「与 Plane 的 Epic / Issue / Sub-issue 三级一致」，并附源码链接与核对日期~~ | ~~只补依据，**决策不变**~~ |
| **Plane 无 Epic，只有 `Issue.parent` 自引用 + 可配置 `IssueType`** ← **【2026-09-21 核对结论：本分支成立】** | **不成立**，必须改写为：「**与 Plane 的『工作项可自引用成树』这一机制一致；本项目把它收紧为 3 层——3 层是本项目的主动收缩，不是跟随 Plane**」 | ① 改 `01-module-design.md:301` 的措辞；② **把「3 层」的理由从「与 Plane 一致」改为「本项目的主动收缩」** |

**为什么这个区分重要**：如果理由是「Plane 也是 3 层」，而 Plane 实际上是**无限层**，
那么将来评审者会认为「放开到 4 层是偏离参考项目」——**理由是错的，决策就会被误锁死**。
这与 M06 的 **E6**（`04-api-contract.md` D59 把「主动收缩」错写为「与 Plane 一致」）是**同一类错误**。

> **本次核对证实了这一预判**：Plane 的 `Issue.parent` **确为无限层**（无深度限制、无环检测，
> 见 §3.2 的 P8 行）。因此**第二分支成立，改写必须执行**（已回写 `01-module-design.md:301`）。
> 这条「理由写错比结论写错更危险」的纪律**第二次发挥作用**（第一次是 M06 的 E6）。

**本项目 3 层的真实理由**（引用 `01-module-design.md` §4.2.1，**这三条都不依赖 Plane**）：

| 理由 | 说明 |
|---|---|
| 无限层的树最终会被当成「任务列表」用 | 那是 M08 的职责。需求树的作用是**表达范围**，不是**排期**。层数一深，用户就会往里塞任务 |
| 移动时的子树批量更新代价随深度与广度增长 | 3 层 + 单项目数百需求的规模下，一次移动最多更新几百行，在事务内可接受 |
| 3 层已经能表达「方向 → 需求 → 执行项」 | 表达力已够（~~**这一条才是「与 Plane 一致」能说的部分**~~ **已改为：这是本项目自己的表达力判断，与 Plane 的层数无关**） |

**层级与 M08 的边界（这是「为什么本项目不能照搬 Plane 的无限层」的实质原因）**：

| | Plane | 本项目 |
|---|---|---|
| 一个实体承载所有层级 | ✅ Issue 树（**可无限层——已核对，无深度限制**） | ❌ M07 `requirement`（3 层）+ M08 `task`（**另一个模块**） |
| 为什么 | Plane 没有「需求」与「任务」的**模块边界**——都是一个 Issue，靠 `IssueType` 区分（**「Epic」只是 `is_epic` 布尔标记，不是实体**） | 本项目的 M07 / M08 是**两个模块、两个聚合、两套权限点**（`requirement:*` vs `task:*`）。**若 M07 允许无限层，用户会把任务写进需求树，M08 就没有存在意义** |
| 代价 | 无 | 「需求树 → 任务」的转换需要一次**显式操作**。本阶段**不做自动转换**（§3.5 第 6 条）——用户手工建任务，或等 M08 提供 Facade |

> **这一节的方法论价值**：一个设计决策**引用了参考项目**时，
> 必须能回答「如果参考项目其实不是这样，这个决策还成立吗」。
> 本节给出的答案是：**成立**（三条理由都不依赖 Plane）——
> 但**表述必须改**。**能回答这个问题的引用才是有价值的引用。**
>
> **2026-09-21 追加的教训**：本节写下这个问题时，答案还是**假设**；核对后它变成了**事实**。
> 一个值得注意的细节是：**P7 的两种可能中，「Plane 有 Epic」那一分支的措辞是错的**——
> Plane 即使「有 Epic」也不是「独立实体 + 两级」，而是「单一实体 + `is_epic` 标记 + 无限层」。
> 这说明**「两种可能」这种预案本身也会失真**：它把「Epic 是否存在」当成唯一变量，
> 而真实情况是「Epic 的**表达方式**」与「层数**限制**」是两个独立维度。
> **后续写「两种可能」时，应把每个分支的措辞也标为待核对**，而不是预先写好。

### 3.4 采纳：「一个工作项 = 一个详情页 + 属性区」的信息架构

| 借鉴点 | 本项目的落地 | 理由 |
|---|---|---|
| **详情页承载「内容 + 讨论 + 附件 + 变更」四块** | `07-ui-pages.md` 的需求详情页有 5 个标签页（概览 / 评论 / 附件 / 变更记录 / 子需求），其中「概览」承载正文与属性 | 这是**信息架构**（思想），可以借鉴。Plane 的实际组织方式~~**需查证**~~（本文档不核对前端） |
| **属性（状态 / 优先级 / 负责人 / 截止 / 父）集中在一处，而不是散落在表单里** | 详情页头部 + `RequirementActionBar`（动作按钮随状态与身份变化） | 与 M06 的 `ProjectLayout` 一致（M06 的 `07-ui-pages.md`） |
| **列表页只承载「筛选 + 一屏可见的字段」** | 需求池列表列：编码 / 标题 / 状态 / 优先级 / 负责人 / 截止时间 / 项目 | 列表页的字段数受控，详情才展开全部 |
| **「同一份数据的多个视角」而不是「多份数据」** | 需求池（`/requirements`）与项目内列表（`/projects/:id/requirements`）是**同一份数据的两个视角**——前者跨项目、后者按项目收窄 | **这是最值得借鉴的一条**：若做成两份数据，就会出现「需求池里的需求不在项目里」的矛盾 |

> **与 M06 的信息架构差异**（M06 的 `08-reference-projects.md` §3.3 已记录）：
> M06 的「项目 = 容器 + 若干视角」这一条 M07 **完全复用**——M07 的项目内需求页
> 就是通过 M06 的 `projectTabs` 机制挂到 `/projects/:id/` 下的（`07-ui-pages.md` §2）。
> ~~**但「Tab 能贡献、路由不能贡献」是本稿记录的阻塞项 D103**——见 §4.1 第 5 条。~~
> **✅ 已修复（2026-09-21，提交 `599ab1c`）**：M06 已引入**路由贡献机制**
> （`FrontendModule.projectRoutes` + `resolveProjectSubRoutes()`，见
> `frontend/src/app/module-registry.ts` 与 `frontend/src/modules/project/project-routes.tsx`），
> M06 自己的 6 个子路由也已改为走同一机制。**M07 只需在自己的 `module.ts` 里加 `projectRoutes`，
> 不需要改 M06 的任何文件**——D103 不再是阻塞项（`10-open-questions.md` §3 R2）。

### 3.5 明确不照搬（**每条都要有具体理由 + 代价**）

| # | 不照搬 | 具体理由 | 不照搬的代价（含缓解 / 恢复条件） |
|---|---|---|---|
| 1 | **项目级可配置状态**（Plane `State`） | ① §17 已明确 8 态；② M04 的 `sys_custom_status` 无 Facade、无取值存储（M06 的 D7） | 需求状态不能按项目定制。**恢复条件**：M04 补 Facade 与取值约定后。**但即使补了，本稿建议仍不采纳**——见第 3 条 |
| 2 | **工作区级可配置工作项类型**（Plane `IssueType`） | 类型决定层级语义（`EPIC`=0 / `STORY`=1 / `SUBTASK`=2）。可配置会让 **`depth` 约束无法静态校验**（`03-database-design.md` 的 CHECK 依赖固定 3 值） | 不能表达「这个租户的『故事』叫别的名字」。**缓解**：显示名可在前端字典里映射，**存储值不变** |
| 3 | **可配置工作流**（Plane / Jira 的「哪些状态可以到哪些状态」由配置决定） | **状态机是本模块最需要被测试覆盖的东西**。可配置会让「**先校验状态再产生副作用**」（`01-module-design.md` D5 / `02-domain-model.md` 的状态机）**无法用编译期与单测保证**——而 M05 已经踩过「先执行副作用再过状态机」的坑 | 租户不能自定义审批流。**代价明确**：这是**主动放弃的灵活性**，换来的是「状态流转的正确性可被测试穷举」。**恢复条件**：若将来必须支持，需引入「工作流引擎 + 迁移期双写」，成本远高于现在写死 |
| 4 | **外部问题收件箱**（Plane `Intake`） | 需要「外部提交者」的身份模型（非租户用户），与本项目的租户模型冲突 | 无法让客户直接提需求。**缓解**：由内部员工代提（需求创建者字段记录真实提出人）。**注意**：§17 的「内部需求发布」**本身就限定了是内部**，因此这不是缺失 |
| 5 | **Estimate（估点）** | §17 未要求 | 无法做估点汇总。**恢复条件**：§17 变更 |
| 6 | **需求 → 任务的自动转换** | 那是**跨模块写入**（M07 写 M08 的表），违反模块边界（AGENTS.md：模块间只允许 Public API / Domain Event / Infrastructure Adapter 三种通信） | 用户要手工建任务，且需求与任务的关联要手工维护。**恢复条件**：M08 交付后，由 **M08 提供 Facade**（M07 调用），或由用户触发一次显式「按需求生成任务」。**注意**：§17 只要求「需求关联任务」，**不要求「生成任务」**——因此这不是缺失 |
| 7 | **活动流**（Plane `IssueActivity`） | **本项目的理由不依赖 Plane**：M05 的审计要求「可检索」，而 HTML 形态无法查询、无法做字段级 diff（`06-event-contract.md` §2）。Plane 的活动流形态~~**需查证**~~（本稿不对它做断言，见 §3.2 说明） | 变更记录的展示需要前端自己渲染。**缓解**：前端按 `ChangeSet` 的结构化数据渲染（谁、何时、哪个字段、从什么变成什么）——**表达力不降，可查询性大幅提升** |
| 8 | **附件直传 URL** | 存 URL 会把「文件存在哪」这一事实分散到数据库里，且 URL 会过期（`02-domain-model.md` §附件） | 前端需要多一步「用 `storage_key` 换签名 URL」。**代价可接受**：换 URL 的接口属 M04 / 存储层，M07 只存 key |
| 9 | **同表工作项之间的关联**（Plane `IssueLink`，~~blocked by / relates to~~ **需查证**） | §17 只要求「需求关联项目 / 任务 / 测试用例」——那是**跨模块引用**（`project_id` / `task_id` / `test_case_id` 列），不是同表工作项关联 | 无法表达「需求 A 阻塞需求 B」。**恢复条件**：§17 变更，或 M08 提出需求（届时需重新设计环检测——阻塞关系也怕环） |
| 10 | **Plane 的 API 路径与响应形状** | AGPL-3.0 的表达层风险（§1.1.1） | 无（本项目的 API 由 §44 / §45 独立约定） |
| 11 | **Plane 的数据库表结构** | 同上；且本项目的多租户（`tenant_id`）+「不建 `organization_id`」是 Plane 没有的约束 | 无 |

> **「不照搬的代价」这一列是本文档最重要的部分**（沿用 M06 §3.4 的纪律）。
> 只写「不采用」而不写「代价」，等于把「主动收缩」伪装成「没有需求」——
> 后来的人会以为「Plane 有的东西本项目忘了做」。
> **每一条代价都要能回答「那用户想要这个功能时怎么办」**（上表的「缓解 / 恢复条件」列）。

---

## 4. 与 M01–M06 的一致性检查

| 项 | M01 Tenant | M02 Organization | M03 IAM | M04 System | M05 Audit | M06 Project | **M07 Requirement（本模块）** |
|---|---|---|---|---|---|---|---|
| 租户隔离 | 表自带 `tenant_id` | `tenant_id` + `organization_id` | `tenant_id`（元数据除外） | `tenant_id`（`0` = 平台默认） | `tenant_id`（`0` = 平台级） | `tenant_id` + `organization_id`（`NOT NULL`） | `tenant_id` + **`project_id`（`NOT NULL`）** ⚠️ |
| 企业维度 | — | 提供者 | 提供者 | 不适用 | 不适用 | `organization_id NOT NULL` | **不存 `organization_id`** ⚠️ |
| 错误码 | `TenantErrorCode` | `OrganizationErrorCode` | `IamErrorCode` | `SystemErrorCode` | `AuditErrorCode` | `ProjectErrorCode` | **`RequirementErrorCode`**（定义在 `com.nexora.requirement.domain`） |
| 事件 | `domain.event` + `@NamedInterface` | 同 | 同 | 同 | 同 | 同（发布 12、订阅 4） | 同（**发布 12、订阅 0**） ⚠️ |
| 权限点前缀 | `tenant:*` | `organization:*` | `iam:*` | `system:*` | `audit:*` | `project:*`（11 个） | **`requirement:*`（15 个）** |
| 模块守卫 | 读写分离 | 同 | 同 | 同 | 读放行 | 同（读放行） | 同（**读放行**）+ ⚠️ **项目内接口先过 `project` 守卫** |
| 操作人解析 | 模块内一份 | 模块内一份 | 用 Core 版本 | 用 Core 版本 | 用 Core 版本 | 用 Core 版本 | 用 Core 版本 |
| 审计 | `CommandSupport.audit` | 同 | 同 | 同 | 端口 + 唯一事件订阅 | 端口（16 个调用点） | **端口（19 个动作），不订阅任何本模块事件** |
| 数据范围 | 不适用 | 双层隔离 | **提供者** | 不适用 | 不适用 | **接入（提供者）** | **消费（不实现）** ⚠️ |
| Schema | `core` | `core` | `core` | `core` | `core` | `project` ⚠️ | **`project`**（**阻塞项 D43**） |
| 迁移号段 | V100 | V200 | V300 | V400 | V500 | V600–V699 | **V700–V799**（V700 / V701 / V702） |
| 审计字段 | `created_at` / `created_by` / `updated_at` / `updated_by` | 同 | 同 | 同 | 只有 `occurred_at` / `created_at` | 同 + `version` | 同 + **`version`（乐观锁）** |
| 缓存 | 规划中 | 无 | 权限判定（未引入） | Redis + 事件失效 | 刻意不缓存 | 只缓存企业快照 | **不缓存** ⚠️ |
| 菜单 | 硬编码（历史） | 硬编码 | 硬编码 | `INITIAL_MENUS` 硬编码 | 硬编码 | 走 `MenuCatalogContributor` | 同（走贡献端口） |
| 表数量 | 少量 | 中等 | 中等 | 中等 | 2 张（分区） | 7 张 | **6 张** |
| 前端侧栏项 | — | — | — | 多项 | 6 项 | 1 项 | **1 项**（`/requirements`）+ 1 个项目内 Tab |
| 前端路由 | — | — | — | — | `/audit/*` | `/projects/*` + `/projects/:id/*` 多模块共享 | `/requirements/*` + **`/projects/:id/requirements`（~~阻塞项 D103~~ **✅ 已修复（提交 `599ab1c`）：子路由可贡献，M07 在自己的 `module.ts` 加 `projectRoutes` 即可**）** |

### 4.1 标 ⚠️ 的差异都是刻意的（**否则会在某次「统一规范」里被抹平**）

| # | 差异 | 理由 | 抹平后的后果 |
|---|---|---|---|
| 1 | **不建 `organization_id`**（用 `project_id` 间接表达归属） | **归属 = 项目的归属，单一真相**（`03-database-design.md` §2.2）。~~若需求也存一份 `organization_id`，就必须保证它与项目的 `organization_id` 始终一致——而项目是可以**改归属**的（M06 有该能力），届时两份数据会不一致，且**不报错**~~ **⚠️ 该论据已被核对推翻（2026-09-21）**：**M06 没有「项目改归属」的能力**——`ProjectController` 的端点全集为 `list` / `my` / `detail` / `create` / `PATCH update` / `transfer-lead` / `archive` / `unarchive`（**无改归属**），`Project` 领域模型中 `organizationId` 只在**构造/重建**路径出现（**无变更方法**），且 `ProjectUpdatedEvent.changedFields` 只会含 `name` / `description` / `startDate` / `targetDate` / `leadEmployeeId`（**从不含 `organizationId`**）。<br>**结论（D17 选 A）不变，但理由须换**：真实的理由是「**归属创建后不可变，因此不存在『两份数据不一致』的现成风险；但一旦 M06 开放改归属，风险立即出现**」——这才是「不存冗余列」的实质理由（避免为将来的一个能力预先埋下静默不一致）。**代价同时变化**：若评审要选 B（存快照），**必须先扩展 M06**（新增改归属命令 + 在 `ProjectUpdatedEvent.changedFields` 中登记该字段），成本高于本稿估计（`10-open-questions.md` §6 E3） | 把「冗余一列方便查询」当成优化，会引入一个**静默的数据一致性问题**。M06 的 `project_member` 存部门快照列是**有明确刷新机制**的（M02 事件），而 `organization_id` ~~没有~~ **在本项目里也不需要刷新——因为项目归属不可变**（2026-09-21 核对）——**两者不能类比** |
| 2 | **数据范围：M07 只消费、不实现** | M07 **拿不到 `project_member` 表**（跨模块），因此**技术上无法**自己实现可见性。且「同一规则只能有一个可信实现」（AGENTS.md）——两份可见性实现分歧时，用户会看到「项目列表里有这个项目，但它的需求列表是空的」 | 若 M07 照抄 M06 的 `ProjectVisibilityResolver`，会出现**两份可见性实现**，且**没有任何测试能发现它们分歧**（因为它们各自都是「正确」的） |
| 3 | **Schema 归属是阻塞项 D43** | `V1__init_schemas.sql` **没有 `requirement` schema**，且其 `project` 注释明确写「项目、需求、任务、缺陷、测试用例（**M06-M09**）」；§36 也未列 `requirement` | 本文档**不重新决策**——D43 必须在评审中裁决（证据支持 `project`，见 `03-database-design.md` §0） |
| 4 | **前端侧栏 1 项 + 项目内 Tab 贡献** | 需求池是**跨项目的视角**（一个侧栏项）；项目内需求是**同一容器的另一个视角**（一个 Tab）。`order: 20` **不是本稿自选的**——M06 的 `project-tabs.ts` 注释已为 M07 预留该位置 | 若照搬「每个页面一个侧栏项」，侧栏会立刻膨胀。若 M07 另选 order，会与 M08 的预留位冲突 |
| 5 | ~~**项目内路由无法贡献（阻塞项 D103）**~~ **✅ 已修复（2026-09-21，提交 `599ab1c`）** | ~~M06 的 `frontend/src/modules/project/routes.tsx` 的子路由**硬编码 6 条**，**没有为 M07 / M08 预留位置**；而 Tab 机制（`projectTabs`）已经就绪~~ **现已改为贡献机制**：`FrontendModule.projectRoutes` + `resolveProjectSubRoutes()`（`frontend/src/app/module-registry.ts`），且 **M06 自己的 6 个子路由也改为走贡献**（`project-routes.tsx` 的 `PROJECT_SUB_ROUTES`） | ~~**「Tab 能贡献，点了会 404」的不对称**。必须引入「路由贡献」机制，或由 M06 在 `routes.tsx` 里加两条占位路由——**两种方案都需评审**（`07-ui-pages.md` D103）~~ **已裁决并落地：采用「路由贡献机制」，M07 只需在自己的 `module.ts` 里加 `projectRoutes`，不改 M06 任何文件**（`10-open-questions.md` §3 R2） |
| 6 | **`path` 用两步插入（`/0/` 占位）** | 需求的 `id` 由数据库生成，而 `path` 含自身 `id`——单条 `INSERT` 无法同时确定两者（`03-database-design.md` §3） | 若照搬 M02 部门树的单步做法，会遇到「`path` 里的自身 id 从哪来」的问题。**M02 的部门 id 是可预知的（雪花/序列提前取号），需求用的是数据库自增，两者不同** |

> **这六条的共性**：它们都是**M07 第一次遇到的新问题**（跨模块可见性委托、跨模块冗余列的风险、多模块共享容器的路由、编码后端生成）。
> **没有先例可循时，正确的做法是「显式偏离 + 记录理由」**，而不是「按最接近的既有模块抄」——
> 后者会把 M06 的「存部门快照」这类**有刷新机制**的正确做法，
> 错误地推广到「也存一份 `organization_id`」这种**没有刷新机制**的不成立场景。

### 4.2 需要其它模块配合的三处（**M07 对外的全部要求**）

| 需求 | 归属 | 为什么必须改对方 |
|---|---|---|
| ~~**新增 `ProjectVisibilityFacade`**~~ **✅ 已交付（2026-09-21，提交 `07d3404`）** | **M06** | M07 拿不到 `project_member` 表，**无法自己实现可见性**。而 M06 的 `ProjectQueryFacade` 的 Javadoc **明确写着「本门面刻意不做可见性（数据范围）过滤」**——因此这不是「M06 少做了一个方法」，而是**必须新增一个门面**（`visibleProjects` / `isProjectVisible` + `VisibleProjects(unrestricted, projectIds, truncated)`）。<br>**✅ 已交付且与本文档的假设逐字一致**（`ProjectVisibilityFacade.java:63` / `:77`、`VisibleProjects.java:39`）——**M07 侧无待办**。<br>**⚠️ 唯一遗留（M06 侧）**：M06 的 `docs/modules/Nexora_Project/04-api-contract.md` **仍未补该契约**（grep 命中 0 处）——**代码已交付、文档未同步**，不阻塞 M07（`10-open-questions.md` §3 R1） |
| **`IamPermissionCatalog` 三处扩表** | **M03** | ① `TENANT_COMMON_CROSS` 追加 `"requirement:"`；② `PLATFORM_ADMIN.crossModulePrefixes` 追加 `"requirement:"`；③ `TENANT_MEMBER.crossModulePrefixes` 追加 `"requirement:view"`。**`ORG_*` 三处不补**（`05-permission-matrix.md` §8 有精确到行的说明）。**注意 O-13**：内置角色默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」），因此**已存在的租户需要一次显式的角色重算或手工补点** |
| **`projectTabs` 已预留 → 但路由未预留** | **M06** | `project-tabs.ts` 的 `order: 20` 已为 M07 预留（**不需要改**）；~~但 `routes.tsx` 的子路由硬编码（**需要改**，或引入路由贡献机制）——**阻塞项 D103**~~ **✅ 已修复（提交 `599ab1c`）**：`routes.tsx` 的子路由已改为**贡献机制**，**M07 不需要改 M06 的文件**（`10-open-questions.md` §3 R2） |

> **一处「M06 的付出让 M07 受益」的具体例子**：M06 当时需要 M04 新增自定义字段的**写入** Facade
> （M04 的 `CustomFieldFacade` 只有读）。**该 Facade 已交付**（`CustomFieldWriteFacade.replaceValues`），
> 因此 **M07 无需要求 M04 改动**。这也是「先做 M06 再做 M07」这一开发顺序（AGENTS.md）的收益。

---

## 5. 数据范围：M07 **消费**而不是**实现**（与 M06 相反）

M06 的 `08-reference-projects.md` §6 说：「**M06 的实现会成为 M07–M09 的模板**」。
**这句话需要一句修正**：M06 是「数据范围的**接入模板**」（如何把快照映射为查询条件），
但 M07 的模板**不是「照抄 M06 的 Resolver」**，而是「**不重复实现，改为消费 M06 的门面**」。

| | M06 Project | **M07 Requirement（本模块）** |
|---|---|---|
| 是否解析 `DataScopeSnapshot` | ✅ 是（`ProjectVisibilityResolver` 纯函数） | ❌ **否**（`05-permission-matrix.md` §7，**含架构测试约束**：M07 的代码中不得出现 `DataScopeSnapshot`） |
| 为什么 | 项目是**可见性的主体**——`project.organization_id` 是项目的固有属性，`project_member` 是 M06 的表 | 需求**没有自己的可见性维度**——需求的可见性**完全等于**其所属项目的可见性（这是一个**函数依赖**，不是一个新规则） |
| M07 的做法 | — | 调 `ProjectVisibilityFacade.visibleProjects(...)` 拿到可见项目 id 集合，再用 `project_id IN (...)` 过滤 |
| 若 M07 自己实现会怎样 | — | 出现**两份可见性实现**（M06 的 Resolver + M07 的 Resolver）。两者分歧时，用户会看到「项目列表里有这个项目，但它的需求列表是空的」——**而两份实现各自都是「正确」的，没有任何测试能发现分歧** |
| 降级（M06 不可用） | — | **读**：降级为「我相关的需求」+ `degradations`（**不是「全部」，也不是「空」**——「全部」是越权，「空」会让用户以为数据丢了）；**写**：**一律失败**（保持「读可降级、写必须失败」） |

> **`DataScopeSnapshot` 的部门展开由谁做**：M06 的 `ProjectVisibilityResolver` 需要
> `Map<Long,String> departmentPathById`（部门路径）。**M07 不接触这一层**——
> 这是 M06 与 M03 之间的接口（`resolveDataScope` + M02 的部门路径）。
> **M07 只拿到「可见项目 id 集合」这个最终结果**，看不到中间过程。这是委托的全部意义。

**判断标准（M04 已确立、M05 沿用、M06 沿用、M07 沿用同一标准）**：

```text
M01 Tenant       → 不适用（租户自身就是最外层）
M02 Organization → 提供者（组织树是维度的来源）
M03 IAM          → 提供者 + 自身元数据不适用
M04 System       → 不适用（配置是租户级的，没有企业维度）
M05 Audit        → 不适用（记录冻结，无活的维度）
M06 Project      → 适用（项目的可见性主体 + 提供者）
M07 Requirement  → **适用，但只消费**（需求的可见性 = 所属项目的可见性，无独立维度）
M08 Task/Issue   → 预计同 M07（任务归属需求或项目）
```

---

## 6. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| **D111** | 是否参考 Plane 的领域模型 | **只参考「工作项的通用能力」**（层级 / 评论 / 附件 / 活动流 / 状态分组）；**不参考** API、表结构、工作流 | 全面参考（Plane 无 Requirement 实体，全面参考会把 M08 的语义混进 M07）／不参考（放弃 §9 指定的参考项目） |
| **D112** | **Plane 没有「需求」实体**这件事如何处理 | **明确写进本文档 §0.2**，并把 M07 的参考面限定为「工作项通用能力」的子集；业务语义（评审 / 确认 / 变更 / 模板）由 §17 独立推导 | 假装 Plane 的 Issue 就是本项目的需求（会得出「Plane 有无限层，所以 M07 也该有」这类错误推论） |
| **D113** | 是否照搬项目级可配置状态（Plane `State`） | **不照搬**（§17 明确 8 态；M04 `sys_custom_status` 无 Facade，M06 的 D7 已确立） | 照搬（需先改 M04，且会让状态机无法被静态保证） |
| **D114** | 是否照搬可配置工作项类型（Plane `IssueType`） | **不照搬**，用固定 3 值 `RequirementType` | 照搬（`depth` 约束将无法用 CHECK 静态校验） |
| **D115** | 层级深度：**3 层** vs 无限层 | **3 层 + 物化路径 + `depth`**（`EPIC`/`STORY`/`SUBTASK`）。**理由是主动收缩，不是跟随 Plane**（§3.3；~~`01-module-design.md:301` 的「与 Plane 一致」表述待 P7 核对后改写~~ **已标记为待改写**） | 无限层（会被当成任务列表，且移动的子树更新代价不可控）／2 层（表达不了「需求拆解」） |
| **D116** | 是否采纳 Intake（外部收件箱） | **不采纳**（外部提交者身份模型与租户模型冲突；§17 的「**内部**需求发布」本身就限定是内部） | 采纳（需引入非租户用户模型） |
| **D117** | 是否采纳 HTML 活动流（Plane `IssueActivity`） | **不采纳**，用结构化 `ChangeSet`（`requirement_change_log`） | 采纳（HTML 无法查询、无法审计、无法做字段级 diff） |
| **D118** | 评论是否支持多级嵌套 | **一级回复**（`COALESCE(parent_comment_id, id)`） | 多级嵌套（UI 无法表达；P10 将核对 Plane 的做法） |
| **D119** | 附件是否存 URL | **只存 `storage_key`**，不存 URL | 存 URL（事实分散 + URL 会过期）。**2026-09-21 核对补充（P11）**：Plane 也**不存 URL**（`IssueAttachment.asset` 是 `FileField`，URL 由 `FileAsset.asset_url` 运行时拼出）——**因此这不是「与 Plane 的差异」，而是「机制借鉴，实现不同」** |
| **D120** | 需求 → 任务的自动转换 | **不做**（跨模块写入，违反模块边界）；§17 只要求「关联任务」，**不要求「生成任务」** | 做（需 M08 先提供 Facade；本阶段 M08 未交付） |
| **D121** | 是否登记 Linear / Jira 为参考项目 | **不登记**（闭源 / 专有，无源码可看且 License 不兼容），仅作为**设计判断的旁证**单列（§1 的「间接参考」） | 登记（会让「参考项目清单」失去意义——清单的价值在于「能合法地看到什么」） |
| **D122** | 是否引入 License 扫描工具 | **不引入**，**沿用 M06 的 D132**（M07 不重新决策）；但**新增一条人工规则**：PR 出现 `plane` / `makeplane` 或 Plane 特有命名 → 拒绝合入 | 引入（依赖树无 copyleft，且工具发现不了「参考项目被误复制」这个真实风险） |

> **D115 是本节最需要被评审看见的一条**：~~它的**理由是错的**（引用了一个未核对的 Plane 事实）。~~
> **✅ 2026-09-21 已核对并修正**：P7 的结论确为「Plane 无独立 Epic 实体」，
> 且 P8 进一步证实「`Issue.parent` 无深度限制（即**无限层**）」——**D115 原本的理由确实写错了**。
> 已按 §3.3 第二分支改写 `01-module-design.md:301`，并把理由改为「本项目的主动收缩」。
> **决策本身（3 层）不变**。
> 本稿把它显式标出（而不是悄悄改掉），因为**发现并公开一处错误的理由，比悄悄修正更有价值**——
> 它证明「参考项目核对」这件事确实可能推翻已有假设（M06 的 E3/E6 已经证明过一次，**这是第二次**）。

---

## 7. 编码阶段的第一步（**动作清单**）

> **✅ 本清单已于 2026-09-21 执行完毕**（第 1–5、7 条）。
> **执行方式的一处偏离**：本机 `git clone https://github.com/makeplane/plane` **不可用**
> （GitHub 443 连不通），改用 **HTTP 直接取原始文件**（`raw.githubusercontent.com`）——
> **取到的仍是仓库源码本身，属一手来源**，未使用任何博客或二手总结。
> **核对版本已固定**：commit `02c19e1341d93141e8ad7b3278298adce208bafc`（`preview`）。
> 第 6 条（PR 描述）**待 PR 时执行**。

```text
☑ 1. 取得 Plane 源码（只读，不进本仓库、不进 .git）
     ⚠️ git clone 在本机不可用 → 改用 raw.githubusercontent.com 直接取文件
     核对路径：apps/api/plane/{db/models, api/serializers, app/serializers, api/views}/
     分支 preview，commit 02c19e1（固定版本）

☑ 2. 按 §3.2 的 P7–P11 逐条核对，记录结论与源码位置（见 §3.2 表）
     **只核对 Issue 侧**；Project 侧（P1–P6）已由 M06 完成（2026-09-18），不重做
     ⚠️ 一项「无法核对」：IssueType 的默认种子数据（未穷举 84+ 个迁移文件）——
        不影响任何决策，见 10-open-questions.md §2.2

☑ 3. 用结论更新本文档 §3.1 / §3.2 / §3.3 / §3.5 / §6，并写入核对日期

☑ 4. **回写 `01-module-design.md:301`**
     P7 的结论是「Plane 无独立 Epic 实体」→ 已把该行改为
     「与 Plane 的『工作项可自引用成树』机制一致；**3 层是本项目的主动收缩**」

☑ 5. 未在本仓库留下任何 Plane 源码副本（核对全程只读，未落盘）

☐ 6. 在 M07 的 PR 描述里写明：
     - 参考了 Plane 的哪些**概念**（不是代码）
     - 表名 / 类名 / API 路径来自 §17 与 §44，与 Plane 无关
     - 未复制任何代码 / SQL / CSS / 组件名
     - **未使用** Plane 特有命名（IssueLite / CycleIssue / IntakeIssue / IssueActivity / StateGroup）

☑ 7. P7–P11 的结论与本文档的假设**有冲突**（P7），已更新文档；
     **P8–P11 与假设不冲突，但 P11 的定性需修正**（由「差异」改为「机制借鉴」）。
     受影响的决策**已逐一核对，结论均不变**（见下表）。
```

> **第 7 条是最容易被跳过的一条**：查证的价值在于**可能推翻假设**。
> 若查证只是为了「确认自己是对的」，那不如不查。
> **本文档明确列出「若结论冲突则需重新评审的决策」**（**2026-09-21 已逐条核对**）：
>
> | 查证项 | 若结论冲突 → 需重新评审 | **核对后的实际结论** |
> |---|---|---|
> | **P7** | D115 + **`01-module-design.md:301` 的措辞**（§3.3） | **冲突**：Plane 无 Epic 实体 → 措辞已改写；**D115 的 3 层决策不变** |
> | **P8** | `02-domain-model.md` 的环检测（`path.isAncestorOf`）与 `depth` 上限；`03-database-design.md` 的 `path` 前缀匹配索引 | **不冲突**：Plane 无深度限制 / 无环检测 → 本项目的设计是**主动加固**，全部保留（且理由更充分） |
> | **P9** | `02-domain-model.md` 的状态流转表（「不允许跳步但允许 `SUBMITTED → APPROVED`」这一判断） | **不冲突**：Plane 不校验跨 group 跳转 → 本项目的状态机**无先例**，是主动加固，全部保留 |
> | **P10** | `02-domain-model.md` 的「评论一级回复」与 `03-database-design.md` 的 `COALESCE(parent_comment_id, id)` 唯一索引 | **不冲突**：Plane 支持嵌套 → 本项目是**主动收缩**，设计全部保留 |
> | **P11** | `02-domain-model.md` 的附件「只存 `storage_key`、不存 URL」约定；`03-database-design.md` 的附件表列 | **不冲突**：Plane 也**不存 URL** → 设计全部保留；**但 §3.1 / D119 的「差异」定性需改为「机制借鉴」** |
>
> **结论：5 项查证中，只有 P7 推翻了假设（措辞级），没有任何一项推翻设计决策。**
> 完整查证记录见 `10-open-questions.md`。
