import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 端点路径与参数名的契约测试。
 *
 * ## ⚠️⚠️ 为什么值得单独测「路径 + 参数名」
 *
 * 这些错误**都不在编译期暴露**：
 *
 * | 错误 | 表现 |
 * |---|---|---|
 * | 路径多拼了一层前缀（`/api/v1/api/v1/...`） | **所有接口 404**（M10 踩过） |
 * | 路径写错（少个 s、层级不对） | 404 —— 而 404 的信息量极低 |
 * | 参数名写错（`page` vs `pageNumber`） | 后端用**默认值**，表现为「翻页没反应」 |
 * | 筛选值发了**多值** | 后端判非法并 400 |
 * | `confirmed` 放错位置（body vs query） | 428 —— 而它看起来像「后端要求确认」 |
 *
 * 后端有 `RouteRegistrationTest` 守路由，本文件守**前端发出去的那一半**。
 *
 * ## ⚠️ 打桩方式
 *
 * 只打桩 `api` 对象（**唯一的出网入口**），因此断言的是
 * 「本模块请求了什么」，而不是「HTTP 真的发出去没有」—— 后者是集成测试的事。
 */
const spies = vi.hoisted(() => ({
  get: vi.fn(),
  getEnvelope: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
  patch: vi.fn(),
  delete: vi.fn(),
  upload: vi.fn(),
}));

vi.mock("@/lib/api-client", () => ({ api: spies }));

const { resourceApi } = await import("./api");

/** 取第 n 次调用的路径（默认第 0 次）。 */
function pathOf(spy: typeof spies.get, index = 0): string {
  return String(spy.mock.calls[index]?.[0] ?? "");
}

describe("⚠️ 路径前缀只能有一处（api-client 的 BASE）", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("⚠️⚠️ 17 个端点的路径**全部是裸路径**（不以 /api/v1 开头）", () => {
    // ⚠️ 模块里再拼一次前缀会得到 `/api/v1/api/v1/...` ——
    //    **不在编译期报错**，只表现为「所有接口 404」。
    resourceApi.triggerDiscovery(1);
    resourceApi.listRuns(1);
    resourceApi.runDetail(1);
    resourceApi.serverResources(1);
    resourceApi.listContainers({});
    resourceApi.listApplications({});
    resourceApi.confirmLink(1, 2, 3);
    resourceApi.unlink(1, 3);
    resourceApi.startContainer(1);
    resourceApi.stopContainer(1);
    resourceApi.restartContainer(1);
    resourceApi.removeContainer(1, true);
    resourceApi.rebuildContainer(1, true);
    resourceApi.containerLogs(1, 200);
    resourceApi.containerInspect(1);
    resourceApi.clean(1, true);
    resourceApi.processes(1, 100);

    const allCalls = [
      ...spies.get.mock.calls,
      ...spies.post.mock.calls,
      ...spies.put.mock.calls,
      ...spies.delete.mock.calls,
    ];
    expect(allCalls).toHaveLength(17);
    for (const call of allCalls) {
      expect(String(call[0]).startsWith("/api/v1")).toBe(false);
    }
  });
});

describe("发现端点", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("触发发现：POST /servers/{id}/discovery-runs（**无请求体**）", () => {
    resourceApi.triggerDiscovery(12);
    expect(spies.post).toHaveBeenCalledWith("/servers/12/discovery-runs");
  });

  it("轮次列表：路径 + pageNumber", () => {
    resourceApi.listRuns(12, 2, 50);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/discovery-runs", {
      query: { pageNumber: 2, pageSize: 50 },
    });
  });

  it("轮次详情：GET /discovery-runs/{id}", () => {
    resourceApi.runDetail(991);
    expect(spies.get).toHaveBeenCalledWith("/discovery-runs/991");
  });
});

