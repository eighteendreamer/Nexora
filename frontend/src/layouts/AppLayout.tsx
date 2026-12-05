/**
 * 应用外壳：树形侧栏（shadcn Radix FileTree）+ 顶栏 + 内容区。
 *
 * <h2>层级导航结构</h2>
 * <ul>
 *   <li>顶层按业务域分为 4 组（我的工作 / 研发交付 / 运维观测 / 平台管理）；</li>
 *   <li>多页面模块（CI/CD、部署、制品、数据库、报表、监控、日志、身份与权限、系统配置、审计日志等）
 *       自动收敛为二级可折叠文件夹，通过竖向引导线与缩进清晰区分层级；</li>
 *   <li>展开状态持久化到 `localStorage`，路由跳转时自动展开当前页面的祖先目录。</li>
 * </ul>
 */
import { ChevronDown, Search } from "lucide-react";
import { Fragment, useEffect, useMemo, useRef, useState } from "react";
import { Link, Outlet, useLocation, useNavigate } from "react-router-dom";

import type { ModuleNavItem } from "@/app/module-registry";
import { buildNavTree, findNavTrail, type NavTreeNode } from "@/app/nav-groups";
import { useModules } from "@/app/use-modules";
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from "@/components/ui/breadcrumb";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { FileTree, FileTreeFile, FileTreeFolder } from "@/components/ui/file-tree";
import { InboxBell } from "@/modules/notification";
import { TenantSwitcher } from "@/modules/tenant/components/TenantSwitcher";

const TREE_EXPANDED_KEY = "nexora.nav.tree.expanded";

/** 读取展开节点集合；存储不可用（隐私模式）时降级为「默认展开我的工作」。 */
function readExpanded(): Set<string> {
  try {
    const raw = localStorage.getItem(TREE_EXPANDED_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as unknown;
      if (Array.isArray(parsed)) {
        return new Set(parsed.filter((item): item is string => typeof item === "string"));
      }
    }
  } catch {
    // 降级到默认值，不阻塞渲染
  }
  return new Set(["work"]);
}

function writeExpanded(expanded: ReadonlySet<string>) {
  try {
    localStorage.setItem(TREE_EXPANDED_KEY, JSON.stringify([...expanded]));
  } catch {
    // 存储不可用时只在内存生效
  }
}

