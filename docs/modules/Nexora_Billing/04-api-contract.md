# Nexora_Billing（M21）　04　API 契约

> 承接 `01`/`02`/`03`。前缀 **`/api/v1/billing/*`**；信封与分页照全平台既有形状。
> ⚠️ 本模块**没有无会话端点** —— 连支付回调也没有（v1 只有 `MANUAL`，没有外部回调入口，见 §3.4）。

---

## 一、通用约定

| 约定 | 落点 |
|---|---|
| 二次确认（428） | **11 处**：商品建 / 套餐建 / 套餐改 / 订阅建 / 订阅改 / 出账 / 账单改 / 支付发起 / 支付确认 / 退款 / 用券 |
| 幂等 | 出账（同周期返回已有）、支付回调（200 重复）、核销（唯一索引） |
| 乐观锁 | 套餐 / 订阅 / 账单 / 支付 / 退款 / 券 的 `PATCH` 都带 `version` |
| ⚠️ 金额字段 | **一律最小货币单位**（`priceMinor` / `amountMinor` / `totalMinor`…）—— `01` D2102 |
| ⚠️ 币种 | 每个金额旁必须有 `currency`；跨对象运算前先比（`CURRENCY_MISMATCH`） |

---

## 二、端点清单（**23 条**）

### 2.1 商品与套餐（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/billing/products` | `billing:view` | | 商品列表（平台级，不分页 —— 十位数） |
| 2 | POST | `/billing/products` | `billing:manage` | **是** | 建商品（201） |
| 3 | GET | `/billing/plans?productId=` | `billing:view` | | 套餐列表（含停用的） |
| 4 | POST | `/billing/plans` | `billing:manage` | **是** | 建套餐（201） |
| 5 | PATCH | `/billing/plans/{id}` | `billing:manage` | **是** | ⚠️ 只能改名 / 描述 / 启停；**带 `priceMinor` → 409** |

⚠️ **#5 的「带价即拒」是有意的**（`01` D2107）：允许「忽略价字段」会让前端以为改成功了。
→ 请求体里出现 `priceMinor` / `currency` / `billingPeriod` 任一 → `409 BILLING_PLAN_PRICE_IMMUTABLE`。

### 2.2 订阅（4 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 6 | GET | `/billing/subscription` | `billing:view` | | **当前租户的活跃订阅**（没有 → 200 + `data` 缺省） |
| 7 | POST | `/billing/subscriptions` | `billing:manage` | **是** | 建订阅（201）；⚠️ 已有活跃 → 409 |
| 8 | PATCH | `/billing/subscriptions/{id}` | `billing:manage` | **是** | 改订 / 取消 / 到期（`action` 三选一） |
| 9 | GET | `/billing/subscriptions` | `billing:view` | | 本租户的订阅**历史**（含已取消） |

⚠️ **#6 返回 200 + `data` 缺省而不是 404**：「没有订阅」是**正常状态**（新租户），
不是「找不到资源」（`MEMORY.md` 4.5：正常但没数据不做成错误码）。

⚠️ **措辞更正（2026-10-20，实测）**：本文件原写「200 + `null`」，实际响应体是
`{"code":"SUCCESS","message":"success","traceId":"…"}` —— **`data` 键整个不出现**
（平台信封 `@JsonInclude(NON_NULL)`）。前端判空要写 `data == null`（缺键取值为 `undefined`，
`undefined == null` 成立），**不要**写 `"data" in body`。这条差异只影响断言写法，
不影响「不是 404」这个决定。

### 2.3 账单（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 10 | GET | `/billing/invoices` | `billing:view` | | 本租户账单（分页） |
| 11 | POST | `/billing/subscriptions/{id}/invoices` | **`billing:invoice`** | **是** | 出账（201）；⚠️ 同周期 → 返回**已有那张**（200） |
| 12 | PATCH | `/billing/invoices/{id}` | **`billing:invoice`** | **是** | `OPEN`（开单）/ `VOID`（作废） |

⚠️ **#11 的两条**：新账单 **201**；同周期已存在 **200 + 那张账单** —— 不是 409（`01` D2108）。
⚠️ **#12 不能把 `PAID` 改回任何状态**（钱已收 —— 要退走 Refund）。

