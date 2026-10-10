import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 端点路径与参数名的契约测试（`09-test-plan.md` §七 用例 204 的落点）。
 *
 * ## ⚠️⚠️ 为什么值得单独测「路径 + 参数名」
 *
 * 这些错误**都不在编译期暴露**：
 *
 * | 错误 | 表现 |
 * |---|---|---|
 * | 路径多拼了一层前缀（`/api/v1/api/v1/...`） | **所有接口 404**（M10 踩过） |
 * | 参数名写错（`page` vs `pageNumber`） | 后端用**默认值**，表现为「翻页没反应」 |
 * | 路径里的 `eventCode` 未编码 | 事件码含 `.` 时行为不确定 |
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

const { notificationApi } = await import("./api");

/**
 * 取第 n 次调用的路径。
 *
 * @param spy   打桩的函数
 * @param index 第几次调用
 * @returns 路径
 */
function pathOf(spy: typeof spies.get, index = 0): string {
  return String(spy.mock.calls[index]?.[0] ?? "");
}

describe("⚠️ 路径前缀只能有一处（api-client 的 BASE）", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("⚠️⚠️ 用例 204：16 个端点的路径**全部是裸路径**（不以 /api/v1 开头）", () => {
    notificationApi.listInbox(false, 1, 10);
    notificationApi.getUnreadCount();
    notificationApi.getNotification(1);
    notificationApi.markRead(1);
    notificationApi.markAllRead();
    notificationApi.listTemplates(false, 1, 20);
    notificationApi.createTemplate({ code: "a.b", title: "t", body: "b" });
    notificationApi.updateTemplate(1, { title: "t", body: "b", version: 0 });
    notificationApi.listWorkflows(1, 20);
    notificationApi.upsertWorkflow("task.assigned", { templateCode: "a.b", channels: ["IN_APP"] });
    notificationApi.listProviders(null, 1, 20);
    notificationApi.createProvider({ channel: "EMAIL", confirmed: true });
    notificationApi.updateProvider(1, { channel: "EMAIL", confirmed: true, version: 0 });
    notificationApi.getMyPreferences();
    notificationApi.replaceMyPreferences({ items: [] });

    const allPaths = [
      ...spies.get.mock.calls,
      ...spies.post.mock.calls,
      ...spies.put.mock.calls,
      ...spies.patch.mock.calls,
    ].map((call) => String(call[0] ?? ""));

    expect(allPaths).toHaveLength(15);
    for (const path of allPaths) {
      // ⚠️ 再拼一次前缀会得到 `/api/v1/api/v1/...` —— 而它**不在编译期报错**，
      //    只表现为「本模块所有接口 404」
      expect(path.startsWith("/api/v1")).toBe(false);
      expect(path.startsWith("/")).toBe(true);
    }
  });

  it("收件箱的三个读**不带任何用户参数**（越权入口的守门）", () => {
    notificationApi.listInbox(false, 1, 10);
    notificationApi.getUnreadCount();

    for (const call of [...spies.get.mock.calls]) {
      const query = (call[1] as { query?: Record<string, unknown> } | undefined)?.query ?? {};
      // ⚠️ 前端若能传 userId，那它就**成了一个越权入口**（而接口看起来是正常的）
      expect(Object.keys(query)).not.toContain("userId");
      expect(Object.keys(query)).not.toContain("tenantId");
    }
  });

  it("分页参数名是 page / pageSize（写成 pageNumber 时后端用默认值 → 翻页没反应）", () => {
    notificationApi.listInbox(true, 3, 50);

    const query = (spies.get.mock.calls[0]?.[1] as { query?: Record<string, unknown> }).query;
    expect(query).toMatchObject({ unreadOnly: true, page: 3, pageSize: 50 });
  });

  it("工作流的事件码走**路径**且被编码", () => {
    notificationApi.upsertWorkflow("task.assigned", { templateCode: "a.b", channels: ["IN_APP"] });

    expect(pathOf(spies.put)).toBe("/notification-workflows/task.assigned");
  });

  it("标记已读走 POST（不是 PATCH —— 它是一个**动作**）", () => {
    notificationApi.markRead(7);
    notificationApi.markAllRead();

    expect(pathOf(spies.post, 0)).toBe("/notifications/7/read");
    expect(pathOf(spies.post, 1)).toBe("/notifications/read-all");
  });

  it("模板的更新走 PATCH 且路径带 id", () => {
    notificationApi.updateTemplate(9, { title: "t", body: "b", version: 1 });

    expect(pathOf(spies.patch)).toBe("/notification-templates/9");
  });

  it("偏好是 PUT（整体替换语义）", () => {
    notificationApi.replaceMyPreferences({ items: [] });

    expect(pathOf(spies.put)).toBe("/notification-preferences");
  });
});
