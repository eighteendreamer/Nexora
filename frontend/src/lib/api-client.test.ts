import { afterEach, describe, expect, it, vi } from "vitest";

import { ApiError, api } from "@/lib/api-client";

/**
 * api-client 是前端的契约吸收层，分支最多、最值得测。
 * 这里只测纯逻辑分支，不测视觉细节（与 09-test-plan.md 第 8 节一致）。
 */

/** 构造只含 api-client 所需字段的假 Response，避免依赖 jsdom 未提供的 Response 构造函数。 */
function fakeResponse(options: {
  status?: number;
  headers?: Record<string, string>;
  text?: string;
}): Response {
  const status = options.status ?? 200;
  const headers = new Map(Object.entries(options.headers ?? {}));
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: (name: string) => headers.get(name) ?? null },
    text: async () => options.text ?? "",
  } as unknown as Response;
}

/** 用 vi.fn 替换全局 fetch，返回该 mock 以便断言调用参数。 */
function stubFetch(responder: () => Response) {
  const fn = vi.fn(async (_url: string, _init?: RequestInit): Promise<Response> => responder());
  vi.stubGlobal("fetch", fn);
  return fn;
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("api-client 契约吸收", () => {
  it("204 无内容应返回 undefined", async () => {
    stubFetch(() => fakeResponse({ status: 204 }));
    await expect(api.delete("/tenants/1")).resolves.toBeUndefined();
  });

  it("空响应体应返回 undefined", async () => {
    stubFetch(() => fakeResponse({ status: 200, text: "" }));
    await expect(api.get("/tenants/1")).resolves.toBeUndefined();
  });

  it("非 JSON 响应体应抛 INVALID_RESPONSE 并携带响应头 traceId", async () => {
    stubFetch(() =>
      fakeResponse({ status: 200, headers: { "X-Trace-Id": "hdr-1" }, text: "<html>boom</html>" }),
    );
    const error = await api.get("/tenants/1").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ code: "INVALID_RESPONSE", traceId: "hdr-1", status: 200 });
  });

  it("code 非 SUCCESS 应抛 ApiError 且携带 code、message 与 traceId", async () => {
    stubFetch(() =>
      fakeResponse({
        status: 404,
        text: JSON.stringify({
          code: "TENANT_NOT_FOUND",
          message: "租户不存在",
          data: null,
          traceId: "t-404",
        }),
      }),
    );
    const error = await api.get("/tenants/1").catch((e: unknown) => e);
    expect(error).toMatchObject({
      code: "TENANT_NOT_FOUND",
      message: "租户不存在",
      traceId: "t-404",
      status: 404,
    });
  });

  it("payload.traceId 为空时应回退到 X-Trace-Id 响应头", async () => {
    stubFetch(() =>
      fakeResponse({
        status: 500,
        headers: { "X-Trace-Id": "hdr-500" },
        text: JSON.stringify({ code: "BOOM", message: "炸了", data: null, traceId: "" }),
      }),
    );
    const error = await api.get("/x").catch((e: unknown) => e);
    expect(error).toMatchObject({ code: "BOOM", traceId: "hdr-500" });
  });

  it("成功时应只返回 data 字段", async () => {
    stubFetch(() =>
      fakeResponse({
        status: 200,
        text: JSON.stringify({
          code: "SUCCESS",
          message: "success",
          data: { id: 7 },
          traceId: "t",
        }),
      }),
    );
    await expect(api.get<{ id: number }>("/tenants/7")).resolves.toEqual({ id: 7 });
  });

  it("query 中 undefined / null / 空串应被过滤", async () => {
    const fn = stubFetch(() => fakeResponse({ status: 204 }));
    await api.get("/tenants", { query: { page: 1, keyword: undefined, status: null, q: "" } });
    expect(fn).toHaveBeenCalledWith("/api/v1/tenants?page=1", expect.anything());
  });

  it("仅在有 body 时携带 Content-Type: application/json", async () => {
    const withBody = stubFetch(() => fakeResponse({ status: 204 }));
    await api.post("/tenants", { body: { code: "t-1" } });
    const init = withBody.mock.calls[0]?.[1] as RequestInit;
    expect((init.headers as unknown as Record<string, string>)["Content-Type"]).toBe(
      "application/json",
    );

    const noBody = stubFetch(() => fakeResponse({ status: 204 }));
    await api.get("/tenants");
    const init2 = noBody.mock.calls[0]?.[1] as RequestInit;
    expect((init2.headers as unknown as Record<string, string>)["Content-Type"]).toBeUndefined();
  });
});
