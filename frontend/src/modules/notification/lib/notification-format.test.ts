import { describe, expect, it } from "vitest";

import {
  channelLabel,
  describeSuppressed,
  formatDateTime,
  formatUnreadCount,
  statusLabel,
} from "./notification-format";

/**
 * 展示格式化的单元测试（`09-test-plan.md` §七 用例 181②/187③ 的纯函数部分）。
 *
 * ## ⚠️⚠️ 最要紧的是 `formatUnreadCount` 的 `99+` 与「0 不显示」
 *
 * 这两条**都不报错**，只表现为界面难看或「红点永远在」：
 * - 显示 `1024` 会把顶栏撑开（顶栏高度固定）→ 红点把租户切换器挤出去；
 * - `0` 时仍渲染红点 → 用户以为有未读消息，点进去是空的。
 */
describe("formatUnreadCount", () => {
  it("⚠️ 用例 181②：超过 99 显示 99+（不是 1024）", () => {
    expect(formatUnreadCount(100)).toBe("99+");
    expect(formatUnreadCount(1024)).toBe("99+");
  });

  it("⚠️ 用例 181①：0 返回空串（调用方据此**不渲染**红点）", () => {
    expect(formatUnreadCount(0)).toBe("");
  });

  it("负数与非数字也返回空串（不显示 -1）", () => {
    expect(formatUnreadCount(-5)).toBe("");
    expect(formatUnreadCount(Number.NaN)).toBe("");
  });

  it("1..99 原样显示", () => {
    expect(formatUnreadCount(1)).toBe("1");
    expect(formatUnreadCount(99)).toBe("99");
  });
});

describe("describeSuppressed", () => {
  it("⚠️ 被拦掉时说清「按你的偏好」（否则「已送达但一条没发」看起来与正常一样）", () => {
    expect(describeSuppressed(2)).toContain("2");
    expect(describeSuppressed(2)).toContain("偏好");
  });

  it("0 或负数返回空串（不显示「0 个渠道未发送」）", () => {
    expect(describeSuppressed(0)).toBe("");
    expect(describeSuppressed(-1)).toBe("");
  });
});

describe("状态与渠道的中文名", () => {
  it("五种状态都有中文名（漏一个会显示 undefined）", () => {
    for (const status of ["PENDING", "DELIVERING", "DELIVERED", "PARTIAL", "FAILED"] as const) {
      expect(statusLabel(status)).not.toBe("");
      expect(statusLabel(status)).not.toBeUndefined();
    }
  });

  it("四个渠道都有中文名", () => {
    for (const channel of ["EMAIL", "SMS", "IN_APP", "WEBHOOK"] as const) {
      expect(channelLabel(channel)).not.toBe("");
    }
  });
});

describe("formatDateTime", () => {
  it("null / 非法串都给「—」", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime(undefined)).toBe("—");
    expect(formatDateTime("not-a-date")).toBe("—");
  });

  it("合法 ISO 串给出可读文本", () => {
    expect(formatDateTime("2026-10-10T04:00:00Z")).not.toBe("—");
  });
});
