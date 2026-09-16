import { ShieldCheck, UserCircle, Users } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_IAM 前端模块描述符。
 *
 * <p>name 必须与后端 ModuleRegistry 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 */
export const iamModule: FrontendModule = {
  name: "iam",
  artifact: "Nexora_IAM",
  displayName: "身份与权限",
  order: 30,
  navItems: [
    { to: "/system/iam/users", label: "用户账号", icon: Users },
    { to: "/system/iam/roles", label: "角色权限", icon: ShieldCheck },
    { to: "/profile", label: "我的资料", icon: UserCircle },
  ],
};
