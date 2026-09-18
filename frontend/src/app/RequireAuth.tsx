/**
 * 登录态守卫：包裹后台外壳。
 *
 * <p>严格权限模式下（默认），`RequirePermission` 会按真实权限集合判定，
 * 而权限要等 `GET /auth/me` 返回才有。若不加这道守卫，会出现两种错位：
 * <ul>
 *   <li>会话引导期间权限集合为空 → 页面先闪一下 403，随后才渲染出来；</li>
 *   <li>未登录（或令牌失效）时，用户看到的是 403 而不是登录页。</li>
 * </ul>
 * 因此这里统一处理：引导中显示加载态，未登录重定向到登录页并记住来源路径。
 *
 * <p>它不替代后端的拦截——绕过前端直接调接口同样会被后端 401/403 拒掉。
 */
import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router-dom";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

export interface RequireAuthProps {
  children: ReactNode;
}

export function RequireAuth({ children }: RequireAuthProps) {
  const status = useAuthStore((state) => state.status);
  const location = useLocation();

  if (status === "idle" || status === "loading") {
    return (
      <div className="flex h-screen items-center justify-center text-sm text-muted-foreground">
        加载中…
      </div>
    );
  }

  if (status === "anonymous") {
    // 记住来源路径，登录后回到用户原本想去的页面
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  return <>{children}</>;
}
