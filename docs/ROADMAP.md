# 后续开发方案（对齐原始方案）

> **最后更新**：2026-09-25
> **这份文件的目的**：**确保后续开发不偏离原始方案**。
> **用法**：每开一个新模块前读一遍第二、五节；每个模块交付时按第五节自检。
> **事实来源**：`AGENTS.md` + `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md`。

---

## 一、原始方案是什么（一句话 + 三条硬约束）

**一句话**：企业研发与运维一体化 SaaS，
架构基线 `Modular Monolith + DDD Modules + Plugin Architecture`，第一阶段不拆微服务。

**三条硬约束**（后续任何决定都不得违反）：

| # | 约束 | 出处 |
|---|---|---|
| 1 | **模块只通过 `Public API / Facade`、`Domain Event`、`Infrastructure Adapter` 通信** —— 禁止跨模块的 Mapper 调用、Entity 引用、直接改库、Controller 调 Controller | AGENTS.md |
| 2 | **同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一个可信实现** | AGENTS.md |
| 3 | **按开发顺序推进，不按功能清单随意开工** | AGENTS.md |

**模块总盘**：M00–M23 共 **24 个**（实施文档 §模块表），分 P0（M00–M05）、
P1（M06–M11）、P2（M12–M20）、P3（M21–M23）。

---

## 二、当前位置（对照原始方案）

| 阶段 | 模块 | 状态 |
|---|---|---|
| **P0** | M00 基础工程 / M01 租户 / M02 组织人员 / M03 IAM / M04 系统 / M05 审计 | ✅ **全部完成** |
| **P1** | M06 项目 / M07 需求 / M08 Task·Issue | ✅ **全部完成** |
| **P1** | **M09 TestCase** | ✅ **前后端已完成（2026-10-01）** —— 设计 + 编码 + 三层测试全部交付 |
| **P1** | **M10 Server** | ✅ **已完成（2026-10-03）** —— 设计 9/9 + 后端（32 端点）+ 前端 4 页 |
| **P1** | **M11 Resource** | ✅ **已完成（2026-10-05）** —— 设计 9/9 + 后端（17 端点）+ 前端 6 页 + **集成测试 15 例 + 架构测试 8 条** |
| P2 | M12 Monitor ～ M20 Notification | 🟡 **已开工：M19 与 M20 均已交付**（M19 2026-10-06 设计、2026-10-09 后端全链；**M20 2026-10-09 设计 + 2026-10-10 后端/前端/联调全部完成**，见 §4.2 与 `INTEGRATION-CHECK-M20.md`） |
| P3 | M21 Billing / M22 AI / M23 Plugin | ✅ **M21 设计 9 份已定稿**（2026-10-20）：`00`–`09`（7 聚合 / 9 表 / 22 错误码 / 4 状态机 / `V2100` **真插一条 29/29**）；✅ **§34 已回写**（新增 `## 计费`）+ **M03 第 10 次注册**（member 15 → **16**）+ **领域层已开工**（`Money`/`PercentBp`/`MoneyMath` + `SubscriptionStatus`/`InvoiceStatus`/`PaymentStatus`/`RefundStatus` 四个转移表 + `BillingPeriod` + `Subscription`/`Invoice`/`InvoiceLine`/`Payment`/`Refund`/`Product`/`Plan`/`Coupon`/`UsageRecord` **九个聚合 + 全部值对象**；单测 **59** 全绿）。✅ **领域层已完成**；✅ **持久化已开工**（9 实体 + 9 Mapper + 4 仓储：订阅/账单/支付/退款，含 5 条库层闸门的 409 翻译与 jsonb 明细）。✅ 商品/套餐仓储 + ✅ **持久化集成 8 例**（真库：部分唯一索引「只挡活跃态」/ 外部流水号唯一 /同周期唯一 / 乐观锁 / 跨租户 / 退款累计只算成功）。✅ **`PaymentProvider` 端口 + `MANUAL` 实现 + 注册表**（缺渠道 502 / 重复 code 启动期炸）；✅ **架构守卫 4 例**（⚠️ 含「渠道实现恰好 1 个」—— **红验证已做**：临时加 Stripe 实现 → 精确变红 → 复原）。✅ **应用层（命令侧）**：订阅 / 账单（出账幂等）/ 支付（确认连带改账单+激活订阅）/ 退款（累计校验）；✅ 券仓储 + 配置读取（3 键）。⚠️ **实现期补第 23 个错误码 `VERSION_CONFLICT`**（原 22 个漏了乐观锁冲突，最初误借 `AMOUNT_INVALID` 400）。✅ **M21 后端 + 前端已交付**（2026-10-20）：查询服务 / **23 端点**（⚠️ 契约原写 19 条，实现期补了 4 条：`GET /usage` 用量读、`GET /payments/{id}/refunds` 已退/可退、`GET /limits` 让 `maxGraceDays` 有读者、`POST /coupons` —— **没有它「用券」永远没有券可用**，`createCoupon` 是零调用方）/ 6 控制器 + `BillingWebConfiguration`；前端 3 页 + 3 菜单项 + lib 三件（`formatMoney` **按币种小数位**，不硬编码 ÷100）。✅ **测试**：单测 63 + 架构守卫 **6**（含端点条数 == 23 + 动钱 6 条端点的权限点精确映射，红验证已做）+ MockMvc **11**（2159–2169）+ 持久化集成 **8**；前端 **649** 全绿（含 O-33 守卫新增 `BILLING_` 前缀 23 条差异）。✅ **真实 HTTP 冒烟 31/31**（`scripts/e2e/m21_smoke.py`：商品→套餐→订阅→出账幂等→建券→用券→开单→支付→确认→退款累计→用量→取消→重新订阅）。⚠️ **实现期抓到一个真缺陷**：退款累计原先只算 `SUCCEEDED`，两笔在途全额退款各自都能过校验 → 都确认后**退款额 > 收款额**；已改为「已占用 = `PENDING` + `SUCCEEDED`」（`sumReservedByPayment`）。⚠️ **v1 不接真实支付渠道**（只有 `MANUAL`）；**没有自动续费/定时出账**（无调度器）；**用量只记不扣**。⚠️ §34 **没有计费段**（第三次同型缺口）→ ✅ 已新增 `## 计费`；✅ **M22 AI 设计与后端骨架已交付**（2026-10-20）：9 份文档 + `V2200`（4 表 / 5 条库层闸门，**真插一条 24/24**）+ 领域层（5 聚合 / 3 值对象组 / 3 个裁判：`PromptBudget`/`ReadOnlySqlGuard`/`JsonContract`）+ 持久化（4 实体 + 4 仓储）+ `OpenAiCompatibleClient`（**唯一实现**，JDK HttpClient，不引 SDK）+ 应用层（5 服务 + `AiInvoker`）+ **15 端点**（⚠️ 契约原写 14，实现期补 `GET /ai/usage` —— 概览页要今日调用数，而调用记录是分页的）+ `AiWebConfiguration`；**M03 第 11 次注册**（member 16 → **17**）。✅ 测试：领域单测 **54** + 架构守卫 **9**（⚠️ 含「端口实现恰好 1 个」「`ProviderView` 没有 apiKey」「草稿枚举与 M18 相等」—— **前两条红验证已做**）；checkstyle 0 violation。⚠️ **v1 边界**：只做 **OpenAI 兼容**协议、**无流式**、**无工具调用**、**无 RAG/会话**、**无调度器**、AI Report 只产出草稿（不落库）；✅ **MockMvc 11 例**（2223–2232，含「桩返回坏 JSON → 502 且不产生结论」「重复执行 → 409」「成员 403」）；
✅ **前端 3 页**（`/ai`、`/ai/ops`、`/ai/sql`）+ 3 菜单项 + `NAV_PERMISSIONS` 三条 + lib 三件（含 16 条错误文案与 O-33 守卫的 `AI_` 前缀）；
✅ **真实 HTTP 冒烟 24/24**（`scripts/e2e/m22_smoke.py`，**本地假上游**按 JSON Schema 属性名分辨三种用途：
分析 → 坏 JSON(502 且不产生结论) → 生成提案 → **真 M17 执行读到 demo_user 3 行** → 重复执行 409 → DROP TABLE 被 400 拦 → 报表草稿 → 调用记录含失败）。
⚠️ **实现期抓到一个真缺陷**：`execute` 原先**先判版本、后判状态** → 用户在自己那次「执行失败」之后重试会拿到
「数据已被他人修改」（而没人改过它）→ 已改为**状态先判**（`04` 已回写）。
✅ **M18 的「AI 起草」按钮已补**（2026-10-20）：组件在 `modules/ai/components/AiReportDraftButton.tsx`，
M18 只 import 一个组件 + 一个纯函数（`modules/ai/lib/report-draft.ts`）—— **不 import `aiApi`**，跨模块依赖面收窄到一个 UI 入口。

✅ **M23 Nexora_Plugin_API 已交付（后端）**（2026-10-20）：9 份文档 + `V2300`（2 表 / 8 条库层闸门，**真插一条 17/17**）
+ 领域层（2 聚合 / 8 值对象 / **0 状态机** —— 两个布尔维度都不是状态机，`02` §三）
+ 持久化（2 实体 + 2 仓储）+ 应用层（5 服务）+ **9 端点** + `PluginWebConfiguration`；**M03 第 12 次注册**（member 17 → **18**）。
✅ 测试：领域 **18** + 架构 **8**（⚠️ 含「**pom 里没有 pf4j**」—— **红验证已做**：加依赖 → 精确变红 → 复原）+ MockMvc **11**；checkstyle 0 violation。
⚠️⚠️ **v1 的核心边界：不做运行时装载插件代码** —— JDK 21 已废弃并默认禁用 `SecurityManager`（JEP 411），
同 JVM 装载外部 jar = 把服务器交给它；因此 §33 的「Upload → Verify Signature → Load」三步**没有实现**，
插件的 `permissions` 是**声明式**的（只用于审核，不是运行时边界）。→ v1 只有「登记 + 校验 + 治理意义的启停」。
⚠️ **§33 的 9 类扩展点收敛为 7 个**（SMS/Email 并入 `notification.provider` —— M20 的渠道枚举实测已含两者）。
✅ **前端 2 页已交付**（`/plugins`、`/plugins/extension-points`）+ lib 三件 + 4 个测试文件；O-33 守卫纳入 `PLUGIN_` 前缀 **11 条**差异。
⚠️ 真实 HTTP 冒烟**刻意不做**（理由见 `09` §七：写路径全在 MockMvc 里，无跨模块调用/外部系统）。
⚠️ §34 **没有插件段**（**第 5 次**同型缺口）→ ✅ 已新增 `## 插件`。⚠️ §34 **没有智能段**（**第 4 次**同型缺口）→ ✅ 已新增 `## 智能` |
**进度：24 / 24 模块**（P0 6 + P1 6 + P2 9 + P3 3，全部有设计 9 份 + 后端 + 前端）。

> ⚠️ **2026-10-31 更正**：此行原写「**12 / 24** 模块（P0 + P1 全部完成 12/12）」——
> 那是 M11 时期的快照。同页 P2 行已写「M19 与 M20 均已交付」、P3 行已写
> M21/M22/M23 交付，**本行与它们自相矛盾**。
> 本次按实际目录核对：`backend/modules/` 22 个 + `backend/plugins/Nexora_Plugin_API`
> = 23 个业务模块，`backend/pom.xml` 23 个 `<module>` 全在，`frontend/src/modules/` 23 个，
> `docs/modules/` 23 套设计文档 ⇒ M00 + M01–M23 共 **24 / 24**。
>
> ⚠️ **「全部交付」不等于「可上线」**：待拍板事项、联调深度（`HANDOFF.md` §二 只到 M08）、
> 以及四项「核心能力未证明」（M15 真机 SSH / M21 真实支付 / M23 运行时装载 / M12 §42 两项采集）
> 见 `PENDING-DECISIONS-COST.md` 与各模块 `09-test-plan` §九。

> ⚠️ **状态类信息一律实测**（`OPEN-DECISIONS` / `CHECKLIST` / `ROADMAP` 三者会互相脱节）：
> 上面两行是**按 `backend/modules/` 的实际目录 + `application.yml` 的模块注册**核过的，
> 不是从旧文档转述的。

> ⚠️ **M09 的状态分两半，两半都已完成**（设计 2026-09-27，编码 2026-10-01）：
>
> | 交付物 | 状态 |
> |---|---|
> | **设计文档 9 份**（`docs/modules/Nexora_TestCase/`） | ✅ **已完成**（`00-scope` ～ `09-test-plan`） |
> | 后端代码（175 个类：domain / application / adapter / api / infrastructure） | ✅ **已完成（2026-10-01）** |
> | 迁移脚本 `V900–V903` | ✅ **已完成** |
> | 前端模块 `frontend/src/modules/testcase/`（33 个文件） | ✅ **已完成** |
> | 权限点登记进 `IamPermissionCatalog`（三处 + 一处测试） | ✅ **已完成** —— 其中 `PLATFORM_ADMIN` 那处**确实被守卫测试抓到过** |
> | `PROGRESS.md` 的 M09 章节 | ✅ **已完成** —— 见 `PROGRESS.md` §十一（含交付记录） |
> | `CHECKLIST.md` 「二之三」章节 | ✅ **已完成** |
>
> **⚠️ 未做前后端真实联调**（与 M02–M08 同一状态）。

