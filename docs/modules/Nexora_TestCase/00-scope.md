# Nexora_TestCase　M09　范围与待决事项

> **状态**：**设计阶段的第 0 步** —— 先定范围与待决项，再写 9 份设计文档，最后编码。
> **依据**：实施文档 §19「M09 TestCase」；开发顺序第 9 步（`Task / Issue / TestCase` 三者并列的最后一环）。
> **本文件的作用**：把「编码前必须定的事」一次性摊开。
> M07 / M08 的经验是：**待决项在编码后才发现，代价是返工**；
> 在编码前集中提出来，代价只是回答几个问题。

---

## 零点五、本文件与 M08 同名文件的一处**结构差异**（先说清楚）

M08 的 `00-scope.md` **第一至七节是先写的、第八节是「⚠️ 更正」**——
因为那篇初稿是在**没有查看既有骨架**的情况下写的，写完才发现方向错了
（它建议「Issue 建模为 Task 的类型」，而 `backend/modules/Nexora_Issue` 骨架早就存在）。

**M09 这篇反过来**：**第一至七节就是按已核实的事实写的**，没有「更正段」。
原因是 M08 的教训已经沉淀成了 `ROADMAP.md` §5.1 的准入检查第 2 条
——「**仓库里已有什么？**（读 `backend/modules/`、`application.yml`、`pom.xml`）」。
**本文件是第一个按那条纪律写出来的 `00-scope.md`。**

所以本文件的第一节**不是「我建议的边界」，而是「仓库事实划定的边界」**。

---

## 一、模块边界

### 1.1 纳入（实施文档 §19）

§19 的「业务」一栏是 **15 项**，逐项归位如下：

| # | §19 原文 | 本模块的落点 |
|---|---|---|
| 1 | 测试项目 | `TestProject` 聚合（可选分层：一个大测试项目可拆多个子项目） |
| 2 | 测试套件 | `TestSuite` 聚合（**用例的分组容器**，树形） |
| 3 | 测试目录树 | **不独立建模** —— 就是 `TestSuite` 的层级（`parent_id` + `path`），照抄 M07/M08 的物化路径 |
| 4 | 测试用例 | **`TestCase` 聚合（本模块主实体）** |
| 5 | 前置条件 | `TestCase` 的属性（`precondition`，长文本）**＋** 步骤级前置（见 §1.3 的说明） |
| 6 | 测试步骤 | `TestCaseStep` —— **`TestCase` 的内嵌集合（不是独立聚合）**，见 §1.3 |
| 7 | 预期结果 | **`TestCaseStep` 的属性**（每步一个 `expectedResult`）**＋** 用例级 `expectedResult` |
| 8 | 优先级 | `TestCase.priority`（M04 `PRIORITY` 字典的 item code，**不新增字典**） |
| 9 | 标签 | `test_case_tag` 中间表（标签**定义**在 M06 的 `project_label`，本模块只存引用） |
| 10 | 用例状态 | `TestCaseStatus` 状态机（§3） |
| 11 | 用例版本 | `test_case_version` **快照表**（只追加、不可变），见 §3 D4 |
| 12 | 附件 | `TestCaseAttachment` 聚合（**本阶段只登记元数据，不做上传**，与 M07/M08 同） |
| 13 | 需求关联 | `test_case.requirement_id`（**单值外键**，见 §3 D3） |
| 14 | Issue 关联 | `test_case.task_id`（**单值外键**，见 §3 D3） |
| 15 | 项目关联 | `test_case.project_id`（**NOT NULL**，用例必然属于一个项目，见 §3 D2） |

**§19「核心表」是 8 张**（**不是 9 张**，这一条要写清楚，否则编码时会多建一张表）：

```text
test_project          测试项目（本模块的「项目层」容器）
test_suite            测试套件（树，含「测试目录树」）
test_case             测试用例（主表）
test_case_step        测试步骤（用例的内嵌集合）
test_case_version     用例版本快照（只追加）
test_case_tag         用例 ↔ 标签（中间表）
test_case_link        用例的外部链接（见下方「一处必须澄清」）
test_case_attachment  附件元数据
```

> **一处必须澄清：`test_case_link` 不是「关联关系表」**
> 它的名字容易让人以为它承担「需求关联 / Issue 关联」。
> **实际不是** —— §19 的业务清单里，需求关联与 Issue 关联各自被列成**独立的一项**，
> 而核心表里只有 `test_case_link` 一张「link」表。
> 两者若都挤进 `test_case_link`，就必须用 `link_type` 区分，
> 而「需求」与「任务」的**目标实体不同、级联语义不同、写入方向不同**（见 §3 D3），
> 塞进一张表会让「外键指向哪张表」变成一个运行期才知道的事实。
>
> **本稿的判定**：`test_case_link` 指**用例的外部链接**（`url` + `title`，
> 如「这条用例对应的脑图 / 设计稿 / 外部平台用例」），**与实施文档 §19 的
> 「外部测试项目接入预留」是同一件事的两半**；
> 「需求关联 / Issue 关联」用 `test_case` 上的两个**可空外键列**表达（§3 D3）。
>
> ⚠️ **这一条属于「对实施文档的解读」，不是原文逐字规定** —— 已登记为
> `01-module-design.md` §14 的待评审项，请评审时确认。

