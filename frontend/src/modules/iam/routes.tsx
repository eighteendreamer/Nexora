/**
 * Nexora_IAM 路由。
 *
 * <p>当前交付会话层：`/login` 独立于 AppLayout（未登录时给用户看侧栏是错位的）。
 * 用户 / 角色 / 权限配置页在下一批交付时追加到 {@link iamRoutes}。
 */
import { Route } from "react-router-dom";

import { LoginPage } from "./pages/LoginPage";

/**
 * 独立路由（**不套 AppLayout**）。
 *
 * <p>登录时用户还没有身份，套后台外壳是错位的。
 */
export const loginRoute = <Route path="login" element={<LoginPage />} />;