### 2.4 支付（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 13 | POST | `/billing/invoices/{id}/payments` | **`billing:payment`** | **是** | 发起支付（201）；`provider` 默认 `MANUAL` |
| 14 | PATCH | `/billing/payments/{id}` | **`billing:payment`** | **是** | `confirm` / `fail` / `cancel`（三选一） |
| 15 | GET | `/billing/payments?invoiceId=` | `billing:view` | | 支付尝试列表 |

⚠️ **#13 只能对 `OPEN` 账单发起**（`DRAFT` → 409 `INVOICE_NOT_OPEN`；`PAID` → 409）。
⚠️ **#14 的 `confirm` 是本模块最危险的动作**（`01` D2112）：`MANUAL` 渠道没有外部凭据，
等于「操作人说收到钱了」→ 高危 + 审计写金额与操作人。

### 2.5 退款 / 用量 / 券（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 16 | POST | `/billing/payments/{id}/refunds` | **`billing:payment`** | **是** | 发起退款（201）；`reason` 必填 |
| 17 | POST | `/billing/usage` | `billing:manage` | | 记一条用量（201）；⚠️ **不出账** |
| 18 | GET | `/billing/usage?metric=&from=&to=` | `billing:view` | | 用量记录（有界，默认最近 50 条） |
| 19 | GET | `/billing/coupons` | `billing:view` | | 券列表（平台级） |
| 20 | POST | `/billing/invoices/{id}/coupon` | **`billing:invoice`** | **是** | 用券（改账单的 `discount` / `total`） |

⚠️ **#17 不确认**：它只**记录事实**（用量发生了），不改任何钱；⚠️ 但它写库 → 仍需要 `manage`。

⚠️ **#18 是 2026-10-20 补上的第 20 条**（原契约漏了它）：
`07` §2.1 的概览页要显示「本月用量」，而 #17 只写不读 —— 没有读端点，
那个数字**没有任何来源**。这类「页面要显示、契约没给」的缺口照 `MEMORY.md` 4.7 处理：
先问哪边对（页面是需求、契约漏写）→ 补契约并回写计数（`04` / `05` / `09` 三处的「19」）。

---

## 三、关键形状

### 3.1 `POST /billing/subscriptions`

```json
{ "planId": 3, "confirmed": true }
```

响应含 `status` / `trialEndsAt` / `currentPeriodStart` / `currentPeriodEnd`（周期由**建订阅时算一次**）。

### 3.2 `PATCH /billing/subscriptions/{id}`

```json
{ "action": "CHANGE_PLAN", "planId": 4, "version": 2, "confirmed": true }
{ "action": "CANCEL", "version": 2, "confirmed": true }
{ "action": "EXPIRE", "version": 2, "confirmed": true }
```

⚠️ **`action` 三选一**（不是三个端点）：三者都作用于**同一个聚合、同一把乐观锁**，
拆成三个端点会让「同一版本被两个端点各改一次」的竞态更难解释。

### 3.3 `POST /billing/subscriptions/{id}/invoices`（出账）

请求：`{ "confirmed": true }`（周期取订阅的 `currentPeriodStart/End`）。

响应（**201 新出** / **200 已有**）：

```json
{ "id": 12, "status": "DRAFT", "currency": "CNY",
  "subtotalMinor": 9900, "discountMinor": 0, "totalMinor": 9900,
  "periodStart": "…", "periodEnd": "…",
  "lines": [{ "description": "专业版（月付）", "quantity": 1, "unitPriceMinor": 9900, "amountMinor": 9900 }] }
```

### 3.4 ⚠️ 没有支付回调端点（v1）

`MANUAL` 渠道**没有外部系统会回调** —— 确认由人点 `PATCH /payments/{id}`。
⚠️ 接真渠道时才需要 `POST /billing/payments/callback/{provider}`（**无会话**，靠签名校验）——
那条端点的鉴权模型与本模块**完全不同**（不走 `@RequiresPermission`），
因此**不在 v1 预先声明**（`MEMORY.md` 2.18：零调用方的契约无法被边界测试验证）。