**质量基线**：后端 **925** 测试、前端 **225** 测试全绿，Checkstyle 0 违规。

> 前端 225 = 190 + 35（M09 交付新增 35 个：`module.test.ts` 10 /
> `testcase-format.test.ts` 13 / `testcase-payload.test.ts` 10 /
> `module-registry.test.ts` 的既有断言随 M09 贡献调整 2，2026-10-01）。
> 后端 925 = 818 + 107（M09 交付新增：单元 79 + 集成 16 + 架构 6 = 101，
> 其余为 M09 交付过程中对既有守卫测试的连带调整）。
> 前端数字按 vitest 自己的汇总取，不涉及后端那套 `@Nested` 陷阱。

> **⚠️ 这个数字怎么数出来的（2026-09-26 修正，此前记 819 是错的）**
> 数**方法**不同会得到不同的数，必须写明方法：
> ① **按 surefire 的 `TEST-*.xml` 汇总 `<testsuite tests="N">` = 818** ← **采用这个**；
> ② 按 `*.txt` 里 `Tests run:` 那一行汇总 = **474**，
>    **因为它会漏掉 `@Nested` 的全部用例**：surefire 为父类写的那行是 `Tests run: 0`，
>    真正跑在 `@Nested` 的行里（如 `Nexora_Tenant/TenantTest` 实际 19 条、那行写 0）。
>    我第一次就是这么数的，差点把「@Nested 用例集体消失」报成缺陷。
> ③ 用 ② 的方式在**改动前**的提交上跑，得 815；本次新增 3 条（O-34 端到端 1 + O-35 两条）
>    → 818，**差值对得上**，故 818 可信。
> **纪律**：以后报测试数一律用 XML 汇总，并说明方法。
> （与 `OPEN-DECISIONS.md` O-33「我手工数了四次，四次结果都不同」同一类错误——
>  这次是「先拿数字，再想它是什么」的又一例。）

**P1 收尾的已拍板项进度**（2026-09-26 更新）：

| 项 | 状态 |
|---|---|
| O-14（M05 迁 `audit` schema） | ✅ 已完成（`0a5fc22`） |
| O-1（租户改为会话推导） | ✅ 已完成（`7ecc0a5`） |
| **O-16（`Result.failure` 带 data）** | ✅ **已完成（2026-09-26）**。范围超出原文：必须打通 `NexoraException → GlobalExceptionHandler` 才有实际效果 |
| **O-15 + O-19（`CUSTOM` / 租户 0）** | ✅ **已完成（2026-09-26）**。范围均超出原文：O-19 实为三模块 21 处（非 M06 一处）；O-15 的折叠只发生在 IAM 一侧 |
| **O-34 / O-35 / O-36（M08 联调的 3 个真缺陷）** | ✅ **已完成（2026-09-26）**。⚠️ **原写作「M08 契约回写」，与事实不符** —— 这 3 项的处置方向是**改代码向契约靠拢**（评论占位/树作用域/工时版本），不是回改设计稿 |
| **O-28（负责人改为选择器）** | ✅ **已完成一半（2026-09-26，`96d1b3c`）**。**负责人**已改为可搜索选择器；**归属企业仍是手输**（M02 无「可见企业列表」接口，Q9 判定「不建议第一阶段做」）。⚠️ **原文把两条建议并列，但可行性完全不同** |
| **O-25 遗留 + O-2 + M08 的 4 处契约回写** | ✅ **已完成（2026-09-26）**。三件事**确实性质不同、已拆开做**：<br>① **O-25 遗留**（代码）—— 列表项补 `governor` + 前端改用 `roleAtLeastOrGovernor`，双侧反向验证通过；<br>② **O-2**（文档）—— `CHECKLIST` 勾选 + **纪律已落进 `ROADMAP` §5.2.1**（此前 ROADMAP 没有迁移纪律段，这正是 O-2 卡住的原因）；<br>③ **M08 的 4 处**（文档）—— ⚠️ **逐条核实后发现原清单 3 条描述本身不准确**，照原文改会改出新错误，已按核实结果回写，见 `CHECKLIST.md` 第二章 |

---

## 三、已经发生的偏离（⚠️ 这是本文件最该看的部分）

**截至 2026-09-26，累计发现 41 个问题。** 它们**几乎全部**属于同一类：
**「原始方案/设计文档说的」与「代码实际做的」不一致**。

### 3.1 按形态分类

| 形态 | 编号 | 本质 |
|---|---|---|
| **两份来源**（同一事实两处实现、无同步机制） | O-24、O-25、O-33、**O-1** | 违反硬约束 2 |
| **没有守门人**（功能在，但无测试/调用方保证不被改坏） | O-30、~~O-37~~、~~O-39~~ | 违反验证规则 |
| **文档与实现不一致** | O-34（三处文档说该占位、实现没做）、O-35、O-19 | 违反「先设计后编码」的闭环 |
| **静默故障**（不报错，但结果是错的） | O-18、O-26、O-30、~~O-37~~、**O-1** | 违反「禁止吞错、静默降级」 |
| **缺入口**（功能有，但没有路径能到达） | O-17、O-21 | 交付物不完整 |
| **错误消息不准确** | O-22、O-26、O-27、O-32 | 违反「错误信息必须说明操作、输入和上下文」 |
| **校验缺位**（有规则，但不在服务端） | **O-1** | 违反「默认不信任外部输入」 |

> **O-1 同时属于三种形态**，这是它值得单独记一笔的原因：
> ① **两份来源**——「租户是什么」有两个来源（请求头 / 会话），以前者为准；
> ② **静默故障**——「切换租户」返回 200 但从未生效（写入被拦截器抹掉）；
> ③ **校验缺位**——客户端自报租户，服务端从不校验该租户是否属于当前用户。
> 三者是同一个根因的不同侧面：**把「调用方自报」当成了身份**。
> 它同时印证了本文件的核心结论——**问题都在「接缝」上**：
> O-1 的三处症状分别落在「两个来源之间」「写入与读取之间」「输入与校验之间」。

### 3.2 已识别但**未解决**的「方案级」偏离

| # | 偏离 | 说明 |
|---|---|---|
| **D1** | ~~Agent 模块不存在~~ **已澄清（2026-09-25）** | 项目方明确：**Agent 用 Python 实现，走网关路由**。<br>即 Agent **不是 Java 模块**，而是**独立的 Python 进程**，且**主控侧不直连 Python 进程** —— 请求经**网关路由**转发。与实施文档 §890「Agent 只负责采集与执行，不包含业务规则」一致（原文 §880 曾建议 Go，项目方定为 Python）。<br>**对后续的影响**：<br>• **M10/M11 的 Java 侧**只做「下发指令 + 接收上报」的适配层，**不实现采集逻辑**<br>• **架构上多一跳**：Java 模块 → 网关路由 → Python Agent。因此 Agent 的**接入方式与鉴权**要在网关层定义（谁签发、Agent 如何识别租户上下文），**不能靠 Java 模块直接调用**<br>• Agent 与主控之间需要一个**明确的协议契约**（建议：Agent 侧定义 OpenAPI/消息格式，Java 侧只做客户端）<br>• 骨架里**不需要** `Nexora_Agent` 模块；Python 代码放 `agent/` 目录（**目录已存在但为空**），是否独立仓库**待定**<br>• **待明确**：网关是**已有的**（如 Spring Cloud Gateway / Nginx）还是**待建的**？这决定 M10 的接入设计，需在 M10 开工前澄清 |
| ~~**D2**~~ | ~~**`Nexora_Issue` 骨架已建但未实现**~~ ✅ **已结清（2026-09-30）—— 它不是「未实现」，而是「不该存在」** | ⚠️ 原表述把「**骨架存在**」当成了「**设计决定**」。<br>M08 `01-module-design.md` **§4.1 决策 D1**：「**Issue 是 Task 的一种类型（`task_type`），不是独立聚合**」；实现按 D1 落地（`TaskType` 含 4 种 Issue + `GET /projects/{id}/issues` + 前端 `ProjectIssueListPage`）。<br>骨架是**开工前的占位**，不是已作出的决定 —— 因此已移除（见 `Nexora_Task/01-module-design.md` §4.8.5）。<br>（`Nexora_TestCase` 是**真的独立模块**，它的注册**是对的**，不在此列。） |
| **D3** | ~~schema 归属的文档自相矛盾~~ **已决（2026-09-25）** | 项目方决定 **M05 的表迁到 `audit` schema**。需新增迁移（不能改已应用的 `V1`）+ 同步实体映射。**这是唯一「拖久了代价更大」的项，已在执行清单里排前。** |
| **D4** | **M05 的 116 项设计决策未经核对** | 抽查 10 条均已实现，但**未逐条过** —— 属于「不知道有没有偏离」。 |

> **注意**：39 个问题里**没有一个**是「某个接口写错了」。
> **全部在「接缝」上** —— 这说明偏离不是发生在「写代码」环节，
> 而是发生在**「设计与实现之间的传递」**环节。**第五节的机制就是针对这个。**

---

## 四、后续开发方案（按原始顺序）

### 4.1 下一步：补齐 P1 的三个缺口

**建议顺序**（理由：先补完已开坑的，再开新坑）：

| 序 | 模块 | 理由 |
|---|---|---|
| **1** | ~~**M09 TestCase**~~ | ✅ **已交付（2026-10-01）** —— 设计 + 后端 175 类 + 迁移 V900–V903 + 前端 33 文件 + 权限点登记 + 三层测试（单元 79 / 集成 16 / 架构 6）全部完成 |
| ~~**2**~~ | ~~**M08 的 Issue 部分**（`Nexora_Issue`）~~ | ✅ **已结清（2026-09-30）—— 它本来就不是缺口。**<br>⚠️ 原表述「开发顺序第 9 步原文是三者并列，只做 Task 属于**未完成该步**」**把「骨架存在」当成了「设计决定」**。<br>M08 `01-module-design.md` **§4.1 决策 D1** 明确「**Issue 是 Task 的一种类型（`task_type`），不是独立聚合**」，且**实现按 D1 落地**：`TaskType` 含 `BUG`/`INCIDENT`/`IMPROVEMENT`/`TECHNICAL_DEBT`、后端 `GET /projects/{id}/issues`、前端 `ProjectIssueListPage`。<br>因此那个**永远不会工作的空骨架**已被移除（`pom.xml` 的 `<module>` + `application.yml` 注册 + 目录），见 `Nexora_Task/01-module-design.md` §4.8.5。<br>**「做 Issue」不是「建一个模块」，而是「清掉一个不该存在的骨架」。** |
| **3** | ~~**M10 Server + M11 Resource**~~ | ✅ **均已交付**（M10 = 2026-10-03；M11 = 2026-10-05） |

> ✅ **P1（M01–M11）的缺口已清零**（2026-10-06）。
> ⚠️ 本节此前写着「缺口从 3 项减为 2 项：`Nexora_Issue` + M10/M11」——
> 两项的实际情况都变了：**M10/M11 已交付**，而 **`Nexora_Issue` 本来就不是缺口**（见上）。
> **下一步进入 §4.2 的 P2。**

### 4.2 之后：P2（M12–M20，9 个模块）

**建议**：**不要按 M12→M20 顺序机械推进**，而是按**依赖关系**分批：

