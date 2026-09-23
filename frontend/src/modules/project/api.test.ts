import { afterEach, describe, expect, it, vi } from "vitest";

import { projectApi } from "@/modules/project/api";
import {
  PROJECT_PERMISSIONS,
  PROJECT_ROLE_LEVELS,
  roleAtLeast,
  roleAtLeastOrGovernor,
} from "@/modules/project/permissions";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求体 / 查询参数」是否与后端
 * 9 个 Controller 对齐。不测视觉，也不测后端行为。
 *
 * 重点覆盖五件事：
 *
 * 1. **所有调用都不传 `tenantId`**（契约 §1.2）：租户一律取自服务端上下文。
 *    一旦能自由指定租户，等于任何持有 `project:view` 的用户都能读到别的租户的项目，
 *    而这类越权**不会报错**，只会静默串数据；
 * 2. **`GET /projects` 不传 `leadEmployeeId` 与 `labelCode`**：前者被后端显式抛 400
 *    （查询模型未暴露该维度），后者后端不接受。界面上也没有这两个筛选项——
 *    测出来才不会让后来者以为「漏做了」；
 * 3. **`PATCH /projects/{id}` 不带 `code`**：编码不可修改，后端收到非空 `code`
 *    直接返回 `PROJECT_CODE_INVALID`；
 * 4. **两个高危操作各自带确认位**：`archive` 的 `confirmed` 走请求体、
 *    `removeMember` 的 `confirmed` 走查询参数（后端的两个不同写法，前端必须跟住）；
 * 5. **`/projects/my` 与 `/projects` 是两个接口**：前者返回数组、不分页、不收筛选参数，
 *    混用会让「我的项目」悄悄变成「全部项目」。
 *
 * 最后一段守 `07-ui-pages.md` §8 的对齐点 1 与 2：11 个权限点的**拼写与数量**
 * 必须与后端一一对应，角色等级顺序必须与后端枚举同序——这两处错位都会表现为
 * 「前端显示按钮、后端拒绝」，是最难排查的一类问题。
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