### 1.2 不纳入（**要写清楚，否则会被误加进 M09**）

| 项 | 归属 | 说明 |
|---|---|---|
| **Test Runner / Agent** | **独立执行服务，不由 M09 主应用实现** | Runner/Agent 与主控分进程；主应用只负责控制面、租户隔离、签名 Webhook 与结果归一化 |
| **自动化测试执行** | 外部执行服务 | M09 不执行脚本、不加载外部代码，Provider 通过配置化 HTTP 适配器接入 |
| **测试环境管理** | 不归 M09 | 归 M10/M11/M14 的领域；M09 只保存执行环境快照 |
| **性能测试** | 外部执行服务 | 结果回传仍必须遵守 TestRun/TestRunItem 归一化契约 |
| **E2E 执行** | 外部执行服务 | M09 不直接启动进程 |
| **测试结果采集** | **控制面已实现** | 通过唯一的 `HttpTestProvider` 对接外部执行服务；签名 Webhook、时间戳重放保护、eventId 幂等、tenant/provider/externalRun/item 校验和结果归一化已接入；执行服务本身另行部署 |
| 测试执行记录 / 报告 | **执行记录与测试项目报告已实现** | `project.test_run` / `test_run_item` / `project.test_run_execution` 是人工与外部执行的统一记录；测试项目报告由 TestCase 模块按全部轮次明细聚合，需求维度报告暂未提供 |
| 用例评审流（Review 工作流） | **不做** | §19 未列；`TestCaseStatus` 里**不放** `REVIEWING`（见 §3 D5） |
| 测试用例目录树的操作细节（拖拽排序） | **不做** | 与 M08 §15.3「不做看板配置」同一取舍 |
| 附件**上传**（对象存储） | M19 Storage | §19 列了「附件」，但上传能力归 M19。本阶段只登记元数据（M07/M08 同） |

> **当前实现边界**：主应用不执行脚本，也不部署 Runner/Agent；它实现执行控制面、执行记录、测试项目报告聚合和结果回调接收。外部 Runner/Agent 仍未实现，由独立执行服务负责；需求维度报告暂未提供。
> V906 新增 `test_run_execution` 与 `test_run_webhook_event`，并为执行明细增加 `external_item_id`。

### 1.3 `TestCaseStep` 为什么是**内嵌集合**、`TestCaseAttachment` 为什么是**独立聚合**

这是本模块**唯一**需要逐条「先划清」的地方（对应 §19 的第 5/6/7/12 项）：

| 东西 | 建模 | 判据 |
|---|---|---|
| **`TestCaseStep`** | **内嵌集合**（`test_case_step` 表，随用例整体替换） | 步骤**没有独立生命周期**：它不单独创建、不单独删除、没有自己的权限点。**步骤的顺序是它的一部分**（`step_no` 连续、无空洞），且「步骤的完整性」是**用例的不变式**（「用例至少 1 步」）—— 这三点都指向内嵌集合 |
| **`TestCaseAttachment`** | **独立聚合** | 附件有**自己的生命周期**（`PENDING` / `READY` / `FAILED` 上传状态机）与**自己的权限点**（`testcase:attachment:delete`）；把附件做成内嵌集合会让「读用例详情」被迫带上全部附件行 |
| **`TestCaseTag`** | **中间表**（不是聚合） | 标签定义在 M06，本模块只存引用；关联**没有独立生命周期**（随用例生灭） |
| **`TestCaseVersion`** | **独立聚合**（只追加） | 版本快照**有自己的生命周期**（一旦生成不可变、可能被单独删除以释放空间），且**数量可能远大于用例数**（每次关键变更一版）。与 M08 的 `TaskChangeLog` 同一取舍：**用仓储接口的形状强制不可变**（不提供 `update`） |

> **判据（与 M07 §1.1、M08 §1.1 同一判据）**：
> **「它有没有独立于父实体的生命周期与不变式？」**
> 步骤没有 → 内嵌集合；附件 / 版本有 → 独立聚合。

### 1.4 状态机

```
DRAFT ─▶ ACTIVE ─▶ DEPRECATED
   └────────┴──────────▶ ARCHIVED
```

**只有 4 个状态，比 M07 / M08 都少**。理由见 §3 D5。

---

