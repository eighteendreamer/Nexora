# Nexora_Billing（M21）　08　参考项目

> 权威来源：§54（`M21 Billing | P3 | 产品、套餐、订阅、支付 | Stripe/Provider Adapter`）+ §53（规则比 License 严）。

---

## 一、一手 License 核实（2026-10-20）

| 项目 | License | 核实方式 | 结论 |
|---|---|---|---|
| **stripe-java**（官方 Java SDK） | **MIT** | `raw.githubusercontent.com/stripe/stripe-java/master/LICENSE` 前 3 行（`The MIT License / Copyright (c) 2011- Stripe, Inc.`） | ✅ 可参考 API 形状；**本模块不引入该依赖**（v1 不接 Stripe） |

⚠️ **只核实了一个**：§54 只列了 Stripe。⚠️ 开源计费系统（Kill Bill / Lago / Apache Fineract 等）
**本轮未核实 License → 一律不参考**（`MEMORY.md` 1.11：外部事实看一手文件；
未核实的东西不能当依据）。

---

## 二、参考什么（**只参考概念，不引入依赖、不复制代码**）

| 概念 | 来自 | 本模块的落点 | 差异 |
|---|---|---|---|
| **金额用最小货币单位整数** | Stripe API（`amount` 是 integer，单位为分） | `price_minor` / `amount_minor`（`01` D2102） | ⚠️ 我们**加了一条**：参数名带单位（`amountMinor`），因为「元 vs 分」是 100 倍错误 |
| **外部 id 唯一（幂等键）** | Stripe 的 `idempotency-key` 思想 | `uk_billing_payment_external (provider, external_id)` | ⚠️ 我们做在**库层**（唯一索引），不只靠应用层查重 |
| **`PaymentIntent` 的两段式（创建 → 确认）** | Stripe | `POST /payments`（发起）+ `PATCH /payments/{id}`（确认） | ⚠️ 我们不叫 Intent（`MANUAL` 没有「意图」这个概念） |
| **订阅 + 账期 + 账单三段** | Stripe Billing | `subscription → invoice → payment` | —— |
| **部分退款** | Stripe Refund | `refund.amount_minor` + 累计校验 | ⚠️ 我们的累计校验在**应用层**（库层只能校验单条 `> 0`） |
| **Provider Adapter（渠道可插拔）** | §54 原文 | `PaymentProvider` 端口 + `MANUAL` 实现 | ⚠️ v1 只有 1 个实现（`00` §三） |

---

## 三、⚠️ 不参考什么（逐条给理由）

| # | 不参考 | 理由 |
|---|---|---|
| 1 | **stripe-java 的代码 / 依赖** | MIT 允许，但 §53 更严；且 v1 **不接 Stripe** —— 引入依赖会让「有个 SDK 却没接」变成误导 |
| 2 | **Stripe 的 Webhook 机制**（签名、重放窗口、事件类型） | 需要真实 endpoint secret；v1 没有回调入口（`04` §3.4）。⚠️ 接真渠道时必须重做这一层，**不能照抄** |
| 3 | **Proration（按比例折算）** | 需要「天粒度 + 计费周期快照 + 取整规则」；v1 改订立即生效、差额不结算（`01` D2107） |
| 4 | **税务引擎**（VAT / 税率表 / 发票 PDF） | 中国增值税发票是**外部系统**（金税）；做半个税务引擎比不做更危险 |
| 5 | **催收 / 自动重试扣款** | 需要调度器（`00` §五 #3） |
| 6 | **Kill Bill / Lago / Fineract 等开源计费** | ⚠️ **License 未核实** → 一律不参考（见 §一） |

---

## 四、⚠️ 从「不参考」里学到的一条纪律

Stripe 的 Webhook 设计里有一条**我们 v1 学不来**的东西：
**「事件可能乱序到达」** —— 它们用 `created` 时间戳做「旧事件不覆盖新状态」。

本模块**没有**这个问题（没有回调），但**接真渠道时必须补上**：
`PATCH /payments/{id}` 现在是「无条件按请求改」，而真实渠道的回调会**乱序**。
→ 已登记在 `09` §八（未覆盖项）。

⚠️ 这条写在这里是为了提醒：**「我们没这个问题」往往是因为「我们还没做那件事」**。

---

## 五、License 合规结论

| 结论 | 内容 |
|---|---|
| 代码 | **零复制** |
| 依赖 | **零新增**（不引入 stripe-java 或任何计费库） |
| 概念 | 参考「最小单位整数 / 幂等键 / 订阅-账单-支付三段 / 部分退款」—— 都是行业通用形状 |
| 风险 | ⚠️ 开源计费系统 License 未核实 → 未参考；接真渠道时需重新评估 SDK 的 License 与合规 |

---

## 六、下一步

`09-test-plan.md`：用例 2101–2199 + 架构守卫 + **未覆盖项如实登记**（含「乱序回调」）。