/** 当前路径命中的导航项（最长前缀优先），用于树节点高亮与面包屑。 */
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
  const navTree = useMemo(() => buildNavTree(navItems), [navItems]);
  const location = useLocation();
  const navigate = useNavigate();

  const [expanded, setExpanded] = useState<Set<string>>(readExpanded);
  const [query, setQuery] = useState("");
  const [searchOpen, setSearchOpen] = useState(false);
  const searchRef = useRef<HTMLInputElement>(null);

  const pathname = location.pathname.replace(/\/+$/, "") || "/";
  const activeItem = matchNavItem(navItems, pathname);
  const activeTrail = useMemo(
    () => findNavTrail(navTree, activeItem?.to),
    [navTree, activeItem?.to],
  );

  // 路由切换时自动展开当前页面的祖先目录，确保当前位置在侧栏树中可见
  const activeFolderKeySignature = activeTrail.folderKeys.join("|");
  useEffect(() => {
    if (!activeFolderKeySignature) {
      return;
    }
    const keys = activeFolderKeySignature.split("|");
    setExpanded((previous) => {
      if (keys.every((key) => previous.has(key))) {
        return previous;
      }
      const next = new Set(previous);
      for (const key of keys) {
        next.add(key);
      }
      writeExpanded(next);
      return next;
    });
  }, [activeFolderKeySignature]);

  const handleExpandedChange = (next: Set<string>) => {
    setExpanded(next);
    writeExpanded(next);
  };

  const results = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) {
      return navItems.slice(0, 8);
    }
    return navItems
      .filter(
        (item) =>
          item.label.toLowerCase().includes(keyword) || item.to.toLowerCase().includes(keyword),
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

  const go = (to: string) => {
    setSearchOpen(false);
    setQuery("");
    navigate(to);
  };

  const breadcrumbs =
    activeTrail.breadcrumbs.length > 0 ? activeTrail.breadcrumbs : [activeItem?.label ?? "工作台"];
  // 直接沿当前导航树取候选，沿用权限与模块启停过滤结果。
  const breadcrumbMenus: ModuleNavItem[][] = [];
  let level: readonly NavTreeNode[] = navTree;
  for (const key of activeTrail.folderKeys) {
    const folder = level.find((node) => node.type === "folder" && node.key === key);
    if (!folder || folder.type !== "folder") break;
    breadcrumbMenus.push(collectNavPages(folder.children));
    level = folder.children;
  }

  return (
    <div className="flex h-screen w-full bg-background text-foreground">
      <aside className="hidden w-64 shrink-0 flex-col border-r bg-sidebar md:flex">
        <div className="flex h-14 items-center gap-2 border-b px-4">
          <span className="grid size-5 place-items-center rounded bg-primary text-[10px] font-bold text-primary-foreground">
            N
          </span>
          <span className="text-sm font-semibold tracking-wide">Nexora</span>
        </div>
        <nav aria-label="主导航" className="flex-1 overflow-y-auto p-2">
          <FileTree
            expanded={expanded}
            onExpandedChange={handleExpandedChange}
            selectedPath={activeItem?.to}
          >
            {renderNavNodes(navTree, 0)}
          </FileTree>
        </nav>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-14 shrink-0 items-center gap-3 border-b px-4">
          <Breadcrumb aria-label="当前位置" className="min-w-0 overflow-hidden">
            <BreadcrumbList className="flex-nowrap">
              {breadcrumbs.map((label, index) => (
                <Fragment key={`${label}-${index}`}>
                  {index > 0 ? <BreadcrumbSeparator className="shrink-0" /> : null}
                  <BreadcrumbItem className="min-w-0">
                    {breadcrumbMenus[index] ? (
                      <DropdownMenu>
                        <DropdownMenuTrigger asChild>
                          <button
                            type="button"
                            className="inline-flex min-w-0 cursor-pointer items-center gap-1 rounded-sm transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                          >
                            <span className="truncate">{label}</span>
                            <ChevronDown className="size-3 shrink-0" aria-hidden="true" />
                          </button>
                        </DropdownMenuTrigger>
                        <DropdownMenuContent className="w-56">
                          {breadcrumbMenus[index].map((item) => (
                            <DropdownMenuItem key={item.to} asChild>
                              <Link
                                to={item.to}
                                aria-current={pathname === item.to ? "page" : undefined}
                              >
                                <item.icon aria-hidden="true" />
                                {item.label}
                              </Link>
                            </DropdownMenuItem>
                          ))}
                        </DropdownMenuContent>
                      </DropdownMenu>
                    ) : activeItem && pathname !== activeItem.to ? (
                      <BreadcrumbLink asChild className="truncate">
                        <Link to={activeItem.to}>{label}</Link>
                      </BreadcrumbLink>
                    ) : (
                      <BreadcrumbPage className="truncate">{label}</BreadcrumbPage>
                    )}
                  </BreadcrumbItem>
                </Fragment>
              ))}
            </BreadcrumbList>
          </Breadcrumb>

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

function collectNavPages(nodes: readonly NavTreeNode[]): ModuleNavItem[] {
  return nodes.flatMap((node) =>
    node.type === "folder" ? collectNavPages(node.children) : [node.item],
  );
}

function renderNavNodes(nodes: readonly NavTreeNode[], depth: number) {
  return nodes.map((node) => {
    if (node.type === "folder") {
      return (
        <FileTreeFolder
          key={node.key}
          path={node.key}
          name={node.label}
          badge={node.count}
          depth={depth}
        >
          {renderNavNodes(node.children, depth + 1)}
        </FileTreeFolder>
      );
    }

    return (
      <FileTreeFile
        key={node.key}
        path={node.item.to}
        name={node.label}
        icon={node.item.icon}
        renderItem={({ className, children, isSelected }) => (
          <Link
            to={node.item.to}
            aria-current={isSelected ? "page" : undefined}
            className={className}
          >
            {children}
          </Link>
        )}
      />
    );
  });
}