## 二、模块命名（**已由既有骨架决定，不需要拍板**）

实施文档 §19 的标题是「**M09 TestCase**」，AGENTS.md 要求模块对外名称统一为
`Nexora_<模块名称>`，既有骨架已经建好 **`Nexora_TestCase`**。

| 方案 | 模块名 | 状态 |
|---|---|---|
| **A** | **`Nexora_TestCase`** | ✅ **既有骨架已如此** —— `backend/modules/Nexora_TestCase/`、`backend/pom.xml:53`、`application.yml:149-151` 三处一致 |
| B | `Nexora_Test` | 与既有骨架不一致，改造成本无收益 |

> **这一节没有「请回」** —— 与 M08 的 `00-scope.md` §2 不同。
> **M08 那次的教训**：模块名这类问题，骨架里早有答案，**不需要问，只需要查**。

---

## 三、核心建模决策

> **本节写的是「已经查实并已拍板」的结论，不是「建议 + 请回」。**
> 三项关键决策已由项目方拍板（见 §3.0），其余由既有事实决定。

### 3.0 ⭐ 已拍板的三项（**本文件最重要的三行**）

| # | 决策 | 拍板结果 | 为什么要显式写下来 |
|---|---|---|---|
| **D3** | 用例与「需求 / Issue」的关联形态 | **单值外键 reference** —— `test_case.requirement_id` / `test_case.task_id` 各一个**可空外键列** | M07 §118 与 M08 §139 的文档里**早就写好了这两个列名**（原文：「M09 的 `test_case.requirement_id`」「M09 的 `test_case.task_id`」）。若改成中间表，**要回改 M07 / M08 两份已交付文档**，且与它们的既有断言冲突。**既有事实优先** |
| **TestProvider** | 外部执行服务接入契约 | `api` 包中的结构化端口；当前唯一实现为 `HttpTestProvider`，只发起受配置和签名保护的 HTTP 请求，不执行脚本 |
| **推进方式** | 9 份文档怎么写 | **一次性写全 9 份**（不先出 `00-scope` 再等确认） | 见 §7 |

### 3.1 D1　用例的层级：挂在「测试套件」下，还是「测试项目」下？

**结论：`TestCase` 同时有 `test_project_id`（必填）与 `test_suite_id`（可空）。**

| 列 | 可空 | 为什么 |
|---|---|---|
| `test_case.project_id` | **否** | 与 M07/M08 的「必然属于一个项目」同理：项目决定**可见性**。用例若不属于项目，就**无法用 M06 的可见性判定保护它** |
| `test_case.test_project_id` | **否** | **测试项目是本模块内的必填容器**（§19 第 1 项）。一个项目的用例必然属于该项目下的某个测试项目 |
| `test_case.test_suite_id` | **是** | 用例**可以还没分组**（新建后直接躺在测试项目下）。要求必填会迫使前端先建套件才能建用例 —— 而「先记下来，回头再分」是真实用法 |

> **`test_suite_id` 可空带来的一个必须处理的边界**：套件被删除时，
> **其下用例不随之删除，而是退回到「未分组」**（`test_suite_id → null`）。
> 这要求库层外键是 `ON DELETE SET NULL` 而**不是** `CASCADE` ——
> 这是 M09 与 M07/M08 树结构的一处**关键差异**（那两处是子树整体移动、不删）。
> 落到 `09-test-plan.md` §3 的集成用例。

### 3.2 D2　数据库 schema

**结论：`project`** —— 与 M06/M07/M08 一致。

依据：`V1__init_schemas.sql` 的 `project` 注释逐字写着
「项目、需求、任务、**测试用例**（M06-M09）」
—— **测试用例本来就在 `project` 里**。M09 落进去**零迁移成本**。

> **这条让 O-14 对 M09 不构成阻塞**：O-14（M05 迁 `audit` schema）已结案（`0a5fc22`），
> 且即便未结案也不影响 —— M06–M09 用 `project` 是 `V1` 里已经写明的。

### 3.3 D3　用例 ↔ 需求 / Issue 的关联：**单值外键**（**已拍板**）

```sql
test_case.requirement_id  bigint  NULL   -- 关联需求（M07），可空
test_case.task_id         bigint  NULL   -- 关联任务/缺陷（M08），可空
```

**为什么是单值外键而不是中间表**（三条理由，按强度排序）：

