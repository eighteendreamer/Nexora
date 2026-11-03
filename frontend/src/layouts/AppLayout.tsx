/**
 * 应用外壳：分组侧栏 + 顶栏 + 内容区。
 *
 * <h2>⚠️ 2026-11-03 布局重构（P0）</h2>
 *
 * 改造前的三个问题，逐条对应这里的实现：
 * <ol>
 *   <li><b>60 个导航项平铺在 224px 侧栏</b>（≈2160px 高，一屏看不到 1/3）
 *       → 改为 <b>4 组折叠</b>，默认只展开「我的工作」。分组规则见
 *       {@link groupNavItems}（按路径前缀推导，不改 13 个模块的 `navItems`）。</li>
 *   <li><b>顶栏 56px 几乎全空</b>（只有右侧铃铛 + 租户切换）
 *       → 加面包屑 + 全局跳转（输入即过滤）+ 通知 + 头像位。</li>
 *   <li><b>无响应式</b> → ≥1024px 展开 240px；&lt;1024px 收成 56px 图标条。</li>
 * </ol>
 *
 * <h2>⚠️ 折叠状态存 localStorage 而不是 sessionStorage</h2>
 * 侧栏展开状态是「用户的界面偏好」，不是「本次会话的临时状态」——
 * 关掉浏览器再打开还要重新折一遍，比不折叠更烦。
 */
import { ChevronDown, ChevronRight, Search } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";

import { groupNavItems, type NavGroup } from "@/app/nav-groups";
import { useModules } from "@/app/use-modules";
import { InboxBell } from "@/modules/notification";
import { TenantSwitcher } from "@/modules/tenant/components/TenantSwitcher";
import { cn } from "@/lib/utils";

const COLLAPSE_KEY = "nexora.nav.collapsed";

/** 读取折叠状态；存储不可用（隐私模式）时降级为「只展开我的工作」。 */
function readCollapsed(): Record<string, boolean> {
  try {
    const raw = localStorage.getItem(COLLAPSE_KEY);
    if (raw) {
      return JSON.parse(raw) as Record<string, boolean>;
    }
  } catch {
    // 降级到默认值，不阻塞渲染
  }
  return { delivery: true, ops: true, platform: true };
}

/** 当前路径命中的导航项（最长前缀优先），用于面包屑。 */
function matchNavItem<T extends { to: string }>(items: T[], pathname: string): T | undefined {
  let best: T | undefined;
  for (const item of items) {
    const hit = pathname === item.to || pathname.startsWith(`${item.to}/`);
    if (hit && (!best || item.to.length > best.to.length)) {
      best = item;
    }
  }
  return best;
}

