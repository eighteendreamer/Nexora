# Nexora_Billing（M21）　02　领域模型

> 承接 `01`。本文档定稿 **7 聚合 + 9 表 + 9 值对象 + 22 个错误码 + 4 个状态机 + 3 个配置键**。

---

## 一、聚合与表

| # | 聚合 | 表 | 一句话 |
|---|---|---|---|
| 1 | `Product` | `billing.product` | 商品（卖什么）；**平台级**、极简 |
| 2 | `Plan` | `billing.plan` | 套餐 = 商品 + 价格 + 周期 + 试用；**价格不可改** |
| 3 | `Subscription` | `billing.subscription` | 租户订阅（**唯一有「业务状态」的主体**） |
| 4 | `Invoice` | `billing.invoice`（明细进 jsonb） | 账期账单（一个订阅周期一张） |
| 5 | `Payment` | `billing.payment` | 支付尝试（一次渠道交互） |
| 6 | `Refund` | `billing.refund` | 退款（关联一笔成功支付） |
| 7 | `UsageRecord` | `billing.usage_record` | 用量（**只记不扣**） |
| 8 | `Coupon` | `billing.coupon` + `billing.coupon_redemption` | 优惠券 + 核销记录 |

⚠️ **9 张表**（8 项业务 + 核销记录）。⚠️ **账单明细不建表**：它是账单的**组成部分**
（随账单一起生成、从不单独编辑）—— 建表会让「明细能脱离账单存在」成为可能。

---

## 二、`Product`

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` / `tenant_id` | bigserial / bigint | ⚠️ `tenant_id` 固定为 **0（平台）**（`00` §八 #6 的反面：商品是平台资产） |
| `code` | varchar(32) | 租户内唯一（这里是平台内唯一）；`^[a-z][a-z0-9-]{1,31}$` |
| `name` / `description` | varchar(64) / varchar(200) | —— |
| `enabled` | boolean | 停用后不能建新套餐 |

⚠️ **为什么 Product 这么薄**：它只是「分类 + 名字」。
真正的商业内容（价格、周期、额度）全在 `Plan` 上 —— 两个概念合并会让
「一个商品多个套餐」这件事**无处表达**（而那是 SaaS 的常态）。

---

## 三、`Plan`

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` / `tenant_id` | —— | 平台级（`tenant_id = 0`） |
| `product_id` | bigint | FK → `billing.product` |
| `code` | varchar(32) | 平台内唯一 |
| `name` / `description` | —— | —— |
| `price_minor` | **bigint** | `>= 0`（0 = 免费套餐）；⚠️ **最小货币单位**（`01` D2102） |
| `currency` | char(3) | `^[A-Z]{3}$` |
| `billing_period` | varchar(8) | `MONTH` / `YEAR` |
| `trial_days` | int | `[0, 配置上限]` |
| `enabled` | boolean | —— |

### 3.1 ⚠️ 价格不可改（`01` D2107）

**没有 `changePrice` 方法**（形状保证；`09` 有反射守卫）。
改名 / 改描述 / 停用**可以**；改价 / 改币种 / 改周期**不行** —— 要调价就建新套餐。

### 3.2 额度（v1 不建模）

`Plan` 上**没有** `quota` / `feature` 字段。⚠️ 理由见 `01` §十三：计费不反向控制功能，
额度是**功能侧**的概念（M04 的功能开关）。如实登记为缺口（`00` §五 #2 同族）。

---

## 四、`Subscription`（⭐ 唯一有业务状态的主体）

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` / `tenant_id` | —— | ⚠️ `tenant_id != 0`（平台租户不订阅） |
| `plan_id` | bigint | FK → `billing.plan` |
| `status` | varchar(16) | 5 态（§4.1） |
| `started_at` / `current_period_start` / `current_period_end` | timestamptz | 周期由**建订阅时算一次**，续期靠「生成账单 + 人确认」推进 |
| `trial_ends_at` | timestamptz | 可空（无试用时为空） |
| `cancelled_at` / `expired_at` | timestamptz | 可空 |
| `version` | bigint | 乐观锁 |

### 4.1 状态机（**5 态**，逐条列非法转换）

```text
TRIALING ──► ACTIVE ──► PAST_DUE ──► EXPIRED
   │           │            │
   └───────────┴────────────┴──────► CANCELLED
