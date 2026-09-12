/**
 * 应用外壳：左侧导航 + 顶栏 + 内容区。
 *
 * 布局遵循实施文档 §7「企业级、极简、高密度」，不使用装饰性渐变或大阴影。
 */
import { Building2, Settings } from "lucide-react";
import { NavLink, Outlet } from "react-router-dom";

import { cn } from "@/lib/utils";
import { TenantSwitcher } from "@/modules/tenant/components/TenantSwitcher";

interface NavItem {
  to: string;
  label: string;
  icon: typeof Building2;
}

const NAV_ITEMS: NavItem[] = [
  { to: "/system/tenants", label: "租户管理", icon: Building2 },
];

export function AppLayout() {
  return (
    <div className="flex h-screen w-full bg-background text-foreground">
      <aside className="flex w-56 shrink-0 flex-col border-r">
        <div className="flex h-14 items-center gap-2 border-b px-4">
          <Settings className="size-4" />
          <span className="text-sm font-semibold tracking-wide">Nexora</span>
        </div>
        <nav className="flex-1 space-y-1 p-2">
          {NAV_ITEMS.map((item) => (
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
          <TenantSwitcher />
        </header>
        <main className="min-h-0 flex-1 overflow-auto p-6">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