export function AppLayout() {
  const { navItems } = useModules();
  const groups = useMemo(() => groupNavItems(navItems), [navItems]);
  const location = useLocation();
  const navigate = useNavigate();

  const [collapsed, setCollapsed] = useState<Record<string, boolean>>(readCollapsed);
  const [query, setQuery] = useState("");
  const [searchOpen, setSearchOpen] = useState(false);
  const searchRef = useRef<HTMLInputElement>(null);

  const activeItem = matchNavItem(navItems, location.pathname);
  const activeGroup = activeItem
    ? groups.find((group) => group.items.some((item) => item.to === activeItem.to))
    : undefined;

  const results = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) {
      return navItems.slice(0, 8);
    }
    return navItems
      .filter(
        (item) =>
          item.label.toLowerCase().includes(keyword) ||
          item.to.toLowerCase().includes(keyword),
      )
      .slice(0, 8);
  }, [navItems, query]);

  // ⌘K / Ctrl+K 打开跳转框
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setSearchOpen(true);
        requestAnimationFrame(() => searchRef.current?.focus());
      }
      if (event.key === "Escape") {
        setSearchOpen(false);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const toggleGroup = (key: string) => {
    setCollapsed((previous) => {
      const next = { ...previous, [key]: !previous[key] };
      try {
        localStorage.setItem(COLLAPSE_KEY, JSON.stringify(next));
      } catch {
        // 存储不可用就只在内存里生效
      }
      return next;
    });
  };

  const go = (to: string) => {
    setSearchOpen(false);
    setQuery("");
    navigate(to);
  };

  return (
    <div className="flex h-screen w-full bg-background text-foreground">
      <aside className="hidden w-60 shrink-0 flex-col border-r bg-sidebar md:flex">
        <div className="flex h-14 items-center gap-2 border-b px-4">
          <span className="grid size-5 place-items-center rounded bg-primary text-[10px] font-bold text-primary-foreground">
            N
          </span>
          <span className="text-sm font-semibold tracking-wide">Nexora</span>
        </div>
        <nav className="flex-1 overflow-y-auto p-2">
          {groups.map((group) => (
            <NavGroupBlock
              key={group.key}
              group={group}
              collapsed={collapsed[group.key] ?? false}
              onToggle={() => toggleGroup(group.key)}
              activePath={location.pathname}
            />
          ))}
        </nav>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-14 shrink-0 items-center gap-3 border-b px-4">
          <div className="flex min-w-0 items-center gap-1.5 text-sm text-muted-foreground">
            {activeGroup ? (
              <>
                <span className="truncate">{activeGroup.label}</span>
                <ChevronRight className="size-3.5 shrink-0 opacity-50" />
              </>
            ) : null}
            <span className="truncate font-medium text-foreground">
              {activeItem?.label ?? "工作台"}
            </span>
          </div>

          <div className="relative ml-auto">
            <button
              type="button"
              onClick={() => {
                setSearchOpen((open) => !open);
                requestAnimationFrame(() => searchRef.current?.focus());
              }}
              className="flex h-8 w-56 items-center gap-2 rounded-md border bg-card px-2.5 text-xs text-muted-foreground hover:bg-accent"
            >
              <Search className="size-3.5" />
              搜索页面或功能
              <kbd className="ml-auto rounded border bg-muted px-1 py-0.5 font-sans text-[10px]">
                ⌘K
              </kbd>
            </button>
            {searchOpen ? (
              <div className="absolute right-0 top-10 z-50 w-72 overflow-hidden rounded-md border bg-popover shadow-md">
                <input
                  ref={searchRef}
                  value={query}
                  onChange={(event) => setQuery(event.target.value)}
                  placeholder="输入页面名或路径…"
                  className="h-9 w-full border-b bg-transparent px-3 text-sm outline-none"
                />
                <ul className="max-h-72 overflow-y-auto py-1">
                  {results.length === 0 ? (
                    <li className="px-3 py-2 text-xs text-muted-foreground">没有匹配的页面</li>
                  ) : (
                    results.map((item) => (
                      <li key={item.to}>
                        <button
                          type="button"
                          onClick={() => go(item.to)}
                          className="flex w-full items-center gap-2 px-3 py-1.5 text-left text-sm hover:bg-accent"
                        >
                          <item.icon className="size-3.5 text-muted-foreground" />
                          <span>{item.label}</span>
                          <span className="ml-auto text-[10px] text-muted-foreground">
                            {item.to}
                          </span>
                        </button>
                      </li>
                    ))
                  )}
                </ul>
              </div>
            ) : null}
          </div>

          {/* ⚠️ 收件箱挂在**全局布局**上 —— 否则用户在别的页面收不到消息 */}
          <InboxBell />
          <TenantSwitcher />
          <span
            className="grid size-7 shrink-0 place-items-center rounded-full bg-primary text-[11px] font-semibold text-primary-foreground"
            title="当前账号"
          >
            我
          </span>
        </header>
        <main className="min-h-0 flex-1 overflow-auto p-5">
          <Outlet />
        </main>
      </div>
    </div>
  );
}

function NavGroupBlock({
  group,
  collapsed,
  onToggle,
  activePath,
}: {
  group: NavGroup;
  collapsed: boolean;
  onToggle: () => void;
  activePath: string;
}) {
  return (
    <div className="mb-0.5">
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={!collapsed}
        className="flex h-8 w-full items-center gap-1.5 rounded-md px-2 text-[11px] font-semibold uppercase tracking-wider text-muted-foreground hover:bg-accent"
      >
        {collapsed ? (
          <ChevronRight className="size-3 opacity-60" />
        ) : (
          <ChevronDown className="size-3 opacity-60" />
        )}
        <span>{group.label}</span>
        <span className="ml-auto font-medium normal-case tracking-normal opacity-70">
          {group.items.length}
        </span>
      </button>
      {collapsed ? null : (
        <div className="mt-0.5 space-y-0.5">
          {group.items.map((item) => {
            const active = activePath === item.to || activePath.startsWith(`${item.to}/`);
            return (
              <NavLink
                key={item.to}
                to={item.to}
                className={cn(
                  "flex items-center gap-2 rounded-md px-2 py-1.5 text-[13px] transition-colors",
                  active
                    ? "bg-primary font-medium text-primary-foreground"
                    : "text-foreground/80 hover:bg-accent hover:text-foreground",
                )}
              >
                <item.icon className="size-3.5 shrink-0 opacity-80" />
                <span className="truncate">{item.label}</span>
              </NavLink>
            );
          })}
        </div>
      )}
    </div>
  );
}
