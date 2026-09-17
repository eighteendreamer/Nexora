import { afterEach, describe, expect, it, vi } from "vitest";

import { systemApi } from "@/modules/system/api";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求体」是否与后端 Controller 对齐。
 * 不测视觉，也不测后端行为。
 *
 * 重点覆盖两件事：
 *
 * 1. **所有调用都不传 `tenantId`**（契约 §1.2 决策 D30）。租户取自服务端上下文，
 *    一旦某个调用把它带上，就等于给跨租户越权留了口子，而这类错误不会报错；
 * 2. 主题的两条路径与契约 §9 一致——它们曾经是「文档有、后端没有」的缺口。
 */

function fakeResponse(status = 200, text = ""): Response {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: () => null },
    text: async () => text,
  } as unknown as Response;
}

function stubFetch(responder: () => Response = () => fakeResponse(204)) {
  const fn = vi.fn(async (_url: string, _init?: RequestInit): Promise<Response> => responder());
  vi.stubGlobal("fetch", fn);
  return fn;
}

function lastCall(fn: ReturnType<typeof stubFetch>) {
  const call = fn.mock.calls.at(-1);
  return { url: call?.[0] ?? "", init: (call?.[1] ?? {}) as RequestInit };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("systemApi 契约", () => {
  it("配置列表只带 prefix，不带 tenantId", async () => {
    const fn = stubFetch();
    await systemApi.configs("storage.");

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/system/configs?prefix=storage.");
  });

  it("配置列表无前缀时没有查询串", async () => {
    const fn = stubFetch();
    await systemApi.configs();

    const { url } = lastCall(fn);
    expect(url).toBe("/api/v1/system/configs");
  });

  it("恢复默认是 DELETE，不带 tenantId", async () => {
    const fn = stubFetch();
    await systemApi.deleteConfig("storage.upload.max-size");

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("DELETE");
    expect(url).toBe("/api/v1/system/configs/storage.upload.max-size");
  });

  it("设置功能开关的请求体只有 enabled 与 description，不含 tenantId", async () => {
    const fn = stubFetch();
    await systemApi.setFeatureFlag("ai.assistant", { enabled: true, description: "AI 助手" });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("PUT");
    expect(url).toBe("/api/v1/system/feature-flags/ai.assistant");
    expect(JSON.parse(String(init.body))).toEqual({ enabled: true, description: "AI 助手" });
  });

  it("主题列表为 GET /system/themes", async () => {
    const fn = stubFetch();
    await systemApi.themes();

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/system/themes");
  });

  it("保存主题为 PUT /system/themes/{themeCode}，请求体不含 tenantId", async () => {
    const fn = stubFetch();
    await systemApi.updateTheme("default", {
      name: "品牌主题",
      variables: { primaryColor: "#2563EB" },
    });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("PUT");
    expect(url).toBe("/api/v1/system/themes/default");
    expect(JSON.parse(String(init.body))).toEqual({
      name: "品牌主题",
      variables: { primaryColor: "#2563EB" },
    });
  });
});
