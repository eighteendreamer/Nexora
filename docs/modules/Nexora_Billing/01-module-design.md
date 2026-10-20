# Nexora_Billing（M21）　01　模块设计

> 承接 `00`。本文档定稿 **12 条决策**（D2101–D2112）。

---

## 一、分层

### D2101

```text
adapter/input/web          4 个控制器（Product+Plan / Subscription / Invoice+Payment+Refund / Limits）
adapter/output/payment     PaymentProvider 实现（MANUAL）
application                命令 / 查询 / 出账 / 计量 / 通知
domain                     4 聚合 + 值对象 + 错误码 + 状态机 + 金额运算（纯 Java）
adapter/output/persistence Entity / Mapper / 仓储实现
infrastructure             配置键与读取
```

⚠️ **没有 `api` 包**（v1 零跨模块消费者 —— `MEMORY.md` 2.18）。
⚠️ **没有 `events` 包**（0 事件；逾期通知走 M20 的 `sendByEvent` 直调 —— `06`）。

---

## 二、⚠️⚠️ 金额：最小货币单位的 `long`，不是 `BigDecimal`

### D2102

所有金额字段用 **`long`（最小货币单位：人民币的「分」、日元的「円」）** + `currency`（3 字母）。

| 候选 | 为什么不用 |
|---|---|
| `double` | 浮点误差 —— `0.1 + 0.2 ≠ 0.3`，钱上**不可接受** |
| `BigDecimal` | ① jsonb 往返的 scale 会漂移（`1.50` ↔ `1.5`）；② 每个加法都要定 scale，漏一处就是**四舍五入争议**；③ 库层 `numeric` 与 Java 的 scale 不同步时**静默丢精度** |
| **`long`（最小单位）** | 整数运算**无误差**、库里是 `bigint`（无 scale）、JSON 里是数字（无格式歧义）。⚠️ 业界同款：Stripe / 支付宝的 API 都用最小单位整数 |

⚠️ **换算只在边界发生**：前端展示时 ÷100（`formatMoney`，`07` §七）；**领域内一律是最小单位**。
⚠️ **不做「元」与「分」的隐式转换** —— 参数名一律带单位（`amountMinor`），
因为「传了元但当成分」是**100 倍**的错误，而且看起来完全正常。

---

## 三、⚠️⚠️ `PaymentProvider` 是端口，v1 只有一个实现

### D2103

```text
interface PaymentProvider {
    String code();                                  // MANUAL / STRIPE / ...
    PaymentIntent create(PaymentRequest request);   // 发起
    PaymentResult confirm(String externalId, ...);   // 确认（回调或主动查）
}
```

| 实现 | v1 |
|---|---|
| `ManualPaymentProvider` | ✅ 生成一个 `MANUAL-<ulid>` 外部 id，状态 `PENDING`，由人确认 |
| `Stripe` / `Alipay` / `WeChatPay` | ❌ **不实现**（`00` §三） |

⚠️ **端口刻意不暴露「跳过校验 / 强制成功」的参数**（`MEMORY.md` 4.17：
端口把复杂性收敛成一种形状）—— 否则「测试用强制成功」会在生产里被调用。
⚠️ **`code()` 是必需的**：仓储要按渠道查（「这个渠道有多少笔待确认」），
而这个维度**不能**从实现类名反推（`MEMORY.md` 1.9：一词可能指两件事）。

### D2104　接真渠道时改什么

只加一个 `@Component` 实现 + 在 `PaymentProviderRegistry` 里自动收录（按 `code()`）。
**领域层零改动** —— 这是 D2103 的目的。

---

## 四、⚠️⚠️ 支付回调**必须幂等**

### D2105

外部渠道的回调**会重复**（重试、网络抖动、人工重放），这是**常态不是异常**。

