# Nexora_Billing（M21）　09　测试计划

> 用例编号 **2101–2199**。每个用例都有**落点**。

---

## 一、领域单测（`Nexora_Billing` 模块内）

### 1.1 `MoneyMathTest`（**本模块最要紧的一组**，8 例）

| # | 用例 | 断言 |
|---|---|---|
| 2101 | 百分比折扣：`9900 × 1000bp / 10000` | `990`（向下取整） |
| 2102 | ⚠️ **取整方向**：`999 × 3333bp`（33.33%） | **向下**取整（不是四舍五入）—— 多收一分会被用户算出来 |
| 2103 | 折扣封顶：`max_discount_minor` 生效 | 取 `min(计算值, 封顶)` |
| 2104 | 折扣不超过小计 | `min(discount, subtotal)` |
| 2105 | 币种不一致 → 400 | `CURRENCY_MISMATCH` |
| 2106 | ⚠️ 大金额不溢出：`Long.MAX_VALUE / 2` 相加 | 用 `Math.addExact`（溢出**抛**而不是静默回绕） |
| 2107 | `formatMinor` 只做展示换算 | 不改变领域值 |
| 2108 | 百分比 0 / 10000（0% / 100%）边界 | 0 与全额 |

### 1.2 `SubscriptionTest`（**状态机**，14 例）

| # | 用例 | 断言 |
|---|---|---|
| 2109–2116 | 8 条合法转换各 1 例 | `TRIALING→ACTIVE` / `TRIALING→CANCELLED` / `TRIALING→EXPIRED` / `ACTIVE→PAST_DUE` / `ACTIVE→CANCELLED` / `PAST_DUE→ACTIVE` / `PAST_DUE→EXPIRED` / `PAST_DUE→CANCELLED` |
| 2117 | ⚠️ **终态不可离开**：`CANCELLED → ACTIVE` | 409 `ILLEGAL_TRANSITION` |
| 2118 | ⚠️ **终态不可离开**：`EXPIRED → ACTIVE` | 409 |
| 2119 | ⚠️⚠️ **不能回到 TRIALING**（任何状态） | 409 —— 试用只有一次 |
| 2120 | ⚠️ **自转换**：`ACTIVE → ACTIVE` | 409（`MEMORY.md` 5.10） |
| 2121 | 改订立即生效 | `planId` 变、`status` 不变 |
| 2122 | 取消写 `cancelledAt` | 非空 |
| 2123 | ⚠️ 周期由建时算一次（MONTH/YEAR 各 1） | `periodEnd = periodStart + 1 月/1 年` |

### 1.3 `InvoiceTest` / `PaymentTest` / `RefundTest` / `CouponTest`（18 例）

| # | 用例 | 断言 |
|---|---|---|
| 2124 | 账单金额三件套自洽 | `total = subtotal - discount` |
| 2125 | ⚠️ 折扣 > 小计 → 400 | `AMOUNT_INVALID` |
| 2126 | 账单 `PAID` 不可作废 | 409 |
| 2127 | 只有 `OPEN` 能发起支付 | `DRAFT` → 409 `INVOICE_NOT_OPEN` |
| 2128 | ⚠️ 支付金额必须等于账单应付 | 不等 → 400 |
| 2129 | 支付状态机：`PENDING → SUCCEEDED` 写 `confirmedAt` | —— |
| 2130 | ⚠️ `SUCCEEDED → FAILED` | 409（终态） |
| 2131 | 退款金额 > 支付金额 | 400 `REFUND_EXCEEDS_PAID` |
| 2132 | ⚠️⚠️ **部分退款累计**：已退 800 + 再退 300（支付 1000） | 400（累计超） |
| 2133 | 退款对非 `SUCCEEDED` 支付 | 400 |
| 2134 | 退款理由必填（空白） | 400 |
| 2135 | 券：过期 | 409 `COUPON_EXPIRED` |
| 2136 | 券：超发（`redeemed_count == max`） | 409 `COUPON_EXHAUSTED` |
| 2137 | 券：同账单重复用 | 409 `COUPON_ALREADY_REDEEMED` |
| 2138 | 券：百分比 10001 | 400 |
| 2139 | ⚠️ 用券后账单三件套仍自洽 | `total` 重算 |
| 2140 | 平台租户（0）不能订阅 | 400 `TENANT_NOT_BILLABLE` |
| 2141 | ⚠️ 反射断言：`Plan` **没有 `changePrice`** | 形状保证（`01` D2107） |

