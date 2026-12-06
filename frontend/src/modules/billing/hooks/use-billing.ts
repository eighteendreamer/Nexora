/** M21 的查询与写操作 hook（⚠️ 精确失效，不失效全模块 —— `07` §五：没有轮询）。 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { billingApi } from "../api";
import { billingKeys } from "../lib/billing-keys";
import type { BillingFilters } from "../types";

/** 列表页统一页大小。 */
export const BILLING_PAGE_SIZE = 20;

/** 用量一次取多少条（与后端默认 50 一致）。 */
export const BILLING_USAGE_LIMIT = 50;

export function useBillingLimits() {
  return useQuery({
    queryKey: billingKeys.limits(),
    queryFn: () => billingApi.limits(),
    staleTime: 60_000,
  });
}

export function useCurrentSubscription() {
  return useQuery({
    queryKey: billingKeys.currentSubscription(),
    queryFn: () => billingApi.currentSubscription(),
    staleTime: 10_000,
  });
}

export function useSubscriptionHistory(page: number) {
  return useQuery({
    queryKey: billingKeys.subscriptionHistory(page),
    queryFn: () => billingApi.subscriptionHistory(page, BILLING_PAGE_SIZE),
    staleTime: 10_000,
  });
}

export function useProducts() {
  return useQuery({
    queryKey: billingKeys.products(),
    queryFn: () => billingApi.products(),
    staleTime: 30_000,
  });
}

export function usePlans(productId: number | null) {
  return useQuery({
    queryKey: billingKeys.plans(productId),
    queryFn: () => billingApi.plans(productId),
    staleTime: 30_000,
  });
}

export function useInvoices(filters: BillingFilters, page: number) {
  return useQuery({
    queryKey: billingKeys.invoices(filters, page),
    queryFn: () => billingApi.invoices(page, BILLING_PAGE_SIZE, filters.status),
    staleTime: 5_000,
  });
}

export function usePayments(invoiceId: number | null) {
  return useQuery({
    queryKey: billingKeys.payments(invoiceId ?? -1),
    queryFn: () => billingApi.payments(invoiceId ?? 0),
    // ⚠️ `enabled` 而不是在 queryFn 里判空：判空会缓存一份「空结果」，
    //    打开第二张账单时先看到上一张的空列表。
    enabled: invoiceId !== null,
    staleTime: 5_000,
  });
}

export function useRefunds(paymentId: number | null) {
  return useQuery({
    queryKey: billingKeys.refunds(paymentId ?? -1),
    queryFn: () => billingApi.refunds(paymentId ?? 0),
    enabled: paymentId !== null,
    staleTime: 5_000,
  });
}

export function useCoupons() {
  return useQuery({
    queryKey: billingKeys.coupons(),
    queryFn: () => billingApi.coupons(),
    staleTime: 60_000,
  });
}

export function useCreateCoupon() {
  const invalidate = useInvalidateBilling();
  return useMutation({ mutationFn: billingApi.createCoupon, onSuccess: invalidate });
}

export function useUsage(metric: string | null) {
  return useQuery({
    queryKey: billingKeys.usage(metric),
    queryFn: () => billingApi.usage(metric, BILLING_USAGE_LIMIT),
    staleTime: 10_000,
  });
}

/**
 * 失效「与钱有关的一切」。
 *
 * ⚠️ 为什么要粗一点：出账 / 确认支付 / 退款会**同时**改变账单、订阅、支付、用量视图 ——
 * 精确到单个 key 时很容易漏一个（表现为「确认到账后订阅徽标还是试用中」）。
 * 这里只在本模块内失效，不会波及其它模块。
 */
function useInvalidateBilling() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: billingKeys.all });
}

export function useCreateProduct() {
  const invalidate = useInvalidateBilling();
  return useMutation({ mutationFn: billingApi.createProduct, onSuccess: invalidate });
}

export function useCreatePlan() {
  const invalidate = useInvalidateBilling();
  return useMutation({ mutationFn: billingApi.createPlan, onSuccess: invalidate });
}

export function useUpdatePlan() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Parameters<typeof billingApi.updatePlan>[1] }) =>
      billingApi.updatePlan(id, body),
    onSuccess: invalidate,
  });
}

export function useCreateSubscription() {
  const invalidate = useInvalidateBilling();
  return useMutation({ mutationFn: billingApi.createSubscription, onSuccess: invalidate });
}

export function useUpdateSubscription() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({
      id,
      body,
    }: {
      id: number;
      body: Parameters<typeof billingApi.updateSubscription>[1];
    }) => billingApi.updateSubscription(id, body),
    onSuccess: invalidate,
  });
}

export function useIssueInvoice() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({ subscriptionId }: { subscriptionId: number }) =>
      billingApi.issueInvoice(subscriptionId, true),
    onSuccess: invalidate,
  });
}

export function useUpdateInvoice() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({
      id,
      body,
    }: {
      id: number;
      body: Parameters<typeof billingApi.updateInvoice>[1];
    }) => billingApi.updateInvoice(id, body),
    onSuccess: invalidate,
  });
}

export function useApplyCoupon() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({
      id,
      body,
    }: {
      id: number;
      body: Parameters<typeof billingApi.applyCoupon>[1];
    }) => billingApi.applyCoupon(id, body),
    onSuccess: invalidate,
  });
}

export function useCreatePayment() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({ invoiceId }: { invoiceId: number }) =>
      billingApi.createPayment(invoiceId, { confirmed: true }),
    onSuccess: invalidate,
  });
}

export function useUpdatePayment() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({
      id,
      body,
    }: {
      id: number;
      body: Parameters<typeof billingApi.updatePayment>[1];
    }) => billingApi.updatePayment(id, body),
    onSuccess: invalidate,
  });
}

export function useCreateRefund() {
  const invalidate = useInvalidateBilling();
  return useMutation({
    mutationFn: ({
      paymentId,
      amountMinor,
      reason,
    }: {
      paymentId: number;
      amountMinor: number;
      reason: string;
    }) => billingApi.createRefund(paymentId, { amountMinor, reason, confirmed: true }),
    onSuccess: invalidate,
  });
}
