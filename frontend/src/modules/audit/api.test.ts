import { afterEach, describe, expect, it, vi } from "vitest";

import { auditApi, exportAuditCsv } from "@/modules/audit/api";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求体 / 查询参数」是否与后端
 * Controller 对齐。不测视觉，也不测后端行为。
 *
 * 重点覆盖四件事：
 *
 * 1. **所有调用都不传 `tenantId`**（契约 §1.2 决策 D51）。审计场景的后果比其它模块更严重：
 *    一旦能自由指定租户，等于任何持有 `audit:log:view` 的租户管理员都能拿到
 *    别的租户的操作人、IP 与行为轨迹，而这类越权**不会报错**；
 * 2. **时间范围必填**：`from` / `to` 必须出现在每一个查询里（分区表纪律）；
 * 3. **三个视角接口只带时间范围与分页**：后端不接受其它维度，
 *    前端传了也不会生效——测出来才不会让后来者以为「界面上能筛」；
 * 4. **导出走 CSV 流式路径**：`POST /audit/export`，`confirmed` 必填，
 *    失败时仍是结构化 JSON 错误体。
 */

function fakeResponse(status = 200, text = ""): Response {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: () => null },
    text: async () => text,
    blob: async () => new Blob([text]),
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
  return new URLSearchParams(url.slice(url.indexOf("?") + 1));
}

const RANGE = { from: "2026-09-10T00:00:00Z", to: "2026-09-17T00:00:00Z" };

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("auditApi 查询契约", () => {
  it("审计列表带时间范围与分页，且不带 tenantId", async () => {
    const fn = stubFetch();
    await auditApi.logs({ ...RANGE, page: 1, pageSize: 20 });

    const { url, init } = lastCall(fn);
    const query = queryOf(url);
    expect(init.method).toBe("GET");
    expect(url.startsWith("/api/v1/audit/logs?")).toBe(true);
    expect(query.get("from")).toBe(RANGE.from);
    expect(query.get("to")).toBe(RANGE.to);
    expect(query.get("page")).toBe("1");
    expect(query.get("pageSize")).toBe("20");
    expect(query.has("tenantId")).toBe(false);
  });

  it("审计列表的维度过滤按契约命名传参，空值被丢弃", async () => {
    const fn = stubFetch();
    await auditApi.logs({
      ...RANGE,
      operatorId: "42",
      actionPrefix: "iam.auth.",
      result: "DENIED",
      highRisk: true,
      actorType: "USER",
      traceId: "",
      resourceType: "",
      page: 2,
      pageSize: 20,
    });

    const query = queryOf(lastCall(fn).url);
    expect(query.get("operatorId")).toBe("42");
    expect(query.get("actionPrefix")).toBe("iam.auth.");
    expect(query.get("result")).toBe("DENIED");
    expect(query.get("highRisk")).toBe("true");
    expect(query.get("actorType")).toBe("USER");
    // 空串不应出现在查询串里：后端会把空串当成一个真实的过滤值
    expect(query.has("traceId")).toBe(false);
    expect(query.has("resourceType")).toBe(false);
  });

  it("审计详情必须带 occurredAt（分区裁剪所必需）", async () => {
    const fn = stubFetch();
    await auditApi.logDetail(1048576, RANGE.from);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe(`/api/v1/audit/logs/1048576?occurredAt=${encodeURIComponent(RANGE.from)}`);
  });

  it("三个视角接口只带时间范围与分页，不传被服务端固定的维度", async () => {
    const fn = stubFetch();
    await auditApi.loginLogs({ ...RANGE, page: 1, pageSize: 20 });
    expect(lastCall(fn).url.startsWith("/api/v1/audit/login-logs?")).toBe(true);

    await auditApi.highRiskLogs({ ...RANGE, page: 1, pageSize: 20 });
    let query = queryOf(lastCall(fn).url);
    expect(lastCall(fn).url.startsWith("/api/v1/audit/high-risk-logs?")).toBe(true);
    expect(query.has("highRisk")).toBe(false);
    expect(query.has("actionPrefix")).toBe(false);

    await auditApi.deniedLogs({ ...RANGE, page: 1, pageSize: 20 });
    query = queryOf(lastCall(fn).url);
    expect(lastCall(fn).url.startsWith("/api/v1/audit/denied-logs?")).toBe(true);
    expect(query.has("result")).toBe(false);
  });

  it("平台级审计走独立路径，只带 action / result，且不传 tenantId", async () => {
    const fn = stubFetch();
    await auditApi.platformLogs({
      ...RANGE,
      action: "audit.platform.query",
      result: "SUCCEEDED",
      page: 1,
      pageSize: 20,
    });

    const { url, init } = lastCall(fn);
    const query = queryOf(url);
    expect(init.method).toBe("GET");
    expect(url.startsWith("/api/v1/audit/platform/logs?")).toBe(true);
    expect(query.get("action")).toBe("audit.platform.query");
    expect(query.get("result")).toBe("SUCCEEDED");
    expect(query.has("tenantId")).toBe(false);
    expect(query.has("operatorId")).toBe(false);
  });

  it("统计只带时间范围", async () => {
    const fn = stubFetch();
    await auditApi.statistics(RANGE.from, RANGE.to);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe(
      `/api/v1/audit/statistics?from=${encodeURIComponent(RANGE.from)}&to=${encodeURIComponent(
        RANGE.to,
      )}`,
    );
  });
});