### 1.4 `BillingEnumConsistencyTest`（枚举 / 值对象 ↔ 库层 CHECK，16 例）

**为什么需要这一节**：`V2100` 有 40 条 `CHECK`，其中 7 个枚举、5 处正则、3 条业务规则
在领域层**各写了一遍**。漂移的后果是「领域层放行、库层拒绝」→ 用户看到 **500** 而不是 400。

| # | 用例 | 比对的库层对象 |
|---|---|---|
| 1 | `订阅状态与库层一致` | `ck_billing_subscription_status` |
| 2 | `账单状态与库层一致` | `ck_billing_invoice_status` |
| 3 | `支付状态与库层一致` | `ck_billing_payment_status` |
| 4 | `退款状态与库层一致` | `ck_billing_refund_status` |
| 5 | `折扣类型与库层一致` | `ck_billing_coupon_type` |
| 6 | `计费周期与库层一致` | `ck_billing_plan_period` |
| 7 | `支付渠道与库层一致` | `ck_billing_payment_provider`（5 值，v1 只实现 `MANUAL`） |
| 8 | **★ `订阅终态时间戳与库层一致`** | `ck_billing_subscription_terminal` |
| 9 | **★ `账单终态时间戳与库层一致`** | `ck_billing_invoice_paid_shape` + `_void_shape` |
| 10 | **★ `金额三件套与库层一致`** | `ck_billing_invoice_amounts`（5 个子句） |
| 11 | **★ `试用天数上限与库层一致`** | `ck_billing_plan_trial` 的上界 |
| 12 | **★ `百分比折扣上限与库层一致`** | `ck_billing_coupon_percent` 的 `BETWEEN 1 AND 10000` |
| 13 | **⚠️ `币种正则与库层一致`** | **四处** `*_currency`（plan / invoice / payment / refund） |
| 14 | `商品编码正则与库层一致` | `ck_billing_product_code` |
| 15 | `券码正则与库层一致` | `ck_billing_coupon_code` |
| 16 | `用量指标正则与库层一致` | `ck_billing_usage_metric` |

**第 8/9 条比的是「终态集合」，不是单个值。**
`ck_billing_subscription_terminal` 把状态分两组：`CANCELLED` / `EXPIRED` 各自必须有对应时间戳，
其余三个两个时间戳都为空。这两组合起来正好等于 `SubscriptionStatus#isTerminal()` 的集合，
而终态还有第二个定义——**没有出口**（`allowedTargets()` 为空）。用例同时断言
`isTerminal() == allowedTargets().isEmpty()`，防止出现「状态机说有出口、时间戳规则说它是终态」的自相矛盾。
`InvoiceStatus` **没有** `isTerminal()`，所以第 9 条直接用「没有出口」推导，不给生产代码加方法。

**第 10 条是「一条规则五个子句」，不能只比一个数字。** 库层要求
`subtotal/discount/total` 三者非负、`discount <= subtotal`、`total = subtotal - discount`。
领域层不是一句 if，而是三段机制：`Money` 构造器拒绝负数（类型级）、
`Money#minus` 在减出负数时抛（顺带保证恒等式）、`MoneyMath#total` 是唯一算法。
用例逐个机制对上每个子句，并显式断言「折扣 10001 > 小计 10000」被拒。

**第 13 条是「同一正则四处落列」。** `^[A-Z]{3}$` 落在 plan / invoice / payment / refund
四个列上。只测一处会漏：放宽币种时改了一个、忘了另外三处，对应表就 500。
用例对四个约束各跑一遍同一组探针。

**变异验证（10 次，10 红）**：