| # | 理由 |
|---|---|
| 1 | **M07 / M08 的已交付文档就是这样写的**，而且是**明文承诺给了 M09**：M07 `01-module-design.md:118`「需求关联测试用例 \| **M09（反向）** \| M09 的 `test_case.requirement_id`」；M08 `01-module-design.md:139`「M09 的 `test_case.task_id`」。**既有事实优先于我的设计偏好**（AGENTS.md 信源优先级第 1 条） |
| 2 | **测试用例的真实粒度是「一条用例验证一件事」**。它很少同时覆盖多个需求；即使覆盖，业界的做法也是**拆成两条用例**（否则「这条用例失败了，是哪个需求没满足」无法回答）。多对多在这里是**为了可能性而付复杂度** |
| 3 | **级联语义在中间表里无法表达**。需求被取消时，指向它的用例应该怎么办？**单值外键可以让「一条用例挂一条需求」这个事实在库层可查**；中间表则要先查关联行再判断 |

**代价（如实登记）**：

- **一条用例只能挂一条需求、一个 Issue**。若将来真的需要多对多，**这是一次带数据迁移的破坏性变更**。
- 缓解：**「反向」查询不受影响** —— 「这个需求有哪些用例」用
  `WHERE requirement_id = ?` 索引查，**没有 N+1**（与「需求 → 任务」那处多对多的体验一致）。
- **不能挂 Issue 又要挂 Task 的同一次关联分两次写**：由于是两列，本来就分得开。

> **一处刻意的设计**：**`requirement_id` 与 `task_id` 可以同时非空**（一条用例既验需求又关联缺陷）
> —— 这**不需要额外的约束**，因为两列的关系是「各自独立可选」而不是「二选一」。
> **但「两列都必须与用例同项目」是强制不变式**，且**必须在写关联前校验目标可写**
> （见 §4.2）。

### 3.4 D4　用例版本：**全量快照表**（只追加）

**结论**：`test_case_version` 存**用例的完整快照**（`jsonb` 或结构化列，见 D4a），
每次「关键变更」生成一版，**只追加、不可变**。

| 方案 | 说明 | 取舍 |
|---|---|---|
| **A（采纳）** | **全量快照** | 读一版 = 一次查询；存储放大（用例含步骤，一版可能几 KB）。§19 明确把「用例版本」列成独立一项业务，说明**它要能被完整还原** |
| B | 差异（diff） | 存储小；但还原要重放全部历史，且**步骤顺序的 diff 极易出错** |
| C | 只记版本号 + 变更时间 | **不叫版本管理** —— 无法回答「上一版这条用例的步骤是什么」 |

**D4a　快照的存放形态：`jsonb`**

这是本模块**从 M08 继承的最大差异**：M08 的 `03-database-design.md` §2.4 明确写
「**没有 `jsonb` / 数组 / `inet` 列**」，而 M09 **必须用 `jsonb`**（快照的列集合会随用例字段演进）。

> ⚠️ **这正是 `00-scope.md` §5 坑 #5 的落点**：
> 「**jsonb 列用 varchar 写 → PostgreSQL 静默拒绝**」（M04 真实踩过，
> 功能从交付起就是坏的，且**无任何报错**）。
> **M09 是本项目第二个使用 jsonb 的模块**（第一个是 M04 的自定义字段），
> 因此 `09-test-plan.md` 必须有**「含 jsonb 列的写入 + 读回」的专项用例**。

**D4b　什么算「关键变更」（触发版本快照）**

| 触发 | 记版本 | 理由 |
|---|---|---|
| 步骤增删改 | ✅ | 步骤是用例的**执行语义**，改了步骤等于换了一条用例 |
| 预期结果变更 | ✅ | 同上 |
| 前置条件变更 | ✅ | 同上 |
| 标题 / 描述 / 优先级 / 标签变更 | ❌ | 这些是**元数据**，变更记录（`test_case_change_log`）能回答「谁改了什么」；为此生成版本会让版本数爆炸 |

> **这条边界必须写死**：不写死的话，「每次保存都生成一版」是**最容易实现**的做法，
> 而它会在一周内把 `test_case_version` 撑成热表。

### 3.5 D5　状态机只有 4 个状态（**本模块的一处主动收缩**）

```
DRAFT ─▶ ACTIVE ─▶ DEPRECATED
   └────────┴──────────▶ ARCHIVED
```

| 状态 | 含义 |
|---|---|
| `DRAFT` | 草稿，**还没准备好被别人用**。可自由改 |
| `ACTIVE` | 生效，可被执行（但本阶段无执行能力，见 §1.2） |
| `DEPRECATED` | 已过时，**保留可查**（历史测试记录要能追溯到它） |
| `ARCHIVED` | 归档，**从默认列表消失**，只能显式查 |

**为什么不像 M07/M08 那样有七八个状态**：

- §19 的业务清单里**没有任何工作流项**（没有「评审」「批准」「驳回」）
- §19 的**不实现清单**里有「测试结果采集」—— 没有执行，就没有「通过 / 失败」
  这类**由执行结果驱动的状态**
