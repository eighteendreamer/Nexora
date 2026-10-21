/**
 * M22 错误文案的覆盖度与回落（`09` 2243）。
 *
 * ⚠️ 「与后端逐条一致」由 `src/guard/error-message-parity.test.ts` 守着；
 * 本文件只管前端自己的两件事：16 条一个不漏、未知码要回落。
 */
import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";

import { AI_ERROR_MESSAGES, describeAiError } from "./ai-error-messages";

describe("AI_ERROR_MESSAGES 覆盖度", () => {
  it("⚠️ 恰好 16 条（与后端 AiErrorCode 同数）", () => {
    expect(Object.keys(AI_ERROR_MESSAGES)).toHaveLength(16);
  });

  it("每条都以句号结尾（文案完整性的廉价检查）", () => {
    for (const [code, message] of Object.entries(AI_ERROR_MESSAGES)) {
      expect(message.endsWith("。"), `${code} 应以句号结尾`).toBe(true);
    }
  });

  it("⚠️ 429 的文案必须写「重试不会成功」（否则用户会一直点重试）", () => {
    expect(AI_ERROR_MESSAGES.AI_CALL_LIMIT_EXCEEDED).toContain("重试不会成功");
  });

  it("⚠️ 504 的文案必须写「减少上下文」而不是「重试」", () => {
    expect(AI_ERROR_MESSAGES.AI_TIMEOUT).toContain("减少上下文");
  });

  it("⚠️ 只读校验的文案要说清允许什么", () => {
    expect(AI_ERROR_MESSAGES.AI_SQL_NOT_READ_ONLY).toContain("SELECT");
  });
});

describe("describeAiError", () => {
  it("已知码 → 前端文案", () => {
    const error = new ApiError("AI_PROVIDER_DISABLED", "该模型配置已停用", "t", 409);
    expect(describeAiError(error)).toBe(AI_ERROR_MESSAGES.AI_PROVIDER_DISABLED);
  });

  it("未知码 → 回落后端 message（不吞掉）", () => {
    const error = new ApiError("SOME_NEW_CODE", "后端新说明", "t", 400);
    expect(describeAiError(error)).toBe("后端新说明");
  });

  it("普通错误 → 用它自己的 message", () => {
    expect(describeAiError(new Error("网络断了"))).toBe("网络断了");
  });

  it("完全取不到信息 → 通用提示", () => {
    expect(describeAiError(null)).toBe("请求未能完成，请稍后重试。");
  });
});