| 批 | 模块 | 理由 |
|---|---|---|
| 第一批 | **M19 Storage**、**M20 Notification** | **被其它模块依赖**（附件、告警都要它们）。先做，后续模块才能接上真实实现而非占位。<br>✅ **M19 已完成**（设计 9 份 + 后端全链：迁移/领域/持久化/api/应用/控制器/架构测试/S3 适配器/分片/权限点 + M07/M08/M09 对接；**真实 provider 集成测试**打本机 rustfs 端点）—— 排序的**实测依据**见 `OPEN-DECISIONS.md` **O-44**（M07/M08/M09 共 **68 个文件**的附件功能全不可用）<br>✅ **M20 已完成**（2026-10-10）—— 设计 9 份（2026-10-09）+ SMTP 桩判定实验（GreenMail 2.1.3 在 Boot 4 下可用）+ **后端全链**（96 主文件 / 19 测试文件 / 290 单测）+ **前端全链**（20 文件 / 40 测试）+ **真实浏览器联调通过**（见 `INTEGRATION-CHECK-M20.md`）<br>⚠️ **唯一阻塞项**：`credential_ref` 的存储 —— 平台没有「按名字取密钥」的库，而 SMTP 适配器见到它就 fail-closed ⇒ **EMAIL/WEBHOOK 的真实投递发不出去**（已登记，**待拍板**） |
| 第二批 | M12 Monitor、M13 Log、M17 Database | 观测与数据访问，互相独立<br>✅ **M12 的设计已完成**（2026-10-11）—— 9 份文档（`docs/modules/Nexora_Monitor/`，`00`–`09`，共 ~3 000 行），其中 **`03` 的 5 张表 DDL 已在临时 schema 实测 27 条插入**、**2 个判定实验已做**（`disk_json`/`net_json` 的形状；M10 从未跑过心跳）。⚠️ **开工前仍有 8 条待拍板**（其中 **D5 容器监控的来源**是硬阻塞）—— 见 `Nexora_Monitor/00-scope.md` §十。<br>⚠️ **顺带结清 `TD-1` / `TD-3` / `TD-12`**，并**扩了 M10 的采集**（`V1004`：补齐 §22 要求的 IO / Packet / TCP / Process 四项）<br>✅ **2026-10-12：实现已开工** —— 领域层（15 个指标 / 3 个聚合 / 4 个领域服务 / 3 个端口 / 5 个仓储）、**迁移 `V1200` 已由 Flyway <u>真</u>跑过**（`observability` 5 张表；**28 项「真插一条」实测 0 项不符**）、聚合服务（三档 + 回看补算 + 加权卷）；**99 个单测全绿**。<br>⚠️ **尚未开始**：适配器（persistence / metric / probe / alert）、控制器与 DTO、**M03 的四处权限注册**、前端 6 个页面、架构与守卫测试。<br>⚠️⚠️ **实现阶段推翻了设计稿一处结论**（`ck_rollup_empty_bucket` 双向→**单向**，`03` §3.1 已回写），并**新登记 5 条待确认**（`00-scope` §9.1）；**D5（容器监控来源）仍是硬阻塞** |
| 第三批 | M14 CI/CD、M15 Deployment、M16 Artifact | 部署域，M14 依赖 M10/M11（目标机）<br>✅ **M14 的设计已完成**（2026-10-13）—— 见下方 M14 块；⚠️ 实现开工前有 4 条前提（M03 注册 / `04` 回写 / TD-15 / e2e 目标机密钥）<br>✅ **M15 的设计已完成**（2026-10-17）—— 见下方 M15 块<br>✅ **M15 已实现并交付**（2026-10-19）：后端 18 端点 + 前端 4 页；3 条前提全部结清（M03 第 7 次注册 / `TD-16` + `TD-17` 上提 / `§34` 回写）<br>✅ **M16 的设计已完成**（2026-10-19）—— 见下方 M16 块<br>✅ **M16 已实现并交付**（2026-10-20）：后端 12 端点 + 前端 3 页；2 条前提全部结清（M03 第 8 次注册 / `§34` 回写）；`TD-18` 一并结清 |
| 第四批 | M18 Report | **依赖 M17 Database**（Dataset 取数）<br>✅ **M18 的设计已完成 + 后端已交付**（2026-10-20）：9 份文档 + 3 表 `V1800`（真插一条 **26/26**）+ 20 端点 + 22 错误码 + M03 第 9 次注册（member 14 → **15**）；单测 **20** + 架构守卫 **8**（含「每条端点都有权限点」）+ 持久化集成 **10**（真库）+
**真实 HTTP 冒烟 26/26**（⚠️ 校验真连 M17 → `nexora_m17_demo`，渲染聚合 SUM=6，CSV 带 BOM）。<br>✅ **前端 3 页已交付**（8 种渲染 / 三处截断警告各自独立）；✅ **MockMvc 7 例**（含 403「view≠run」与 CSV 公式注入）；✅ **O-33 文案守卫已纳入**（22/22）；✅ `ChartRenderer` **9 例**（8 种 option 级）。⚠️ 仍未做：ECharts **像素级**视觉 e2e |

> **注意**：这是**对开发顺序的细化而非改变** —— AGENTS.md 第 13 步原文就是
> 「Database / Report / Storage / Notification」**一组**，我在组内按依赖重排。

> **M13 Log（2026-10-12 更新）**：✅ **设计已完成 —— 9 份文档齐**（`docs/modules/Nexora_Log/`，`00`–`09`）——
> 六条待拍板**全部拍板**（Loki 起容器 / 采集**复用 `ServerExecutionFacade` + `origin` 枚举**（比原案「新通道」缩很多）/
> 平台级保留 30 天 / **3 页**（检索 / 源 / 规则）/ §54 补 Loki+Explore / 告警**本模块自评** + M20 投递）。
> ✅ **六组判定实验**：E1/E2（Loki 闭环 + 租户隔离，**6/6**）、E3（`SYSTEMD` 部分——本机不可验，如实登记）、
> E4/E5（文件游标原语 + 分节形状，**含 `tail` rc=0 坑**）、**E6（`docker logs --since` 纳秒含边界——修正了「秒级」推断）**；
> `V1300` 4 张表 **27 项「真插一条」预实测**（9 合法 / 18 被拒）。
> ⚠️ **开工前提**：M10 改动（`CommandOrigin` 五条 + **命令日志清理——长期缺口，本次一并补**）→
> **M03 四处注册** → **TD-14**（时间范围选择器上提）→ 回写 §34/§38/§54 + `04` 端点 9 + `04`/`01` 小修正
> （清单在 `07` §九 与 `09` §十）。
> ⚠️ 上游两处缺口（§34 无日志段 / §54 无日志条目）**已拍板回写**，尚未执行；
> ⚠️ 写 `07` 时**新发现两处**（端点 9 `GET /log/limits`、**TD-14**）——均已登记并定处置。

> **M17 Database（2026-10-13 更新）**：✅ **设计 9 份已定稿**（`docs/modules/Nexora_Database/`，`00`–`09`）——
> 批量头两轮的收官模块（第二批 = M12/M13/M17，至此设计全齐）。
> ✅ **三组判定实验**：**E1**（JSqlParser 4.9 vs 5.4 对拍，57 例矩阵 0 不符；5 类绕过面全拦；
> `parse()` 静默截断钉死为纪律）；**E2**（⚠️ **实测推翻公开做法**：PG JDBC `setReadOnly` 不发任何语句——
> 平台改为**显式会话只读**，两库硬拒 DELETE/DML-CTE/nextval/多语句；超时四机制 + 双库元数据全实测）；
> **V1700 三表 39 项「真插一条」**（14 合法 / 25 被拒）。
> ✅ **2026-10-13：实现已交付**（18 个提交 `7b9145c`→`dd41b59`；详见 `PROGRESS.md` 的「M17 实现交付记录」）——
> 后端全层（领域→适配器→应用→Web→api）+ 前端 4 页 + **真实浏览器 e2e 20/20**（连跑两轮幂等）；
> 验证：模块 125 + 持久化 31 + 执行链真库 20 + API 37 + 声明/架构 17 + 前端 487。
> ⚠️ **实现期抓到并修复两个真实缺陷**（softDelete 恒 500 / 列连接 NPE）与**三处设计出入回写**
> （`03` 创建环三步序、`09` 租户 0、`09` truncated 靶子）；**双向引用创建环节**的「预取主键」解法
> 是本模块实现期最重要的补记。
> ⚠️ 回写 M05 预判表（「数据库查询」**B→A**）随实现提交（`06` 已登记）。
> **第二批次（M12/M13/M17）至此全部交付。**

> **M14 CI/CD（2026-10-13 更新）**：✅ **设计 9 份已定稿**（`docs/modules/Nexora_CICD/`，`00`–`09`）——
> 第三批（部署域）的第一个模块。
> ✅ **两组判定实验**：**E2**（Jackson 3 的 yaml 模块实测——⚠️ 锚点/别名被**静默扁平化**
> （`*c` → 字面 `"c"`，**不报错**）= 危险的不是 billion laughs 而是**静默改写语义** → 三层防护
> 按实测定型：**原文预检 + `allowDuplicateKeys(false)` + `FAIL_ON_UNKNOWN_PROPERTIES`**）；
> **E1a**（本地 bash/sh 复刻 SSH exec——多行 + `export` 前缀正确、⚠️ **转义 vs 未转义注入反例**
> （未转义 = 注入真的成功）、**rc = 末条命令**）；`V1400` 7 张表 **39 项「真插一条」预实测**
> （11 合法 / 28 被拒——含**并发闸门部分唯一索引**的条件插入）。
> ⚠️ **设计期的三处「一手核验推翻预判」**：① **Woodpecker = Apache-2.0**（`00` 预判 AGPL——
> `08` 双来源核验并补 `§54` 的 License 字段）；② **`04` 内部矛盾**（二次确认「7 处」→
> 与端点表对账为 **11 处**）；③ **「无权限 → 菜单不显示」在代码里不存在**（M13/M17 的**误述**——
> 登记 **O-52**，M14 按现状设计且不复制误述）。
> ⚠️ **`07` 新发现第 8 页「仓库」**（§34 原 8 项没有仓库 → 端点 1–5 无落点 →「第一个仓库建不出来」）
> ——§34 已补 `Repositories` 条目。
> ⚠️ **D110 实现期前修正**：原稿「事件先行」→ **0 事件**（照 M12/M13 的 `sendByEvent` 实证形态；
> M20 两处「未核实」就地核销）。
> ⚠️ **开工前提**：M03 四处注册（5 点 / 4 高危 / member 恰好 12）→ `04` 字段级回写
> （`07` §十三 第 4–7 条）→ **TD-15**（代码编辑器上提，写前端前做）→ e2e 目标机
> （`bigdata-major` 现成 sshd；⚠️ **密钥处置先与用户确认**）。
> 新登记：**O-52**（菜单权限过滤的文档-实现漂移，两条路待拍板）；**TD-15**（见技术债表）。

> **M15 Deployment（2026-10-17 更新）**：✅ **设计 9 份已定稿**（`docs/modules/Nexora_Deployment/`，`00`–`09`）。
> ⚠️ **`00` 的发现**：§34 的页面清单里**没有「部署」段**（只有工作台一个 `Deployment` 卡片），
> 而 §25 给了 **8 项业务** —— 与 M14「缺 Repositories」同型但**更彻底**（M14 少 1 项，M15 一项都没有）。
> → **新增 4 页**（`/deploy`、`/deploy/releases/:id`、`/deploy/targets`、`/deploy/environments`），
> **§34 已补 `## 部署` 段**（4 项）。
> ✅ **`03` 的「真插一条」预实测：52 项 = 20 合法 / 32 被拒**，**抓到 1 处会静默放行的缺陷**：
> `failed_stage IN (...)` 在列值为 `NULL` 时求值为 **NULL**，`NULL OR false` = NULL →
> **CHECK 只拒 FALSE、对 NULL 放行** → 「`FAILED` 但没写失败阶段」会被库层接受。
> 修法：显式 `failed_stage IS NOT NULL`（`09` §十 第 1 条已把它升格为通用纪律）。
> ⚠️ **三条实现期纪律已写进设计**（不等实现期再踩）：`afterCommit` 投递（D208）/
> 执行线程绑定租户上下文（D209）/ 撞唯一索引后的诊断查询走 `REQUIRES_NEW`（D207）。
> ⚠️ **范围裁减（如实登记）**：v1 **只有 `STOP_AND_REPLACE`**（Rolling 需要实例模型 ——
> 枚举**不留空值**）；**不消费 M14 的 pipeline**（自动发布与 §64「不能一键无审批」冲突）；
> **不管理制品版本栈**（M16 的领域）；**不注入秘密**（凭据由目标机既有配置提供）。
> ⚠️ **跨模块改动只有一处**：命令组装（`export` 前缀 + POSIX 转义 + 键排序）从 M14
> **上提到 Core**（`CommandScript`）—— 登记 **TD-16**，M14 改为**纯委托**（行为一字不变）。
> ⚠️ **`08` 的 License 核验**：Coolify = **Apache-2.0**（一手 `LICENSE` 正文；
> §54 已补 `License` 字段）；⚠️ §53 的「禁止无授权复制代码」**不因 License 宽松而放宽**。
> 新登记：**TD-16**（命令组装上提）。⚠️ **开工前提**：M03 四处注册（5 点 / 4 高危 /
> member 恰好 13）→ `CommandScript` 上提 + M14 委托改造 → 实现（§十 的顺序）。

