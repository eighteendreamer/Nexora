import { afterEach, describe, expect, it, vi } from "vitest";

import { TENANT_HEADER, writeStoredTenant } from "@/lib/tenant";
import { taskApi } from "@/modules/task/api";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求头 / 查询参数 / 请求体」是否与
 * 后端对齐，不测视觉，也不测后端行为。
 *
 * ## 本文件守住的四件事
 *
 * | # | 守什么 | 为什么需要它 |
 * |---|---|---|
 * | 1 | **全部请求走共享 `api-client`，因而都带 `X-Tenant-Id`** | O-24 的回归守门：M07 曾为读 `degradations` 自建原生 `fetch`，绕过客户端后整块读接口 400。M08 的 `api.ts` 文件头明确「不得出现任何原生 `fetch`」——若有人再写第二条路径，第 1 条用例会失败 |
 * | 2 | `degradations` 只在**控制器真的传了它**的端点上被读取 | `GET /tasks`、看板、树用 `getEnvelope`；列表 / 详情 / 缺陷列表用 `get`。这一条把「哪几个端点带降级」钉死，避免有人「顺手统一成 getEnvelope」而让降级提示永远为空 |
 * | 3 | `status` / `taskType` 是**单值** | 后端 `TaskWebSupport.statusesOf` 只接受一个值，传逗号分隔的多值会 400。M07 的写法是多值——**照抄 M07 会直接坏掉**，因此必须有断言 |
 * | 4 | 高危动作的 `confirmed` 在**请求体**里，且只在高危动作上 | 漏传返回 428；多传会在不该有的动作上暗示「这是高危」，两者都是缺陷 |
 *
 * ## 另外两类容易写错、必须钉死的形状
 *
 * - **路径参数名**（`taskId` / `commentId` / `attachmentId` / `workLogId`）必须与
 *   后端 `@PathVariable` 的语义位置一致——拼错段顺序不会报错，只会打到别的端点；
 * - **请求体的键**：`values` 用 `fieldCode`（字符串）而不是数字标识（与 M07 不同），
 *   `changeLogs` **不发** `changeType`（后端非空即 400）。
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

/** 解析请求体（无请求体时返回 `null`）。 */
function bodyOf(init: RequestInit): Record<string, unknown> | null {
  if (typeof init.body !== "string" || init.body === "") {
    return null;
  }
  return JSON.parse(init.body) as Record<string, unknown>;
}

/** 一个最小可用的成功信封（数据任意）。 */
function envelope(data: unknown = null, extra: Record<string, unknown> = {}): Response {
  return fakeResponse(
    200,
    JSON.stringify({
      code: "SUCCESS",
      message: "success",
      data,
      traceId: "t-task",
      ...extra,
    }),
  );
}

/** 分页信封（`PageResult`，**不是**契约写的 `PageSlice`）。 */
function pageEnvelope(extra: Record<string, unknown> = {}): Response {
  return envelope({ records: [], page: 1, pageSize: 20, total: 0 }, extra);
}

afterEach(() => {
  vi.unstubAllGlobals();
  // 租户存在 sessionStorage，用例之间必须清掉，否则互相污染
  sessionStorage.clear();
});

describe("taskApi 统一走共享客户端", () => {
  it("任务池列表走共享客户端，不带租户头，分页参数名是 pageNumber（O-24 / O-23 / O-1）", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.list({ page: 2, pageSize: 50 });

    const { url, init } = lastCall(fn);
    expect(url.startsWith("/api/v1/tasks?")).toBe(true);
    expect(queryOf(url).get("pageNumber")).toBe("2");
    expect(queryOf(url).get("pageSize")).toBe("50");
    // O-24 的回归点是「这条路径走共享客户端」，用共享客户端固有的 Accept 头判定；
    // O-1 之后租户头不再由前端提供
    expect(headersOf(init).Accept).toBe("application/json");
    expect(TENANT_HEADER in headersOf(init)).toBe(false);
    expect(init.method).toBe("GET");
  });

  it("本地记住租户也不影响请求头（O-1）", async () => {
    writeStoredTenant("t-42");
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.list({ page: 1, pageSize: 20 });

    expect(TENANT_HEADER in headersOf(lastCall(fn).init)).toBe(false);
  });
});

