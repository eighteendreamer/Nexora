import { errorCodeOf } from "@/lib/api-client";

/**
 * M21 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ⚠️ 没有映射的码回落后端 `message`（设计内行为）——
 * 后端文案说「什么错了」，这里补「接下来点哪里」。
 *
 * ⚠️ 这 23 条与后端 `BillingErrorCode` 逐条对应，由
 * `src/guard/error-message-parity.test.ts` 的 `BILLING_` 前缀守着
 * （`O-33` 纪律：两侧快照一变就红，逼人回来同步）。
 */
export const BILLING_ERROR_MESSAGES: Record<string, string> = {
  BILLING_PRODUCT_NOT_FOUND: "商品不存在。刷新列表；它可能已被删除。",
  BILLING_PLAN_NOT_FOUND: "套餐不存在。刷新列表；它可能已被删除。",
  BILLING_SUBSCRIPTION_NOT_FOUND: "订阅不存在。刷新页面查看最新状态。",
  BILLING_INVOICE_NOT_FOUND: "账单不存在。刷新列表；它可能已被删除。",
  BILLING_PAYMENT_NOT_FOUND: "支付记录不存在。刷新账单详情。",
  BILLING_REFUND_NOT_FOUND: "退款记录不存在。刷新账单详情。",
  BILLING_COUPON_NOT_FOUND: "优惠券不存在。核对券码。",
  BILLING_PRODUCT_NAME_DUPLICATE: "已存在同名商品。换个名字，或编辑已有的那个。",
  BILLING_PLAN_DISABLED: "这个套餐已停用，不能再建订阅。换一个启用中的套餐。",
  BILLING_PLAN_PRICE_IMMUTABLE:
    "价格不可修改。要调价请新建套餐（老订阅继续按老价）—— 改价会让已订阅客户的钱对不上。",
  BILLING_SUBSCRIPTION_EXISTS: "本租户已有生效中的订阅。先取消它，再建新的。",
  BILLING_ILLEGAL_TRANSITION: "当前状态不允许这一步。刷新页面看最新状态后再操作。",
  BILLING_INVOICE_NOT_OPEN: "只有「待支付」的账单能收款。先点「开单」。",
  BILLING_PAYMENT_DUPLICATE: "这笔支付已经登记过了。刷新账单看支付列表。",
  BILLING_COUPON_EXPIRED: "这张券已过期。换一张，或不用券。",
  BILLING_COUPON_EXHAUSTED: "这张券已用完（达到总量上限）。换一张。",
  BILLING_COUPON_ALREADY_REDEEMED: "这张券已经在这张账单上用过了，不能重复使用。",
  BILLING_VERSION_CONFLICT: "数据已被他人修改。刷新页面拿到最新版本号后重试。",
  BILLING_REFUND_EXCEEDS_PAID:
    "退款金额超过这笔支付还能退的额度（含在途退款）。改小金额，或先确认/作废在途的那笔。",
  BILLING_AMOUNT_INVALID: "金额不合法（必须大于 0，且币种正确）。",
  BILLING_CURRENCY_MISMATCH: "币种不一致（套餐 / 账单 / 支付必须是同一币种）。",
  BILLING_TENANT_NOT_BILLABLE: "这个租户不能计费（平台租户或已归档）。换一个租户。",
  BILLING_PROVIDER_UNAVAILABLE: "支付渠道不可用（平台侧问题，不是你填错了）—— 请联系平台管理员。",
};

/**
 * 把任意错误翻成可操作的中文。
 *
 * @param error 错误
 * @returns 文案（取不到时回落后端 message，再退回通用提示）
 */
export function describeBillingError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = BILLING_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}