- **不为「看起来也应该」而加状态**（M08 §2.2.2 的同一纪律：`INCIDENT` 不支持
  `REOPENED`/`VERIFIED`，因为 §18 只点名了 Bug）

> **终态只有 `ARCHIVED` 一个**（`DEPRECATED` **不是终态**，它可回到 `ACTIVE`）。
> 这条与 M08「终态是三元集合」不同，但对本模块是**正确的** ——
> 「过时的用例被重新启用」是真实场景（需求回归）。

### 3.6 D6　`TestProvider`：结构化外部执行端口

实施文档 §19 原文：

```java
public interface TestProvider {
    void createRun(...);
    void getRun(...);
    void cancelRun(...);
}
```

**按原文定义，落在 `com.nexora.testcase.api` 包，无实现。**

> ⚠️ **但这与 `ROADMAP.md` §5.2.1 的第 3 条自检冲突**：
> 「**每个『存在但零调用方』的方法都要么接线、要么删掉**」
> —— 对应 O-37（快照刷新方法零调用方 → 可见性错位）。
> `TestProvider` 按定义就是**零调用方、零实现**的。

**本稿的处置（三步，缺一不可）**：

| 步 | 做法 |
|---|---|
| 1 | 接口**留在 `api` 包**（它是跨模块契约的一部分，未来由 M22/M23 的插件实现） |
| 2 | **`package-info.java` 与接口 Javadoc 必须写明「本阶段故意无实现」**，并给出未来实现方的位置 |
| 3 | **加一条守卫测试**：断言 `TestProvider` **没有**实现类。**若将来有人贸然加了一个只做半截的实现，这条测试会红** —— 这正是 O-37 要防的形态<br>⚠️ **2026-10-27 补记**：本条**长期只写在文档里、测试并不存在**（全仓零测试提到 `TestProvider`）—— 核实后**已补上**：`TestCaseArchitectureTest` 的 **`TestProvider没有实现类`**（09 用例 **212**）与 **`TestProvider没有调用方`**（用例 **213**）。**红验证已做**（塞一个 `implements TestProvider` 的类 ⇒ 两条都报红） |

> **另一种做法（不做）**：把 `TestProvider` 放到 `com.nexora.testcase.infrastructure.plugin`，
> 认为「没实现的接口不算契约」。**不采纳** —— §19 明确说它服务于
> 「**外部**测试项目接入」，**外部**接入的第一件事就是**把契约暴露出来**；
> 藏在 infrastructure 里等于「没有对外承诺」，与 §19 的意图相反。

### 3.7 D7　本模块**不做缓存**（与 M07/M08 一致）

理由：M09 的读多写少程度**远低于** M07/M08（测试用例不是每个页面都读的实体），
而缓存带来的**失效复杂度**（用例挂了新需求要失效哪个缓存？）**高于收益**。

> 与 M08 §8.2 同一判断。**若将来要加缓存，必须先回答「失效路径全不全」**。

---

## 四、可直接复用的既有机制（**不要再实现一遍**）

> AGENTS.md：**同一规则、状态机、权限判定、配置读取逻辑只能有一个可信实现。**

| 机制 | 来源 | 怎么用 |
|---|---|---|
| **可见性判定** | M06 `ProjectVisibilityFacade` | **完全复用**，不要在 M09 里自己算（M08 §4.2 同） |
| **治理者规则（数据范围 `ALL` = 项目 `OWNER`）** | M06 决策 D78 + `governor` 标记 | 复用。**注意前端要拿到 `governor` 才能正确放开按钮**（O-25 的两轮教训：详情已修、列表是遗留项） |
| **`CommandSupport`**（二次确认 + 审计 + 事件发布） | Core（`com.nexora.core.application`） | **写操作必须走它**。⚠️ `requireConfirmed` 收的是**包装类型 `Boolean`**（O-31 的修复），**不要**在传参前自行 `Boolean.TRUE.equals(...)` 归一 |
| **`Result` / `PageResult` / `PageSlice` / `Degradation`** | Core | ⚠️ **三个类型的分工必须分清**（见 §4.1） |
| **`allowedActions`** | M07 / M08 的做法 | 详情接口直接返回「当前状态允许的流转」，**前端不必维护状态机副本** |
| **物化路径 + `depth`** | M07 `RequirementPath` / M08 `TaskPath` | 测试套件层级照抄。⚠️ **`depth` 是 0-based，根 = 0**（M07 踩过差 1 的坑） |
| **两步插入（`path` 回填）** | M07 决策 D53 / M08 §3.5 | `path` 的末段必须等于自身 `id`，而 `id` 由序列生成 → **同一事务内先插 `/0/` 再回填**。`/0/` 是**合法中间态**，**不要写拒绝它的 `CHECK`** |
| **乐观锁 `version`** | M07 / M08 | 状态流转必须带 `version` |
| **`TenantContextInterceptor`** | M03（O-18 已修复） | 租户从请求头进上下文，**不要自己解析** |
| **错误码契约** | M07 `RequirementApiErrorCode` / M08 `TaskApiErrorCode` | 本模块照建 `TestCaseApiErrorCode`。⚠️ **M08 的 HTTP 状态取 503 而 M06/M07 取 500**，见 §4.3 |
| **`IamPermissionCatalog`** | M03 | 新权限点**必须登记进这里**，否则**无人持有**（O-13 的教训：表现为「管理员看不到菜单」，且无从排查） |
| **路由注册守卫** | M08 `RouteRegistrationTest` | 契约里的每条路由都要有注册断言 |