describe("taskApi 的 degradations 只在控制器真的传了它的端点上读", () => {
  it("任务池列表能拿到响应体里的 degradations", async () => {
    stubFetch(() =>
      pageEnvelope({
        degradations: [{ dependency: "project", impact: "VISIBLE_SCOPE_TRUNCATED", hint: null }],
      }),
    );

    const result = await taskApi.list({ page: 1, pageSize: 20 });

    expect(result.degradations).toEqual([
      { dependency: "project", impact: "VISIBLE_SCOPE_TRUNCATED", hint: null },
    ]);
    expect(result.data.total).toBe(0);
  });

  it("看板能拿到 degradations（M06 不可用时 cycle 为 null）", async () => {
    stubFetch(() =>
      envelope(
        { items: [], total: 0, pageNumber: 1, pageSize: 100, cycle: null },
        { degradations: [{ dependency: "project", impact: "DEPENDENCY_UNAVAILABLE", hint: null }] },
      ),
    );

    const result = await taskApi.board(7, {});

    expect(result.data.cycle).toBeNull();
    expect(result.degradations).toHaveLength(1);
  });

  it("任务树能拿到 degradations（节点过多时降级为只返回顶层）", async () => {
    stubFetch(() =>
      envelope(
        { items: [], total: 0 },
        { degradations: [{ dependency: "project", impact: "DEPENDENCY_UNAVAILABLE", hint: null }] },
      ),
    );

    const result = await taskApi.projectTree(7, {});

    expect(result.degradations).toHaveLength(1);
  });

  it("无降级时归一为空数组", async () => {
    stubFetch(() => pageEnvelope());

    const result = await taskApi.list({ page: 1, pageSize: 20 });

    expect(result.degradations).toEqual([]);
  });
});

describe("taskApi 的单值筛选（照抄 M07 的多值写法会 400）", () => {
  it("status / taskType 原样发单值，不拼逗号", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.list({ status: "IN_PROGRESS", taskType: "BUG", page: 1, pageSize: 20 });

    const query = queryOf(lastCall(fn).url);
    expect(query.get("status")).toBe("IN_PROGRESS");
    expect(query.get("taskType")).toBe("BUG");
    expect(query.get("status")).not.toContain(",");
  });

  it("空串筛选不发出参数（api-client 丢弃空值）", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.list({ status: "", taskType: "", dueBefore: "", page: 1, pageSize: 20 });

    const query = queryOf(lastCall(fn).url);
    expect(query.has("status")).toBe(false);
    expect(query.has("taskType")).toBe(false);
    expect(query.has("dueBefore")).toBe(false);
  });

  it("任务池把「我负责的 / 我提的」翻译成两个员工标识参数", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.list({
      assigneeEmployeeId: 88,
      reporterEmployeeId: 99,
      page: 1,
      pageSize: 20,
    });

    const query = queryOf(lastCall(fn).url);
    expect(query.get("assigneeEmployeeId")).toBe("88");
    expect(query.get("reporterEmployeeId")).toBe("99");
  });
});

describe("taskApi 的详情也读 degradations（契约 §3.3，第 94 轮后端已补）", () => {
  it("详情能拿到响应体里的 degradations", async () => {
    stubFetch(() =>
      envelope(
        { id: 5 },
        {
          degradations: [{ dependency: "project", impact: "PROJECT_READ_FAILED", hint: null }],
        },
      ),
    );

    const result = await taskApi.detail(5);

    expect(result.data.id).toBe(5);
    expect(result.degradations).toEqual([
      { dependency: "project", impact: "PROJECT_READ_FAILED", hint: null },
    ]);
  });
});

describe("taskApi 的详情与写入", () => {
  it("详情是 GET /tasks/{taskId}，不带查询参数", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.detail(5);

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5");
    expect(init.method).toBe("GET");
  });

  it("更新是 PATCH，请求体带 version（乐观锁），且**没有** clearXxx 标志", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.update(5, { title: "新标题", version: 3 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5");
    expect(init.method).toBe("PATCH");
    const body = bodyOf(init);
    expect(body).toEqual({ title: "新标题", version: 3 });
    expect(Object.keys(body ?? {}).some((key) => key.startsWith("clear"))).toBe(false);
  });

  it("创建是 POST /tasks，请求体必须带 projectId", async () => {
    const fn = stubFetch(() => envelope({ id: 9 }));

    await taskApi.create({ projectId: 7, title: "新任务" });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks");
    expect(init.method).toBe("POST");
    expect(bodyOf(init)).toEqual({ projectId: 7, title: "新任务" });
  });
});

