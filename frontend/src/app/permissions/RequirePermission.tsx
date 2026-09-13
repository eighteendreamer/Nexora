import type { ReactNode } from "react";

import { usePermission } from "./permission-context";

export interface RequirePermissionProps {
  /** 进入该路由所需权限点。 */
  permission: string;
  children: ReactNode;
}

/**
 * 路由级权限守卫：无权限时渲染 403。
 *
 * 注意：这只是体验优化，**真正的拦截在后端**——即使绕过前端直接调接口，
 * 后端也会返回 403。
 */
export function RequirePermission({ permission, children }: RequirePermissionProps) {
  const { can } = usePermission();

  if (!can(permission)) {
    return (
      <div className="flex flex-col items-center justify-center gap-2 py-24 text-center">
        <p className="text-2xl font-semibold">403</p>
        <p className="text-sm text-muted-foreground">没有访问该页面的权限</p>
      </div>
    );
  }

  return <>{children}</>;
}
