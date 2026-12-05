import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { getAuthToken, setAuthToken, AUTH_TOKEN_HEADER } from "@/lib/api-client";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

/**
 * 会话层测试。
 *
 * <p>重点是**令牌注入**：登录后所有请求都必须带上 `nexora-token` 头，
 * 登出后必须立刻清掉。这类问题不会报错，只会表现为「莫名 401」，
 * 因此必须有断言而不是靠人工验证。
 */

function jsonResponse(data: unknown, status = 200): Response {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: () => null },
    text: async () => JSON.stringify({ code: "SUCCESS", message: "success", data, traceId: "" }),
  } as unknown as Response;
}

function errorResponse(code: string, message: string, status = 401): Response {
  return {
    status,
    ok: false,
    headers: { get: () => null },
    text: async () => JSON.stringify({ code, message, data: null, traceId: "t-1" }),
  } as unknown as Response;
}

interface Recorded {
  url: string;
  init: RequestInit;
}

function stubFetch(responder: (url: string) => Response) {
  const calls: Recorded[] = [];
  const fn = vi.fn(async (url: string, init?: RequestInit): Promise<Response> => {
    calls.push({ url, init: init ?? {} });
    return responder(url);
  });
  vi.stubGlobal("fetch", fn);
  return calls;
}

function headersOf(call: Recorded): Record<string, string> {
  return (call.init.headers ?? {}) as Record<string, string>;
}

beforeEach(() => {
  setAuthToken(null);
  useAuthStore.setState({
    status: "idle",
    user: null,
    tenantId: null,
    roles: [],
    permissions: [],
    menus: [],
    error: null,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
  setAuthToken(null);
});

describe("会话层", () => {
  it("登录成功后注入令牌，后续请求带上 nexora-token 头", async () => {
    const calls = stubFetch((url) => {
      if (url.includes("/iam/auth/login")) {
        return jsonResponse({
          token: "tok-abc",
          tokenName: "nexora-token",
          expiresIn: 100,
          user: { id: 1, username: "admin", displayName: "管理员" },
          roles: ["PLATFORM_ADMIN"],
          permissions: ["iam:user:view"],
        });
      }
      return jsonResponse({
        tenantId: 0,
        user: { id: 1, username: "admin", displayName: "管理员", status: "ACTIVE" },
        roles: [{ code: "PLATFORM_ADMIN", scope: "PLATFORM", scopeId: 0 }],
        permissions: ["iam:user:view"],
        menus: [],
      });
    });

    await useAuthStore.getState().login({ username: "admin", password: "x" }, "1");

    expect(getAuthToken()).toBe("tok-abc");
    // 登录请求本身还没有令牌，但必须带租户头
    expect(headersOf(calls[0])["X-Tenant-Id"]).toBe("1");
    expect(headersOf(calls[0])[AUTH_TOKEN_HEADER]).toBeUndefined();
    // /auth/me 必须带上刚拿到的令牌
    expect(calls[1].url).toContain("/iam/auth/me");
    expect(headersOf(calls[1])[AUTH_TOKEN_HEADER]).toBe("tok-abc");

    const state = useAuthStore.getState();
    expect(state.status).toBe("authenticated");
    expect(state.permissions).toEqual(["iam:user:view"]);
    expect(state.tenantId).toBe(0);
  });

  it("登录失败不留下令牌，并把错误码写进状态", async () => {
    stubFetch(() => errorResponse("IAM_INVALID_CREDENTIALS", "登录名或密码错误"));

    await expect(
      useAuthStore.getState().login({ username: "admin", password: "bad" }, "1"),
    ).rejects.toThrow();

    expect(getAuthToken()).toBeNull();
    const state = useAuthStore.getState();
    expect(state.status).toBe("anonymous");
    expect(state.error).toContain("IAM_INVALID_CREDENTIALS");
  });

  it("登出清空令牌与权限（后端登出失败也要清）", async () => {
    setAuthToken("tok-abc");
    useAuthStore.setState({
      status: "authenticated",
      permissions: ["iam:user:view"],
      menus: [],
      roles: [],
      user: null,
      error: null,
    });
    stubFetch(() => errorResponse("INTERNAL_ERROR", "后端异常", 500));

    await useAuthStore.getState().logout();

    expect(getAuthToken()).toBeNull();
    const state = useAuthStore.getState();
    expect(state.status).toBe("anonymous");
    expect(state.permissions).toEqual([]);
  });

  it("刷新整份身份快照，替换当前租户、角色、权限及菜单", async () => {
    setAuthToken("tok-abc");
    useAuthStore.setState({
      status: "authenticated",
      tenantId: 0,
      permissions: ["old:permission"],
    });
    stubFetch(() =>
      jsonResponse({
        tenantId: 7,
        user: { id: 1, username: "owner", displayName: "所有者", status: "ACTIVE" },
        roles: [{ code: "TENANT_OWNER", scope: "TENANT", scopeId: 7 }],
        permissions: ["project:view"],
        menus: [{ code: "project", name: "项目", path: "/projects", children: [] }],
      }),
    );
    await useAuthStore.getState().refresh();
    expect(useAuthStore.getState().tenantId).toBe(7);
    expect(useAuthStore.getState().permissions).toEqual(["project:view"]);
    expect(useAuthStore.getState().roles[0].code).toBe("TENANT_OWNER");
    expect(useAuthStore.getState().menus[0].code).toBe("project");
  });

  it("刷新失败不沿用旧上下文权限，并将失败传给调用方", async () => {
    setAuthToken("tok-abc");
    useAuthStore.setState({
      status: "authenticated",
      tenantId: 0,
      permissions: ["old:permission"],
    });
    stubFetch(() => errorResponse("UNAUTHORIZED", "目标租户账号不存在"));
    await expect(useAuthStore.getState().refresh()).rejects.toThrow();
    expect(useAuthStore.getState().status).toBe("anonymous");
    expect(useAuthStore.getState().tenantId).toBeNull();
    expect(useAuthStore.getState().permissions).toEqual([]);
    expect(getAuthToken()).toBeNull();
  });

  it("无本地令牌时引导清除旧身份和权限，不发请求", async () => {
    sessionStorage.removeItem("nexora.iam.token");
    setAuthToken("old-token");
    useAuthStore.setState({ tenantId: 7, permissions: ["old:permission"] });
    const calls = stubFetch(() => jsonResponse(null));

    await useAuthStore.getState().bootstrap();

    expect(calls).toHaveLength(0);
    expect(useAuthStore.getState().status).toBe("anonymous");
    expect(useAuthStore.getState().tenantId).toBeNull();
    expect(useAuthStore.getState().permissions).toEqual([]);
    expect(getAuthToken()).toBeNull();
  });
});