| 变异 | 红项 |
|---|---|
| `SubscriptionStatus#isTerminal()` 加上 `PAST_DUE` | 第 8 条（两处断言同时红） |
| `InvoiceStatus#allowedTargets()` 让 `PAID` 能到 `VOID` | 第 9 条 |
| `Money` 币种正则 `^[A-Z]{3}$` → `^[A-Za-z]{3}$` | 第 13 条 |
| `Plan.HARD_MAX_TRIAL_DAYS` 90 → 91 | 第 11 条 |
| `PercentBp.FULL` 10000 → 9999 | 第 12 条 |
| `Product.CODE` `{1,31}` → `{2,31}` | 第 14 条 |
| `UsageRecord.METRIC` `{1,63}` → `{2,63}` | 第 16 条 |
| `Coupon.CODE` `{2,32}` → `{3,32}` | 第 15 条 |
| `V2100` 的 `ck_billing_plan_currency` 改成 `^[a-z]{3}$` | 第 13 条（SQL 方向） |
| `V2100` 的 `ck_billing_coupon_type` 加 `'BOGUS'` | 第 5 条（SQL 方向） |

注意第 1 条（`订阅状态与库层一致`）在「`isTerminal()` 加 `PAST_DUE`」时**保持绿**——
那条只比枚举取值集合，与终态判定无关。这正是分工正确的证据。

**如实登记的观察（未改代码）**：`Invoice` / `Payment` / `Refund` / `Subscription` 的构造器
**不校验**金额恒等式与时间戳双向条件，只有 `copy()` 系列方法维持它。
与 M02 `Employee` 不同，这里**没有可达的 500 路径**（所有变更都经 `copy()`，
`restore()` 只读库里已满足约束的行），因此不加推测性不变式，仅记录。
若将来出现批量导入或补录路径，须先补构造器校验。

---

## 二、持久化集成（真库）

| # | 用例 | 断言 |
|---|---|---|
| 2142 | 9 表往返（金额 `bigint`、明细 jsonb、时间戳） | —— |
| 2143 | ⚠️ jsonb 往返：明细 `lines` 逐字段 | 用仓储读回（jdbc 与 MyBatis 不共享事务，`MEMORY.md` 2.23） |
| 2144 | ⚠️⚠️ **同租户第二个活跃订阅 → 库层拒绝** | 409 `SUBSCRIPTION_EXISTS`（`DuplicateKeyException` 翻译） |
| 2145 | ⚠️ **第二个已取消订阅 → 允许** | 部分唯一索引只挡活跃态 |
| 2146 | ⚠️ 同渠道同 `external_id` → 409 | `PAYMENT_DUPLICATE` |
| 2147 | ⚠️ 同订阅同周期 → 返回已有（不抛） | 应用层先查 |
| 2148 | 乐观锁：过期 `version` → 0 行 | —— |
| 2149 | 跨租户读不到（订阅 / 账单 / 支付各一） | 空 |

---

## 三、架构守卫（`BillingArchitectureTest`）

| # | 规则 |
|---|---|
| 2150 | 分析范围非空（`> 25` 类 + 审计常量类在内） |
| 2151 | 领域层不依赖 application / adapter / infrastructure |
| 2152 | 领域层不依赖 Spring 容器 |
| 2153 | 不得依赖其它模块的非 `api` 包（只允许 `notification.api` / `system.api`） |
| 2154 | 控制器在 `adapter.input.web` |
| 2155 | **没有 `api` 包 / 没有 `events` 包** |
| 2156 | ⚠️ 审计动作**恰好 6 个** |
| 2157 | ⚠️ **23 条端点每条都有 `@RequiresPermission`**（反射扫，与 M18 同款；⚠️ 断言「实际扫到的条数 == 文档声明的条数」，只断言「都非空」会漏掉「少写了一整个控制器」） |
| 2158 | ⚠️ **`PaymentProvider` 的实现只有一个**（`MANUAL`）—— 多了要么是接渠道了（要回写 `00` §三），要么是有人偷偷加了 |

⚠️ **2158 是本模块特有的一条**：它把「v1 不接真实渠道」这个决定**钉在代码里** ——
将来有人加 Stripe 实现，测试会红，逼他回来改文档。

---

## 四、API 集成（MockMvc）