### 3.5 `POST /billing/invoices/{id}/coupon`

```json
{ "code": "LAUNCH10", "version": 1, "confirmed": true }
```

响应：更新后的账单（`discountMinor` / `totalMinor` 已变）+ `couponApplied`。

⚠️ **用券只能对 `DRAFT` / `OPEN` 账单**（`PAID` → 409：钱已收，折扣无处落）。
⚠️ 重复用同一张券 → 409 `COUPON_ALREADY_REDEEMED`（库层唯一索引是最后一道）。

### 2.6 限额 / 退款列表 / 建券（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 21 | GET | `/billing/limits` | `billing:view` | | `{maxTrialDays, maxGraceDays, pageMaxSize}` |
| 22 | GET | `/billing/payments/{id}/refunds` | `billing:view` | | 某支付的退款记录（「已退 / 可退」的来源） |
| 23 | POST | `/billing/coupons` | `billing:manage` | **是** | 建优惠券（201） |

⚠️ **#21 同样是本轮补上的**（`01` §十二 声明了 3 个配置键，`maxGraceDays` **没有任何读处** ——
键存在、值算得出来、但没人用）。补这个端点让三个键都**至少有一个读者**，
同时前端表单不必硬编码上限（与 M15/M16/M18 的 `*/limits` 同一形状）。
⚠️ 它不泄露任何跨租户信息：三个值都是**本租户**的配置解析结果。

⚠️ **#22 也是本轮补上的**：`07` §四 的退款弹窗要显示「已退 / 可退」，
而「可退」= 该笔支付金额 − 已成功退款之和 —— 按租户或按账单列退款都**回答不了**
「这一笔还能退多少」（`02` §六 的累计校验就是按支付算的）。

⚠️⚠️ **#23 是本轮补上的第三条，而且是「功能整体不可用」那一类**：
`POST /billing/invoices/{id}/coupon`（用券）早就声明了，但**没有任何入口能建出一张券** ——
`CatalogCommandService.createCoupon` 成了零调用方。于是「优惠券」这个 §31 能力
**在 v1 里根本用不上**（除非有人直接改库）。
⚠️ 权限用 `manage` 而不是 `invoice`：建券是**改商业条款**（决定谁能便宜多少），
与「对某张账单用券」是两个危险面。

---

## 四、错误码 HTTP 映射（**23 个** —— `02` §十 的落点）

| 码 | HTTP |
|---|---|
| `BILLING_PRODUCT_NOT_FOUND` / `BILLING_PLAN_NOT_FOUND` / `BILLING_SUBSCRIPTION_NOT_FOUND` / `BILLING_INVOICE_NOT_FOUND` / `BILLING_PAYMENT_NOT_FOUND` / `BILLING_REFUND_NOT_FOUND` / `BILLING_COUPON_NOT_FOUND` | 404 |
| `BILLING_PRODUCT_NAME_DUPLICATE` / `BILLING_PLAN_DISABLED` / `BILLING_PLAN_PRICE_IMMUTABLE` / `BILLING_SUBSCRIPTION_EXISTS` / `BILLING_ILLEGAL_TRANSITION` / `BILLING_INVOICE_NOT_OPEN` / `BILLING_PAYMENT_DUPLICATE` / `BILLING_COUPON_EXPIRED` / `BILLING_COUPON_EXHAUSTED` / `BILLING_COUPON_ALREADY_REDEEMED` | 409 |
| `BILLING_VERSION_CONFLICT`（⚠️ 实现期补的第 23 个 —— 乐观锁冲突） | 409 |
| `BILLING_REFUND_EXCEEDS_PAID` / `BILLING_AMOUNT_INVALID` / `BILLING_CURRENCY_MISMATCH` / `BILLING_TENANT_NOT_BILLABLE` | 400 |
| `BILLING_PROVIDER_UNAVAILABLE` | **502** |

---

## 五、下一步

`05-permission-matrix.md`：4 个点（`view` / `manage` / `invoice` / `payment`）+ **M03 第 10 次四处注册**。
