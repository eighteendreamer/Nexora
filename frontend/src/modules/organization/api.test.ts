import { afterEach, describe, expect, it, vi } from "vitest";

import { organizationApi } from "@/modules/organization/api";

/**
 * 契约层测试：只验证「路径 + HTTP method + 请求体」是否与后端 Controller 对齐。
 * 不测视觉，也不测后端行为。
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

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("organizationApi 契约", () => {
  it("企业列表带筛选与分页查询参数", async () => {
    const fn = stubFetch();
    await organizationApi.list({ status: "ACTIVE", keyword: "acme", page: 2, pageSize: 10 });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/organizations?status=ACTIVE&keyword=acme&page=2&pageSize=10");
  });

  it("创建企业为 POST + JSON 请求体", async () => {
    const fn = stubFetch();
    await organizationApi.create({ code: "acme-hq", name: "总部" });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/organizations");
    expect(JSON.parse(String(init.body))).toEqual({ code: "acme-hq", name: "总部" });
  });

  it("停用企业携带 reason + confirmed", async () => {
    const fn = stubFetch();
    await organizationApi.disable(7, { reason: "业务调整", confirmed: true });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/organizations/7/disable");
    expect(JSON.parse(String(init.body))).toEqual({ reason: "业务调整", confirmed: true });
  });

  it("启用企业同样携带 reason + confirmed（后端 enable 也有 @RequestBody）", async () => {
    const fn = stubFetch();
    await organizationApi.enable(7, { reason: "恢复", confirmed: true });

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/organizations/7/enable");
    expect(JSON.parse(String(init.body))).toEqual({ reason: "恢复", confirmed: true });
  });

  it("企业角色分配为 IAM GET 接口", async () => {
    const fn = stubFetch();
    await organizationApi.roleAssignments(3);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/iam/organizations/3/role-assignments");
  });

  it("部门树为 GET 嵌套结构接口", async () => {
    const fn = stubFetch();
    await organizationApi.departmentTree(3);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("GET");
    expect(url).toBe("/api/v1/organizations/3/departments/tree");
  });

  it("移动部门携带 newParentId + reason + confirmed", async () => {
    const fn = stubFetch();
    await organizationApi.moveDepartment(3, 9, {
      newParentId: null,
      reason: "调整",
      confirmed: true,
    });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/organizations/3/departments/9/move");
    expect(JSON.parse(String(init.body))).toEqual({
      newParentId: null,
      reason: "调整",
      confirmed: true,
    });
  });

  it("添加部门归属使用 isPrimary（请求字段名与响应的 primary 不同）", async () => {
    const fn = stubFetch();
    await organizationApi.addEmployeeDepartment(3, 5, {
      departmentId: 2,
      isPrimary: true,
      joinedAt: null,
    });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/organizations/3/employees/5/departments");
    expect(JSON.parse(String(init.body))).toEqual({
      departmentId: 2,
      isPrimary: true,
      joinedAt: null,
    });
  });

  it("设为主部门为 PUT 且无请求体", async () => {
    const fn = stubFetch();
    await organizationApi.setPrimaryDepartment(3, 5, 2);

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("PUT");
    expect(url).toBe("/api/v1/organizations/3/employees/5/departments/2/primary");
    expect(init.body).toBeUndefined();
  });

  it("离职携带 resignedAt + reason + confirmed", async () => {
    const fn = stubFetch();
    await organizationApi.resignEmployee(3, 5, {
      resignedAt: "2026-09-30",
      reason: "个人原因",
      confirmed: true,
    });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/organizations/3/employees/5/resign");
    expect(JSON.parse(String(init.body))).toEqual({
      resignedAt: "2026-09-30",
      reason: "个人原因",
      confirmed: true,
    });
  });

  it("发出邀请走企业前缀下的 invitations", async () => {
    const fn = stubFetch();
    await organizationApi.sendInvitation(3, { email: "lisi@acme.com", expiresInDays: 7 });

    const { url, init } = lastCall(fn);
    expect(url).toBe("/api/v1/organizations/3/invitations");
    expect(JSON.parse(String(init.body))).toEqual({ email: "lisi@acme.com", expiresInDays: 7 });
  });

  it("接受邀请走全局 /invitations/{token}，且不发请求体（O-57：账号由会话推导）", async () => {
    const fn = stubFetch();
    await organizationApi.acceptInvitation("tok-123");

    const { url, init } = lastCall(fn);
    expect(init.method).toBe("POST");
    expect(url).toBe("/api/v1/invitations/tok-123/accept");
    // ⚠️ 不能发 body —— 后端契约里已没有 userId（自报身份可把员工绑到任意账号）
    expect(init.body ?? null).toBeNull();
  });
});
