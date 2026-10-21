/**
 * M21 的查询 key（参数进 key —— 否则切换筛选拿到的是上一个筛选的缓存）。
 */
import type { BillingFilters } from "../types";

export const billingKeys = {
  all: ["billing"] as const,
  limits: () => [...billingKeys.all, "limits"] as const,
  currentSubscription: () => [...billingKeys.all, "subscription", "current"] as const,
  subscriptionHistory: (page: number) =>
    [...billingKeys.all, "subscription", "history", page] as const,
  products: () => [...billingKeys.all, "products"] as const,
  plans: (productId: number | null) => [...billingKeys.all, "plans", productId] as const,
  invoices: (filters: BillingFilters, page: number) =>
    [...billingKeys.all, "invoices", filters, page] as const,
  payments: (invoiceId: number) => [...billingKeys.all, "payments", invoiceId] as const,
  refunds: (paymentId: number) => [...billingKeys.all, "refunds", paymentId] as const,
  coupons: () => [...billingKeys.all, "coupons"] as const,
  usage: (metric: string | null) => [...billingKeys.all, "usage", metric] as const,
};