### 4.1 ⚠️ 分页三个类型的分工（**D60 的坑，必须逐字写清**）

**这是本会话刚更正的判断，M09 是第一个「可以按正确结论写」的模块**：

| 类型 | 包 | 形状 | 用在哪 |
|---|---|---|---|
| **`PageResult<T>`** | `com.nexora.core.common.response` | `records` / `page` / `pageSize` / `total` | **HTTP 上线类型**（对应实施文档 §45） |
| **`PageSlice<T>`** | `com.nexora.core.common.pagination` | `items` / `total` / `pageNumber` / `pageSize` | **应用层 / 领域层内部类型** |
| `Degradation` | `com.nexora.core.common.response` | `dependency` / `impact` / `hint` | 降级标记 |

**两条硬规则**：

1. **普通分页列表（用例列表、套件列表）的响应体一律 `records`** ——
   即 `Result<PageResult<XxxResponse>>`。**`PageSlice` 不出现在 HTTP 响应里。**
2. **嵌套集合（用例的步骤）用 `items`** —— 因为那不是「一页数据」，
   而是「挂在父对象上的一个集合」，**没有分页语义**。

> **D60 的原文判反了**：它曾把 `PageSlice`（内部类型）当成上线类型。
> 更正的完整依据见 `Nexora_Task/04-api-contract.md` §1.2 与
> `Nexora_Requirement/04-api-contract.md` §1.1/§14 的 D60 表行。
> **M09 直接按更正后的结论写，不重复这个错误。**

### 4.2 ⚠️ 写关联前必须校验目标可写（**fail-closed**）

M09 是**唯一反向写入 M07 / M08 关联的模块**，因此这条是本模块**最重要的跨模块约束**：

| 写什么 | 必须先调 | 位置 |
|---|---|---|
| 写到 M07 的关联（`requirement_id`） | `RequirementQueryFacade.isRequirementWritable(tenantId, requirementId)` | `com.nexora.requirement.api` |
| 写到 M08 的关联（`task_id`） | `TaskQueryFacade.isTaskWritable(tenantId, taskId)` | `com.nexora.task.api` |

**两个方法的边界（逐条已核实）**：

- **目标不存在 → `false`**（与「存在但不可写」**同一个值**，刻意不区分 ——
  否则 Facade 变成可枚举 id 空间的存在性探针）
- **被依赖模块不可用 → `false`（fail-closed）**：拿不到归档状态就无法证明「可以写」
- **没有写方法**：M09 **不得**跨模块写需求 / 任务。需要联动时**订阅事件**

> **M08 已经为本模块准备好了**：`TaskQueryFacade.isTaskWritable` 的 Javadoc 原文
> 「**供 M09 在写关联前快速判定**」—— 这个方法是**为 M09 加的**，不要绕开它。

### 4.3 ⚠️ `TestCaseApiErrorCode` 的 HTTP 状态要与 M08 对齐，还是与 M06/M07 对齐？

**已核实的不一致（如实登记，不粉饰）**：

| 模块 | `API_DEPENDENCY_MISSING` 的 HTTP 状态 |
|---|---|
| M06 `ProjectApiErrorCode` | `500`（`INTERNAL_SERVER_ERROR`） |
| M07 `RequirementApiErrorCode` | `500`（`INTERNAL_SERVER_ERROR`） |
| **M08 `TaskApiErrorCode`** | **`503`（`SERVICE_UNAVAILABLE`）** |

**M08 在自己的 Javadoc 里明确说了这件事**（原文）：
「契约 §13.4 声称的『与 M06/M07 同源』在 HTTP 状态这一点上不成立」，
并说明取 503 的理由是「依赖不可用」的标准语义。

**M09 的取舍：取 `503`，与 M08 一致。** 理由：

- M09 与 M08 是**同一类调用方**（都是「写关联前快速判定」的消费者），
  **两者面对同一套依赖不可用场景**，取不同状态会让前端要写两套分支
- 若将来统一为 500，应**同时改 M06 / M07 / M08 / M09 四处**
  （M08 的 Javadoc 就是这么写的：**不应只改一处**）