| 机制 | 落点 |
|---|---|
| `payment.external_id` **唯一索引**（同渠道内） | 库层闸门 |
| 回调处理**先查后写** + 冲突翻译成「已处理」 | 应用层（不是 409 —— 重复回调**不是错误**） |
| `payment.status` 只允许 `PENDING → {SUCCEEDED, FAILED}` | 状态机（终态不再变） |

⚠️ **重复回调返回 200 而不是 409**：渠道看到 409 会**继续重试**，
而「已经处理过了」的正确回应是「收到，别再发了」（`MEMORY.md` 4.5：不做成错误码的一类）。

---

## 五、状态机（4 个，逐条列非法转换）

### D2106

**Subscription（5 态）**

```text
TRIALING → ACTIVE → PAST_DUE → EXPIRED
    ↓         ↓         ↓
 CANCELLED CANCELLED CANCELLED
```

| 从 → 到 | 允许？ | 谁触发 |
|---|---|---|
| `TRIALING → ACTIVE` | ✅ | 首次账单支付成功 |
| `TRIALING → CANCELLED` | ✅ | 用户取消（试用期取消） |
| `TRIALING → EXPIRED` | ✅ | 试用到期且从未付款（⚠️ 由**人**点「到期」—— 无调度器） |
| `ACTIVE → PAST_DUE` | ✅ | 账单逾期 |
| `ACTIVE → CANCELLED` | ✅ | 用户取消（**立即生效**，不退已付周期） |
| `PAST_DUE → ACTIVE` | ✅ | 逾期账单被付清 |
| `PAST_DUE → EXPIRED` | ✅ | 逾期超过宽限期（人点） |
| `CANCELLED → *` | ❌ | 终态 |
| `EXPIRED → *` | ❌ | 终态（要恢复 = 新订阅） |
| ⚠️ `* → TRIALING` | ❌ | **试用只有一次**（防「取消再试用」无限白嫖） |

**Invoice（4 态）**：`DRAFT → OPEN → PAID`；`DRAFT/OPEN → VOID`（作废）；`PAID` 终态。

**Payment（4 态）**：`PENDING → SUCCEEDED / FAILED`；`PENDING → CANCELLED`（人取消）。终态不再变。

**Refund（3 态）**：`PENDING → SUCCEEDED / FAILED`。

⚠️ 四个状态机都有**自转换**的拒绝（`X → X` 一律 409 `BILLING_ILLEGAL_TRANSITION`）——
`MEMORY.md` 5.10：自转换最易漏。

---

## 六、⚠️ 订阅与套餐：价格不可改

### D2107

`plan.price_minor` **建后不可改**（改了就是新套餐）。

理由与 M16 的「制品版本不可覆盖」同族：**已出的账单引用的是当时的价**，
若套餐价可改，「这张账单为什么是这个金额」就**无法复现**。
→ 要调价 = 停用旧套餐 + 建新套餐；老订阅**保持老价**直到改订。

⚠️ **改订（upgrade/downgrade）**：`subscription.changePlan(newPlanId)` ——
⚠️ **立即生效**，差额**不在本模块结算**（不做 proration —— `00` §五 #2 同族：
按比例折算需要「天粒度 + 计费周期快照」，v1 不做，如实登记）。

---

## 七、出账：由**人**点，不自动

### D2108

`POST /billing/subscriptions/{id}/invoices` —— 按当前周期生成一张 `DRAFT` 账单。

⚠️ **没有定时任务**（`00` §五 #3）。⚠️ 幂等：同一订阅同一周期**只能有一张账单**
（`uk_invoice_period` 唯一索引）—— 重复点「生成」返回**已有的那张**，不是 409。

---

## 八、用量：只记不扣

### D2109

`POST /billing/usage` 记一条用量（`metric` + `quantity` + `occurred_at`）。
⚠️ **不出账、不扣费**（`00` §四 #7）。⚠️ 但**记录本身有用**：
它是将来做按量计费时**唯一的历史来源**，现在不记，将来就没有基线。

