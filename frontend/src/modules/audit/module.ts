import { Archive, Globe, LogIn, ScrollText, ShieldAlert, ShieldX } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Audit 前端模块描述符。
 *
 * name 必须与后端 ModuleRegistry 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * 路由统一挂在 `/audit/*` 下（模块自己的命名空间，见 `07-ui-pages.md` §3），
 * 侧栏入口按 {@link FrontendModule.navItems} 渲染。order 取 50，排在
 * System（40）之后。
 */
export const auditModule: FrontendModule = {
  name: "audit",
  artifact: "Nexora_Audit",
  displayName: "审计",
  order: 50,
  navItems: [
    { to: "/audit/logs", label: "审计日志", icon: ScrollText },
    { to: "/audit/login-logs", label: "登录日志", icon: LogIn },
    { to: "/audit/high-risk-logs", label: "高危操作", icon: ShieldAlert },
    { to: "/audit/denied-logs", label: "权限拒绝", icon: ShieldX },
    { to: "/audit/platform", label: "平台级审计", icon: Globe },
    { to: "/audit/archives", label: "归档批次", icon: Archive },
  ],
};
