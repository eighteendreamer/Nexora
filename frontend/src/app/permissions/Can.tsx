import type { ReactNode } from "react";

import { usePermission } from "./permission-context";

export interface CanProps {
  /** 需要的权限点。 */
  permission: string;
  children: ReactNode;
  /** 无权限时的替代内容，默认不渲染。 */
  fallback?: ReactNode;
}

/**
 * 按钮 / 区块级权限显隐。
 *
 * 注意：这只是体验优化，**真正的拦截在后端**。
 */
export function Can({ permission, children, fallback = null }: CanProps) {
  const { can } = usePermission();
  return <>{can(permission) ? children : fallback}</>;
}
