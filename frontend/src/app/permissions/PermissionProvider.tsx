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
 * strict（默认）模式下 `can()` 按真实权限集合判定，因此必须先有登录态
 * （`RequireAuth` 保证未登录不会挂载后台外壳）。需要临时放开时用
 * `VITE_PERMISSION_MODE=permissive`，此时 `can()` 恒为 true。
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
