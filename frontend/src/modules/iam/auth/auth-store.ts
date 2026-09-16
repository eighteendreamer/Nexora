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

import { iamApi } from "../api";
import type { LoginPayload, MenuNode, RoleBrief, UserProfile } from "../types";

const TOKEN_KEY = "nexora.iam.token";
const TENANT_KEY = "nexora.iam.tenant";

/** 会话状态机。{@code idle} 表示尚未尝试引导。 */
export type AuthStatus = "idle" | "loading" | "authenticated" | "anonymous";

interface AuthState {
  status: AuthStatus;
  user: UserProfile | null;
  roles: RoleBrief[];
  permissions: string[];
  menus: MenuNode[];
  /** 引导或登录失败的提示，供登录页展示。 */
  error: string | null;
  login: (payload: LoginPayload, tenantId: string) => Promise<void>;
  logout: () => Promise<void>;
  bootstrap: () => Promise<void>;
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

/** 记住上次使用的租户标识，避免每次登录都手输。 */
export function readStoredTenant(): string {
  try {
    return sessionStorage.getItem(TENANT_KEY) ?? "";
  } catch {
    return "";
  }
}

/** 记住租户标识。 */
export function writeStoredTenant(tenantId: string): void {
  try {
    sessionStorage.setItem(TENANT_KEY, tenantId);
  } catch {
    // 忽略
  }
}

export const useAuthStore = create<AuthState>((set) => ({
  status: "idle",
  user: null,
  roles: [],
  permissions: [],
  menus: [],
  error: null,

  async login(payload, tenantId) {
    set({ status: "loading", error: null });
    try {
      const result = await iamApi.login(payload, tenantId);
      setAuthToken(result.token);
      writeStoredToken(result.token);
      writeStoredTenant(tenantId);
      // 登录响应已带权限与角色，但菜单要 /me 才有；统一走一次 me 保证状态完整
      const me = await iamApi.me();
      set({
        status: "authenticated",
        user: me.user,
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
      roles: [],
      permissions: [],
      menus: [],
      error: null,
    });
  },

  async bootstrap() {
    const token = readStoredToken();
    if (token === null) {
      set({ status: "anonymous" });
      return;
    }
    setAuthToken(token);
    set({ status: "loading" });
    try {
      const me = await iamApi.me();
      set({
        status: "authenticated",
        user: me.user,
        roles: me.roles,
        permissions: me.permissions,
        menus: me.menus,
        error: null,
      });
    } catch {
      // 令牌过期或被踢：清掉，回到未登录
      setAuthToken(null);
      writeStoredToken(null);
      set({
        status: "anonymous",
        user: null,
        roles: [],
        permissions: [],
        menus: [],
        error: null,
      });
    }
  },
}));
