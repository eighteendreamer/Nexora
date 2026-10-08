import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 端点路径与参数名的契约测试（`09-test-plan.md` §5.1 用例 249–256）。
 *
 * ## ⚠️ 为什么值得单独测「路径 + 参数名」
 *
 * 这两类错误**都不在编译期暴露**：
 *
 * | 错误 | 表现 |
 * |---|---|
 * | 路径写错（少个 s、层级不对） | 404 —— 而 404 的信息量极低 |
 * | 参数名写错（`page` vs `pageNumber`） | 后端用**默认值**，表现为「翻页没反应」 |
 * | 筛选值发了**多值** | 后端判非法并 400 |
 *
 * 后端有 `RouteRegistrationTest` 守路由，本文件守**前端发出去的那一半**。
 *
 * ## ⚠️ 打桩方式
 *
 * 只打桩 `api` 对象（**唯一的出网入口**），因此断言的是
 * 「本模块请求了什么」，而不是「HTTP 真的发出去没有」——
 * 后者是集成测试的事。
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

const { serverApi, toTagIdsParam } = await import("./api");

describe("toTagIdsParam", () => {
  it("空数组 / undefined → undefined（**不发空串**）", () => {
    // 发空串会变成「按空标签筛」，与「不筛」是两回事
    expect(toTagIdsParam([])).toBeUndefined();
    expect(toTagIdsParam(undefined)).toBeUndefined();
  });

  it("多值 → 逗号分隔（契约 §2.1：只有 tagIds 是多值）", () => {
    expect(toTagIdsParam([1, 4, 9])).toBe("1,4,9");
  });
});

describe("服务器端点的路径与参数", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("列表：路径是 /servers，分页参数是 pageNumber 而**不是 page**", () => {
    serverApi.list({ pageNumber: 2, pageSize: 50 });
    expect(spies.get).toHaveBeenCalledWith("/servers", {
      query: expect.objectContaining({ pageNumber: 2, pageSize: 50 }),
    });
    const query = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(query).not.toHaveProperty("page");
  });

  it("列表：environment / onlineStatus 是**单值**（不是数组）", () => {
    serverApi.list({ environment: "PROD", onlineStatus: "ONLINE" });
    const query = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(query.environment).toBe("PROD");
    expect(query.onlineStatus).toBe("ONLINE");
    expect(Array.isArray(query.environment)).toBe(false);
  });

  it("列表：tagIds 是逗号分隔串", () => {
    serverApi.list({ tagIds: [3, 5] });
    const query = spies.get.mock.calls[0]?.[1]?.query as Record<string, unknown>;
    expect(query.tagIds).toBe("3,5");
  });

  it("详情 / 创建 / 更新 / 删除的路径", () => {
    serverApi.detail(12);
    expect(spies.get).toHaveBeenCalledWith("/servers/12");

    serverApi.create({ name: "a", host: "127.0.0.1", sshUser: "deploy" });
    expect(spies.post).toHaveBeenCalledWith(
      "/servers",
      expect.objectContaining({ body: expect.anything() }),
    );

    serverApi.update(12, { version: 1, name: "b" });
    expect(spies.patch).toHaveBeenCalledWith("/servers/12", { body: { version: 1, name: "b" } });

    // ⚠️ DELETE 的 version 走 **query**（部分代理会丢弃 DELETE 的 body）
    serverApi.remove(12, 3, true);
    expect(spies.delete).toHaveBeenCalledWith("/servers/12", {
      query: { version: 3, confirmed: true },
    });
  });

  it("绑定凭据 / 改分组 / 标签替换的路径", () => {
    serverApi.assignCredential(12, 7, 3);
    expect(spies.put).toHaveBeenCalledWith("/servers/12/credential", {
      body: { credentialId: 7, version: 3 },
    });

    serverApi.assignGroup(12, null, 3);
    expect(spies.put).toHaveBeenCalledWith("/servers/12/group", {
      body: { groupId: null, version: 3 },
    });

    serverApi.replaceTags(12, [1, 2]);
    expect(spies.put).toHaveBeenCalledWith("/servers/12/tags", { body: { tagIds: [1, 2] } });

    serverApi.listServerTags(12);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/tags");
  });

  it("观测端点：ports / metrics（时间参数走 query）", () => {
    serverApi.ports(12);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/ports");

    serverApi.metrics(12, "2026-10-03T00:00:00Z", "2026-10-04T00:00:00Z");
    expect(spies.get).toHaveBeenCalledWith("/servers/12/metrics", {
      query: { from: "2026-10-03T00:00:00Z", to: "2026-10-04T00:00:00Z" },
    });
  });

  it("连接类端点：connection-test / restart / host-key / terminal-ticket", () => {
    serverApi.testConnection(12);
    expect(spies.post).toHaveBeenCalledWith("/servers/12/connection-test");

    serverApi.restart(12, true);
    expect(spies.post).toHaveBeenCalledWith("/servers/12/restart", {
      body: { confirmed: true, graceful: true },
    });

    serverApi.confirmHostKey(12, "SHA256:abc", "重装系统");
    expect(spies.post).toHaveBeenCalledWith("/servers/12/host-key/confirm", {
      body: { fingerprint: "SHA256:abc", reason: "重装系统", confirmed: true },
    });

    serverApi.issueTerminalTicket(12);
    expect(spies.post).toHaveBeenCalledWith("/servers/12/terminal-ticket");
  });

  it("命令：默认 confirmed 为 false（**不能默认 true**）", () => {
    serverApi.executeCommand(12, "ls");
    expect(spies.post).toHaveBeenCalledWith("/servers/12/commands", {
      body: {
        command: "ls",
        timeoutSeconds: undefined,
        maxOutputBytes: undefined,
        confirmed: false,
      },
    });
  });

  it("命令历史：分页参数是 pageNumber", () => {
    serverApi.commandHistory(12, 2, 10);
    expect(spies.get).toHaveBeenCalledWith("/servers/12/commands", {
      query: { pageNumber: 2, pageSize: 10 },
    });
  });

  it("文件：list / read / upload", () => {
    serverApi.listFiles(12, "/tmp");
    expect(spies.get).toHaveBeenCalledWith("/servers/12/files", { query: { path: "/tmp" } });

    serverApi.readFile(12, "/tmp/a.log");
    expect(spies.get).toHaveBeenCalledWith("/servers/12/files/content", {
      query: { path: "/tmp/a.log" },
    });

    const file = new File(["hi"], "a.txt", { type: "text/plain" });
    serverApi.uploadFile(12, "/tmp", file);
    expect(spies.upload).toHaveBeenCalledTimes(1);
    const [path, form] = spies.upload.mock.calls[0] as [string, FormData];
    expect(path).toBe("/servers/12/files/upload");
    // ⚠️ multipart 的 path 与 file 都在 FormData 里
    expect(form.get("path")).toBe("/tmp");
    expect(form.get("file")).toBe(file);
  });
});