describe("auditApi 归档契约", () => {
  it("归档批次列表带分页，不传 tenantId", async () => {
    const fn = stubFetch();
    await auditApi.archiveBatches(1, 20);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/audit/archive-batches?page=1&pageSize=20");
  });

  it("创建归档批次是 POST，请求体含 partitionName / targetUri / confirmed", async () => {
    const fn = stubFetch();
    await auditApi.createArchiveBatch({
      partitionName: "audit_log_2026_03",
      targetUri: "file:///archive/audit/",
      confirmed: true,
    });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/audit/archive-batches");
    expect(JSON.parse(String(init.body))).toEqual({
      partitionName: "audit_log_2026_03",
      targetUri: "file:///archive/audit/",
      confirmed: true,
    });
  });

  it("校验与分离是各自的状态推进端点（不允许跳步）", async () => {
    const fn = stubFetch();
    await auditApi.verifyArchiveBatch(9);
    expect(lastCall(fn).init.method).toBe("POST");
    expect(lastCall(fn).url).toBe("/api/v1/audit/archive-batches/9/verify");

    await auditApi.detachArchiveBatch(9);
    expect(lastCall(fn).url).toBe("/api/v1/audit/archive-batches/9/detach");
  });

  it("清除的 confirmed 走查询参数（不是请求体）", async () => {
    const fn = stubFetch();
    await auditApi.purgeArchiveBatch(9, true);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/audit/archive-batches/9/purge?confirmed=true");
    expect(init.body).toBeUndefined();
  });
});

describe("导出契约（CSV 流式）", () => {
  it("导出是 POST /audit/export，请求体含 confirmed 且不含 tenantId", async () => {
    const fn = stubFetch();
    await exportAuditCsv({ ...RANGE, action: "iam.auth.login.failed", confirmed: true });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/audit/export");
    const body = JSON.parse(String(init.body)) as Record<string, unknown>;
    expect(body.confirmed).toBe(true);
    expect(body.action).toBe("iam.auth.login.failed");
    expect(body.from).toBe(RANGE.from);
    expect(body.to).toBe(RANGE.to);
    expect("tenantId" in body).toBe(false);
  });

  it("导出失败时把结构化错误体还原成 ApiError（校验发生在写响应流之前）", async () => {
    stubFetch(() =>
      fakeResponse(
        428,
        JSON.stringify({
          code: "AUDIT_EXPORT_NOT_CONFIRMED",
          message: "导出审计数据需二次确认",
          traceId: "8f3c1a9b4e2d4f10",
        }),
      ),
    );

    await expect(exportAuditCsv({ ...RANGE, confirmed: false })).rejects.toMatchObject({
      code: "AUDIT_EXPORT_NOT_CONFIRMED",
      status: 428,
      traceId: "8f3c1a9b4e2d4f10",
    });
  });

  it("导出成功时触发浏览器下载", async () => {
    stubFetch(() => fakeResponse(200, "id,action\n1,iam.auth.login\n"));
    const createObjectURL = vi.fn(() => "blob:audit");
    const revokeObjectURL = vi.fn();
    // jsdom 未实现这两个方法，测试内补上后即刻清理
    Object.assign(URL, { createObjectURL, revokeObjectURL });

    try {
      await expect(exportAuditCsv({ ...RANGE, confirmed: true })).resolves.toBeUndefined();
      expect(createObjectURL).toHaveBeenCalledOnce();
      expect(revokeObjectURL).toHaveBeenCalledWith("blob:audit");
    } finally {
      Reflect.deleteProperty(URL, "createObjectURL");
      Reflect.deleteProperty(URL, "revokeObjectURL");
    }
  });
});
