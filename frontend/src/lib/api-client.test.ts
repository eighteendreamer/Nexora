import { afterEach, describe, expect, it, vi } from "vitest";

import { ApiError, api } from "@/lib/api-client";
import { TENANT_HEADER, writeStoredTenant } from "@/lib/tenant";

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

/** 取出一次 fetch 调用的请求头。 */
function headersOf(init: RequestInit | undefined): Record<string, string> {
  return (init?.headers ?? {}) as Record<string, string>;
}

afterEach(() => {
  vi.unstubAllGlobals();
  // 租户存在 sessionStorage，用例之间必须清掉，否则互相污染
  sessionStorage.clear();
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

  it("失败响应带 data 时 ApiError 应把它交给调用方（O-16）", async () => {
    // 版本冲突要把服务端最新版本号交给调用方，否则只能整页重载
    stubFetch(() =>
      fakeResponse({
        status: 409,
        text: JSON.stringify({
          code: "TASK_VERSION_CONFLICT",
          message: "任务已被他人修改",
          data: { version: 7, status: "IN_PROGRESS" },
          traceId: "t-409",
        }),
      }),
    );
    const error = await api.get("/tasks/1").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).data).toEqual({ version: 7, status: "IN_PROGRESS" });
  });

  it("失败响应不带 data 时 ApiError.data 应为 undefined", async () => {
    // 后端用 NON_NULL 让 data 在无数据时直接缺席；
    // 这里断言「缺席」被归一成 undefined，而不是被塞进某个占位对象
    stubFetch(() =>
      fakeResponse({
        status: 404,
        text: JSON.stringify({ code: "TASK_NOT_FOUND", message: "没找到", traceId: "t-404" }),
      }),
    );
    const error = await api.get("/tasks/1").catch((e: unknown) => e);
    expect((error as ApiError).data).toBeUndefined();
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

describe("api-client 租户头（O-1：会话推导，前端只在登录时显式提供）", () => {
  it("常规请求不带 X-Tenant-Id —— 租户由后端从会话推导", async () => {
    const fn = stubFetch(() => fakeResponse({ status: 204 }));

    await api.get("/iam/auth/me");

    expect(TENANT_HEADER in headersOf(fn.mock.calls[0]?.[1])).toBe(false);
  });

  it("本地记住了租户也不注入 —— 本地记忆只用于登录页回填", async () => {
    writeStoredTenant("t-42");
    const fn = stubFetch(() => fakeResponse({ status: 204 }));

    await api.get("/iam/auth/me");

    expect(TENANT_HEADER in headersOf(fn.mock.calls[0]?.[1])).toBe(false);
  });

  it("登录请求通过 tenantId 参数显式带上 X-Tenant-Id", async () => {
    const fn = stubFetch(() => fakeResponse({ status: 204 }));

    await api.post("/iam/auth/login", { body: { username: "u" }, tenantId: "t-42" });

    expect(headersOf(fn.mock.calls[0]?.[1])[TENANT_HEADER]).toBe("t-42");
  });

  it("tenantId 为空串时不注入空值", async () => {
    const fn = stubFetch(() => fakeResponse({ status: 204 }));

    await api.post("/iam/auth/login", { body: { username: "u" }, tenantId: "" });

    expect(TENANT_HEADER in headersOf(fn.mock.calls[0]?.[1])).toBe(false);
  });
});

describe("api-client 完整信封（getEnvelope）", () => {
  it("成功时应返回 data + degradations + traceId", async () => {
    stubFetch(() =>
      fakeResponse({
        status: 200,
        text: JSON.stringify({
          code: "SUCCESS",
          message: "success",
          data: { records: [] },
          traceId: "t-env",
          degradations: [
            {
              dependency: "organization",
              impact: "ORGANIZATION_NAME_UNAVAILABLE",
              hint: "组织模块当前不可用",
            },
          ],
        }),
      }),
    );

    await expect(api.getEnvelope("/requirements")).resolves.toEqual({
      data: { records: [] },
      degradations: [
        {
          dependency: "organization",
          impact: "ORGANIZATION_NAME_UNAVAILABLE",
          hint: "组织模块当前不可用",
        },
      ],
      traceId: "t-env",
    });
  });

  it("无降级时（后端不序列化该字段）归一为空数组", async () => {
    stubFetch(() =>
      fakeResponse({
        status: 200,
        text: JSON.stringify({
          code: "SUCCESS",
          message: "success",
          data: { id: 1 },
          traceId: "t",
        }),
      }),
    );

    const envelope = await api.getEnvelope<{ id: number }>("/requirements/1");

    expect(envelope.degradations).toEqual([]);
    expect(envelope.data).toEqual({ id: 1 });
  });

  it("与 api.get 共用同一条路径，同样不注入 X-Tenant-Id（O-1）", async () => {
    const fn = stubFetch(() => fakeResponse({ status: 204 }));

    await api.getEnvelope("/requirements");

    expect(TENANT_HEADER in headersOf(fn.mock.calls[0]?.[1])).toBe(false);
    // 共享客户端的固有特征仍在（租户改了，客户端本身没换）
    expect(headersOf(fn.mock.calls[0]?.[1]).Accept).toBe("application/json");
  });
});
