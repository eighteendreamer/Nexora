import { Building2 } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Tenant 前端模块描述符。
 *
 * name 必须与后端 ModuleRegistry 中注册的短名一致（见 Nexora_Tenant 的模块装配），
 * 否则后端禁用该模块时前端菜单不会消失。
 */
export const tenantModule: FrontendModule = {
  name: "tenant",
  artifact: "Nexora_Tenant",
  displayName: "租户管理",
  order: 10,
  navItems: [{ to: "/system/tenants", label: "租户管理", icon: Building2 }],
};
