/**
 * 会话状态（Zustand）。
 *
 * <p>集中承载「令牌 + 身份 + 权限 + 可见菜单」。设计要点：
 * <ol>
 *   <li><strong>令牌存内存 + sessionStorage</strong>（不是 localStorage）：
 *       关闭标签页即失效，缩小 XSS 后的令牌驻留窗口；</li>
 *   <li>令牌通过 {@code setAuthToken} 单向注入 api-client，避免循环依赖；</li>
 *   <li>权限与菜单来自 {@code GET /auth/me}，是前端唯一的权限来源——
 *       前端显隐只是体验优化，真正的拦截在后端。</li>
 * </ol>
 */
import { create } from "zustand";

import { ApiError, setAuthToken } from "@/lib/api-client";
import { writeStoredTenant } from "@/lib/tenant";

import { iamApi } from "../api";
import type { LoginPayload, MenuNode, RoleBrief, UserProfile } from "../types";

const TOKEN_KEY = "nexora.iam.token";

/** 会话状态机。{@code idle} 表示尚未尝试引导。 */
export type AuthStatus = "idle" | "loading" | "authenticated" | "anonymous";

interface AuthState {
  status: AuthStatus;
  user: UserProfile | null;
  /** 只从 /auth/me 获取，不从可访问租户列表推测。 */
  tenantId: number | null;
  roles: RoleBrief[];
  permissions: string[];
  menus: MenuNode[];
  /** 引导或登录失败的提示，供登录页展示。 */
  error: string | null;
  login: (payload: LoginPayload, tenantId: string) => Promise<void>;
  logout: () => Promise<void>;
  bootstrap: () => Promise<void>;
  /** 切换上下文后刷新整份服务端授权快照，失败时清理旧会话。 */
  refresh: () => Promise<void>;
}

function readStoredToken(): string | null {
  try {
    return sessionStorage.getItem(TOKEN_KEY);
  } catch {
    // 隐私模式下 sessionStorage 可能不可用，降级为纯内存会话
    return null;
  }
}

function writeStoredToken(token: string | null): void {
  try {
    if (token === null) {
      sessionStorage.removeItem(TOKEN_KEY);
    } else {
      sessionStorage.setItem(TOKEN_KEY, token);
    }
  } catch {
    // 忽略：写不进去只影响刷新后的保持，不影响本次会话
  }
}

export const useAuthStore = create<AuthState>((set, get) => ({
  status: "idle",
  user: null,
  tenantId: null,
  roles: [],
  permissions: [],
  menus: [],
  error: null,

  async login(payload, tenantId) {
    set({ status: "loading", error: null });
    try {
      // 租户在本请求上显式传给后端（登录是唯一还需要它的场景，O-1）：
      // 「登录名在租户内唯一」，后端必须先知道租户才能校验凭据。
      // 登录成功后租户由后端写进会话，此后所有请求都不再需要前端提供。
      const result = await iamApi.login(payload, tenantId);
      // 记住本次租户，仅用于下次登录页回填输入框（纯体验，不参与任何请求）。
      // 请求上下文的权威来源是后端会话，不是这里。
      writeStoredTenant(tenantId);
      setAuthToken(result.token);
      writeStoredToken(result.token);
      // 登录响应已带权限与角色，但菜单要 /me 才有；统一走一次 me 保证状态完整。
      // 注意这里已不带租户头——后端从会话推导，正是本次改动要验证的路径。
      const me = await iamApi.me();
      set({
        status: "authenticated",
        user: me.user,
        tenantId: me.tenantId,
        roles: me.roles,
        permissions: me.permissions,
        menus: me.menus,
        error: null,
      });
    } catch (error) {
      setAuthToken(null);
      writeStoredToken(null);
      set({
        status: "anonymous",
        user: null,
        tenantId: null,
        roles: [],
        permissions: [],
        menus: [],
        error: error instanceof ApiError ? `${error.message}（${error.code}）` : "登录失败",
      });
      throw error;
    }
  },

  async logout() {
    try {
      await iamApi.logout();
    } catch {
      // 登出失败也要清本地会话：宁可让用户重新登录，也不要留着可能已失效的令牌
    }
    setAuthToken(null);
    writeStoredToken(null);
    set({
      status: "anonymous",
      user: null,
      tenantId: null,
      roles: [],
      permissions: [],
      menus: [],
      error: null,
    });
  },

  async bootstrap() {
    const token = readStoredToken();
    if (token === null) {
      setAuthToken(null);
      set({
        status: "anonymous",
        user: null,
        tenantId: null,
        roles: [],
        permissions: [],
        menus: [],
        error: null,
      });
      return;
    }
    setAuthToken(token);
    try {
      await get().refresh();
    } catch {
      // refresh 已清理旧会话；引导时交由登录路由展示。
    }
  },

  async refresh() {
    // 先移除旧授权，避免切换期间仍按旧租户权限渲染。
    set({ status: "loading", tenantId: null, user: null, roles: [], permissions: [], menus: [] });
    try {
      const me = await iamApi.me();
      set({
        status: "authenticated",
        user: me.user,
        tenantId: me.tenantId,
        roles: me.roles,
        permissions: me.permissions,
        menus: me.menus,
        error: null,
      });
    } catch (error) {
      // 授权快照刷新失败：不继续沿用旧租户的身份和权限。
      setAuthToken(null);
      writeStoredToken(null);
      set({
        status: "anonymous",
        user: null,
        tenantId: null,
        roles: [],
        permissions: [],
        menus: [],
        error: error instanceof Error ? error.message : "刷新当前身份失败，请重新登录",
      });
      throw error;
    }
  },
}));