> **M15 实现（2026-10-19 更新）**：✅ **后端 + 前端已交付**（含 3 处实现期发现）。
> - **后端**：4 表（`V1500`）/ 3 聚合 + 1 append-only / 八态状态机 / 18 端点 / 10 个审计动作；
>   ⚠️ **实现期发现 3 处设计缺陷并已回写**：① 健康检查预算式 `retries × (600 + interval) ≤ 300`
>   **代入默认值即自相矛盾**（3×605=1815 > 300 → 任何健康检查都存不了）→ 改为常量 30 秒的
>   单次尝试超时（`02` §3.2 已回写）；② `deployPath` 在 `04` 里**没有执行语义**（必填字段却不解释）
>   → 定为第 4 个注入变量 `NX_DEPLOY_PATH` + **平台不自动 `cd`**（两条理由：首次发布目录可能不存在 /
>   平台不代改脚本）；③ 审计动作设计写「恰好 8 个」但**漏了「删目标」与「取消发布」** → 10 个
>   （`01` D214 / `06` / `09` 已回写，守卫按 10 钉住）。
> - **前端**：4 页（`/deploy`、`/deploy/releases/:id`、`/deploy/targets`、`/deploy/environments`）+
>   3 个菜单项 + `ReleaseStatusBadge` + 3 份 lib；⚠️ 本模块**唯一**的「禁用 + 说明」是
>   审批按钮在「自己发起的发布」上（四眼）—— 当前用户 id 取自 `useAuthStore`（平台既有入口）。
> - **验证**：模块单测 44 例（状态机 22 / 目标 11 / 命令组装 7 / 错误码 4）+ 架构守卫 9 例 +
>   **持久化集成 9 例**（真库：部分唯一索引的并发闸门 / 乐观锁 0 行 / 软删释放名字 /
>   `SKIPPED` 的空值 / 条件更新）；前端 28 例（含路由装配 5 例，**红验证已做**）。
> - **真实 HTTP 冒烟（36/36，`nexora_e2e` 真库 + Flyway 实跑 V1500）**：环境 / 目标的增改与
>   形状校验、428 / 409（重名、乐观锁、并发闸门、自批、状态机）、受保护环境缺备份 400、
>   **`start` 202 → 异步链真的跑起来（终态不再是 RUNNING）→ 阶段时间线有记录（PRE_CHECK 记
>   `SKIPPED`、退出码 null）→ `failedStage` 置位**、回滚类发布 201（新单 `kind=ROLLBACK`）、
>   目标无回滚命令 → 400（工厂里就拒）、软删后 404。⚠️ 失败路径是**真实路径**：
>   本机 e2e 服务器无 SSH 凭据 → 必然 FAILED，但链路本身（afterCommit 投递 / 五段 / 终态 /
>   通知）全部走过一遍。
> ⚠️ **未做（如实登记）**：① 未跑真机 SSH **成功**路径（e2e 服务器无凭据 —— 与 M14 同一缺口，
> 需要用户确认密钥处置）；② 前端时间格式化**第 3 份未上提**（`TD-18`）；
> ③ `DEPLOY_STEP_DANGEROUS_COMMAND` 执行期路径只有单测覆盖（门面替身），未做真机注入实验。

> **M16 Artifact（2026-10-19 更新）**：✅ **设计 9 份已定稿**（`docs/modules/Nexora_Artifact/`）。
> - ⚠️ **`00` 的发现（与 M15 同型，但更隐蔽）**：§34 **没有「制品」段** —— 它只在 CI/CD 段里
>   以一句「Git → Build → Artifact → Deploy」出现。→ **新增 3 页**，**§34 已补 `## 制品` 段**。
> - ⚠️⚠️ **9 项业务里有 2 项「归位到别的模块」**（这是本模块最重要的两个决定）：
>   ① **`Release` 归位到 M15**（发布单语义已交付，再建表会产生两个「发布」概念）；
>   ② **`Upload` 归位到 M19**（三段式：Storage 签发 key → 前端直传 → 本模块**接受**）。
>   剩 7 项落在本模块（Artifact / Version 字段 / Repository / Build 字段 / Download 跳转 /
>   Distribution = 下载+复制命令 / Retention = 标记+人工清理）。
> - ⚠️ **Harbor 约束的落地**：`kind=OCI` **只有坐标**（registry/project/repository/tag + sha256），
>   **不自建 registry**、不核对 digest、不做 tag 列表/扫描/删除（都需要 Harbor 凭据）。
> - ⚠️ **保留期刻意不自动删**（`D204`）：制品是「能不能回滚」的前提，而本模块**无法知道**
>   哪个版本被 M15 引用（反向依赖不允许）→ 只标记 `expired`（**派生值**，无调度器）+ 人工 `purge`。
> - ✅ **`03` 的「真插一条」预实测：25 项 = 25 符合预期**（合法 5 / 形状 8 / 双向载荷 4 / 状态与唯一 8），
>   顺带验过 `{64}` 正则上限、`CHAR(64)` + 正则、`[[:space:][:cntrl:]]` 三个「不确定」的写法。
>   ⚠️ 第 25 条**刻意证明「库层不管」**：`artifact.kind = repository.kind` 是跨表规则，只能应用层判。
> - ⚠️ **跨模块真实约束（必须让用户知道）**：M19 的**分片上传未接通** → 本模块实际单文件上限
>   是 **8 MiB**（不是配置的 2 GiB）。`07` §3.4 在对话框里明说，`09` §八 #3 登记。
> - ⚠️ **`08` 的 License 核验**：Harbor = **Apache-2.0**（一手 LICENSE 正文 + §54 已有该字段）；
>   ⚠️ §53 的「禁止无授权复制代码」**比 License 严** → 一行 Go 代码都没参考，只参考概念。
> - 新登记：暂无（若实现期发现新债，按 TD-19 起编）。⚠️ **开工前提**：M03 第 8 次四处注册
>   （4 点 / 3 高危 / member 恰好 14）→ 实现（`09` §九 的顺序）。

> **M16 实现（2026-10-20 更新）**：✅ **后端 + 前端已交付**（含 3 处实现期发现 + 1 笔技术债结清）。
> - **后端**：2 表（`V1600`）/ 2 聚合 / 20 错误码 / **2 态**状态机（过期是派生值）/ 12 端点 / 5 个审计动作；
>   ⚠️ **实现期发现 3 处设计缺陷并已回写**：① 单文件上限键的**默认值读不出来**
>   （`nexora.artifact.file.max-size-bytes = 2147483648`，而 M04 只有 `findInt`，
>   `Integer.MAX_VALUE` **比 2 GiB 小 1**）→ 单位改为 **MiB**（`02` §七）；
>   ② `04` §3.4 的 OCI `downloadUrl` 是**猜的**（Harbor 的 project 段既可能是名字也可能是 id，
>   且「registry 基址」会是第 4 个配置键）→ 恒 `null` + 精确的 `docker pull` 命令（`04` §3.4）；
>   ③ `02` §3.5 的「删存储对象」**做不到**（M19 门面没有删除方法；若加「按 key 删」，
>   `artifact:manage` 就能绕过 `storage:delete` = 跨模块提权）→ 只删登记记录 + 显式告知
>   「字节仍在」（`02` §3.6）。
> - **前端**：3 页（`/artifacts`、`/artifacts/:id`、`/artifacts/repositories`）+ 2 菜单项 +
>   `ArtifactTypeBadge` + 3 份 lib；⚠️ 文件类登记**复用 M19 的 `FileDropzone`**（不自己实现上传），
>   并在对话框里**明说 8 MiB 上限**（M19 分片未接通）。
> - **验证**：模块单测 27 + 架构守卫 9 + **持久化集成 8**（真库：部分唯一索引的软删释放 /
>   条件更新 0 行 / **过期窗口按各仓库保留期** / 大小写不敏感搜索 / 乐观锁 0 行）+ IAM 29；
>   前端 22 + 全量 589（O-33 文案守卫已纳入 M16 的 19 条差异）。
> - ✅ **`TD-18` 结清**（前端时间格式化第 4 份 → 上提 `@/lib/time-format`，M14/M15 改为重新导出）。
> - **真实 HTTP 冒烟（47/47，`nexora_e2e` 真库 + Flyway 实跑 `V1600`）**：限额（含 MiB 换算）/
>   仓库 428·201·409 重名·409 乐观锁·400 保留期/ 登记 OCI 全链（`artifactRef`、`expiresAt=null`）/
>   5 类形状拒绝 / 2 类 404 / ⚠️ **`status=EXPIRED` 与 `kind=OCL` 实测 400**（不静默返回全部）/
>   列表筛选（`expired` 派生 + `pageSize` 夹取）/ 下载（OCI `downloadUrl=null` + `pullReference`）/
>   核对（`ready=null`）/ 删除 428→200→404 / **软删后同版本重发 201** / 清理 `purged=0`。
>   ⚠️ 登录账号的 `artifact:*` 4 点**运行时可见** —— M03 第 8 次注册真的生效。
> ⚠️ **未做（如实登记）**：① **真 S3 冒烟**（FILE 的登记→预签名→核对）未跑 —— 需真实上传 +
> M19 分片未接通，因此 `requireIssued` / `requireBytesReady` 的运行时路径只有单测；
> ② `ARTIFACT_STORAGE_UNAVAILABLE`（502）运行时路径只有单测（需「禁用 M19 启动一次」）；
> ③ OCI digest 真实性不核对（无 Harbor 凭据 —— `00` §六 #1）。

### 4.3 最后：P3（M21–M23）

M21 Billing、M22 AI、M23 Plugin。**建议最后做**（原文即 P3）。
**M23 Plugin 要等有真实扩展需求再做**（AGENTS.md：不要把所有模块都做成 PF4J 插件）。

---

## 五、防偏离机制（本文件的核心）

**问题不在「写得对不对」，而在「设计与实现之间的传递」。**
所以机制要落在**传递的节点**上，而不是落在「多写文档」上。

### 5.1 模块开工前（准入检查）

**每一项都必须有明确答案，写进该模块的 `00-scope.md`**：

- [ ] **这个模块的 schema 是哪个？**（读 `V1__init_schemas.sql` 的注释，**不要猜**）
- [ ] **仓库里已有什么？**（读 `backend/modules/`、`application.yml`、`pom.xml`
      —— M08 的设计文档就因为**没查骨架**而给出了错误建议）
- [ ] **要复用的既有机制列全了吗？**（可见性 Facade、`CommandSupport`、`allowedActions`、
      物化路径、乐观锁、租户上下文拦截器……**逐条写明「复用 X，不另实现」**）
- [ ] **这个模块要发/订阅哪些领域事件？**（**订阅方必须真实存在** —— O-37 就是（已修，2026-10-20）
      「事件发了但零订阅者」）
- [ ] **设计里所有「应该这样」的断言，有对应的验收用例吗？**（O-34 的形态：
      三处文档都说该占位，实现没做，没人发现）
- [ ] **把「待决项」集中列出来，在编码前定掉**（M07/M08 的经验：
      编码后才发现待决项，代价是返工）

### 5.2 模块交付时（自检清单 —— 直接对应 39 个问题的形态）

**这六条是从真实缺陷反推出来的，每条都对应至少一个已发生的问题**：

| # | 自检项 | 对应的问题 |
|---|---|---|
| 1 | **每个写接口都有「真的写一行再读回来」的集成测试** | O-30（附件写入从交付起就是坏的，因为只测了读） |
| 2 | **每条安全边界/默认值都有守卫测试**（改坏就红） | O-39（`CUSTOM→SELF` 零覆盖）、O-13（权限点漏登记） |
| 3 | **每个「存在但零调用方」的方法都要么接线、要么删掉** | O-37（快照刷新方法零调用方 → 可见性错位） |
| 4 | **前端不得硬编码后端错误消息**（用守卫测试钉住） | O-33（47+ 条副本，后端改文案界面不变） |
| 5 | **错误消息必须能被「按它去做」** —— 不能指向不存在的字段/原因 | O-22、O-27、O-32 |
| 6 | **真实浏览器走一遍写操作**（不只是页面能渲染） | O-23/O-24/O-25（三个 P0 全是浏览器里发现的） |

### 5.2.1 迁移纪律（O-2 的落地点）

`spring.flyway.out-of-order` **已启用**（决策见 `OPEN-DECISIONS.md` §O-2）：迁移版本号按模块分段
（M01=`V1xx`、M02=`V2xx`…），后补的历史迁移会拿到比已应用迁移更小的号，不加此项已迁移环境启动即失败。
代价是**全局放宽了顺序防线**，故用下面两条纪律补回来——

| # | 纪律 | 为什么 |
|---|---|---|
| 1 | **新增迁移一律用本模块号段的「下一个空号」**，**禁止回填空号** | 分段号段的收益（模块自治、互不阻塞）大于顺序校验；而「不回填」能补回大部分防线 |
| 2 | **已应用的迁移文件绝不修改**，要改就新增一个 | 校验和会变，已迁移环境直接启动失败（V1 改不了 schema 归属、只能新增迁移，就是这个原因） |

> **为什么写在这里而不是只写在决策文档里**：决策文档记录的是「当时怎么判的」，
> 而纪律**要进纪律表才会被当成规则执行**。O-2 在 `CHECKLIST.md` 里挂了很久，
> 卡的就是这一步——建议段早就写好了，纪律没落地。

### 5.5 平台级技术债（**跨模块重复实现的清单**）

> **为什么单开一节**（2026-09-27，M09 设计时新增）：
> 这些是「同一规则多份实现」的问题（**违反硬约束 2**），
> 但它们的**登记方式一直是「散落在各模块的注释里」** —— M07 记一次、M08 记一次、
> M09 记一次，**没有任何一处能看到「总共有几条、各几份」**。
>
> **M09 交付设计文档时发现**：前端角色等级比较这件事
> **已在四个模块的注释里各挂了一轮**（M07 登记、M08 第二次、M09 第三次）——
> **这是「用注释记待办」这个做法的失效**：注释不会被搜到，也不会被评审看到。
> **因此把它们提上来，作为显式的技术债条目。**