- **这仍然是一处未消除的不一致**，登记为 `01-module-design.md` §14 的待评审项

---

## 五、从 M01–M08 继承的「必须避免」清单

这些是前八个模块真实踩过的。**M09 的测试计划里每一条都要有落点**：

| # | 坑 | 来源 | M09 的断言方式 |
|---|---|---|---|
| 1 | 静默 SQL 错误：`count` 复用带 `ORDER BY` 的包装器 → 500 | M05 O-26 | 统计接口用**真实前端入参**测 |
| 2 | 物化路径 `depth()` 差 1 | M07 | 断言套件树：根 = 0、子 = 1 |
| 3 | 前缀查询方向写反 → 静默空集 | M05 | 断言「能查到子树」 |
| 4 | 尾斜杠缺失 → 相邻编号误命中 | M07 | 构造**兄弟**节点测（**链测不出来**） |
| 5 | **jsonb 列用 `varchar` 写 → PostgreSQL 静默拒绝** | M04 | **本模块必测**（`test_case_version.snapshot`）,见 §3.4 D4a |
| 6 | 权限点没登记进 `IamPermissionCatalog` → 无人持有 | M04/M05 O-13 | 断言「每个权限点至少被一个内置角色持有」 |
| 7 | 契约里的路由没注册 | M08 | 路由注册测试 |
| 8 | **前端漏传必需头** | M06/M07 | **真实浏览器验证**（curl 会掩盖） |
| 9 | **界面挡住后端允许的操作** | M07 O-25 | 断言「后端放行 ⇒ 界面按钮可点」**（治理者场景：`governor` 必须在列表项上就有）** |
| 10 | 错误消息指向错误的字段 | M07 O-27 / M08 O-32 | 断言消息**内容** |
| 11 | **契约说「可选」、实现是「非空即 400」** | M08 O-41 | 契约与实现必须**逐字对齐**；本模块的 `changeType` 类筛选**要么不做、要么做全** |
| 12 | 事件发了但**零订阅者** | M08 O-37 | 见 §6 |
| 13 | 「存在但零调用方」的方法 | M08 O-37 | 见 §3.6 D6（`TestProvider` 的守卫测试） |
| 14 | 前端硬编码后端错误消息（47+ 条副本） | M07 O-33 | 守卫测试：断言前端没有硬编码后端错误码的文案 |
| 15 | 更正一个判断时只改了显式提法，漏掉依赖该事实的其它表述 | 本会话 D60 | 回写时**搜「被依赖的事实」而不是「编号或原句」** |

> **第 15 条是最新的教训**：D60 更正后仍有 **5 处漏网**
> （含 `Nexora_Requirement/09-test-plan.md` 的用例 229 —— 照原文会写出**断言错误字段的测试**）。
> 根因是**搜的是 `D60` 与 `items 不是 records` 这类显式提法**，
> 而漏掉的句式**既没提 D60 也没提 `records`**。
> **M09 若产生跨模块更正，必须按「依赖的事实」去搜。**

---

## 六、事件：本模块的订阅数（**先定，否则会漏**）

> `ROADMAP.md` §5.1 准入检查：「**这个模块要发/订阅哪些领域事件？
> （订阅方必须真实存在 —— O-37 就是『事件发了但零订阅者』）**」

**M09 的发布事件**：`TestCaseCreatedEvent` / `TestCaseStatusChangedEvent` /
`TestCaseVersionCreatedEvent` / `TestCaseLinkedEvent` / `TestCaseAttachmentAddedEvent` 等
（完整清单见 `06-event-contract.md`）。

**M09 的订阅**：**0 个**（与 M08 的 D9 同一判断），理由：

| 候选 | 为什么不订阅 |
|---|---|
| M07 的 `RequirementCancelledEvent` | **看起来应该**「需求取消了，它的用例怎么办」。但：① 自动改动用例状态是**代替用户做决定**；② M09 的用例可以**没有**关联需求；③ §19 未要求。**改为在详情接口的 `allowedActions` 里体现**，让用户自己决定 |
| M08 的 `TaskCompletedEvent` | 同上。且「缺陷修复了，用例要重跑」的前提是**有执行能力** —— 而 §19 明确不做执行 |
| M06 的 `ProjectArchivedEvent` | **看起来应该**「项目归档了，用例只读」。但 M09 的**每个写路径都实时调 `isTestCaseWritable`**（内部经 M06 判定），**不需要事件同步状态**（M08 同一判断） |

> **「预期订阅方含 M09」的事件若不存在，就不要在 M07/M08 的文档里承诺** ——
> 已核实：M07/M08 的 `06-event-contract.md` 里**都没有**承诺 M09 订阅。
> **本节的结论与它们一致。**

---

## 七、下一步