```

| 从 → 到 | 允许 | 触发 |
|---|---|---|
| `TRIALING → ACTIVE` | ✅ | 首张账单付清 |
| `TRIALING → CANCELLED` | ✅ | 取消 |
| `TRIALING → EXPIRED` | ✅ | 试用到期未付（**人点**） |
| `ACTIVE → PAST_DUE` | ✅ | 账单逾期 |
| `ACTIVE → CANCELLED` | ✅ | 取消（立即生效） |
| `PAST_DUE → ACTIVE` | ✅ | 逾期账单付清 |
| `PAST_DUE → EXPIRED` | ✅ | 超宽限期（人点） |
| `PAST_DUE → CANCELLED` | ✅ | 取消 |
| `CANCELLED → *` | ❌ | 终态 |
| `EXPIRED → *` | ❌ | 终态（恢复 = 新订阅） |
| `* → TRIALING` | ❌ | ⚠️ **试用只有一次** |
| `X → X` | ❌ | ⚠️ 自转换一律 409（`MEMORY.md` 5.10） |

### 4.2 ⚠️ 一个租户**至多一个活跃订阅**

`ACTIVE` / `TRIALING` / `PAST_DUE` 视为「活跃」→ **部分唯一索引**
`uk_subscription_active ON (tenant_id) WHERE status IN ('TRIALING','ACTIVE','PAST_DUE')`。

⚠️ 这与 M15 的 `uk_ci_run_active` 同一手法：**库层保证「至多一个」**，
应用层的「先查后插」只是给出可读消息（`MEMORY.md` 4.15：没有版本列且「只能有一个」→ 条件/唯一索引）。

---

## 五、`Invoice`

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` / `tenant_id` / `subscription_id` | —— | —— |
| `period_start` / `period_end` | timestamptz | ⚠️ `uk_invoice_period (subscription_id, period_start)` |
| `currency` | char(3) | 与订阅的套餐币种**必须一致** |
| `subtotal_minor` / `discount_minor` / `total_minor` | bigint | `total = subtotal - discount`（⚠️ 库里 CHECK 双向） |
| `lines` | jsonb | `[{description, quantity, unitPriceMinor, amountMinor}]` |
| `coupon_id` | bigint | 可空（一张账单至多一张券） |
| `status` | varchar(16) | 4 态 |
| `due_at` / `paid_at` / `voided_at` | timestamptz | 可空 |
| `version` | bigint | 乐观锁 |

### 5.1 状态机（4 态）

`DRAFT → OPEN → PAID`；`DRAFT/OPEN → VOID`；`PAID` / `VOID` 终态。
⚠️ **`PAID` 不可作废**（钱已收 —— 要退就走 `Refund`，不是改账单）。

### 5.2 ⚠️ 金额三件套必须自洽（库层 CHECK）

```text
total_minor = subtotal_minor - discount_minor
AND subtotal_minor >= 0 AND discount_minor >= 0 AND total_minor >= 0
```

⚠️ **`discount_minor <= subtotal_minor`** —— 否则 `total` 为负（「倒找钱」）。
⚠️ 百分比券的折扣在**应用层**算（用 `BigDecimal` 算完再转 long），
库层只校验结果 —— 库层算不了百分比（那需要 `numeric` 与取整规则，两处必然漂移）。

---

## 六、`Payment` / `Refund`

### 6.1 `Payment`

| 字段 | 约束 |
|---|---|
| `invoice_id` | FK；⚠️ 只能对 `OPEN` 账单发起（`INVOICE_NOT_OPEN`） |
| `provider` | varchar(16)：`MANUAL`（v1 唯一实现） |
| `external_id` | varchar(128)；⚠️ **`uk_payment_external (provider, external_id)`** |
| `amount_minor` / `currency` | 与账单**必须一致**（`CURRENCY_MISMATCH` / `AMOUNT_INVALID`） |
| `status` | `PENDING` / `SUCCEEDED` / `FAILED` / `CANCELLED` |
| `confirmed_at` / `failed_reason` | 可空 |

⚠️ **状态机**：`PENDING → {SUCCEEDED, FAILED, CANCELLED}`；三个终态不再变。
⚠️ **重复回调 → 200**（`01` D2105），但**同 external id 再次 create → 409**（`PAYMENT_DUPLICATE`）。

