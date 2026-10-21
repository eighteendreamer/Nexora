/**
 * M21 错误文案的覆盖度与回落行为。
 *
 * ⚠️ 「与后端逐条一致」由 `src/guard/error-message-parity.test.ts` 守着
 * （它会读后端枚举源码）；本文件只管**前端自己的**两件事：
 * ① 23 个码一个不漏；② 未知码要回落到后端 message 而不是吞掉。
 */
import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";

import { BILLING_ERROR_MESSAGES, describeBillingError } from "./billing-error-messages";

describe("BILLING_ERROR_MESSAGES 覆盖度", () => {
  it("⚠️ 恰好 23 条（与后端 BillingErrorCode 同数）", () => {
    expect(Object.keys(BILLING_ERROR_MESSAGES)).toHaveLength(23);
  });

  it("每条都非空且带「下一步」的痕迹（句号结尾或含「请/先/换/刷新」）", () => {
    for (const [code, message] of Object.entries(BILLING_ERROR_MESSAGES)) {
      expect(message.length, `${code} 文案太短`).toBeGreaterThan(8);
      expect(message.endsWith("。"), `${code} 应以句号结尾`).toBe(true);
    }
  });

  it("⚠️ 三条「操作链中间」的码必须写清下一步（不能只说状态不对）", () => {
    expect(BILLING_ERROR_MESSAGES.BILLING_INVOICE_NOT_OPEN).toContain("开单");
    expect(BILLING_ERROR_MESSAGES.BILLING_PLAN_PRICE_IMMUTABLE).toContain("新建套餐");
    expect(BILLING_ERROR_MESSAGES.BILLING_REFUND_EXCEEDS_PAID).toContain("在途");
  });
});

describe("describeBillingError", () => {
  it("已知码 → 用前端文案", () => {
    const error = new ApiError("BILLING_PLAN_DISABLED", "该套餐已停用", "trace-1", 409);
    expect(describeBillingError(error)).toBe(BILLING_ERROR_MESSAGES.BILLING_PLAN_DISABLED);
  });

  it("未知码 → 回落后端 message（不吞掉）", () => {
    const error = new ApiError("SOME_NEW_CODE", "后端新加的说明", "trace-2", 400);
    expect(describeBillingError(error)).toBe("后端新加的说明");
  });

  it("非 ApiError 的普通错误 → 用它的 message", () => {
    expect(describeBillingError(new Error("网络断了"))).toBe("网络断了");
  });

  it("完全取不到信息 → 通用提示", () => {
    expect(describeBillingError(null)).toBe("请求未能完成，请稍后重试。");
  });
});
