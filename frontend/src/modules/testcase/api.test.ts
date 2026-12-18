import { afterEach, describe, expect, it, vi } from "vitest";

import { testCaseApi } from "@/modules/testcase/api";

/**
 * 契约层测试：只验证「降级记录能不能从响应里被读出来」，不测视觉、不测后端行为。
 *
 * ## 为什么需要这个文件
 *
 * 第 94 / 99 轮把 `degradations` 从适配器一路接到了 **M09 的 9 个读端点**
 * （`04-api-contract.md` §1.7.4 的逐行表）。但前端 `api.ts` 一直用 `api.get`，
 * 而 `api.get` **只返回 `data`**，`degradations` 在这一层就被丢掉了 ——
 * 后端修好了，用户依然看到「优先级变成 P1 原始编码」而不知道为什么。
 *
 * 本文件把「哪几个端点带降级」钉死，两个方向都断言：
 *
 * | # | 守什么 | 为什么需要它 |
 * |---|---|---|
 * | 1 | 控制器**真的传了** `degradations()` 的端点必须用 `api.getEnvelope` | 用 `api.get` 会让降级提示永远为空，而且**不会报错** |
 * | 2 | 控制器**没传**的端点（套件树）必须继续用 `api.get` | 「顺手统一成 getEnvelope」会让调用方多一层 `.data`，且暗示这里会有降级 —— 同样是缺陷 |
 *
 * 判据来自后端源码，不是文档：`TestCaseController` / `TestCaseHistoryController` /
 * `TestProjectController` 里 `Result.success(..., xxx.degradations())` 的实际位置。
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

function envelope(data: unknown = null, extra: Record<string, unknown> = {}): Response {
  return fakeResponse(
    200,
    JSON.stringify({
      code: "SUCCESS",
      message: "success",
      data,
      traceId: "t-testcase",
      ...extra,
    }),
  );
}

function pageEnvelope(extra: Record<string, unknown> = {}): Response {
  return envelope({ records: [], page: 1, pageSize: 20, total: 0 }, extra);
}

/** 一条降级记录，形状与后端 `Degradation` 一致。 */
const TASK_TITLE_DEGRADED = {
  dependency: "task",
  impact: "TASK_READ_FAILED",
  hint: "任务模块当前不可用，关联任务标题暂时无法显示",
};

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("带 degradations 的读端点必须能读到它", () => {
  it("池视图列表", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listPoolTestCases({});

    expect(result.degradations).toEqual([TASK_TITLE_DEGRADED]);
    expect(result.data.total).toBe(0);
  });

  it("项目内列表", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listProjectTestCases(7, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("测试项目内列表", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listTestProjectTestCases(9, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("用例详情", async () => {
    stubFetch(() =>
      envelope(
        { id: 3, title: "登录失败", allowedActions: [] },
        { degradations: [TASK_TITLE_DEGRADED] },
      ),
    );

    const result = await testCaseApi.getTestCase(3);

    expect(result.data.id).toBe(3);
    expect(result.degradations).toEqual([TASK_TITLE_DEGRADED]);
  });

  it("版本列表", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listTestCaseVersions(3, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("版本详情", async () => {
    stubFetch(() =>
      envelope({ versionNo: 2, title: "登录失败" }, { degradations: [TASK_TITLE_DEGRADED] }),
    );

    const result = await testCaseApi.getTestCaseVersion(3, 2);

    expect(result.degradations).toHaveLength(1);
  });

  it("变更记录", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listTestCaseChangeLogs(3, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("测试项目列表", async () => {
    stubFetch(() => pageEnvelope({ degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.listTestProjects(7, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("测试项目详情", async () => {
    stubFetch(() => envelope({ id: 9, name: "回归" }, { degradations: [TASK_TITLE_DEGRADED] }));

    const result = await testCaseApi.getTestProject(9);

    expect(result.degradations).toHaveLength(1);
  });
});

describe("不带 degradations 的读端点保持 api.get", () => {
  it("套件树只返回树本身（控制器未传 degradations）", async () => {
    stubFetch(() =>
      envelope(
        { testProjectId: 9, items: [], totalSuites: 0, ungroupedCount: 0 },
        { degradations: [TASK_TITLE_DEGRADED] },
      ),
    );

    const result = await testCaseApi.getSuiteTree(9);

    // 用 api.get 时拿到的是 data 本身：没有 degradations 这一层
    expect("degradations" in (result as object)).toBe(false);
    expect(result.totalSuites).toBe(0);
  });
});

describe("附件确认端点契约", () => {
  it("confirmTestCaseAttachment 发送 PATCH /test-cases/{id}/attachments/{attachmentId}", async () => {
    const fetchMock = stubFetch(() => envelope(null));

    await testCaseApi.confirmTestCaseAttachment(42, 7, { storageKey: "t1/2026/demo.png" });

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/v1/test-cases/42/attachments/7");
    expect(init?.method).toBe("PATCH");
    expect(JSON.parse(String(init?.body))).toEqual({ storageKey: "t1/2026/demo.png" });
  });
});

describe("测试项目报告契约", () => {
  it("保留后端返回的全量 runs", async () => {
    stubFetch(() =>
      envelope({
        testProjectId: 20,
        runCount: 1,
        totalCount: 0,
        passedCount: 0,
        failedCount: 0,
        blockedCount: 0,
        skippedCount: 0,
        pendingCount: 0,
        passRate: 0,
        latestRun: null,
        runs: [{ id: 51 }],
      }),
    );
    const result = await testCaseApi.getTestProjectReport(20);
    expect(result.runs).toHaveLength(1);
    expect(result.runs[0]?.id).toBe(51);
  });
});