| # | 技术债 | 现状份数 | 位置 | 触发条件 / 建议 |
|---|---|---|---|---|
| ~~**TD-1**~~ | ~~**物化路径 + `depth` 工具**~~ | ✅ **已解决（2026-10-11）：1 份** —— `Nexora_Core/common/tree/MaterializedPaths.java`，四个模块的值对象改为**委托** | `backend/Nexora_Core/src/main/java/com/nexora/core/common/tree/MaterializedPaths.java`（+ 它自己的测试） | **已上提到 Core**。⚠️ 原为 **4 份**（M02 `DepartmentPath`、M07 `RequirementPath`、M08 `TaskPath`、M09 `SuitePath`），而 **M08/M09 的类注释写着「照抄 M07」** —— 于是「`depth` 差 1」这个真实缺陷的说明被**抄了三遍**。✅ 处置：形状（正则 / `depth` / 尾斜杠 / `/0/` 中间态 / 两种祖先语义）收进 Core，各模块**保留自己的值对象与错误码**（公开 API 一字未改，只委托）。⚠️ **顺带补了两条**：`DepartmentPath` / `SuitePath` 原先**没有**长度校验（库层是 `varchar(512)`）—— 现已一致；且 Core 的用例是**唯一**覆盖「两种祖先语义只在自身这一点上不同」的地方 |
| **TD-2** | ~~`JsonbStringTypeHandler`~~ | ✅ **已解决**（2026-10-03 核实：模块里 **0 份**，`Nexora_Core/common/persistence/` **1 份**，**14 个文件**引用它） | `backend/Nexora_Core/src/main/java/com/nexora/core/common/persistence/JsonbStringTypeHandler.java` | **M09 交付时上提到 Core 并删除了各模块的副本**。⚠️ **本行原先写「4 份（M09 需要第 5 份）」—— 那是过时的**。**保留本行是为了记录「它曾经是 5 份」这个事实**，避免下一个人再上提一次 |
| ~~**TD-3**~~ | ~~**前端角色等级比较**（`roleAtLeast` / `PROJECT_ROLE_LEVELS`）~~ | ✅ **已解决（2026-10-11）：1 份** —— `frontend/src/app/permissions/role-levels.ts`；M06/M07/M08 的 `permissions.ts` 改为**转发**（M09 复用 M06 的 `ProjectRoleGuard`，本就没加第二份） | `frontend/src/app/permissions/role-levels.ts`（+ `role-levels.test.ts`） | **已上提到 `@/app/permissions/role-levels.ts`**（与 `07-ui-pages` §5.3 / §7.3 的首选方案一致）。⚠️ **四次登记是症状，不是解决方案** —— 现在结清。✅ 新增一条**身份守卫**：`role-levels.test.ts` 断言三个模块转发的是**同一个函数对象**（`toBe`）—— 若有人改成「复制一份」，语义用例**仍然全绿**，只有这一条会红。⚠️ 顺带发现：前端**没有**任何「模块之间不得互相 import」的守卫，而实际存在大量跨模块 import（`task → project` 11 处、`requirement → project` 6 处…）—— **已另立 TD-11 登记** |
| **TD-4** | **编码序列 SQL**（`ON CONFLICT ... RETURNING`） | **3 份**（M10 **未增加**） | M07 `requirement_seq`、M08 `task_seq`、M09 `testcase_seq` | **本期接受**（SQL 在各自的迁移里，跨模块共享需要动迁移文件）。**核实 2026-10-21：仍是 3 份**（M07/M08/M09 各一），M12–M23 未增加 —— 结论不变 |
| **TD-5** | **`StepNo` 重排 / 整体替换的编辑体验** | — | **M09 新增**（`TestCaseStepsEditor`） | **不是重复实现，是观察**：若将来的模块也有「有序内嵌集合的整体替换」，应当抽成共享组件。**当前只有 M09 一处，不提取** |
| ~~**TD-6**~~ | **多段异常映射**（把底层异常分类映射成模块错误码） | **2 份** | M10 `SshTransport.classify` / `toNexoraException`；M10 `ServerFileService`（**已删除**，改为依赖 `SshSftpSession` 的包装） | ⚠️ **触发条件已满足（核实 2026-10-21）**：现在**有 2 份**——M10 `SshTransport.classify`（`ConnectionProbeResult.FailureReason`）与 M17 `JdbcDatabaseAccessAdapter.classifyConnectFailure`（`ConnectionProbeResult.Conclusion`）。两者都是「按异常类型 / SQLState / **消息措辞** 归类成连接失败原因」，而「按消息措辞」天生脆弱（依赖驱动与数据库版本的文案）。<br>⚠️ **但「同名」不等于「同概念」**（逐值核对过）：M10 `FailureReason` = `CONNECTION_REFUSED` / `TIMEOUT` / `DNS_FAILURE` / `AUTH_FAILED` / `HOST_KEY_REJECTED` / `OTHER`（**只有失败**）；M17 `Conclusion` = `CONNECTED` / `HOST_UNREACHABLE` / `AUTH_FAILED` / `DATABASE_NOT_FOUND` / `TLS_FAILED` / `TIMEOUT`（**含成功态**）。**交集只有 `AUTH_FAILED` 与 `TIMEOUT`** —— 一个是「失败原因」，一个是「探测结论」，所以**不该合并成一个类型**（合并只会造出一个半数字段永远为空的类）。<br>**真正可共享的只有两样**：①「按异常类型 / SQLState 优先、消息措辞兜底」这个**手法**；② 各实现自己的**提示词表**。这正是原文说的 `FailureClassifier`，但它的产出应该是**「归类出的失败原因字符串 + 依据」**，而不是替两个模块决定枚举。<br>**需要拍板**：要不要现在做这个 `FailureClassifier`？⚠️ 若做，必须先定「M17 的 `CONNECTED` 怎么表达」（它不属于失败原因）。<br>✅ **2026-10-21 定案：共享「机制」，不共享「词汇表」** —— `Nexora_Core` 新增 `com.nexora.core.common.failure.FailureHintMatcher`：① `matchesAny(Throwable, hints…)`（大小写不敏感、null 安全）；② `firstMatch(Throwable, List<Rule<T>>)`（**顺序即优先级**，结果类型由调用方给）。两个模块各自的**枚举与提示词表原样保留**：M10 把散落的 `if` 收成一张 `HINT_RULES` 表（`firstMatch(...).orElse(OTHER)`），M17 把私有的 `containsAny` 换成 `matchesAny`（**保留它「SQLState / 错误码优先、消息兜底」的交错判断**——那不是消息匹配能替代的）。→ 「同名但不同概念」的问题没有靠合并解决，而是靠**只共享真正相同的那一层**。⚠️ 守卫 `FailureHintMatcherTest`（**6 例**）：大小写 / **顺序即优先级**（同一消息喂两种规则顺序，结果相反）/ 不命中返回空 / `null` 消息 / 空提示词在构造期被拒 / **不遍历 cause 链**。验证：Core 98 + M10 155 + M17 125 项全绿，checkstyle 0；全量 install 绿 |
| ~~**TD-7**~~ | **jsonb 数组的解析**（前端） | **2 份**（M11 **增加 1 份**） | M10 `server/lib/server-format.ts` 的 `parseArray`；M11 `resource/lib/resource-format.ts`（**未复用 M10 的**，因为它还处理 `PublishedPort` 的对象数组） | **观察**：两处都是「后端下发 jsonb 字符串，前端解析」。**若 M12（监控）也这么做，应抽成共享工具**。当前两份的形状不同（M10 是 `{mount,totalKb,usedKb}`，M11 是 `PublishedPort`），**暂不提取** ✅ **已不成立（核实 2026-10-21）**：全前端只有 **1 份** `parseArray`（`modules/server/lib/server-format.ts`）—— 原记的 M11 那份已不在。另外三处 `JSON.parse` 各是**不同形状**（`project-format` 解析筛选值、`audit/api` 解析错误信封、`use-terminal` 解析 WS 控制帧），不是同一件事，**不该合并**。⚠️ 判据：**「都用了 JSON.parse」不等于「同一形状」** —— 原条目把「解析 jsonb」与「解析任意 JSON」混了。 |
| ~~**TD-8**~~ | **「容器属于哪个应用」的匹配规则** | **2 份**（**M11 新增**）<br>⚠️ **规则分叉已修（2026-10-06）；「两份实现」仍未合并** | ① Java 读路径：`ResourceViewAssembler.countContainers`（按 `compose:<项目>` / `container:<名>` 现算）；② SQL 写路径：`ResourceInventoryRepositoryImpl.relinkContainersToApplications`（把同一规则**物化**进 `resource_container.application_id`） | ⚠️⚠️ **原记录写的是「两者规则逐字相同」—— 这句话本身是错的，已于 2026-10-06 更正。**<br>实际是：Java 侧是 **`if/else`**（`isComposeManaged() ? compose:<项目> : container:<名>`），而 SQL 侧写成了 **`OR`**（`app_key = 'compose:'\|\|compose_project OR app_key = 'container:'\|\|name`）。<br>**后果（已修）**：Compose 容器的 `name` 与 `compose_project` **都非空** → 同时匹配两个键 → `UPDATE … FROM` 多行匹配时结果**不可预测**。实测：容器 `name=beta` 属于项目 `beta`，库里只有 `container:beta` 时，旧 SQL 把它**挂到了那个普通容器应用上**，而读路径算出来是「不归属任何应用」。<br>✅ **已修**：SQL 补上判别条件（`compose_project IS NOT NULL` / `IS NULL`），与 Java 逐字一致；回归测试 `ResourcePersistenceIntegrationTest.Compose容器不会被误挂到同名普通容器应用上`（**已验证它在旧 SQL 下会红**）。<br>⚠️ **仍未合并的仍是「两份实现」本身**：`application_id` **只写不读**（装配类注释即写明），而 Java 那侧算容器数是**免费的**（容器列表本来就已加载）。<br>**建议（需你定）**：删掉物化列 + 那段 SQL（则 Java 成为唯一实现，且去掉死重量），或让读路径改读 `application_id`。**本期只修了分叉，没有合并**。<br>✅ **2026-10-21 补：先把「将来会活下来的那一侧」钉住了** —— 读路径 {@code ResourceViewAssembler.countContainers} 此前**没有任何测试**（唯一的歧义守卫打在 SQL 与物化列上），一旦按方案①删列，那个歧义就彻底没人守。→ 新增 `ResourceViewAssemblerCountTest`（**3 例**）：① `name=beta` 且 `compose_project=beta` 的容器**只算进 `compose:beta`**（不误算进 `container:beta`）；② 普通容器只算进 `container:<名>`；③ 同服务器多容器只数键相等的。⚠️ **红验证**：把 `countContainers` 临时改成「永远用容器名」→ **2 例精确变红**（普通容器那条仍绿 —— 它不依赖 compose 分支）。<br>⚠️ 仍需拍板：**要不要现在删物化列**（那需要一个 `V1102` 迁移 + 删实体字段 + 删`relinkContainersToApplications` 与 `DiscoveryService` 的调用 + 改写那条 SQL 测试）。守卫已就位，做起来比之前安全。<br>✅ **2026-10-21 收尾：删列已做**（`V1102__drop_container_application_link.sql`）—— 删 `application_id` 列 + FK + 索引，删 `relinkContainersToApplications`（接口与实现）、`ResourceInventoryRepositoryImpl` 的 `JdbcTemplate` 依赖、`DiscoveryService` 的调用；原来打在 SQL 上的两条用例换成一条 **schema 守卫**（断言该列不存在，防止有人重新物化）。→ 现在「容器属于哪个应用」**只有 `ResourceViewAssembler.countContainers` 一处实现**。⚠️ 迁移是**破坏性**的（DROP COLUMN），但该列只写不读，不影响任何读路径。验证：M11 **152** 项 + `ResourcePersistenceIntegrationTest` **15** 项（真库，迁移已实际执行）全绿 |
| ~~**TD-9**~~ | ~~**「乐观锁缺 `version` 参数」的状态码跨模块不一致**~~ | ✅ **已修复（2026-10-06）** —— M10 的 **8 个**写端点全部改为 400 | ① 走 **query 参数**的 3 个端点（`DELETE /servers/{id}`、`DELETE /server-groups/{id}`、`POST /server-credentials/{id}/retire`）→ `version` 改**必填** → 平台 `GlobalExceptionHandler` 统一给 **400 `BAD_REQUEST`**<br>② 走**请求体**的 5 个端点（`PATCH /servers/{id}`、`PATCH /server-groups/{id}`、`PUT /servers/{id}/credential`、`PUT /servers/{id}/group`、`POST /server-credentials/{id}/rotate`）→ `version` 加 `@NotNull` → **400 `VALIDATION_ERROR`** | **判据不是「取更严的那个」，而是「标准与平台都已经定过」**：<br>① `409 Conflict` 的语义是「请求与目标资源的**当前状态**冲突」，而缺 `version` 时服务器**还没有机会看资源状态** —— 它是「请求不完整」（客户端错误），语义上是 **400**；<br>② 平台的 `GlobalExceptionHandler` **本来就**把「缺必填参数」映射成 `400 BAD_REQUEST`、把「请求体校验失败」映射成 `400 VALIDATION_ERROR` —— **M10 是绕过它的那个**；<br>③ Spring 对必填 `@RequestParam` 的默认行为也是 400。<br>⚠️ **真正的坑在请求体那 5 个端点**：命令里 `version` 是**原始类型 `long`**，缺字段会被 Jackson **静默填成 0**，再走「版本不匹配」报 409 并提示「服务器已被他人修改，请刷新后重试」——**而根本没有人修改过**。<br>✅ 回归测试：`ServerApiIntegrationTest.缺少版本号返回400`（同时锁住「修复前是 409」这条回归）。<br>⚠️ **`SERVER_VERSION_CONFLICT` 仍然保留 409** —— 它现在只表示「版本**确实过期**」 |
| ~~**TD-10**~~ | ~~**JSX 文本里的 markdown 强调标记（`**`）**~~ | ✅ **已修复（2026-10-05）** —— 全仓 **34 处**（M11 10 + task 11 + server 9 + testcase 1 + requirement 1 + audit 1… 见下） | 全部 `.tsx`（**排除 5 处合法例外**，见下） | ✅ **已清零**，并有**全仓**守卫 `frontend/src/jsx-text-hygiene.test.ts`（**已验证它会红**）。<br>⚠️⚠️ **原来的 grep 是个陷阱**：它报 29 处，但其中 **5 处是合法的**，盲改会**破坏语义**：<br>① `已替换为 ***`（**脱敏占位符**，不是 markdown）；<br>② `<code>**加粗**</code>` ×2（M07/M08 的评论编辑器 —— 它在**告诉用户「这里不支持 Markdown」**，改成 `<strong>` 会从「展示语法」变成「应用语法」）；<br>③ 多行 JSX 注释 ×2（不渲染）。<br>⚠️ 因此守卫的匹配式是「`**` + **非星号内容** + `**`」并豁免 `<code>` 行与注释块 —— **不要简化成「文件里不许出现 `**`」**（那会误报上面三处，而误报的守卫会被删掉） |
| ~~**TD-11**~~ | **前端模块之间「可以互相 import 到什么」没有约定，也没有守卫** | **多处**（实测：`task → project` **11**、`requirement → project` **6**、`testcase → project/requirement/task` **各 2**、`resource → project` / `requirement → organization` / `project → organization` …） | `frontend/src/modules/*/` 之间直接 `import … from "@/modules/<别的模块>/…"`（hooks / types / context / 组件都有） | ⚠️ **2026-10-11 发现（做 TD-3 时）**：后端有 `NexoraModulithTest` + ArchUnit 守着「只能通过 `api` / 事件 / 适配器通信」，而**前端什么都没有** —— 因此 TD-3 那类「从别的模块的目录导入」**不会被任何测试发现**。⚠️ **但不要照搬后端规则**：前端的复用面天然更大（一个 `useProjectMembers` 钩子被三个模块用是合理的），**一律禁止会制造大量无意义改动**。<br>**建议（需你定）**：① 给每个模块一个**显式的出口**（如 `modules/<x>/index.ts` 或 `public.ts`），守卫只允许「跨模块 import 出口」；② 或者只在 `AGENTS.md` 写一条约定 + 加**守卫测试**（扫描 `modules/*/` 里的 `@/modules/<别的>/` import，对照一张**已登记的白名单**）。⚠️ **当前不做** —— 它需要先定「哪些算公开出口」，那是设计决定 ✅ **已实现方案 ②（2026-10-20）**：`frontend/src/guard/module-boundaries.test.ts`（4 例）—— 扫描 `modules/*/` 里所有 `@/modules/<别的模块>/` import，对照一张**已登记的白名单**（21 对）；① 扫到未登记的 → 红（报出具体文件）；② 登记了但已不存在的 → 红（防台账变化石）；③ 每条登记必须有理由；④ 扫描范围非空。⚠️ **红验证已做**：临时加 `billing -> ai` 的 import → 精确报出 `billing\probe-boundary.ts` → 复原回绿。⚠️ **登记表是债务台账，不是背书**：21 对里大部分是历史遗留，**没有逐条核实过「为什么需要」**；要清理某条时从表里删掉、修好 import、跑测试即可。⚠️ 未做：方案①（每模块显式出口 `public.ts`）—— 那会改动 21 处 import 的路径，且需要先定「哪些算公开出口」。 |
| ~~**TD-12**~~ | ~~**出站地址策略（SSRF 防护）**~~ | ✅ **已解决（2026-10-11）：1 份** —— `Nexora_Core/common/net/`（`OutboundAddressPolicy` + `HostResolver` + `SystemHostResolver`）；M20 的 Webhook 出站改为**直接依赖 Core** | `backend/Nexora_Core/src/main/java/com/nexora/core/common/net/`（+ `OutboundAddressPolicyTest`） | **已上提到 Core**。⚠️ 原状：M20 有一份 **package-private** 的实现（注释写着「它不是领域概念」——**在那个时点是对的**，只有 M20 用），而 **M12 的探测也要打用户给的 URL** → 即将变成 2 份。✅ 处置：**连 `HostResolver` / `SystemHostResolver` 一起上提** —— 因为 `HostResolver` 的 javadoc 里带着一条**安全要求**（「域名**只解析一次**，且连接用**已校验的那个 IP**」），各写一份会让第二份**丢掉它**（丢掉的后果是静默的）。⚠️ M20 的「经 transport 注入桩 resolver」用例**留在 M20**（它们测的是「transport 有没有真的调用策略」，不是策略本身）。⚠️ **探针已验证**：把 Core 的策略改成恒返回 `false` → **M20 的 transport 用例红 2 条**（证明真的在委托）|
| ~~**TD-13**~~ | ~~**`varchar[]` 列的类型处理器**（`StringArrayTypeHandler`）~~ | ✅ **已解决（2026-10-12）：1 份** —— `Nexora_Core/common/persistence/StringArrayTypeHandler`；M20 的 `NotificationWorkflowEntity` 改为 import Core 的那一份 | `backend/Nexora_Core/src/main/java/com/nexora/core/common/persistence/StringArrayTypeHandler.java` | **已上提到 Core**（与 `JsonbStringTypeHandler` 同包 —— **「形状的家」是现成的**）。⚠️ 原状：M20 有一份，且**它自己的 javadoc 就写明了这条路**：「⚠️ 若第二个模块也需要数组列，那时再提升到 `Nexora_Core`（与 `JsonbStringTypeHandler` 的处境相同）」。⚠️ **M12 就是那个第二个模块**（`observability.alert_rule.channels` 也是 `varchar(16)[]`）→ 不处理就会写出第二份（违反 `AGENTS.md`「同一规则只能有一个可信实现」）。✅ **没有改动任何公开 API**：M20 只换了 import，行为一字不变（`MEMORY.md` 1.8：公开 API 一字不改 ⇒ 调用方零改动）。✅ **验证**：`mvn -pl Nexora_Core,modules/Nexora_Notification,modules/Nexora_Monitor install` → 三个模块 SUCCESS；**M20 的单测全绿**。⚠️ **与 TD-12 同一手法** —— 都是「趁第 2 份还没写出来时上提，成本最低」|