describe("taskApi 的项目内端点", () => {
  it("概览按项目查询，不传分页或租户参数", async () => {
    const data = { total: 0, completed: 0, completionRate: 0, overdue: 0, assignees: [] };
    const fn = stubFetch(() => envelope(data));
    expect(await taskApi.projectOverview(7)).toEqual(data);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/tasks/overview");
    expect(lastCall(fn).init.method).toBe("GET");
  });

  it("项目内任务列表是 GET /projects/{id}/tasks（项目由路径决定）", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.projectTasks(7, { status: "TODO", page: 1, pageSize: 20 });

    const { url, init } = lastCall(fn);
    expect(url.startsWith("/api/v1/projects/7/tasks?")).toBe(true);
    expect(queryOf(url).get("status")).toBe("TODO");
    expect(init.method).toBe("GET");
  });

  it("缺陷列表是 GET /projects/{id}/issues（**不是** /tasks?type=...）", async () => {
    const fn = stubFetch(() => pageEnvelope());

    await taskApi.projectIssues(7, { taskType: "BUG", page: 1, pageSize: 20 });

    const { url } = lastCall(fn);
    expect(url.startsWith("/api/v1/projects/7/issues?")).toBe(true);
    expect(queryOf(url).get("taskType")).toBe("BUG");
  });

  it("看板是 GET /projects/{id}/tasks/board，pageSize 由调用方给（页面传 100）", async () => {
    const fn = stubFetch(() =>
      envelope({ items: [], total: 0, pageNumber: 1, pageSize: 100, cycle: null }),
    );

    await taskApi.board(7, { cycleId: 3, assigneeEmployeeId: 88, page: 1, pageSize: 100 });

    const { url } = lastCall(fn);
    expect(url.startsWith("/api/v1/projects/7/tasks/board?")).toBe(true);
    const query = queryOf(url);
    expect(query.get("cycleId")).toBe("3");
    expect(query.get("assigneeEmployeeId")).toBe("88");
    expect(query.get("pageSize")).toBe("100");
  });

  it("任务树是 GET /projects/{id}/tasks/tree，带 rootTaskId / maxDepth，且**没有分页参数**", async () => {
    const fn = stubFetch(() => envelope({ items: [], total: 0 }));

    await taskApi.projectTree(7, { rootTaskId: 12, maxDepth: 2 });

    const { url } = lastCall(fn);
    expect(url.startsWith("/api/v1/projects/7/tasks/tree?")).toBe(true);
    const query = queryOf(url);
    expect(query.get("rootTaskId")).toBe("12");
    expect(query.get("maxDepth")).toBe("2");
    // 树不能分页（分页会切断父子关系）
    expect(query.has("pageNumber")).toBe(false);
    expect(query.has("pageSize")).toBe(false);
  });
});

