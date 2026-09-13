import { useMemo, type ReactNode } from "react";

import {
  PermissionContext,
  resolvePermissionMode,
  type PermissionContextValue,
} from "./permission-context";

/** 稳定的空集合，避免默认参数每次渲染都产生新引用导致 useMemo 失效。 */
const EMPTY_PERMISSIONS: readonly string[] = [];

export interface PermissionProviderProps {
  /** 当前主体拥有的权限点。登录态落地前为空集合。 */
  permissions?: readonly string[];
  children: ReactNode;
}

/**
 * 权限上下文提供者。
 *
 * permissive（默认）模式下 can() 恒为 true —— 当前尚未接入登录态（M03 IAM），
 * 页面行为与接入前完全一致。M03 落地后只需把真实权限注入此处，无需再扫一遍页面。
 */
export function PermissionProvider({
  permissions = EMPTY_PERMISSIONS,
  children,
}: PermissionProviderProps) {
  const value = useMemo<PermissionContextValue>(() => {
    const set: ReadonlySet<string> = new Set(permissions);
    const mode = resolvePermissionMode();
    return {
      permissions: set,
      mode,
      can: (permission: string) => mode === "permissive" || set.has(permission),
    };
  }, [permissions]);

  return <PermissionContext.Provider value={value}>{children}</PermissionContext.Provider>;
}