| ~~**TD-14**~~ | ~~**前端时间范围选择器**（预设 + 自定义 + 上限校验）~~ | ✅ **已解决（2026-10-12）：1 份** —— `frontend/src/components/time-range/`（`time-range.ts` 纯函数 + `time-range-picker.tsx` 组件） | ① audit 的 `AuditTimeRangePicker.tsx` **已删除**，`lib/audit-query.ts` 改为**转发共享层**（同一批函数对象）；② monitor 的档位型**保留、不合并** | ⚠️ **原状**（M12 的 `07` §六 已登记「若 M13 也需要，应上提」）：M13 就是第二份（与 audit 同形）。✅ **处置（已执行）**：上提到 `@/components/time-range/`；组件接受 `presets` / `maxDays` / `label` / `id`（audit 传自己的预设集、默认 7 天；日志用 `15m/1h/6h/24h/7d`、默认 1 小时）——「**共享形状不共享取值**」；audit 页面调用改为显式传 `TIME_RANGE_PRESETS`（**行为一字不变**）。⚠️ **monitor 的档位型不合并**（**形状相同 ≠ 概念相同**：它连着 `maxPoints` 与聚合粒度）。⚠️ **守卫**（`frontend/src/guard/time-range-single-home.test.ts`）：① **同一性** —— audit 转发的必须是共享层的**同一批函数对象**（`toBe`，TD-3 手法）；② **源码扫描** —— 除共享层外全仓不得**定义** `validateTimeRange` / `rangeSpanDays` / `presetRange` / `toLocalInputValue` / `fromLocalInputValue` 五个函数（⚠️ 扫**定义**不扫「名字出现」；⚠️ `TIME_RANGE_PRESETS` 是**各模块自己的数据**、**不在扫描范围**——否则误报 monitor 的档位型，**误报的守卫会被删掉**） |
| ~~**TD-15**~~ | ~~**前端代码编辑器（等宽 + 行号栏）**~~ | ✅ **已解决（2026-10-14，M14 实现期）：1 份** —— `frontend/src/components/code-editor/`（`code-editor.tsx` + `code-editor.test.tsx` 7 例） | ① M17 `QueryPage` 的内联写法**已删除**，改为 `<CodeEditor minHeight={160} />`（**行为一字不变**）；② M14 的 YAML 编辑器用同一个组件（`minHeight={480}`，只读档走 `disabled`） | ⚠️ **原状**：M17 一份（`QueryPage` 137 行行号栏 / 146 行 `spellCheck`），M14 即将写第二份。✅ **处置（已执行）**：上提到 `@/components/code-editor/` —— **共享形状不共享取值**（`minHeight` / `placeholder` / `disabled` / `id` / `ariaLabel` 由调用方给）；⚠️ **顺手修掉既有缺陷**：行号栏现在随 textarea 滚动同步（`transform: translateY(-scrollTop)`；原写法不监听滚动 → 长文滚动后行号错位）。⚠️ **守卫**（`frontend/src/guard/code-editor-single-home.test.ts`，3 例）：① 全仓除共享层外不得出现「`select-none` 与 `font-mono` 同行」或 `spellCheck`（**先滤注释行**）；② 共享层必须真的含这两个形状（防「两边都空」假绿）；③ 扫描范围非空守卫。⚠️ **红验证已做**：临时加一份 `Probe.tsx` → 两条 offenders 精确命中 → 复原。⚠️ 盲区如实登记：换一种类组合自造行号栏（`font-mono` 写进 style / 用 `tabular-nums`）扫不到 —— 「守卫覆盖的是它扫的那些文件，不是它针对的那类缺陷」 |
| ~~**TD-16**~~ | ~~**命令组装（export 前缀 + POSIX 单引号转义 + 键排序）**~~ | ✅ **已解决（2026-10-18，M15 实现期）：1 份** —— `backend/Nexora_Core/src/main/java/com/nexora/core/common/command/CommandScript.java`（`appendExports` + `quote` 两个静态纯函数 + 7 例测试） | ① M14 的 `CommandAssembler` 改为**纯委托**（行为一字不变：先 VAR 组再 SECRET 组，**不合并排序** —— `CommandAssemblerTest` 的 7 例精确命令断言全绿）；② M15 用同一份（前缀 `NX_` + 后缀 `RELEASE_VERSION` / `RELEASE_ARTIFACT` / `DEPLOY_PATH` / `ROLLBACK_TO` —— 文本与 `04` §3.5 逐字一致）；⚠️ 验收：Core 7 例 + M14 7 例 + M15 `DeployScriptBuilderTest` 7 例（含单引号 / `;` 转义）全绿 |
| ~~**TD-17**~~ | ~~**UTF-8 字节截断（不切断字符）**~~ | ✅ **已解决（2026-10-18，M15 实现期）：1 份** —— `backend/Nexora_Core/src/main/java/com/nexora/core/common/text/Utf8Text.java`（+ 6 例测试） | ⚠️ **M15 写执行器时发现**：M14 的 `LogSanitizer.truncateUtf8`（单段日志上限）与 M15 的部署阶段输出上限是**同一形状**（字节口径 + 不切代理对）。按「趁第 2 份还没写出来时上提」：① 上提 `Utf8Text.truncate`；② M14 的 `truncateUtf8` 改为**纯委托**（行为一字不变 —— M14 的日志测试全绿）；③ M15 直接用。⚠️ 为什么必须上提：按 `String.length()`（char）截断会**超字节上限**；按字节硬切会把一个汉字切成半个 → 产出**非法 UTF-8**（落库报错或变 `?`）。 |
> ✅ **2026-10-20：`O-52` / `O-53` / `O-54` 三条全部结清** —— O-52 侧栏按权限过滤（集中映射 + 6 例守卫；`/profile` 与 3 个未核实 system 页刻意不映射）；O-53 **17 个模块**全部注册模块启停守卫（⚠️ 守卫比原清单**多抓 4 个**：M09/M15/M16/M18）+ 源码扫描守卫；O-54 租户级并发帽接线（`CI_RUN_TENANT_LIMIT` 409，计数与插入之间的竞态**有意保留**）。

