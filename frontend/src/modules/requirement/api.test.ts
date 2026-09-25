import { afterEach, describe, expect, it, vi } from "vitest";

import { TENANT_HEADER, writeStoredTenant } from "@/lib/tenant";
import { requirementApi } from "@/modules/requirement/api";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求头 / 查询参数」是否与后端对齐，
 * 不测视觉，也不测后端行为。
 *
 * 本文件守住 O-24（`docs/OPEN-DECISIONS.md`）这一条：
 *
 * **需求模块的读请求必须走共享 `api-client`，因而必须带上 `X-Tenant-Id`。**
 * 本模块曾为了读响应体里的 `degradations` 而自建一条原生 `fetch` 路径，
 * 绕过了 `api-client`，结果那条路径没带租户头，整个 M07 读接口在前端 400。
 * 修复方式是把 `degradations` 下沉到 `api-client`（`api.getEnvelope`）。
 * 下面第一条用例就是这条回归的守门人：若有人再写第二条路径，它会失败。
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

/** 从 URL 里取出查询参数，便于断言「带了什么、没带什么」。 */
function queryOf(url: string): URLSearchParams {
  const index = url.indexOf("?");
  return new URLSearchParams(index < 0 ? "" : url.slice(index + 1));
}

function headersOf(init: RequestInit): Record<string, string> {
  return (init.headers ?? {}) as Record<string, string>;
}

/** 一个最小可用的成功信封（分页列表）。 */
function pageEnvelope(extra: Record<string, unknown> = {}): Response {
  return fakeResponse(
    200,
    JSON.stringify({
      code: "SUCCESS",
      message: "success",
      data: { records: [], page: 1, pageSize: 20, total: 0 },
      traceId: "t-req",
      ...extra,
    }),
  );
}

afterEach(() => {
  vi.unstubAllGlobals();
  // 租户存在 sessionStorage，用例之间必须清掉，否则互相污染
  sessionStorage.clear();
});

describe("requirementApi 统一走共享客户端", () => {
  it("页面级读请求走共享客户端，不带 X-Tenant-Id（O-24 回归 + O-1）", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await requirementApi.projectRequirements(1, { page: 1, pageSize: 20 });

    const { url, init } = lastCall(fn);
    expect(url.startsWith("/api/v1/projects/1/requirements?")).toBe(true);
    expect(queryOf(url).get("pageNumber")).toBe("1");
    expect(queryOf(url).get("pageSize")).toBe("20");
    // O-24 的回归点是「这条路径必须走共享客户端」，用共享客户端固有的 Accept 头判定；
    // O-1 之后租户头不再由前端提供，改断言它不在。
    expect(headersOf(init).Accept).toBe("application/json");
    expect(TENANT_HEADER in headersOf(init)).toBe(false);
  });

  it("本地记住租户也不影响请求头（O-1）", async () => {
    writeStoredTenant("t-42");
    const fn = stubFetch(() => pageEnvelope());

    await requirementApi.list({ page: 1, pageSize: 20 });

    expect(TENANT_HEADER in headersOf(lastCall(fn).init)).toBe(false);
  });
});

describe("requirementApi 的 degradations 不回归", () => {
  it("页面级读仍能拿到响应体里的 degradations", async () => {
    stubFetch(() =>
      pageEnvelope({
        degradations: [{ dependency: "project", impact: "VISIBLE_SCOPE_TRUNCATED", hint: null }],
      }),
    );

    const result = await requirementApi.list({ page: 1, pageSize: 20 });

    expect(result.degradations).toEqual([
      { dependency: "project", impact: "VISIBLE_SCOPE_TRUNCATED", hint: null },
    ]);
    expect(result.data.total).toBe(0);
  });

  it("无降级时归一为空数组", async () => {
    stubFetch(() => pageEnvelope());

    const result = await requirementApi.list({ page: 1, pageSize: 20 });

    expect(result.degradations).toEqual([]);
  });
});
