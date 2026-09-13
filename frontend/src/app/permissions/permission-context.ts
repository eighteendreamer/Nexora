import { createContext, useContext } from "react";

/**
 * 权限上下文。
 *
 * 重要：前端显隐只是**体验优化**，不是安全边界——**真正的拦截必须在后端**。
 * 后端每个接口都有独立的权限校验（见 docs/modules/Nexora_Tenant/05-permission-matrix.md）。
 */

/** 权限判定模式。 */
export type PermissionMode = "permissive" | "strict";

export interface PermissionContextValue {
  /** 当前主体拥有的权限点集合。 */
  permissions: ReadonlySet<string>;
  /** 判定模式。 */
  mode: PermissionMode;
  /** 是否拥有某权限点。 */
  can: (permission: string) => boolean;
}

export const PermissionContext = createContext<PermissionContextValue | null>(null);

/**
 * 读取当前权限上下文。
 *
 * @returns 权限上下文
 * @throws 未包裹在 PermissionProvider 内时抛出
 */
export function usePermission(): PermissionContextValue {
  const context = useContext(PermissionContext);
  if (!context) {
    throw new Error("usePermission 必须在 PermissionProvider 内使用");
  }
  return context;
}

/**
 * 从环境变量解析判定模式。
 *
 * 默认 permissive：当前尚未接入登录态（M03 IAM），permissive 下 can() 恒为 true，
 * 页面行为与接入前完全一致；M03 落地后把 VITE_PERMISSION_MODE 设为 strict 即可。
 */
export function resolvePermissionMode(): PermissionMode {
  return import.meta.env.VITE_PERMISSION_MODE === "strict" ? "strict" : "permissive";
}
