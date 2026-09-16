/**
 * Nexora_IAM 路由。
 *
 * <p>`/login` 独立于 AppLayout（未登录时给用户看侧栏是错位的）；
 * 管理页挂在 AppLayout 内，并要求 `iam:user:view` / `iam:role:view`。
 * 默认 permissive 模式下守卫恒放行，与接入登录态前行为一致。
 *
 * <p>用户详情与角色详情（权限点 / 菜单 / 继承配置）在下一批交付。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { LoginPage } from "./pages/LoginPage";
import { ProfilePage } from "./pages/ProfilePage";
import { RoleDetailPage } from "./pages/RoleDetailPage";
import { RoleListPage } from "./pages/RoleListPage";
import { UserDetailPage } from "./pages/UserDetailPage";
import { UserListPage } from "./pages/UserListPage";
import { IAM_PERMISSIONS } from "./permissions";

/** 独立路由（**不套 AppLayout**）：登录时用户还没有身份。 */
export const loginRoute = <Route path="login" element={<LoginPage />} />;

/** 挂在 AppLayout 内的管理路由。 */
export const iamRoutes = (
  <>
    <Route path="profile" element={<ProfilePage />} />
    <Route
      path="system/iam/users"
      element={
        <RequirePermission permission={IAM_PERMISSIONS.USER_VIEW}>
          <UserListPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/iam/users/:userId"
      element={
        <RequirePermission permission={IAM_PERMISSIONS.USER_VIEW}>
          <UserDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/iam/roles"
      element={
        <RequirePermission permission={IAM_PERMISSIONS.ROLE_VIEW}>
          <RoleListPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/iam/roles/:roleId"
      element={
        <RequirePermission permission={IAM_PERMISSIONS.ROLE_VIEW}>
          <RoleDetailPage />
        </RequirePermission>
      }
    />
  </>
);