| ~~**TD-18**~~ | ~~**前端时间格式化（相对时间 / 绝对时间 / 耗时）**~~ | ✅ **已解决（2026-10-20，M16 实现期）：1 份** —— `frontend/src/lib/time-format.ts`（`formatRelativeTime` / `formatAbsoluteTime` / `formatDuration`） | ⚠️ **M16 是第 4 个需要它的模块**（M13 日志 / M14 CI / M15 部署之后）—— 再抄一份就是第 4 份实现。做法：① 上提三个纯函数（**行为逐字保持**：未来时间回落绝对时间 / `null` → `—` / 负数夹到 0）；② M14 的 `ci-display` 与 M15 的 `deploy-display` 改为**重新导出**共享实现（消费方 `RunsPage` 等与既有测试**一字不改**）；③ M16 直接 import。⚠️ 验收：M13/M14/M15 前端测试 **83 例全绿**（改前改后同一批）+ 全量 **589 例全绿**。⚠️ M13 的 `log-display` 的 `formatLogTime`（带毫秒）/ `formatShortTime`（到分钟）**形状不同**，本轮**不动**（它们不是同一个函数，合并会改变日志页的显示精度）。 |
| ~~**TD-20**~~ | ~~**附件上传状态机（3 值 + 转移规则）**~~ | ✅ **已上提（2026-10-25）：1 份** —— `backend/Nexora_Core/src/main/java/com/nexora/core/common/state/AttachmentUploadStates.java`（工具类，照 `MaterializedPaths` 同款「复数名 + 私有构造器」） | ⚠️ **原状：3 份逐字同源**（M07 `AttachmentStatus` / M08 `UploadStatus` / M09 `UploadStatus`），三份的转移判定式**逐字相同**（`(this==PENDING && (target==READY\|\|target==FAILED)) \|\| (this==FAILED && target==PENDING)`），且 **M09 的 javadoc 自己写着「与 M07 的 `AttachmentStatus`、M08 的 `UploadStatus` 逐字同源」** ⇒ 抄的人知道自己在抄。违反 `AGENTS.md` 硬约束 2。✅ **处置**：形状（取值 + 转移 + `downloadable`/`settled`）收进 Core，**三份改为委托**（公开 API 一字不变；**各模块保留自己的错误码**——那是契约的一部分）；守卫 `AttachmentStatusSingleHomeGuardTest`（3 条，**红验证已做**）。⚠️ **这正是 `HANDOFF.md` §五 说的「同一事实两份来源」那一类**（它举的例子正是「状态枚举」）。⚠️ **同轮查证 `MemberStatus` 的 2 份<u>不该</u>合并**：项目版 `ACTIVE/INACTIVE` vs 租户版 `ACTIVE/REMOVED` —— **同名不同概念**（`TD-6` 的教训） |
| ~~**TD-19**~~ | ~~**列表页翻页控件（上一页 / 下一页）**~~ | ✅ **已上提（2026-10-25）：共享组件 1 份 + 台账冻结其余 13 处** —— `frontend/src/components/list-pagination.tsx`（+ 12 例测试）、`frontend/src/components/ui/pagination.tsx`（**照 shadcn/ui 官方 `pagination.tsx` 逐字补的 primitives**，来源与许可见该文件类注释；⚠️ 官方 = MIT，`§53`「禁止无授权复制代码」不因许可宽松而放宽 ⇒ 仅补**标准组件**这一处，非业务代码） | ⚠️ **原状**：§35 把 `Pagination` 列进「优先使用 shadcn/ui」的清单，但 `components/ui/` **没有它** ⇒ **13 处各自实现**（9 个模块），且**已分叉**：上一页一半 `Math.max(1, page-1)`、一半 `page-1`；下一页三种边界来源；**两处（testcase）连 shadcn `Button` 都没用**（手写 `rounded border px-3 py-1 disabled:opacity-50`）；文案标点有 `·` 与 `，` 两种。✅ **处置（照 TD-11 范式）**：上提共享组件 + **冻结台账**（`frontend/src/guard/list-pagination-single-home.test.ts` 的 `REMAINING`）+ 守卫防新增（**红验证已做**：新增一份 → 精确报出文件名）。⚠️ **为什么没有一次全改**：13 处的**文案标点各不相同**，而这些页面**零测试覆盖**（所属文件无 `.test.tsx`，e2e 也无「上一页」）—— 一次统一会**改动用户可见文案且无法验证**。⇒ 逐处按需迁移，**迁移前先确认文案能逐字保真**（已迁移 `ServerListPage`：`unit="台"` + `showPage={false}` 逐字还原「共 N 台」）。 |

> **★ 为什么建议「P1 收尾」而不是「现在就做」**：
> P1 的模块（M01–M09）交付完成后，**「不改其它模块的文件」这条硬约束的最自然的解除时点就到了**
> —— 因为不再有「改了会影响下一个未交付模块」的问题。
> **若 P1 不做的后果**：P2 的 14 个模块会继续各写一份 ——
> `JsonbStringTypeHandler` 会到第 9 份、`path` 工具会到第 8 份。
>
> ✅ **2026-10-11 执行**：P1（M01–M11）与 P2 第一批（M19/M20）均已交付 ——
> **TD-1 与 TD-3 在这一时点补做完毕**（各 1 份，见上表）。
> ⚠️ 剩余的 `TD-4`（编码序列 SQL）/ `TD-5`（有序内嵌集合编辑）/ `TD-6`（多段异常映射）/
> `TD-7`（jsonb 数组解析）/ `TD-8`（容器归属匹配）都**只有 2 份且形状不同**，
> 按各自的「触发条件」**继续观察**，不强行合并。
> <br>📌 **2026-10-21 复核后的现状**：`TD-7` **已不成立**（只剩 1 份）；
> `TD-8` **已收尾**（删物化列，Java 成为唯一实现）；`TD-4` 仍是 3 份（不变）；
> `TD-6` **已收尾**（只共享「按消息归类」的机制，两个枚举与提示词表各自保留）；
> `TD-5` 维持「观察」。详见上表各行。
>
> **★ M09（P1 的最后一个模块）交付**设计文档**时提出这一节，
> 是因为它是**最后一个能看见「全貌」的时点**。
> **登记位置**：`docs/modules/Nexora_TestCase/08-reference-projects.md` §4.4 / §5.1、
> `07-ui-pages.md` §7.3、`01-module-design.md` §12.5。
>
> **★ 2026-10-03（M10 交付时）的更新**：
> 1. **TD-2 已解决**（M09 交付时上提到 Core）—— **本表原先那一行是过时的**，
>    这正是「用表格记状态」的固有风险（与 `CHECKLIST.md` / `PROGRESS.md` 互相脱节同一形态）。
> 2. **M10 一个都没增加** —— TD-1 / TD-3 / TD-4 的份数在 M10 之后**不变**。
>    这是**刻意的**：M10 是第一个**运维域**模块，它不碰研发域的树结构、项目角色与编码序列。
>    **「新模块没有增加技术债」本身是一条值得记录的信息** ——
>    否则下一个人无法区分「没增加」与「没登记」。
> 3. 新增 **TD-6 / TD-7** 两条**观察**（各只有一处，**按纪律不提取**）。

### 5.3 每个模块完成时（验收动作）

- [ ] **联调**：真实实例 + 真实 HTTP，走**主链路 + 协作 + 边界**（不只是 happy path）
- [ ] **浏览器**：至少走一条**写操作**（渲染正常 ≠ 能用）
- [ ] **文档回写**：把「设计与实现的差异」写回设计文档（**改正文，不是加补充说明**）
- [ ] **更新 `HANDOFF.md` 的可信度分级**（这个模块哪部分是「高可信」、哪部分是「没验」）
- [ ] **把本模块新发现的「已知问题」逐条核实过** —— 未经核实的「已知问题」
      **会在文档里固化成事实并挡住真相**（O-37/O-39 的教训）

### 5.4 贯穿始终：三条纪律

这三条是**我（AI 助手）在本项目反复犯的错**，写在这里供监督：

| # | 纪律 | 为什么 |
|---|---|---|
| 1 | **「A 阻塞 B」「某处也有同样问题」这类判断，必须读原文核实** | 本会话 **6 次**这类判断全部被核实推翻 |
| 2 | **`grep` 命中后回到原文看它出现在什么位置**（代码/注释/引用） | **5 次**把注释当代码、把引用当状态、把枚举标签当错误消息 |
| 3 | **不要反复转述未经核实的「已知问题」** | 它们会固化成「事实」并挡住真相（「部门移动快照」一半是错的，另一半底下是 P1） |

### 5.6 构建与测试的**两条命令**（2026-10-21 起）

父 pom 的 surefire 现在**默认排除 `@Tag("integration")`**（属性 `nexora.test.excludedGroups`）。

| 目的 | 命令 | 需要什么 |
|---|---|---|
| 日常 / 提交前 | `mvn install`（在 `backend/`，可加 `-Dcheckstyle.config.location=config/checkstyle/checkstyle.xml`） | 什么都不用 |
| 集成测试 | `mvn install -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local` | **PG（5432）+ Loki（3100）** |

**为什么改成默认排除**：此前父 pom 没有 `excludedGroups` → `mvn install` 把集成测试一起跑，
而 M13 有 5 个用例连 `127.0.0.1:3100` → **没起 Loki 的全量构建永远是红的**
（实测：`Nexora Loki 不可达：null`）。门禁长期红，人就会习惯性跳过输出 —— 那比没有门禁更糟。
实测收益：全量 install 从 **7m42s → 3m15s**，且 `BUILD SUCCESS`。

⚠️ **排除的只是「执行」，不是「覆盖」**：用例都还在，集成命令在上面。
⚠️ **新增需要外部服务的用例不用改 pom** —— 继承 `AbstractIntegrationTest` 就自动带 `@Tag("integration")`。

⚠️⚠️ **`-Dnexora.test.excludedGroups=` 那一段不能省**（CI 里同样）：surefire 遇到「同时被
`groups` 选中、又被 `excludedGroups` 排除」时**排除优先** → 只写 `-Dgroups=integration`
会跑 **0 个用例**并 **BUILD SUCCESS**。

#### ⚠️⚠️ 第三条命令（2026-10-23 补）：S3 适配器的**真实端点**集成测试

`S3CompatibleStorageProviderIntegrationTest`（M19，5 例）用
`@EnabledIfSystemProperty(named = "nexora.test.storage.endpoint", matches = ".+")`
**默认跳过**（避免在没有对象存储的机器上红）：

```bash
mvn -pl modules/Nexora_Storage test \
    -Dtest=S3CompatibleStorageProviderIntegrationTest \
    -Dnexora.test.excludedGroups= \
    -Dnexora.test.storage.endpoint=http://127.0.0.1:9000 \
    -Dnexora.test.storage.access-key=minioadmin \
    -Dnexora.test.storage.secret-key=minioadmin \
    -Dnexora.test.storage.bucket=nexora-it
```

**它验什么**：预签名上传 URL **真的 PUT 上去**、预签名下载 **真的 GET 回字节**、
`stat` 对不存在的 key 返回空（不是抛异常）、`delete` 真的删掉、**真实分片全流程**。
⚠️ 只断言「URL 里含 `X-Amz-Signature`」证明不了任何事 —— 签名可能算错、
可能因为 **path-style 只设了一处**而指向错误路径。所以必须真发请求。
**实测（2026-10-23，MinIO 在 9000）**：**5/5 通过**。

#### ⚠️ 全仓集成组的基线（2026-10-23 首次全跑）

```bash
mvn test -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local
```

→ **3148 例 / 0 失败 / 0 跳过**（2026-10-23 起 Loki 就绪后**首次全绿**）。
⚠️ 此前那 5 例红（`LogLokiIntegrationTest` / `LogIngestIntegrationTest` / `LogApiIntegrationTest`）
**纯粹是「Loki 没起」**—— 本机起 Loki 后复跑即全绿。

⚠️ **本机跑集成前要先起 Loki**（本机已有容器，**不要再拉镜像**）：

```bash
docker start nexora-loki          # 已有容器（grafana/loki，3100）
# 等 /ready 返回 200 —— 刚起来时会先给 503 `Ingester not ready: waiting for 15s`
until [ "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:3100/ready)" = "200" ]; do sleep 2; done
```

⚠️ **CI 里已自动做这两件事**（`integration-test` job 里 `docker run` + 轮询 `/ready`）；
⚠️ **S3 端点用 rustfs**（`rustfs/rustfs:latest`）而不是 MinIO ——
MinIO 自 2025-10 已停止分发（Docker Hub 404 / Quay 401 / dl.min.io 410），
而本项目本来就用 rustfs（见 `Nexora_Storage/09-test-plan` §2.4）。

⚠️⚠️ **为什么必须定期手动跑这一条**：`mvn install` 只跑单元 + 架构，
**单元 + 架构全绿 ≠ 系统可用**。2026-10-23 首次手动跑就抓到**三个此前几轮自己引入的回归**
（跨租户判据过窄 / 邀请撤销的 `save` 被误删 / 无 ON 的 JOIN 让校验器抛异常成 500）——
**三个都是单元测试发现不了的**（要真库、真会话、真请求）。
**实测（2026-10-21）**：加默认排除后，`.github/workflows/ci.yml` 原来那句
`./mvnw -B test -Dgroups=integration` 跑出 **0 个用例**、退出码 0 —— 一个典型的假绿。
→ CI 已改为 `-Dgroups=integration -Dnexora.test.excludedGroups=`，并加了一步
「数 surefire 报告，跑不到用例就失败」的守卫。