本文件回答完后，按 AGENTS.md 补齐 **9 份设计文档**：

```
01-module-design.md     02-domain-model.md      03-database-design.md
04-api-contract.md      05-permission-matrix.md 06-event-contract.md
07-ui-pages.md          08-reference-projects.md 09-test-plan.md
```

**M07 / M08 的经验**：这 9 份里，**`04-api-contract.md` 与 `09-test-plan.md` 的价值最高**
—— 前者是编码的输入，后者是验收的依据；
`05-permission-matrix.md` 要在编码前定，否则权限点会漏登记。

**推进方式已拍板：一次性写全 9 份**（不先出 `00-scope` 等确认）。
理由是：本文件的**三处关键决策（§3.0）已经拍板**，
其余各项都由**既有事实**（`V1__init_schemas.sql` 的注释、`backend/modules/` 的骨架、
M07/M08 已交付文档里的明文承诺）决定，**没有需要停下来等的问题**。

---

## 八、需要你回的（汇总）

**本文件**没有**「建议 + 请回」式的问题** —— 与 M08 的 `00-scope.md` §7 不同。
三项关键决策已拍板（§3.0），其余由既有事实决定。

**以下 4 项是「本稿的判断，请评审时确认」**（不是阻塞项，不确认也能往下写）：

| # | 判断 | 依据强度 | 若判反的代价 |
|---|---|---|---|
| 1 | `test_case_link` 指**外部链接**，不是「需求/Issue 关联表」 | **中** —— §19 业务清单与核心表清单的交叉推断（§1.1） | 建错一张表，改造要迁移 |
| 2 | `test_case_version` 用 **`jsonb` 全量快照** | **中高** —— §19 把「用例版本」列为独立业务，说明要能完整还原（§3.4） | 若改成 diff，读一版要重放历史 |
| 3 | 状态机**只有 4 个状态**、`DEPRECATED` **不是终态** | **高** —— §19 无工作流项、无执行能力（§3.5） | 加状态是向后兼容的，代价低 |
| 4 | `TestProvider` **留在 `api` 包 + 零实现 + 守卫测试** | **高** —— §19 原文「只定义接口，不实现」（§3.6） | 低 |

> **边界说明**：`TestProvider` 已接入执行控制面，但它只负责外部服务适配；Runner/Agent 不在主应用内，报告聚合也不在本阶段范围内。

---

## 附：本稿引用的既有代码（核对日期 2026-09-27）

| 事实 | 来源 |
|---|---|
| `project` schema 覆盖「M06-M09」 | `backend/Nexora_Core/src/main/resources/db/migration/.../V1__init_schemas.sql` 的 `project` 注释 |
| M09 骨架已建（仅 `pom.xml` + `package-info.java`） | `backend/modules/Nexora_TestCase/` |
| 父 pom 已声明 M09 | `backend/pom.xml:53`（`<module>`）+ `:186`（dependencyManagement） |
| M09 已注册为独立模块（order 100） | `backend/Nexora_App/src/main/resources/application.yml:149-151` |
| M07 明文承诺 `test_case.requirement_id` | `docs/modules/Nexora_Requirement/01-module-design.md:118`、`:1240` |
| M08 明文承诺 `test_case.task_id` | `docs/modules/Nexora_Task/01-module-design.md:139`、`:112`、`:717` |
| M08 明确「不建关联表、不查 M09」 | `docs/modules/Nexora_Task/01-module-design.md:139` |
| `TaskQueryFacade.isTaskWritable` 为 M09 而加 | `backend/modules/Nexora_Task/src/main/java/com/nexora/task/api/TaskQueryFacade.java:82-91` |
| `RequirementQueryFacade.isRequirementWritable` 供 M08/M09 | `backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement/api/RequirementQueryFacade.java` |
| `PageResult` / `PageSlice` 两个类型并存 | `backend/Nexora_Core/src/main/java/com/nexora/core/common/{response,pagination}/` |
| `CommandSupport.requireConfirmed(Boolean, String)` | `backend/Nexora_Core/src/main/java/com/nexora/core/application/CommandSupport.java` |
| M08 的 `API_DEPENDENCY_MISSING` 取 503（与 M06/M07 的 500 不一致） | `backend/modules/Nexora_Task/src/main/java/com/nexora/task/api/TaskApiErrorCode.java` 类注释 |
| M08 明确「没有 jsonb / 数组 / inet 列」（M09 必须破这条） | `docs/modules/Nexora_Task/03-database-design.md` §2.4 |
| ~~`issue` 模块骨架的处置「待 M09 交付后一并决定」~~ ✅ **已结清（2026-09-30）**：执行方案 B，`application.yml` 注册与骨架全部移除 | `docs/modules/Nexora_Task/01-module-design.md` §4.8.5 |