⚠️ **用量不参与权限之外的计算**：它是「事实记录」，不是「计费依据」。

---

## 九、优惠券：一次性兑换 + 单券

### D2110

`Coupon` = 折扣规则（`FIXED` 固定金额 / `PERCENT` 百分比）+ 有效期 + 总量上限。
`CouponRedemption` = 「谁在哪张账单上用了它」（**唯一索引：coupon + invoice**）。

⚠️ **一张账单至多一张券**（`00` §五 #7）。
⚠️ **百分比折扣有上限**（`max_discount_minor`）—— 否则「100% 券」= 免费（那是产品决策，不是折扣）。

---

## 十、权限点 4 个（M03 **第 10 次**注册）

### D2111

| 点 | 高危 | 危险面 |
|---|---|---|
| `billing:view` | 否 | 看商品 / 套餐 / 订阅 / 账单 / 支付 / 用量 |
| `billing:manage` | ✅ | 建改停用商品与套餐、建订阅、改订、取消 |
| `billing:invoice` | ✅ | **出账 / 作废账单**（动钱的第一步） |
| `billing:payment` | ✅ | **确认支付 / 发起退款**（真的动钱） |

⚠️ `invoice` 与 `payment` 分开：**「出账」与「收钱」是两个岗位**
（财务出单 ≠ 出纳确认到账）。合并会让四眼原则在这一层失效。

⚠️ **`TENANT_MEMBER` 只给 `billing:view`**（成员能看自己的套餐与账单，不能改）。

---

## 十一、审计动作 6 个

### D2112

| 常量 | 何时 |
|---|---|
| `billing.product.save` | 建 / 改 / 停用商品或套餐（**含改价** —— 最敏感） |
| `billing.subscription.save` | 建订阅 / 改订 / 取消 |
| `billing.invoice.issue` | 出账 / 作废 |
| `billing.payment.confirm` | 确认支付（**含手动确认 —— 等于「我说他付了」**） |
| `billing.refund.create` | 发起退款（**动钱**） |
| `billing.coupon.redeem` | 核销优惠券 |

⚠️ **`MANUAL` 渠道的「确认支付」是本模块最危险的动作**：它没有任何外部凭据，
等于「操作人说收到钱了」。→ 必须高危 + 审计写清金额与操作人。

---

## 十二、配置键 3 个

| 键 | 默认 | 用途 |
|---|---|---|
| `nexora.billing.trial-days.max` | 30 | 试用天数上限（建订阅时夹取） |
| `nexora.billing.grace-days.max` | 15 | 逾期宽限期上限（`PAST_DUE` 到 `EXPIRED` 的判据） |
| `nexora.billing.page.max-size` | 100 | 列表分页上限 |

⚠️ 上限类配置**读处夹取**（`MEMORY.md` 4.16）；⚠️ 不登记「不打算接线」的键。

---

## 十三、与其它模块的边界

| 事 | 谁做 |
|---|---|
| 租户是否存在 | **M01**（本模块只存 `tenant_id`，不建跨模块 FK） |
| 逾期 / 支付成功的通知 | **M20**（`ObjectProvider`，缺失 → 跳过 + WARN） |
| 「这个租户能不能用某个功能」 | ⚠️ **不是本模块** —— 功能开关在 M04；计费**不反向控制**功能（那是产品策略，见 `06` §四） |

⚠️ **最后一条很重要**：本模块**不实现「没付钱就锁功能」**。
理由：那会把计费变成**所有模块的运行时依赖**（每个请求都要问「他付钱了吗」），
而 §31 明确要求「支付模块必须和业务模块解耦」。

---

## 十四、下一步

`02-domain-model.md`：4 聚合（Product+Plan 合一为 `Plan`？见 §二 的裁定）+ 值对象 +
**18 个错误码** + 4 个状态机 + 金额与折扣的运算规则。