describe("凭据 / 分组 / 标签端点的路径与参数", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("凭据：列表 / 创建 / 轮换 / 退役（**没有按 id 读的端点**）", () => {
    serverApi.listCredentials();
    expect(spies.get).toHaveBeenCalledWith("/server-credentials");

    serverApi.createCredential({ name: "k", type: "PASSWORD", plaintext: "pw" });
    expect(spies.post).toHaveBeenCalledWith("/server-credentials", {
      body: { name: "k", type: "PASSWORD", plaintext: "pw" },
    });

    serverApi.rotateCredential(7, { version: 1, plaintext: "new" });
    expect(spies.post).toHaveBeenCalledWith("/server-credentials/7/rotate", {
      body: { version: 1, plaintext: "new" },
    });

    // ⚠️ 退役的 version 走 query（与删除同类）
    serverApi.retireCredential(7, 2);
    expect(spies.post).toHaveBeenCalledWith("/server-credentials/7/retire", {
      query: { version: 2, confirmed: true },
    });
  });

  it("分组：路径用连字符（/server-groups），删除带 version + confirmed", () => {
    serverApi.listGroups();
    expect(spies.get).toHaveBeenCalledWith("/server-groups");

    serverApi.createGroup({ name: "g" });
    expect(spies.post).toHaveBeenCalledWith("/server-groups", { body: { name: "g" } });

    serverApi.updateGroup(3, { version: 1, name: "g2" });
    expect(spies.patch).toHaveBeenCalledWith("/server-groups/3", {
      body: { version: 1, name: "g2" },
    });

    serverApi.removeGroup(3, 2);
    expect(spies.delete).toHaveBeenCalledWith("/server-groups/3", {
      query: { version: 2, confirmed: true },
    });
  });

  it("⚠️ 标签**没有 version**（库层没有该列）—— 与分组刻意不同", () => {
    serverApi.listTags();
    expect(spies.get).toHaveBeenCalledWith("/server-tags");

    serverApi.createTag({ name: "t", color: "#FF0000" });
    expect(spies.post).toHaveBeenCalledWith("/server-tags", {
      body: { name: "t", color: "#FF0000" },
    });

    serverApi.updateTag(5, { name: "t2" });
    const patchBody = spies.patch.mock.calls[0]?.[1]?.body as Record<string, unknown>;
    expect(spies.patch).toHaveBeenCalledWith("/server-tags/5", { body: { name: "t2" } });
    expect(patchBody).not.toHaveProperty("version");

    serverApi.removeTag(5);
    const deleteOptions = spies.delete.mock.calls[0]?.[1] as { query: Record<string, unknown> };
    expect(spies.delete).toHaveBeenCalledWith("/server-tags/5", { query: { confirmed: true } });
    expect(deleteOptions.query).not.toHaveProperty("version");
  });
});

describe("路径前缀只加一次", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("⚠️ 所有路径都**不带** /api/v1（由 api-client 统一加）", () => {
    serverApi.list();
    serverApi.detail(1);
    serverApi.listCredentials();
    serverApi.listGroups();
    serverApi.listTags();

    const paths = [...spies.get.mock.calls.map((call) => call[0] as string)];
    for (const path of paths) {
      // 带前缀会变成 /api/v1/api/v1/... —— 而它**不在编译期报错**，
      // 只表现为「所有接口 404」
      expect(path.startsWith("/api/v1")).toBe(false);
      expect(path.startsWith("/")).toBe(true);
    }
  });
});
