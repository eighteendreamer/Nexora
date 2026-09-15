import { Building2 } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Organization 前端模块描述符。
 *
 * name 必须与后端 ModuleRegistry 中注册的短名一致（见 application.yml 的
 * `nexora.modules.organization`），否则后端禁用该模块时前端菜单不会消失。
 *
 * 员工 / 部门页都挂在某个企业下（`/organizations/:orgId/...`），
 * 需要先选企业，因此侧栏只挂「企业管理」一个入口。
 */
export const organizationModule: FrontendModule = {
  name: "organization",
  artifact: "Nexora_Organization",
  displayName: "组织人员",
  order: 20,
  navItems: [{ to: "/organizations", label: "企业管理", icon: Building2 }],
};
