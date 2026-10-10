/**
 * 应用外壳：左侧导航 + 顶栏 + 内容区。
 *
 * 布局遵循实施文档 §7「企业级、极简、高密度」，不使用装饰性渐变或大阴影。
 */
import { Settings } from "lucide-react";
import { NavLink, Outlet } from "react-router-dom";

import { useModules } from "@/app/use-modules";
import { cn } from "@/lib/utils";
import { InboxBell } from "@/modules/notification";
import { TenantSwitcher } from "@/modules/tenant/components/TenantSwitcher";

export function AppLayout() {
  // 菜单来自模块注册中心 + 后端模块启停状态，不再硬编码。
  // 后端不可用时降级为「全部启用」，见 resolveNavItems。
  const { navItems } = useModules();

  return (
    <div className="flex h-screen w-full bg-background text-foreground">
      <aside className="flex w-56 shrink-0 flex-col border-r">
        <div className="flex h-14 items-center gap-2 border-b px-4">
          <Settings className="size-4" />
          <span className="text-sm font-semibold tracking-wide">Nexora</span>
        </div>
        <nav className="flex-1 space-y-1 p-2">
          {navItems.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                cn(
                  "flex items-center gap-2 rounded-md px-3 py-2 text-sm transition-colors",
                  isActive
                    ? "bg-accent text-accent-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                )
              }
            >
              <item.icon className="size-4" />
              {item.label}
            </NavLink>
          ))}
        </nav>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-14 shrink-0 items-center justify-end gap-3 border-b px-4">
          {/* ⚠️ 收件箱挂在**全局布局**上 —— 否则用户在别的页面收不到消息 */}
          <InboxBell />
          <TenantSwitcher />
        </header>
        <main className="min-h-0 flex-1 overflow-auto p-6">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