| # | 用例 | 断言 |
|---|---|---|
| 2159 | 建订阅缺 `confirmed` → 428 | —— |
| 2160 | 建订阅 → 201（`TRIALING`） | —— |
| 2161 | ⚠️ 已有活跃订阅 → 409 `SUBSCRIPTION_EXISTS` | —— |
| 2162 | `GET /billing/subscription` 无订阅 → **200 + null**（不是 404） | —— |
| 2163 | 出账 → 201；再出同周期 → **200 + 同一张** | 两条分开断言 |
| 2164 | 对 `DRAFT` 账单发起支付 → 409 `INVOICE_NOT_OPEN` | —— |
| 2165 | 确认支付 → 账单变 `PAID` + `paidAt` 非空 | —— |
| 2166 | ⚠️ 退款累计超限 → 400 | —— |
| 2167 | ⚠️ 无 `billing:invoice` 调出账 → 403；无 `billing:payment` 调确认 → 403 | 两个点分开（`05` §1.1 岗位分离） |
| 2168 | 成员（只有 `view`）看账单 → 200 | 账单透明 |
| 2169 | ⚠️ `GET /billing/usage` 返回条数 **≤ 上限**（默认 50）—— 用量表只增不减，无界查询 = 全表扫描 | 造 3 条断言 3 条；断言 `limit` 生效 |

---

## 五、前端

| # | 用例 |
|---|---|
| 2169 | `module.test.ts`：描述符三处一致 + navItems **恰好 3 项** |
| 2170 | `routes.test.tsx`：3 页可解析 + 每条带 `RequirePermission` + 菜单不指向 404 |
| 2171 | ⚠️ `billing-display.test.ts`：`formatMoney` **按币种小数位**（CNY 2 位 / JPY 0 位 / KWD 3 位） |
| 2172 | 三种「无订阅」文案各自出现（不合并） |
| 2173 | O-33 文案守卫纳入 M21（`BILLING_` 前缀 + 22 条差异） |

---

## 六、真实 HTTP 冒烟（真库）

| # | 步骤 |
|---|---|
| 2174 | 建商品 + 套餐（201） |
| 2175 | 建订阅 → `TRIALING` |
| 2176 | 出账（201）→ 再出同周期（200 同一张） |
| 2177 | 开单 → 发起支付 → 确认 → 账单 `PAID` |
| 2178 | 退款（部分）→ 再退超限（400） |
| 2179 | 用券（8 折）→ 金额三件套仍自洽 |
| 2180 | 取消订阅 → 重新订阅（**验证部分唯一索引真的放行了**） |
| 2181 | 清理 |

---

## 七、未覆盖项（如实登记 —— 这一节不许写「已覆盖」）

| # | 未覆盖 | 为什么 | 风险 |
|---|---|---|---|
| 1 | **真实支付渠道** | 无凭据（`00` §三） | ⚠️ **本模块最大的缺口**：「在线收款」不存在 |
| 2 | **回调乱序** | v1 没有回调入口 | 接渠道时必须加「旧事件不覆盖新状态」（`08` §四） |
| 3 | **自动续费 / 定时出账** | 无调度器 | 到期不会自动扣款；账单要人点 |
| 4 | **按量出账** | 需要计量周期 + 单价快照 | `usage_record` 只是原料 |
| 5 | **租户删除后的孤儿订阅** | 本模块不反向依赖 M01（`06` §四） | 订阅会留在库里，指向不存在的租户 |
| 6 | **币种小数位的全量正确性** | 只测 CNY/USD/JPY/KWD 四个 | 冷门币种可能不准（依赖 `Intl`） |
| 7 | **并发核销同一张券** | 乐观锁 + 唯一索引兜底 | 409 的 message 不带「已被谁用了」 |

---

## 八、开工顺序

```text
① M03 第 10 次四处注册（4 点 / 3 高危 / member 恰好 16）
② V2100 迁移（已「真插一条」29/29）
③ 领域层（值对象 → 4 聚合 → MoneyMath / 状态机）+ 单测（2101–2141）
④ 持久化（实体 / Mapper / 仓储）+ 集成（2142–2149）
⑤ PaymentProvider 端口 + ManualPaymentProvider + 注册表
⑥ 应用层（命令 / 查询 / 出账 / 计量）+ M20 缺失路径
⑦ Web 层（19 端点）+ MockMvc（2159–2168）
⑧ 架构守卫（含「provider 只有一个」）+ 红验证
⑨ 前端 3 页 + 4 个测试文件（2169–2173）
⑩ 真实 HTTP 冒烟（2174–2181）+ 清理
```
