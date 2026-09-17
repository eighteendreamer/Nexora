import {
  BookMarked,
  Boxes,
  Flag,
  FormInput,
  ListTree,
  Palette,
  SlidersHorizontal,
} from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_System 前端模块描述符。
 *
 * name 必须与后端 ModuleRegistry 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * 路由统一挂在 `/system/*` 下（`/system/menus`、`/system/modules` …），
 * 侧栏入口按 {@link FrontendModule.navItems} 渲染。
 */
export const systemModule: FrontendModule = {
  name: "system",
  artifact: "Nexora_System",
  displayName: "系统管理",
  order: 40,
  navItems: [
    { to: "/system/menus", label: "菜单目录", icon: ListTree },
    { to: "/system/modules", label: "模块管理", icon: Boxes },
    { to: "/system/configs", label: "系统参数", icon: SlidersHorizontal },
    { to: "/system/feature-flags", label: "功能开关", icon: Flag },
    { to: "/system/dictionaries", label: "字典", icon: BookMarked },
    { to: "/system/custom-fields", label: "自定义字段", icon: FormInput },
    { to: "/system/themes", label: "主题", icon: Palette },
  ],
};
