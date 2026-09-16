import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_IAM 前端模块描述符。
 *
 * <p>name 必须与后端 ModuleRegistry 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * <p><strong>navItems 暂为空</strong>：当前只交付了会话与登录（`/login`），
 * 用户与角色管理页在下一批交付。提前挂侧栏入口会指向不存在的路由，
 * 用户点进去是 404——宁可先不出入口，也不要给一个点了会错的菜单。
 */
export const iamModule: FrontendModule = {
  name: "iam",
  artifact: "Nexora_IAM",
  displayName: "身份与权限",
  order: 30,
  navItems: [],
};