### 6.2 `Refund`

| 字段 | 约束 |
|---|---|
| `payment_id` | FK；⚠️ 只能对 `SUCCEEDED` 支付退款 |
| `amount_minor` | `> 0` 且 **`已占用 + 本次 <= 支付金额`**（`REFUND_EXCEEDS_PAID`） |
| `status` | `PENDING → {SUCCEEDED, FAILED}` |
| `reason` | varchar(200)（必填 —— 退款必须有理由） |

⚠️ **累计校验**：退款可能多次（部分退款）→ 校验的是**累计**，不是单次
（`MEMORY.md` 3.6 同族：单条合法 ≠ 集合合法）。

⚠️⚠️ **「已占用」= `PENDING` + `SUCCEEDED`**（2026-10-20 更正，由 MockMvc 用例 2166 抓出）：
本文件与实现原先只累计 `SUCCEEDED`，于是**两笔在途的全额退款各自都能通过校验**，
之后两笔都 `CONFIRM` → 退款总额 > 收款总额（钱出去了两次）。
`FAILED` **不占**额度（那笔钱没出去，额度要还回去）。
读侧方法因此叫 `sumReservedByPayment`（不是 `sumSucceeded…`）——
**名字必须说出它统计的是「占用」而不是「完成」**（`MEMORY.md` 1.8②：形状相同 ≠ 概念相同）。

---

## 七、`UsageRecord` / `Coupon`

### 7.1 `UsageRecord`

| 字段 | 约束 |
|---|---|
| `tenant_id` / `metric` | `metric` 形如 `api.calls`（`^[a-z][a-z0-9.]{1,63}$`） |
| `quantity` | **bigint**（`> 0`）—— ⚠️ 整数用量（不做小数用量） |
| `occurred_at` | timestamptz（**业务发生时间**，不是入库时间） |

⚠️ **只记不扣**（`01` D2109）。⚠️ **没有唯一约束**（同一 metric 同一秒可以有多条）。

### 7.2 `Coupon`

| 字段 | 约束 |
|---|---|
| `code` | varchar(32)，平台内唯一 |
| `discount_type` | `FIXED` / `PERCENT` |
| `discount_value` | `FIXED` → 最小单位金额；`PERCENT` → **万分比**（`1000` = 10.00%） |
| `max_discount_minor` | `PERCENT` 时的**封顶**（可空 = 不封顶） |
| `valid_from` / `valid_to` | timestamptz |
| `max_redemptions` | int（可空 = 不限） |
| `redeemed_count` | int（**乐观锁更新** —— 防超发） |

⚠️ **百分比用「万分比整数」而不是 `0.1`**：浮点/`numeric` 的精度问题同上；
`1000` 表示 10.00%，计算时 `amount * 1000 / 10000`（**向下取整**，差额留给商户 —— 见 §八）。

⚠️ `coupon_redemption`：`uk_redemption (coupon_id, invoice_id)` —— **一张账单只能用一次同一张券**。

---

## 八、金额与折扣的运算规则（**唯一实现**）

| 规则 | 落点 |
|---|---|
| 加法 / 减法 | 纯 `long`（溢出不可能：`bigint` 上限远超任何金额） |
| 百分比折扣 | `amount * percentBp / 10000`，**向下取整**（`Math.floorDiv`），再夹到 `max_discount_minor` |
| 折扣不得超过小计 | `min(discount, subtotal)` |
| 币种必须一致 | 任何跨对象金额运算前先比 `currency`（`CURRENCY_MISMATCH`） |

⚠️ **向下取整是刻意的**：向上取整会让「9 折」实收**多一分**，而用户会算出来。
⚠️ 这条规则在 `domain/service/MoneyMath`（**纯函数**，`09` 有 6 例）。

---

## 九、值对象族（9 个）