function bodyOf(init: RequestInit): Record<string, unknown> {
  return JSON.parse(String(init.body)) as Record<string, unknown>;
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("projectApi 项目主体契约", () => {
  it("项目列表带状态 / 关键字 / 分页，且不带 tenantId、leadEmployeeId、labelCode", async () => {
    const fn = stubFetch();
    await projectApi.list({
      organizationId: 3,
      status: "ACTIVE",
      memberEmployeeId: 88,
      keyword: "Nexora",
      page: 2,
      pageSize: 50,
    });

    const { url, init } = lastCall(fn);
    const query = queryOf(url);
    expect(init.method).toBe("GET");
    expect(url.startsWith("/api/v1/projects?")).toBe(true);
    expect(query.get("organizationId")).toBe("3");
    expect(query.get("status")).toBe("ACTIVE");
    expect(query.get("memberEmployeeId")).toBe("88");
    expect(query.get("keyword")).toBe("Nexora");
    expect(query.get("page")).toBe("2");
    expect(query.get("pageSize")).toBe("50");
    expect(query.has("tenantId")).toBe(false);
    // 后端对 leadEmployeeId 显式抛 400；labelCode 后端不接受
    expect(query.has("leadEmployeeId")).toBe(false);
    expect(query.has("labelCode")).toBe(false);
  });

  it("列表的空关键字被丢弃（空串会被后端当成一个真实的过滤值）", async () => {
    const fn = stubFetch();
    await projectApi.list({ status: "ARCHIVED", keyword: "", page: 1, pageSize: 20 });

    const query = queryOf(lastCall(fn).url);
    expect(query.has("keyword")).toBe(false);
    expect(query.get("status")).toBe("ARCHIVED");
  });

  it("「我的项目」是独立路径，不带任何筛选与分页参数", async () => {
    const fn = stubFetch();
    await projectApi.myProjects();

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/projects/my");
  });

  it("项目详情带 includeInactive（默认 false，历史成员视角才传 true）", async () => {
    const fn = stubFetch();
    await projectApi.detail(7);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7?includeInactive=false");

    await projectApi.detail(7, true);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7?includeInactive=true");
  });

  it("创建项目是 POST /projects，请求体原样提交（不含 tenantId）", async () => {
    const fn = stubFetch();
    await projectApi.create({
      organizationId: 3,
      code: "PRJ",
      name: "Nexora 主平台",
      leadEmployeeId: 88,
    });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/projects");
    expect(bodyOf(init)).toEqual({
      organizationId: 3,
      code: "PRJ",
      name: "Nexora 主平台",
      leadEmployeeId: 88,
    });
  });

  it("更新项目是 PATCH，请求体必带 version 且不含 code", async () => {
    const fn = stubFetch();
    await projectApi.update(7, { name: "新名字", version: 3 });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("PATCH");
    expect(url).toBe("/api/v1/projects/7");
    const body = bodyOf(init);
    expect(body).toEqual({ name: "新名字", version: 3 });
    expect("code" in body).toBe(false);
  });

  it("转移负责人是独立端点（不与 PATCH 混用同一条审计动作），且必带 confirmed", async () => {
    const fn = stubFetch();
    await projectApi.transferLead(7, {
      newLeadEmployeeId: 99,
      keepOldLeadAsOwner: true,
      confirmed: true,
    });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/projects/7/transfer-lead");
    expect(bodyOf(init)).toEqual({
      newLeadEmployeeId: 99,
      keepOldLeadAsOwner: true,
      confirmed: true,
    });
  });

  it("归档的 confirmed 走请求体；恢复归档不带请求体（恢复无破坏性）", async () => {
    const fn = stubFetch();
    await projectApi.archive(7, true);
    let call = lastCall(fn);
    expect(call.init.method).toBe("POST");
    expect(call.url).toBe("/api/v1/projects/7/archive");
    expect(bodyOf(call.init)).toEqual({ confirmed: true });

    await projectApi.unarchive(7);
    call = lastCall(fn);
    expect(call.init.method).toBe("POST");
    expect(call.url).toBe("/api/v1/projects/7/unarchive");
    expect(call.init.body).toBeUndefined();
  });

  it("统计走独立端点", async () => {
    const fn = stubFetch();
    await projectApi.statistics(7);
    expect(lastCall(fn).init.method).toBe("GET");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/statistics");
  });
});

describe("projectApi 子资源契约", () => {
  it("成员列表带状态 / 角色 / 关键字 / 分页", async () => {
    const fn = stubFetch();
    await projectApi.members(7, {
      status: "ALL",
      role: "OWNER",
      keyword: "张",
      page: 1,
      pageSize: 20,
    });

    const query = queryOf(lastCall(fn).url);
    expect(lastCall(fn).url.startsWith("/api/v1/projects/7/members?")).toBe(true);
    expect(query.get("status")).toBe("ALL");
    expect(query.get("role")).toBe("OWNER");
    expect(query.get("keyword")).toBe("张");
    expect(query.has("tenantId")).toBe(false);
  });

  it("批量添加成员是 POST，请求体是 employeeIds + role（整批生效或整批不生效）", async () => {
    const fn = stubFetch();
    await projectApi.addMembers(7, { employeeIds: [11, 22], role: "MEMBER" });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/projects/7/members");
    expect(bodyOf(init)).toEqual({ employeeIds: [11, 22], role: "MEMBER" });
  });

  it("变更成员角色是 PATCH，请求体只有 role", async () => {
    const fn = stubFetch();
    await projectApi.changeMemberRole(7, 5, { role: "VIEWER" });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("PATCH");
    expect(url).toBe("/api/v1/projects/7/members/5");
    expect(bodyOf(init)).toEqual({ role: "VIEWER" });
  });

  it("移除成员的 confirmed 走查询参数（与归档的写法不同）", async () => {
    const fn = stubFetch();
    await projectApi.removeMember(7, 5, true);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("DELETE");
    expect(url).toBe("/api/v1/projects/7/members/5?confirmed=true");
    expect(init.body).toBeUndefined();
  });

  it("迭代：列表可带状态，状态流转是各自的 POST 端点", async () => {
    const fn = stubFetch();
    await projectApi.cycles(7);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles");

    await projectApi.cycles(7, "ACTIVE");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles?status=ACTIVE");

    await projectApi.activateCycle(7, 3);
    expect(lastCall(fn).init.method).toBe("POST");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles/3/activate");

    await projectApi.closeCycle(7, 3);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles/3/close");

    await projectApi.deleteCycle(7, 3);
    expect(lastCall(fn).init.method).toBe("DELETE");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles/3");
  });

  it("迭代的创建与修改共用同一字段集（name / goal / startDate / endDate）", async () => {
    const fn = stubFetch();
    const payload = {
      name: "2026-S3",
      goal: "收口",
      startDate: "2026-09-01",
      endDate: "2026-09-30",
    };

    await projectApi.createCycle(7, payload);
    expect(lastCall(fn).init.method).toBe("POST");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles");
    expect(bodyOf(lastCall(fn).init)).toEqual(payload);

    await projectApi.updateCycle(7, 3, payload);
    expect(lastCall(fn).init.method).toBe("PATCH");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/cycles/3");
    expect(bodyOf(lastCall(fn).init)).toEqual(payload);
  });

  it("里程碑：完成与重开是两个可逆端点，删除是 DELETE", async () => {
    const fn = stubFetch();
    await projectApi.completeMilestone(7, 4);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/milestones/4/complete");

    await projectApi.reopenMilestone(7, 4);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/milestones/4/reopen");

    await projectApi.deleteMilestone(7, 4);
    expect(lastCall(fn).init.method).toBe("DELETE");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/milestones/4");
  });

  it("里程碑请求体没有 progress（进度由任务模块推导）", async () => {
    const fn = stubFetch();
    await projectApi.createMilestone(7, { name: "v1.0 发布", targetDate: "2026-09-30" });

    const body = bodyOf(lastCall(fn).init);
    expect(body).toEqual({ name: "v1.0 发布", targetDate: "2026-09-30" });
    expect("progress" in body).toBe(false);
  });

  it("标签：创建带 code，修改的请求体不含 code", async () => {
    const fn = stubFetch();
    await projectApi.createLabel(7, { code: "frontend", name: "前端", color: "#3B82F6" });
    expect(lastCall(fn).init.method).toBe("POST");
    expect(bodyOf(lastCall(fn).init)).toEqual({
      code: "frontend",
      name: "前端",
      color: "#3B82F6",
    });

    await projectApi.updateLabel(7, 2, { name: "后端" });
    expect(lastCall(fn).init.method).toBe("PATCH");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/labels/2");
    expect(bodyOf(lastCall(fn).init)).toEqual({ name: "后端" });
  });

  it("视图：CRUD 各自路径，删除是 DELETE", async () => {
    const fn = stubFetch();
    await projectApi.views(7);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/views");

    await projectApi.createView(7, { name: "我的待办", layout: "LIST", shared: false });
    expect(bodyOf(lastCall(fn).init)).toEqual({
      name: "我的待办",
      layout: "LIST",
      shared: false,
    });

    await projectApi.updateView(7, 5, { name: "团队看板", layout: "BOARD" });
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/views/5");

    await projectApi.deleteView(7, 5);
    expect(lastCall(fn).init.method).toBe("DELETE");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/views/5");
  });

  it("自定义字段：读是 GET，写是 PUT（整体替换，不是增量）", async () => {
    const fn = stubFetch();
    await projectApi.customFields(7);
    expect(lastCall(fn).init.method).toBe("GET");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/custom-fields");

    await projectApi.replaceCustomFieldValues(7, { values: { priority: "高", cost: null } });
    expect(lastCall(fn).init.method).toBe("PUT");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/custom-fields");
    expect(bodyOf(lastCall(fn).init)).toEqual({ values: { priority: "高", cost: null } });
  });

  it("文档链接：CRUD 各自路径，删除是 DELETE", async () => {
    const fn = stubFetch();
    await projectApi.docLinks(7);
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/doc-links");

    await projectApi.createDocLink(7, { title: "设计文档", url: "https://example.com/design" });
    expect(lastCall(fn).init.method).toBe("POST");
    expect(bodyOf(lastCall(fn).init)).toEqual({
      title: "设计文档",
      url: "https://example.com/design",
    });

    await projectApi.updateDocLink(7, 9, { title: "设计文档 v2", url: "https://example.com/d2" });
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/doc-links/9");

    await projectApi.deleteDocLink(7, 9);
    expect(lastCall(fn).init.method).toBe("DELETE");
    expect(lastCall(fn).url).toBe("/api/v1/projects/7/doc-links/9");
  });
});

describe("权限点与角色等级（07-ui-pages §8 对齐点 1 / 2）", () => {
  it("11 个权限点的拼写与后端一一对应", () => {
    expect(Object.values(PROJECT_PERMISSIONS).sort()).toEqual(
      [
        "project:archive",
        "project:create",
        "project:custom-field:manage",
        "project:cycle:manage",
        "project:label:manage",
        "project:member:manage",
        "project:member:view",
        "project:milestone:manage",
        "project:update",
        "project:view",
        "project:view-config:manage",
      ].sort(),
    );
    expect(Object.keys(PROJECT_PERMISSIONS)).toHaveLength(11);
  });

  it("角色等级与后端枚举同序（VIEWER < MEMBER < OWNER）", () => {
    expect(PROJECT_ROLE_LEVELS.VIEWER).toBeLessThan(PROJECT_ROLE_LEVELS.MEMBER);
    expect(PROJECT_ROLE_LEVELS.MEMBER).toBeLessThan(PROJECT_ROLE_LEVELS.OWNER);
  });

  it("非成员（null / 未知角色）恒判定为不足，不抛错", () => {
    expect(roleAtLeast(null, "MEMBER")).toBe(false);
    expect(roleAtLeast(undefined, "MEMBER")).toBe(false);
    expect(roleAtLeast("GOVERNOR", "MEMBER")).toBe(false);
  });

  it("等级比较按「达到即通过」，与后端 requireAtLeast 一致", () => {
    expect(roleAtLeast("VIEWER", "VIEWER")).toBe(true);
    expect(roleAtLeast("VIEWER", "MEMBER")).toBe(false);
    expect(roleAtLeast("MEMBER", "MEMBER")).toBe(true);
    expect(roleAtLeast("MEMBER", "OWNER")).toBe(false);
    expect(roleAtLeast("OWNER", "OWNER")).toBe(true);
  });

  it("治理者（数据范围为全部）等同 OWNER，且不改动 roleAtLeast 本身", () => {
    // 治理者不是成员：roleAtLeast 仍如实为 false，两者不纠缠
    expect(roleAtLeast(null, "OWNER")).toBe(false);
    expect(roleAtLeastOrGovernor(null, "OWNER", true)).toBe(true);
    expect(roleAtLeastOrGovernor(null, "MEMBER", true)).toBe(true);
    // 非治理者时完全等于 roleAtLeast（逐项比对，防止 helper 悄悄放宽）
    for (const role of [null, "VIEWER", "MEMBER", "OWNER", "UNKNOWN"]) {
      for (const required of ["VIEWER", "MEMBER", "OWNER"] as const) {
        expect(roleAtLeastOrGovernor(role, required, false)).toBe(roleAtLeast(role, required));
      }
    }
  });
});
