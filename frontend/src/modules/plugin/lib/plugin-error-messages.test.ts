/**
 * M23 错误文案的覆盖度与回落（`09` 2330）。
 *
 * ⚠️ 「与后端逐条一致」由 `src/guard/error-message-parity.test.ts` 守着；
 * 本文件只管前端自己的两件事：11 条一个不漏、未知码要回落。
 */
import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";

import { PLUGIN_ERROR_MESSAGES, describePluginError } from "./plugin-error-messages";

describe("PLUGIN_ERROR_MESSAGES 覆盖度", () => {
  it("⚠️ 恰好 11 条（与后端 PluginErrorCode 同数）", () => {
    expect(Object.keys(PLUGIN_ERROR_MESSAGES)).toHaveLength(11);
  });

  it("每条都以句号结尾", () => {
    for (const [code, message] of Object.entries(PLUGIN_ERROR_MESSAGES)) {
      expect(message.endsWith("。"), `${code} 应以句号结尾`).toBe(true);
    }
  });

  it("⚠️ 428 的文案要说清「先校验」（否则用户只会看到「前置条件不满足」）", () => {
    expect(PLUGIN_ERROR_MESSAGES.PLUGIN_NOT_VALIDATED).toContain("校验");
  });

  it("⚠️ 409 的文案要说清「先停用依赖方」（否则用户不知道被谁挡住）", () => {
    expect(PLUGIN_ERROR_MESSAGES.PLUGIN_ILLEGAL_STATE).toContain("依赖");
  });
});

describe("describePluginError", () => {
  it("已知码 → 前端文案", () => {
    const error = new ApiError("PLUGIN_NOT_FOUND", "插件登记不存在", "t", 404);
    expect(describePluginError(error)).toBe(PLUGIN_ERROR_MESSAGES.PLUGIN_NOT_FOUND);
  });

  it("未知码 → 回落后端 message", () => {
    expect(describePluginError(new ApiError("X", "后端新说明", "t", 400))).toBe("后端新说明");
  });

  it("普通错误 → 用它自己的 message", () => {
    expect(describePluginError(new Error("网络断了"))).toBe("网络断了");
  });

  it("取不到信息 → 通用提示", () => {
    expect(describePluginError(null)).toBe("请求未能完成，请稍后重试。");
  });
});