| 值对象 | 规则 | 错误码 |
|---|---|---|
| `BillingCode` | `^[a-z][a-z0-9-]{1,31}$` | `BILLING_NAME_INVALID` |
| `BillingName` | 1–64，trim，无控制字符 | 同上 |
| `Money` | `(amountMinor: long >= 0, currency: char(3) 大写)` | `BILLING_AMOUNT_INVALID` |
| `PercentBp` | `[0, 10000]`（万分比） | `BILLING_AMOUNT_INVALID` |
| `BillingPeriod` | `MONTH` / `YEAR` | `BILLING_AMOUNT_INVALID` |
| `InvoiceLine` | `description` + `quantity > 0` + `unitPriceMinor >= 0` + `amountMinor = quantity * unitPriceMinor` | `BILLING_AMOUNT_INVALID` |
| `MetricName` | `^[a-z][a-z0-9.]{1,63}$` | `BILLING_AMOUNT_INVALID`（复用） |
| `RefundReason` | 1–200，trim | `BILLING_NAME_INVALID` |
| `ProviderCode` | `MANUAL` / `STRIPE` / `ALIPAY` / `WECHAT_PAY` / `PAYPAL`（枚举） | `BILLING_PROVIDER_UNAVAILABLE` |

⚠️ `Money` 的构造器**拒绝负数**：退款用 `Refund.amountMinor`（正数表示「退多少」），
不用「负的支付」。⚠️ 这样「金额恒非负」是一条**类型级**保证（`MEMORY.md` 4.16：缺省值选安全的一侧）。

---

## 十、错误码族（**恰好 23 个** —— 实现期补了 `VERSION_CONFLICT`）

| # | 码 | HTTP |
|---|---|---|
| 1 | `BILLING_PRODUCT_NOT_FOUND` | 404 |
| 2 | `BILLING_PRODUCT_NAME_DUPLICATE` | 409 |
| 3 | `BILLING_PLAN_NOT_FOUND` | 404 |
| 4 | `BILLING_PLAN_DISABLED` | 409 |
| 5 | `BILLING_PLAN_PRICE_IMMUTABLE` | 409 |
| 6 | `BILLING_SUBSCRIPTION_NOT_FOUND` | 404 |
| 7 | `BILLING_SUBSCRIPTION_EXISTS` | 409 |
| 8 | `BILLING_ILLEGAL_TRANSITION` | 409 |
| 9 | `BILLING_INVOICE_NOT_FOUND` | 404 |
| 10 | `BILLING_INVOICE_NOT_OPEN` | 409 |
| 11 | `BILLING_PAYMENT_NOT_FOUND` | 404 |
| 12 | `BILLING_PAYMENT_DUPLICATE` | 409 |
| 13 | `BILLING_PROVIDER_UNAVAILABLE` | **502** |
| 14 | `BILLING_REFUND_NOT_FOUND` | 404 |
| 15 | `BILLING_REFUND_EXCEEDS_PAID` | 400 |
| 16 | `BILLING_COUPON_NOT_FOUND` | 404 |
| 17 | `BILLING_COUPON_EXPIRED` | 409 |
| 18 | `BILLING_COUPON_EXHAUSTED` | 409 |
| 19 | `BILLING_COUPON_ALREADY_REDEEMED` | 409 |
| 20 | `BILLING_AMOUNT_INVALID` | 400 |
| 21 | `BILLING_CURRENCY_MISMATCH` | 400 |
| 22 | `BILLING_TENANT_NOT_BILLABLE` | 400 |
| **23** | **`BILLING_VERSION_CONFLICT`** | **409**（⚠️ 实现期补：原 22 个漏了乐观锁冲突，最初误借 `AMOUNT_INVALID`（400）） |

⚠️ **13 是 502**（平台缺 provider 实现 —— 用户改不了），与 400/409 分开（`MEMORY.md` 4.5）。

⚠️ **不做成错误码的三件事**：① 重复支付回调（**200**，`01` D2105）；
② 同一周期重复出账（**返回已有那张**）；③ 用量记录为 0 条（正常）。

---

## 十一、配置键（**恰好 3 个**）

| 键 | 默认 | 硬上限 |
|---|---|---|
| `nexora.billing.trial-days.max` | 30 | 90 |
| `nexora.billing.grace-days.max` | 15 | 60 |
| `nexora.billing.page.max-size` | 100 | 500 |

---

## 十二、下一步

`03-database-design.md`：`platform` schema、`V2100`、**9 表** + 「真插一条」预实测
（重点验：部分唯一索引「至多一个活跃订阅」、金额三件套 CHECK、`uk_payment_external`、券核销唯一）。
