/**
 * M21 展示层格式化的测试（`07` §4.3 / §七）。
 *
 * ⚠️ 重点在**币种小数位**：硬编码 `÷100` 是本模块最容易犯的错，
 * 而它在 CNY 上永远看不出问题（CNY 恰好 2 位）—— 必须用 JPY / KWD 这类币种才能暴露。
 */
import { describe, expect, it } from "vitest";

import {
  currencyDecimals,
  describeInvoiceStatus,
  describeNoSubscription,
  describeSubscriptionStatus,
  formatMoney,
  refundableMinor,
} from "./billing-display";

describe("formatMoney（按币种小数位，不硬编码 ÷100）", () => {
  it("CNY 两位小数", () => {
    expect(formatMoney(9900, "CNY")).toBe("¥99.00");
  });

  it("⚠️ JPY 零位小数（硬编码 ÷100 会得到 ¥99.00 —— 错一位数量级）", () => {
    expect(currencyDecimals("JPY")).toBe(0);
    // 符号由 ICU 决定（zh-CN 下是 JP¥），因此只断言「数字与位数对」
    expect(formatMoney(9900, "JPY")).toContain("9,900");
    expect(formatMoney(9900, "JPY")).not.toContain(".");
  });

  it("⚠️ 三位小数的币种（KWD）—— 说明「÷100 假设」对一部分币种直接错", () => {
    expect(currencyDecimals("KWD")).toBe(3);
    expect(formatMoney(9900, "KWD")).toContain("9.900");
  });

  it("0 与负数都不崩（退款/折扣会传负数进展示层）", () => {
    expect(formatMoney(0, "CNY")).toBe("¥0.00");
    expect(formatMoney(-100, "CNY")).toBe("-¥1.00");
  });

  it("非法币种回退 2 位且不抛错（后端理论上不会给出，但展示层不能因此白屏）", () => {
    expect(currencyDecimals("XYZ")).toBe(2);
    expect(formatMoney(1234, "XYZ")).toContain("12.34");
  });
});

describe("订阅状态文案", () => {
  const now = new Date("2026-10-20T00:00:00Z");

  it("TRIALING 显示剩余天数（向上取整）", () => {
    expect(describeSubscriptionStatus("TRIALING", "2026-10-22T12:00:00Z", now)).toEqual({
      label: "试用中（剩 3 天）",
      tone: "info",
    });
  });

  it("⚠️ PAST_DUE 是 danger（真的欠钱），不是 warning", () => {
    expect(describeSubscriptionStatus("PAST_DUE").tone).toBe("danger");
  });

  it("已过期的试用显示 0 天而不是负数", () => {
    expect(describeSubscriptionStatus("TRIALING", "2026-10-01T00:00:00Z", now).label).toBe(
      "试用中（剩 0 天）",
    );
  });

  it("试用结束时间缺失时退化成「试用中」", () => {
    expect(describeSubscriptionStatus("TRIALING", null, now).label).toBe("试用中");
  });

  it("CANCELLED / EXPIRED 是 muted", () => {
    expect(describeSubscriptionStatus("CANCELLED").tone).toBe("muted");
    expect(describeSubscriptionStatus("EXPIRED").tone).toBe("muted");
  });
});

describe("账单状态文案", () => {
  it("四态各有文案", () => {
    expect(describeInvoiceStatus("DRAFT").label).toContain("草稿");
    expect(describeInvoiceStatus("OPEN").tone).toBe("info");
    expect(describeInvoiceStatus("PAID").tone).toBe("success");
    expect(describeInvoiceStatus("VOID").tone).toBe("muted");
  });
});

describe("⚠️ 三种「没有订阅」要分得开", () => {
  it("从未订阅 → 引导去选套餐", () => {
    const described = describeNoSubscription(null);
    expect(described.label).toBe("还没有订阅");
    expect(described.canResubscribe).toBe(true);
  });

  it("已取消 → 说明不再续费", () => {
    expect(describeNoSubscription({ status: "CANCELLED" }).label).toBe("订阅已取消");
  });

  it("已到期 → 必须说明「试用不能再用」", () => {
    const described = describeNoSubscription({ status: "EXPIRED" });
    expect(described.label).toBe("订阅已到期");
    expect(described.hint).toContain("试用期不能再次使用");
  });
});

describe("可退金额", () => {
  it("已退含在途 → 可退是差额", () => {
    expect(refundableMinor(9900, 4000)).toBe(5900);
  });

  it("⚠️ 已退超过支付（历史脏数据）时给 0，不给负数 —— 负数会让输入框默认值变成 -100", () => {
    expect(refundableMinor(9900, 12000)).toBe(0);
  });
});
