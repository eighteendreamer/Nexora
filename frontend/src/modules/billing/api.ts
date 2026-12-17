/**
 * M21 接口调用（22 端点）。
 *
 * ⚠️ 走共享客户端（本模块**没有**原生 fetch）——路径只写**裸路径**，
 * 前缀 `/api/v1` 由 `@/lib/api-client` 的 `BASE` 唯一提供（`MEMORY.md` 5.3：
 * 再拼一次会变成 `/api/v1/api/v1/…`，不报错、只表现为全 404）。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  BillingLimits,
  Coupon,
  Invoice,
  InvoiceStatus,
  Payment,
  Plan,
  Product,
  Refund,
  Subscription,
  UsageRecord,
} from "./types";

export const billingApi = {
  limits: () => api.get<BillingLimits>("/billing/limits"),

  // ── 商品与套餐（平台级）────────────────────────────────────────────
  products: () => api.get<Product[]>("/billing/products"),
  createProduct: (body: {
    code: string;
    name: string;
    description?: string | null;
    confirmed: boolean;
  }) => api.post<Product>("/billing/products", { body }),
  plans: (productId: number | null) =>
    api.get<Plan[]>("/billing/plans", {
      query: productId === null ? {} : { productId },
    }),
  createPlan: (body: {
    productId: number;
    code: string;
    name: string;
    description?: string | null;
    priceMinor: number;
    currency: string;
    billingPeriod: string;
    trialDays: number;
    confirmed: boolean;
  }) => api.post<Plan>("/billing/plans", { body }),
  /**
   * 改套餐（⚠️ **不带任何价格字段** —— 带了后端会 409）。
   *
   * ⚠️ 类型上就不允许传价格：传了编译期就报错，比运行时 409 早一步。
   */
  updatePlan: (
    id: number,
    body: {
      name?: string;
      description?: string | null;
      enabled?: boolean;
      version: number;
      confirmed: boolean;
    },
  ) => api.patch<Plan>(`/billing/plans/${id}`, { body }),

  // ── 订阅 ──────────────────────────────────────────────────────────
  /**
   * 当前订阅。
   *
   * <p>⚠️ 「没有订阅」是**新租户的正常状态**，后端按契约返回 `200 + data: null`
   * （`BillingSubscriptionController#current`）。但响应体对 `data` 用了
   * `@JsonInclude(NON_NULL)`，null 时字段直接缺席 ⇒ `api.get` 拿到的是 `undefined`。
   *
   * <p>⚠️ 必须归一到 `null`：TanStack Query **不接受 `undefined` 作为查询数据**，
   * 否则整页抛 `["billing","subscription","current"] data is undefined`。
   * 这与 M02 `myEmployee` 那次是同一类问题（后端省略 data ≠ 前端可以拿到 undefined）。
   */
  currentSubscription: async (): Promise<Subscription | null> =>
    (await api.get<Subscription | null>("/billing/subscription")) ?? null,
  subscriptionHistory: (page: number, pageSize: number) =>
    api.get<PageResult<Subscription>>("/billing/subscriptions", { query: { page, pageSize } }),
  createSubscription: (body: { planId: number; confirmed: boolean }) =>
    api.post<Subscription>("/billing/subscriptions", { body }),
  updateSubscription: (
    id: number,
    body: {
      action: "CHANGE_PLAN" | "CANCEL" | "EXPIRE";
      newPlanId?: number;
      version: number;
      confirmed: boolean;
    },
  ) => api.patch<Subscription>(`/billing/subscriptions/${id}`, { body }),

  // ── 账单 ──────────────────────────────────────────────────────────
  invoices: (page: number, pageSize: number, status?: InvoiceStatus | null) =>
    api.get<PageResult<Invoice>>("/billing/invoices", {
      query: status ? { page, pageSize, status } : { page, pageSize },
    }),
  /** 出账（⚠️ 同周期已存在时后端返回 200 + 已有那张，不报错）。 */
  issueInvoice: (subscriptionId: number, confirmed: boolean) =>
    api.post<Invoice>(`/billing/subscriptions/${subscriptionId}/invoices`, {
      body: { confirmed },
    }),
  updateInvoice: (
    id: number,
    body: { action: "OPEN" | "VOID"; version: number; confirmed: boolean },
  ) => api.patch<Invoice>(`/billing/invoices/${id}`, { body }),
  applyCoupon: (id: number, body: { code: string; version: number; confirmed: boolean }) =>
    api.post<Invoice>(`/billing/invoices/${id}/coupon`, { body }),

  // ── 支付与退款 ────────────────────────────────────────────────────
  payments: (invoiceId: number) =>
    api.get<Payment[]>("/billing/payments", { query: { invoiceId } }),
  createPayment: (invoiceId: number, body: { provider?: string; confirmed: boolean }) =>
    api.post<Payment>(`/billing/invoices/${invoiceId}/payments`, { body }),
  updatePayment: (
    id: number,
    body: { action: "CONFIRM" | "FAIL" | "CANCEL"; reason?: string; confirmed: boolean },
  ) => api.patch<Payment>(`/billing/payments/${id}`, { body }),
  refunds: (paymentId: number) => api.get<Refund[]>(`/billing/payments/${paymentId}/refunds`),
  createRefund: (
    paymentId: number,
    body: { amountMinor: number; reason: string; confirmed: boolean },
  ) => api.post<Refund>(`/billing/payments/${paymentId}/refunds`, { body }),

  // ── 用量 / 券 ─────────────────────────────────────────────────────
  usage: (metric: string | null, limit: number) =>
    api.get<UsageRecord[]>("/billing/usage", {
      query: metric === null ? { limit } : { metric, limit },
    }),
  recordUsage: (body: { metric: string; quantity: number; occurredAt?: string }) =>
    api.post<UsageRecord>("/billing/usage", { body }),
  coupons: () => api.get<Coupon[]>("/billing/coupons"),
  createCoupon: (body: {
    code: string;
    discountType: "FIXED" | "PERCENT";
    discountValue: number;
    maxDiscountMinor?: number | null;
    validFrom: string;
    validTo: string;
    maxRedemptions?: number | null;
    confirmed: boolean;
  }) => api.post<Coupon>("/billing/coupons", { body }),
};