describe("资源读端点", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("服务器资源：GET /servers/{id}/resources", () => {
    resourceApi.serverResources(12);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/resources");
  });

  it("容器列表：路径是 /resources/containers，分页参数是 pageNumber 而**不是 page**", () => {
    resourceApi.listContainers({ pageNumber: 2, pageSize: 50 });
    expect(pathOf(spies.get)).toBe("/resources/containers");
    const query = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(query.pageNumber).toBe(2);
    expect(query).not.toHaveProperty("page");
  });

  it("⚠️ 容器列表的 state 是**单值**（不是数组）", () => {
    resourceApi.listContainers({ state: "RUNNING" });
    const query = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(query.state).toBe("RUNNING");
    expect(Array.isArray(query.state)).toBe(false);
  });

  it("应用列表：路径是 /resources/applications（**跨服务器**，与容器同形）", () => {
    resourceApi.listApplications({});
    expect(pathOf(spies.get)).toBe("/resources/applications");
  });

  it("⚠️ 只有应用列表带 projectId —— 容器列表**不该**有它", () => {
    resourceApi.listApplications({ projectId: 7 });
    const applicationQuery = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(applicationQuery.projectId).toBe(7);

    vi.clearAllMocks();
    resourceApi.listContainers({ serverId: 1 });
    const containerQuery = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(containerQuery).not.toHaveProperty("projectId");
  });
});

describe("应用关联端点", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("确认关联：PUT + body 带 projectId 与 version", () => {
    resourceApi.confirmLink(5, 7, 3);
    expect(spies.put).toHaveBeenCalledWith("/resource-applications/5/project", {
      body: { projectId: 7, version: 3 },
    });
  });

  it("⚠️ 取消关联：DELETE 的 version 走 **query**（部分客户端与代理会丢弃 DELETE 的 body）", () => {
    resourceApi.unlink(5, 3);
    expect(spies.delete).toHaveBeenCalledWith("/resource-applications/5/project", {
      query: { version: 3 },
    });
  });
});

describe("容器操作端点", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("启动 / 停止 / 重启：POST 到各自的子路径", () => {
    resourceApi.startContainer(101);
    resourceApi.stopContainer(101);
    resourceApi.restartContainer(101);
    expect(pathOf(spies.post, 0)).toBe("/resource-containers/101/start");
    expect(pathOf(spies.post, 1)).toBe("/resource-containers/101/stop");
    expect(pathOf(spies.post, 2)).toBe("/resource-containers/101/restart");
  });

  it("⚠️ 删除：DELETE + confirmed 走 **query**", () => {
    resourceApi.removeContainer(101, true);
    expect(spies.delete).toHaveBeenCalledWith("/resource-containers/101", {
      query: { confirmed: true },
    });
  });

  it("⚠️ 重建：confirmed 走 **query**（不是 body —— 契约原稿写错了）", () => {
    resourceApi.rebuildContainer(101, true);
    expect(spies.post).toHaveBeenCalledWith("/resource-containers/101/rebuild", {
      query: { confirmed: true },
    });
  });

  it("日志：GET + tail", () => {
    resourceApi.containerLogs(101, 200);
    expect(spies.get).toHaveBeenCalledWith("/resource-containers/101/logs", {
      query: { tail: 200 },
    });
  });

  it("详情：GET /inspect（**无参数**）", () => {
    resourceApi.containerInspect(101);
    expect(spies.get).toHaveBeenCalledWith("/resource-containers/101/inspect");
  });
});

describe("服务器级端点", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("⚠️ 清理：confirmed 走 query，且**没有 targets**（后端不接收它）", () => {
    resourceApi.clean(12, true);
    expect(spies.post).toHaveBeenCalledWith("/servers/12/clean", {
      query: { confirmed: true },
    });
    const options = spies.post.mock.calls[0]?.[1] as Record<string, unknown>;
    expect(options).not.toHaveProperty("body");
  });

  it("进程：GET /servers/{id}/processes + limit", () => {
    resourceApi.processes(12, 100);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/processes", {
      query: { limit: 100 },
    });
  });
});
