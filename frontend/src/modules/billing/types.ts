/**
 * M21 的数据形状（与后端 `BillingViews` / `BillingRequests` 逐字对应）。
 *
 * ⚠️ 金额字段一律 `*Minor`（最小货币单位）+ 同级的 `currency` ——
 * 换算是展示层的事（`lib/billing-display.ts` 的 `formatMoney`）。
 */

/** 订阅状态（后端 `SubscriptionStatus` 5 态）。 */
export type SubscriptionStatus = "TRIALING" | "ACTIVE" | "PAST_DUE" | "CANCELLED" | "EXPIRED";

/** 账单状态（后端 `InvoiceStatus` 4 态）。 */
export type InvoiceStatus = "DRAFT" | "OPEN" | "PAID" | "VOID";

/** 支付状态（后端 `PaymentStatus` 4 态）。 */
export type PaymentStatus = "PENDING" | "SUCCEEDED" | "FAILED" | "CANCELLED";

/** 退款状态（后端 `RefundStatus` 3 态）。 */
export type RefundStatus = "PENDING" | "SUCCEEDED" | "FAILED";

/** 计费周期。 */
export type BillingPeriod = "MONTH" | "YEAR";

/** 折扣类型。 */
export type DiscountType = "FIXED" | "PERCENT";

/** 商品。 */
export interface Product {
  id: number;
  code: string;
  name: string;
  description: string | null;
  enabled: boolean;
  version: number;
}

/** 套餐（⚠️ 价格建后不可改）。 */
export interface Plan {
  id: number;
  productId: number;
  code: string;
  name: string;
  description: string | null;
  priceMinor: number;
  currency: string;
  billingPeriod: BillingPeriod;
  trialDays: number;
  enabled: boolean;
  version: number;
}

/** 订阅。 */
export interface Subscription {
  id: number;
  planId: number;
  status: SubscriptionStatus;
  startedAt: string;
  currentPeriodStart: string;
  currentPeriodEnd: string;
  trialEndsAt: string | null;
  cancelledAt: string | null;
  expiredAt: string | null;
  version: number;
}

/** 账单明细行。 */
export interface InvoiceLine {
  description: string;
  quantity: number;
  unitPriceMinor: number;
  amountMinor: number;
}

/** 账单。 */
export interface Invoice {
  id: number;
  subscriptionId: number;
  status: InvoiceStatus;
  currency: string;
  subtotalMinor: number;
  discountMinor: number;
  totalMinor: number;
  lines: InvoiceLine[];
  couponId: number | null;
  periodStart: string;
  periodEnd: string;
  dueAt: string | null;
  paidAt: string | null;
  version: number;
}

/** 支付尝试。 */
export interface Payment {
  id: number;
  invoiceId: number;
  provider: string;
  externalId: string;
  amountMinor: number;
  currency: string;
  status: PaymentStatus;
  confirmedAt: string | null;
  failedReason: string | null;
  version: number;
}

/** 退款。 */
export interface Refund {
  id: number;
  paymentId: number;
  amountMinor: number;
  currency: string;
  status: RefundStatus;
  reason: string;
  confirmedAt: string | null;
  version: number;
}

/** 优惠券。 */
export interface Coupon {
  id: number;
  code: string;
  discountType: DiscountType;
  discountValue: number;
  validFrom: string;
  validTo: string;
  redeemedCount: number;
  maxRedemptions: number | null;
  enabled: boolean;
}

/** 用量记录（⚠️ 只记不扣）。 */
export interface UsageRecord {
  id: number;
  metric: string;
  quantity: number;
  occurredAt: string;
}

/** 限额（前端表单不要硬编码上限）。 */
export interface BillingLimits {
  maxTrialDays: number;
  maxGraceDays: number;
  pageMaxSize: number;
}

/**
 * 账单列表的筛选条件。
 *
 * ⚠️ 它进查询 key（`lib/billing-keys.ts`）—— 同一份筛选才是同一份缓存。
 */
export interface BillingFilters {
  /** 状态筛选（`null` = 全部）。 */
  status: InvoiceStatus | null;
}
