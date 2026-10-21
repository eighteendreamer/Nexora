/**
 * M21 的展示层格式化（`07` §4.3 / §七）。
 *
 * ## ⚠️⚠️ 金额：最小单位整数 → 展示层才除，且**除的位数由币种决定**
 *
 * 领域层（与后端）一律是**最小货币单位**的 `long`（`01` D2102）。
 * 前端**不能**硬编码 `÷100`：日元 0 位、多数币种 2 位、第纳尔类 3 位。
 * 这里向运行时问位数（`Intl.NumberFormat.resolvedOptions().maximumFractionDigits`），
 * 再按 10^n 换算 —— 币种表由 ICU 维护，比手写映射表可靠。
 *
 * ⚠️ 副作用（如实登记）：`zh-CN` 下符号由 ICU 决定，`USD` 显示 `US$`、`JPY` 显示 `JP¥`
 * （`07` 初稿写的是 `$` / `¥`）。**这是运行时的事实，不是 bug** ——
 * 要显示成 `$` 需要换 locale，而换 locale 会连带改日期与千分位。
 */
import type { InvoiceStatus, SubscriptionStatus } from "../types";

/**
 * 币种的小数位（由运行时决定）。
 *
 * @param currency ISO-4217 三字母代码
 * @returns 小数位；非法币种回退 2
 */
export function currencyDecimals(currency: string): number {
  try {
    const options = new Intl.NumberFormat("zh-CN", {
      style: "currency",
      currency,
    }).resolvedOptions();
    return options.maximumFractionDigits ?? 2;
  } catch {
    // 非法币种（Intl 抛 RangeError）→ 回退 2 位，至少不会显示成 NaN
    return 2;
  }
}

/**
 * 最小货币单位 → 展示字符串。
 *
 * @param minor    最小单位金额（如 9900 = ¥99.00）
 * @param currency ISO-4217 代码
 * @returns 带符号的金额文本；币种非法时退化成 `"99.00 XYZ"`
 */
export function formatMoney(minor: number, currency: string): string {
  const digits = currencyDecimals(currency);
  const major = minor / 10 ** digits;
  try {
    return new Intl.NumberFormat("zh-CN", {
      style: "currency",
      currency,
      minimumFractionDigits: digits,
      maximumFractionDigits: digits,
    }).format(major);
  } catch {
    return `${major.toFixed(digits)} ${currency}`;
  }
}

/**
 * 订阅状态文案（`07` §2.2 的 5 态）。
 *
 * ⚠️ `PAST_DUE` 是 **danger**（真的欠钱），不是 warning ——
 * 与「过期制品仍可下载」那种「只是旧了」的情况不同。
 *
 * @param status 状态
 * @param trialEndsAt 试用结束时刻（`TRIALING` 时用来算剩余天数）
 * @param now 当前时刻（可注入，便于测试）
 * @returns 文案与色调
 */
export function describeSubscriptionStatus(
  status: SubscriptionStatus,
  trialEndsAt: string | null = null,
  now: Date = new Date(),
): { label: string; tone: "info" | "success" | "danger" | "muted" } {
  switch (status) {
    case "TRIALING": {
      const days = remainingDays(trialEndsAt, now);
      return { label: days === null ? "试用中" : `试用中（剩 ${days} 天）`, tone: "info" };
    }
    case "ACTIVE":
      return { label: "生效", tone: "success" };
    case "PAST_DUE":
      return { label: "逾期（有账单未付）", tone: "danger" };
    case "CANCELLED":
      return { label: "已取消", tone: "muted" };
    case "EXPIRED":
      return { label: "已到期", tone: "muted" };
    default:
      return { label: String(status), tone: "muted" };
  }
}

/**
 * 账单状态文案。
 *
 * @param status 状态
 * @returns 文案与色调
 */
export function describeInvoiceStatus(status: InvoiceStatus): {
  label: string;
  tone: "info" | "success" | "danger" | "muted";
} {
  switch (status) {
    case "DRAFT":
      return { label: "草稿（未开单）", tone: "muted" };
    case "OPEN":
      return { label: "待支付", tone: "info" };
    case "PAID":
      return { label: "已支付", tone: "success" };
    case "VOID":
      return { label: "已作废", tone: "muted" };
    default:
      return { label: String(status), tone: "muted" };
  }
}

/**
 * 三种「没有订阅」要分得开（`07` §2.1）。
 *
 * ⚠️ 三者混成一句「无订阅」会让用户不知道为什么功能不能用 ——
 * 「从未订阅」要引导去选套餐，「已取消 / 已到期」要给「重新订阅」并说明试用不能再用。
 *
 * @param last 最近一次订阅（没有 → `null`）
 * @returns 文案与是否可重新订阅
 */
export function describeNoSubscription(last: { status: SubscriptionStatus } | null): {
  label: string;
  hint: string;
  canResubscribe: boolean;
} {
  if (last === null) {
    return {
      label: "还没有订阅",
      hint: "选择一个套餐开始（试用期内不产生费用）。",
      canResubscribe: true,
    };
  }
  if (last.status === "CANCELLED") {
    return {
      label: "订阅已取消",
      hint: "取消后不再续费。需要继续使用请重新订阅。",
      canResubscribe: true,
    };
  }
  return {
    label: "订阅已到期",
    hint: "订阅已到期。⚠️ 试用期不能再次使用 —— 重新订阅会直接进入计费。",
    canResubscribe: true,
  };
}

/**
 * 可退金额（`07` §4.1「已退 / 可退」）。
 *
 * @param paymentMinor 支付金额（最小单位）
 * @param refundedMinor 已占用退款额（含在途 —— 与后端 `sumReservedByPayment` 同口径）
 * @returns 还可退多少（不小于 0）
 */
export function refundableMinor(paymentMinor: number, refundedMinor: number): number {
  return Math.max(0, paymentMinor - refundedMinor);
}

/**
 * 剩余天数（向上取整：还剩 2 小时也算「剩 1 天」）。
 *
 * @param endsAt 结束时刻（ISO 字符串，可空）
 * @param now 当前时刻
 * @returns 天数；无法解析时 `null`
 */
function remainingDays(endsAt: string | null, now: Date): number | null {
  if (endsAt === null || endsAt === "") {
    return null;
  }
  const end = new Date(endsAt).getTime();
  if (Number.isNaN(end)) {
    return null;
  }
  return Math.max(0, Math.ceil((end - now.getTime()) / 86_400_000));
}
