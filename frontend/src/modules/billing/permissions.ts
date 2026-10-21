/**
 * M21 的权限点（与后端 `@RequiresPermission` 逐字一致）。
 *
 * ⚠️⚠️ `invoice`（出单）与 `payment`（收付）**必须分开** ——
 * 合并 = 同一个人可以「开一张 1 块钱的账单，然后自己确认已付」，
 * 四眼原则在这一层直接失效（`05` §1.1）。
 *
 * ⚠️ 前端守卫只是体验优化 —— 真正的拦截在后端。
 */
export const BILLING_PERMISSIONS = {
  VIEW: "billing:view",
  MANAGE: "billing:manage",
  INVOICE: "billing:invoice",
  PAYMENT: "billing:payment",
} as const;