describe("taskApi 的高危动作：confirmed 走请求体", () => {
  it("变更类型是 POST /tasks/{id}/type，带 taskType 与 confirmed", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.changeType(5, { taskType: "BUG", version: 2, confirmed: true });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/type");
    expect(init.method).toBe("POST");
    expect(bodyOf(init)).toEqual({ taskType: "BUG", version: 2, confirmed: true });
  });

  it("移动是 PUT /tasks/{id}/parent，带可空 parentId 与 confirmed", async () => {
    const fn = stubFetch(() =>
      envelope({ taskId: 5, parentId: null, path: null, depth: 0, affectedCount: 0 }),
    );

    await taskApi.move(5, { parentId: null, version: 2, confirmed: true });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/parent");
    expect(init.method).toBe("PUT");
    expect(bodyOf(init)).toEqual({ parentId: null, version: 2, confirmed: true });
  });

  it("取消是 POST /tasks/{id}/cancel，理由必填且带 confirmed", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.cancel(5, { reason: "需求取消", version: 2, confirmed: true });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/cancel");
    expect(bodyOf(init)).toEqual({ reason: "需求取消", version: 2, confirmed: true });
  });

  it("删除附件是 DELETE，且 confirmed 在**请求体**里（与 M06 走查询参数不同）", async () => {
    const fn = stubFetch(() => fakeResponse(204));

    await taskApi.deleteAttachment(5, 31, { confirmed: true });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/attachments/31");
    expect(init.method).toBe("DELETE");
    expect(bodyOf(init)).toEqual({ confirmed: true });
  });

  it("删除工时是 DELETE，confirmed 同样在请求体里", async () => {
    const fn = stubFetch(() => fakeResponse(204));

    await taskApi.deleteWorkLog(5, 44, { confirmed: true });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/work-logs/44");
    expect(init.method).toBe("DELETE");
    expect(bodyOf(init)).toEqual({ confirmed: true });
  });

  it("重新打开**不是**高危动作：只发 reason 与 version，不发 confirmed", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.reopen(5, { reason: "问题复现", version: 4 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/reopen");
    expect(bodyOf(init)).toEqual({ reason: "问题复现", version: 4 });
  });

  it("打回**不是**高危动作：只发 reason 与 version", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.requestChanges(5, { reason: "验收不通过", version: 4 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/request-changes");
    expect(bodyOf(init)).toEqual({ reason: "验收不通过", version: 4 });
  });

  it("分配负责人是 PUT /tasks/{id}/assignee，可传 null 表示取消负责人", async () => {
    const fn = stubFetch(() => envelope({ id: 5 }));

    await taskApi.assign(5, { assigneeEmployeeId: null, version: 4 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/assignee");
    expect(init.method).toBe("PUT");
    expect(bodyOf(init)).toEqual({ assigneeEmployeeId: null, version: 4 });
  });
});

describe("taskApi 的四个简单流转路径", () => {
  const cases: Array<[string, () => Promise<unknown>, string]> = [
    ["start", () => taskApi.start(5, { version: 1 }), "/api/v1/tasks/5/start"],
    [
      "submit-review",
      () => taskApi.submitReview(5, { version: 1 }),
      "/api/v1/tasks/5/submit-review",
    ],
    ["complete", () => taskApi.complete(5, { version: 1 }), "/api/v1/tasks/5/complete"],
    ["verify", () => taskApi.verify(5, { version: 1 }), "/api/v1/tasks/5/verify"],
  ];

  for (const [name, call, expected] of cases) {
    it(`${name} 打到 ${expected}，请求体只有 version`, async () => {
      const fn = stubFetch(() => envelope({ id: 5 }));

      await call();

      const { url, init } = lastCall(fn);
      expect(url).toBe(expected);
      expect(init.method).toBe("POST");
      expect(bodyOf(init)).toEqual({ version: 1 });
    });
  }
});

describe("taskApi 的子资源端点", () => {
  it("评论列表是 {items,total} 结构（**不是分页结构**），带 pageNumber", async () => {
    const fn = stubFetch(() => envelope({ items: [], total: 0 }));

    const result = await taskApi.comments(5, { page: 1, pageSize: 20 });

    const { url } = lastCall(fn);
    expect(url.startsWith("/api/v1/tasks/5/comments?")).toBe(true);
    expect(queryOf(url).get("pageNumber")).toBe("1");
    expect(result).toEqual({ items: [], total: 0 });
  });

  it("添加评论是 POST /tasks/{id}/comments，parentCommentId 可空", async () => {
    const fn = stubFetch(() => envelope({ id: 71 }));

    await taskApi.addComment(5, { content: "已复现", parentCommentId: 70 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/comments");
    expect(init.method).toBe("POST");
    expect(bodyOf(init)).toEqual({ content: "已复现", parentCommentId: 70 });
  });

  it("删除评论是 DELETE /tasks/{id}/comments/{commentId}，无请求体", async () => {
    const fn = stubFetch(() => fakeResponse(204));

    await taskApi.deleteComment(5, 71);

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/tasks/5/comments/71");
    expect(init.method).toBe("DELETE");
    expect(init.body).toBeUndefined();
  });

  it("附件列表返回**数组**（不是分页），登记时 storageKey 在请求体里", async () => {
    const listFn = stubFetch(() => envelope([]));
    const list = await taskApi.attachments(5);
    expect(lastCall(listFn).url).toBe("/api/v1/tasks/5/attachments");
    expect(list).toEqual([]);

    const postFn = stubFetch(() => envelope({ id: 31 }));
    await taskApi.registerAttachment(5, {
      fileName: "log.txt",
      fileSize: 1024,
      storageKey: "task/5/abc",
      uploadStatus: "PENDING",
    });

    const { url, init } = lastCall(postFn);
    expect(url).toBe("/api/v1/tasks/5/attachments");
    expect(init.method).toBe("POST");
    expect(bodyOf(init)).toEqual({
      fileName: "log.txt",
      fileSize: 1024,
      storageKey: "task/5/abc",
      uploadStatus: "PENDING",
    });
  });

  it("关联需求与标签各有 GET 与 PUT，PUT 是整体替换（带 version）", async () => {
    const getReq = stubFetch(() => envelope({ items: [], total: 0 }));
    await taskApi.requirements(5);
    expect(lastCall(getReq).url).toBe("/api/v1/tasks/5/requirements");
    expect(lastCall(getReq).init.method).toBe("GET");

    const putReq = stubFetch(() =>
      envelope({ taskId: 5, version: 6, ids: [], added: [], removed: [] }),
    );
    await taskApi.replaceRequirements(5, { requirementIds: [11, 12], version: 5 });
    expect(lastCall(putReq).url).toBe("/api/v1/tasks/5/requirements");
    expect(lastCall(putReq).init.method).toBe("PUT");
    expect(bodyOf(lastCall(putReq).init)).toEqual({ requirementIds: [11, 12], version: 5 });

    const labelGet = stubFetch(() => envelope({ items: [], total: 0 }));
    await taskApi.labels(5);
    expect(lastCall(labelGet).url).toBe("/api/v1/tasks/5/labels");

    const labelPut = stubFetch(() =>
      envelope({ taskId: 5, version: 6, ids: [], added: [], removed: [] }),
    );
    await taskApi.replaceLabels(5, { labelIds: [3], version: 5 });
    expect(lastCall(labelPut).url).toBe("/api/v1/tasks/5/labels");
    expect(lastCall(labelPut).init.method).toBe("PUT");
    expect(bodyOf(lastCall(labelPut).init)).toEqual({ labelIds: [3], version: 5 });
  });

  it("工时列表 / 登记 / 修改分别打到 GET、POST、PATCH", async () => {
    const listFn = stubFetch(() => envelope({ items: [], total: 0, totalHours: null }));
    const result = await taskApi.workLogs(5, { page: 1, pageSize: 20 });
    expect(lastCall(listFn).url.startsWith("/api/v1/tasks/5/work-logs?")).toBe(true);
    expect(result.totalHours).toBeNull();

    const addFn = stubFetch(() => envelope({ id: 44 }));
    await taskApi.addWorkLog(5, { employeeId: 88, workDate: "2026-09-01", hours: 2.5 });
    expect(lastCall(addFn).url).toBe("/api/v1/tasks/5/work-logs");
    expect(lastCall(addFn).init.method).toBe("POST");
    expect(bodyOf(lastCall(addFn).init)).toEqual({
      employeeId: 88,
      workDate: "2026-09-01",
      hours: 2.5,
    });

    const patchFn = stubFetch(() => envelope({ id: 44 }));
    await taskApi.updateWorkLog(5, 44, { workDate: "2026-09-02", hours: 3, version: 1 });
    expect(lastCall(patchFn).url).toBe("/api/v1/tasks/5/work-logs/44");
    expect(lastCall(patchFn).init.method).toBe("PATCH");
  });

  it("变更记录**不发 changeType**（后端参数存在但非空即 400）", async () => {
    const fn = stubFetch(() => envelope({ records: [], page: 1, pageSize: 20, total: 0 }));

    const result = await taskApi.changeLogs(5, { page: 1, pageSize: 20 });

    const query = queryOf(lastCall(fn).url);
    expect(query.has("changeType")).toBe(false);
    expect(query.get("pageNumber")).toBe("1");
    // 响应是 PageResult（第 4 处分页结构不一致）
    expect(result).toEqual({ records: [], page: 1, pageSize: 20, total: 0 });
  });

  it("自定义字段的 PUT 用 fieldCode 作键（与 M07 的数字标识不同）", async () => {
    const getFn = stubFetch(() => envelope({ items: [], total: 0 }));
    await taskApi.customFields(5);
    expect(lastCall(getFn).url).toBe("/api/v1/tasks/5/custom-fields");
    expect(lastCall(getFn).init.method).toBe("GET");

    const putFn = stubFetch(() => envelope({ items: [], total: 0 }));
    await taskApi.replaceCustomFieldValues(5, {
      values: { severity: "high", env: "prod" },
      version: 7,
    });

    expect(lastCall(putFn).url).toBe("/api/v1/tasks/5/custom-fields");
    expect(lastCall(putFn).init.method).toBe("PUT");
    expect(bodyOf(lastCall(putFn).init)).toEqual({
      values: { severity: "high", env: "prod" },
      version: 7,
    });
  });
});