#### §57 Secrets 的静态守卫（2026-10-21 新增）

`backend/Nexora_App/src/test/java/com/nexora/architecture/SecretHygieneGuardTest.java`（**2 例**）：
扫 `backend/*/src/main` 与 `frontend/src`，拦三类**取值形态**（私钥块 / `sk-`·`AKIA` 长串 /
「密钥类名字 = 一长串字面量」）。

⚠️ **不按「出现 secret 这个词」判**：源码里到处是 `NEXORA_SECRET_MASTER_KEY` 这类变量名与
`${...}` 占位符 —— 按词判会永远红（插件守卫踩过同一个坑）。
⚠️ **命中时不把内容打进断言消息**，只报「哪个文件 + 哪一类 + 位置」——
否则密钥会顺着 CI 日志再泄一次。
⚠️ **只扫 `src/main`，不扫测试**：测试夹具需要假密钥。代价如实登记：**测试里的真密钥拦不住**，那靠评审。
⚠️ 红验证：往主源码塞 `sk-live-...` → **精确红**（两条规则同时命中）→ 删掉回绿。
⚠️⚠️ **红验证抓到守卫自己的假绿**：第一版用 `contains("/src/main/")` 判断，而 Windows 路径是
`\src\main\` → **后端一个文件都没扫到**，而「扫描范围非空」又被前端几千个文件满足
→ 塞了密钥也绿。修法：归一分隔符 + **逐根**断言（后端 >100 且前端 >100），而不是只看总数。

#### 告警流水线冒烟（2026-10-22 新增）

`./scripts/e2e/monitor_alert_smoke.py` —— **7 段 / 17 项断言**，约 90–200 秒。

```bash
python scripts/e2e/monitor_alert_smoke.py
python scripts/e2e/monitor_alert_smoke.py --only S1,S2
```

⚠️ **慢是刻意的**：M12 的告警**只有定时任务**（60 秒一轮、`initialDelay` 90 秒），
把等待换成直调 `evaluateAll()` 就测不到「调度器有没有接上」—— 而这条链断掉时
求值器全绿、探测结果也在库里，**只是告警永远不出现**。
⚠️ 状态机是**两步**：`OK → PENDING → FIRING`，即使 `consecutiveBreaches=1` 也要走两轮调度。
⚠️ **告警开箱即用不通知任何人**（未配工作流）→ 见 **O-59**。
⚠️⚠️ 2026-10-22 已修掉背后两个实现缺陷：**工作流没有收件人字段**（`updateRecipients` 零调用方）+
**后台线程里 `resolve()` 抛 `SaTokenContextException` 把求值循环打断**。
现在脚本 S2b 会配好模板+工作流（带收件人），S4 断言**站内信真的到达且变量已渲染**。
⚠️ **凡是「后台线程调 `CurrentOperatorResolver`」的地方都要记住这一条**：
Sa-Token 在没有请求的线程里**抛异常**（不是返回 null）。
⚠️ 恢复路径（`FIRING → RESOLVED`）需要一次**成功**的探测，而 `OutboundAddressPolicy`
拒绝所有环回/私网地址（本沙箱连公网都被解析到内网）→ **端到端测不了**，由单测覆盖；
脚本改断言防线本身（`TARGET_BLOCKED`），**不假装测过**。

#### 前端 → 后端 路径守卫（2026-10-22 新增）

`frontend/src/guard/api-path-parity.test.ts`（**4 例**，纯文本比对，不启后端）：
前端 ~418 处 `api.get/post/...` 的路径，必须都能在后端 ~514 条路由里找到。

⚠️ **为什么需要**：「前端调了一个不存在的端点」**既不是编译错误、也不是单测能发现的** ——
路径是字符串，只有真点到那个按钮才 404。后端改路径 / 删端点、前端手滑写错一段，都会静默变成死按钮。

⚠️ **实测 0 处漂移**（今天全绿，价值在「以后红」）。红验证：把 `/ai/limits` 改成 `/ai/limit` →
守卫精确报出 `GET /api/v1/ai/limit ← frontend/src/modules/ai/api.ts`。
⚠️ 写这条守卫踩的四个坑（无类级前缀 / 类前缀找错位置 / 函数型插值截断 / 模块常量未替换）
**都不会报错，只会让它少扫** —— 所以第一条断言必须是「扫到了多少」。
⚠️ **它不检查字段**（序列化/别名会让文本比对失真），字段一致性仍靠集成测试。

#### 跨租户隔离冒烟（2026-10-22 新增）

`./scripts/e2e/cross_tenant_smoke.py` —— **11 段 / 50 项断言**：
开一个新租户 → 建第一个账号 → 两边各建数据 → 双向验证「别人的 id 一律 404」→
**跨模块矩阵**（8 个模块各抽一个资源，B 造 A 碰）→ **错误方法必须 405 而不是 500**。

```bash
python scripts/e2e/cross_tenant_smoke.py
python scripts/e2e/cross_tenant_smoke.py --only T3,T6
```

⚠️ **前置**：需要一个能登录的平台管理员（租户 0）。引导只在「一个用户都没有」时创建它，
e2e 库里早有用户 → 引导跳过、密码未知。一次性重置（**只对 e2e 库**）：

```sql
UPDATE core.iam_user
   SET password_hash = (SELECT password_hash FROM core.iam_user WHERE username='notify'),
       status='ACTIVE'
 WHERE username='admin';
```

⚠️⚠️ **首跑就抓到一个高危越权**：租户 A 的所有者一个请求就把租户 B **停用**了
（`POST /tenants/{B}/disable` → 200），还能读 B 的配置、写 B 的开关、列出**全部**租户。
根因不是缺权限点，而是**缺作用域判定**（`tenant:disable` 没回答「管理哪个租户」）。
已修：`TenantScopeGuard`（平台级 = 会话租户 0 可跨租户；租户级只能碰自己，跨租户 **404**）。
**任何形如 `/xxx/{tenantId}/...` 的新端点，都必须过这道守卫。**
⚠️ 2026-11-01 补：`tenant:disable` 已改名为 `tenant:platform:disable`（同理 `create` / `archive`）——
守卫需要「路径里有 tenantId 才能比对」，而 `POST /tenants` 没有，所以
**编码归属**这一半必须自己站住。见 `Nexora_Tenant/05-permission-matrix.md` §2.3。
⚠️ 矩阵还抓到 **HTTP 方法写错 → 500**（应为 405）：`HttpRequestMethodNotSupportedException`
不是 `NexoraException`，落进兜底变 500，污染 5xx 告警。已补 405/415 两条处理器。
⚠️ **500 不等于越权** —— 探针拿 500 时先确认「我调对了没有」，再谈「系统有没有洞」。
⚠️ M22 的 provider 是**平台级资产**（`tenant_id = 0`），跨租户共享是设计如此（见 O-58）。

#### 并发冒烟（2026-10-21 新增）

`./scripts/e2e/concurrency_smoke.py` —— **7 段 / 32 项断言**，验证「两个请求同时到」时防线还在。

```bash
python scripts/e2e/concurrency_smoke.py          # 全跑
python scripts/e2e/concurrency_smoke.py --only C4,C5
```

手法是 `threading.Barrier(2)`：**同一瞬间**发出两个相同意图的请求。顺序发两次也能触发乐观锁，
但触发不了「两个都在读到旧状态之后才写」的窗口 —— 而那正是要测的东西。

断言口径三条：**恰好一个成功** / **另一个是 4xx（不是 5xx）** / **错误码是那一个具体的**。

⚠️ 首次运行就抓到三个真缺陷：撞唯一索引 → 500（M11 发现轮次、M04 字典类型）、
同一邀请令牌并发接受 → **两个 200**。已修（全局 `DuplicateKeyException → 409` + 邀请的条件更新）。
⚠️⚠️ **C7 是唯一「钱」的场景**：同一笔支付并发两笔退款，实测在 9900 的支付上退出了 **11882**（120%）——
check-then-act 的「已占用」是读出来的，不加锁两个请求都读到旧值。已修为 `SELECT … FOR UPDATE` 锁支付行。
**新增「累计类校验」（退款 / 额度 / 配额）时，必须先在这里加一段。**
⚠️ **必跑场景**：新增「先查后插」或「状态只能前进一次」的写操作时，先在这里加一段再改代码。

#### 权限点覆盖面的静态守卫（2026-10-21 新增）

`backend/Nexora_App/src/test/java/com/nexora/architecture/EndpointPermissionCoverageTest.java`（**3 例**）：
**一条规则覆盖全部模块** —— 每个 HTTP 端点都必须有 `@RequiresPermission`。

⚠️ **为什么需要**：此前只有 4 个模块（M18/M21/M22/M23）在各自架构测试里断言了这件事，
**其余 20 个模块谁漏注解都不会红** —— 而漏注解 = 任何登录用户都能调。
运行期测不出来（冒烟脚本用 `TENANT_OWNER`，它本来就什么都能调）。
⚠️ **豁免清单 16 条，逐条写理由**，并断言「每条都真实存在」+「条数恰好 16」：
改名后白名单静默失效会掩盖「新端点没权限点」。
⚠️ **只按类名过滤不按包名** —— 第一版按 `.adapter.input.web` 过滤，
`PlatformInfoController`（在 `com.nexora`）直接逃出了守卫。
⚠️ 与 `PermissionEnforcementIntegrationTest`（运行期 401/403/粒度）**互补**：
一个守「声明了会生效」，一个守「每一条都声明了」。

#### 整站 UI 巡检（2026-10-21 新增）

单元/集成测试证明不了「整个系统在浏览器里能用」——这是本文件反复强调的「全绿 ≠ 能用」。
`./scripts/e2e/app_sweep.mjs` 逐个打开**全部 57 个导航路由**，记录：页面是否渲染、
console error、HTTP ≥ 400、以及是否卡在「加载中」。

```bash
# 前置：后端 8086 + 前端 5173 + headless Chrome 开 CDP 9333，先登录建立会话
node C:/Users/32734/.workbuddy-ai/skills/web-app-integration-check/scripts/ui-check.mjs \
     http://localhost:5173 1 <username> <password>
MSYS_NO_PATHCONV=1 node scripts/e2e/app_sweep.mjs http://localhost:5173
```

**2026-10-21 实测**：57 个路由**全部渲染正常、无 4xx/5xx、无 console error**；
抽查 10 个数据页确认有真实内容（审计日志 20 行、CI 运行 4 行、AI 8 行、插件 2 行、系统参数 3 行），
项目/任务/需求三个列表页是**正常空态**（该 e2e 库无对应数据），没有卡加载。
⚠️ 它是**冒烟**不是功能回归：只证明「打得开、不报错、有数据」，不覆盖每个按钮的交互。

#### 跨模块全链路冒烟（2026-10-21 新增）

`./scripts/e2e/full_chain_smoke.py` —— **一条业务链走完 24 个模块的接缝**。

单模块冒烟（`m15/m16/m18/m21/m22_smoke.py`）**结构上只碰一个模块**，而本文件 §三 的结论是
「问题全部在接缝上」。这条脚本补的就是这一段：每一步都**从下游模块读回来**验证上游真的生效了。

```bash
# 前置：后端 8086（nexora_e2e 库）+ 对象存储（9000，bucket 需已存在）
#       + 固定主密钥（AI provider 的密钥是加密存的，换主密钥会让上一轮的 provider 解不开）
python scripts/e2e/full_chain_smoke.py            # 全跑（24 段 / 154 项断言，约 10–20 秒）
python scripts/e2e/full_chain_smoke.py --list     # 列出 24 段
python scripts/e2e/full_chain_smoke.py --only S4,S5
```

**它证明的是「机制」不是「接口能返回 200」**：附件的**两种顺序**都要成立（先核实后登记走快照、
先登记后核实走事件订阅）；M04 定义的自定义字段 M07 真的认；M22 的提案真的由 M17 执行且
**与 M17 直接查询逐字相等**；M13 在 Loki 不可达时给**可见的降级标记**；审计的**22 个模块前缀全部留痕**。

**交付当天抓到四个真缺陷**（M09 全部写操作 400、M10 连接测试与心跳竞态 409、
M04 字典项缺 `value` 时 500、M11 资源发现审计落到租户 0），详见 `PROGRESS.md` §十二 之五。

⚠️ **不进 CI**：它需要「后端 + 真库 + 对象存储」三件套，与 E2E 进 CI 是同一个基础设施决策（待拍板）。

---

## 六、与其它文档的关系

| 文档 | 回答什么 |
|---|---|
| **本文件** | **后续怎么走、怎么不偏离** |
| `CHECKLIST.md` | 待你决定什么 |
| `HANDOFF.md` | 已做到哪、可信度如何 |
| `OPEN-DECISIONS.md` | 每个问题的完整背景 |
| `AGENTS.md` + 实施文档 | **原始方案（最高事实来源）** |

> **信源优先级**（AGENTS.md）：**当前仓库的代码/配置/测试 > 项目文档 > 官方文档 > 联网检索**。
> **本文件不得与 `AGENTS.md` 冲突**；若冲突，以 `AGENTS.md` 为准并回改本文件。
