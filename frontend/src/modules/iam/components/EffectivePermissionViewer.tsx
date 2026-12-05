/**
 * 生效权限点结构化查看器（用于「我的资料」等只读权限展示场景）。
 *
 * 将扁平的 `module[:subResource]:action` 权限码按模块与子资源分层归组，
 * 支持按权限码 / 模块名 / 中文说明实时检索，以及按高危权限筛选。
 * 当调用方具备 `iam:role:view` 时可传入后端权限注册表（`catalog`）补充中文说明与高危标记；
 * 无目录时退化为基于权限码本身的结构化展示，不触发额外接口请求。
 */
import { Search, ShieldAlert, X } from "lucide-react";
import { useMemo, useState } from "react";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

import { groupEffectivePermissions } from "../lib/permission-format";
import type { Permission } from "../types";

const ALL_MODULES = "__ALL__";

export interface EffectivePermissionViewerProps {
  /** 当前用户生效的权限点编码列表。 */
  permissions: readonly string[];
  /** 可选后端权限点注册表，用于补充中文说明与高危标记。 */
  catalog?: readonly Permission[];
  className?: string;
}

export function EffectivePermissionViewer({
  permissions,
  catalog,
  className,
}: EffectivePermissionViewerProps) {
  const [query, setQuery] = useState("");
  const [highRiskOnly, setHighRiskOnly] = useState(false);
  const [selectedModule, setSelectedModule] = useState<string>(ALL_MODULES);

  const allGroups = useMemo(
    () => groupEffectivePermissions(permissions, catalog),
    [permissions, catalog],
  );

  const totalCount = useMemo(
    () => allGroups.reduce((sum, group) => sum + group.totalCount, 0),
    [allGroups],
  );

  const totalHighRiskCount = useMemo(
    () => allGroups.reduce((sum, group) => sum + group.highRiskCount, 0),
    [allGroups],
  );

  const filteredGroups = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    return allGroups
      .map((group) => {
        const moduleMatched =
          keyword.length > 0 &&
          (group.moduleKey.toLowerCase().includes(keyword) ||
            group.moduleLabel.toLowerCase().includes(keyword));

        const nextSubGroups = group.subGroups
          .map((sub) => {
            const matchedItems = sub.items.filter((item) => {
              if (highRiskOnly && !item.highRisk) {
                return false;
              }
              if (!keyword || moduleMatched) {
                return true;
              }
              return (
                item.code.toLowerCase().includes(keyword) ||
                item.subResourceLabel.toLowerCase().includes(keyword) ||
                (item.description?.toLowerCase().includes(keyword) ?? false)
              );
            });
            return { ...sub, items: matchedItems };
          })
          .filter((sub) => sub.items.length > 0);

        const nextTotal = nextSubGroups.reduce((sum, sub) => sum + sub.items.length, 0);
        const nextHighRisk = nextSubGroups.reduce(
          (sum, sub) => sum + sub.items.filter((item) => item.highRisk).length,
          0,
        );

        return {
          ...group,
          totalCount: nextTotal,
          highRiskCount: nextHighRisk,
          subGroups: nextSubGroups,
        };
      })
      .filter((group) => group.totalCount > 0);
  }, [allGroups, query, highRiskOnly]);

  const filteredTotalCount = useMemo(
    () => filteredGroups.reduce((sum, group) => sum + group.totalCount, 0),
    [filteredGroups],
  );

  // 如果当前选中的模块在筛选结果里为空，自动回退到「全部模块」，避免误以为没有命中结果
  const effectiveSelectedModule =
    selectedModule !== ALL_MODULES &&
    filteredGroups.some((group) => group.moduleKey === selectedModule)
      ? selectedModule
      : ALL_MODULES;

  const visibleGroups =
    effectiveSelectedModule === ALL_MODULES
      ? filteredGroups
      : filteredGroups.filter((group) => group.moduleKey === effectiveSelectedModule);

  if (totalCount === 0) {
    return <p className="text-sm text-muted-foreground">暂无权限</p>;
  }

  return (
    <div className={cn("overflow-hidden rounded-lg border bg-background", className)}>
      {/* 顶栏：搜索 + 高危筛选 + 汇总 */}
      <div className="flex flex-wrap items-center gap-2 border-b bg-muted/30 px-3 py-2">
        <div className="relative min-w-48 flex-1">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索权限码、模块或中文说明…"
            aria-label="搜索生效权限点"
            className="h-8 bg-background pl-8 pr-7 text-xs"
          />
          {query ? (
            <button
              type="button"
              onClick={() => setQuery("")}
              aria-label="清空权限搜索"
              className="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
            >
              <X className="size-3.5" />
            </button>
          ) : null}
        </div>

        {totalHighRiskCount > 0 ? (
          <Button
            type="button"
            size="sm"
            variant={highRiskOnly ? "destructive" : "outline"}
            onClick={() => setHighRiskOnly((prev) => !prev)}
            className="h-8 gap-1 text-xs"
          >
            <ShieldAlert className="size-3.5" />
            仅看高危（{totalHighRiskCount}）
          </Button>
        ) : null}

        <span className="ml-auto text-xs text-muted-foreground">
          {filteredTotalCount === totalCount
            ? `共 ${totalCount} 项 · ${allGroups.length} 个模块`
            : `命中 ${filteredTotalCount} / ${totalCount} 项 · ${filteredGroups.length} 个模块`}
        </span>
      </div>

      {/* 主体：左侧模块目录 + 右侧结构化权限明细 */}
      {filteredGroups.length === 0 ? (
        <div className="flex h-40 flex-col items-center justify-center gap-2 text-xs text-muted-foreground">
          <p>没有匹配的权限点</p>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={() => {
              setQuery("");
              setHighRiskOnly(false);
            }}
          >
            重置筛选
          </Button>
        </div>
      ) : (
        <div className="flex flex-col sm:h-[480px] sm:flex-row">
          {/* 左侧模块索引 */}
          <div
            role="tablist"
            aria-label="按模块筛选权限"
            className="flex shrink-0 gap-1 overflow-x-auto border-b bg-muted/15 p-2 sm:w-52 sm:flex-col sm:overflow-x-hidden sm:overflow-y-auto sm:border-r sm:border-b-0"
          >
            <button
              type="button"
              role="tab"
              aria-selected={effectiveSelectedModule === ALL_MODULES}
              onClick={() => setSelectedModule(ALL_MODULES)}
              className={cn(
                "flex shrink-0 items-center justify-between gap-2 rounded-md px-2.5 py-1.5 text-left text-xs transition-colors sm:w-full",
                effectiveSelectedModule === ALL_MODULES
                  ? "bg-primary font-medium text-primary-foreground"
                  : "text-foreground/80 hover:bg-accent hover:text-foreground",
              )}
            >
              <span className="truncate">全部模块</span>
              <span
                className={cn(
                  "shrink-0 rounded px-1.5 py-0.5 text-[11px] tabular-nums",
                  effectiveSelectedModule === ALL_MODULES
                    ? "bg-primary-foreground/15 text-primary-foreground"
                    : "bg-muted text-muted-foreground",
                )}
              >
                {filteredTotalCount}
              </span>
            </button>

            <div className="my-1 hidden border-t sm:block" />

            {filteredGroups.map((group) => {
              const active = effectiveSelectedModule === group.moduleKey;
              return (
                <button
                  key={group.moduleKey}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => setSelectedModule(group.moduleKey)}
                  className={cn(
                    "flex shrink-0 items-center justify-between gap-2 rounded-md px-2.5 py-1.5 text-left text-xs transition-colors sm:w-full",
                    active
                      ? "bg-primary font-medium text-primary-foreground"
                      : "text-foreground/80 hover:bg-accent hover:text-foreground",
                  )}
                >
                  <span className="flex min-w-0 items-center gap-1.5">
                    <span className="truncate">{group.moduleLabel}</span>
                    <span
                      className={cn(
                        "hidden truncate font-mono text-[10px] sm:inline",
                        active ? "text-primary-foreground/75" : "text-muted-foreground/75",
                      )}
                    >
                      {group.moduleKey}
                    </span>
                  </span>
                  <span className="flex shrink-0 items-center gap-1">
                    {group.highRiskCount > 0 ? (
                      <span
                        title={`包含 ${group.highRiskCount} 项高危权限`}
                        className={cn(
                          "size-1.5 rounded-full",
                          active ? "bg-primary-foreground" : "bg-destructive",
                        )}
                      />
                    ) : null}
                    <span
                      className={cn(
                        "rounded px-1.5 py-0.5 text-[11px] tabular-nums",
                        active
                          ? "bg-primary-foreground/15 text-primary-foreground"
                          : "bg-muted text-muted-foreground",
                      )}
                    >
                      {group.totalCount}
                    </span>
                  </span>
                </button>
              );
            })}
          </div>

          {/* 右侧权限明细 */}
          <div className="min-w-0 flex-1 space-y-5 overflow-y-auto p-3.5">
            {visibleGroups.map((group) => (
              <section key={group.moduleKey} className="space-y-2.5">
                <div className="flex items-center gap-2 border-b pb-1.5">
                  <h3 className="text-xs font-semibold text-foreground">{group.moduleLabel}</h3>
                  <span className="font-mono text-[11px] text-muted-foreground">
                    {group.moduleKey}
                  </span>
                  <Badge variant="secondary" className="ml-auto h-5 px-1.5 text-[11px] font-normal">
                    {group.totalCount} 项
                  </Badge>
                </div>

                <div className="space-y-3">
                  {group.subGroups.map((sub) => {
                    // 当模块下只有一个「基础」分组时不重复展示二级小标题
                    const showSubHeading = group.subGroups.length > 1 || sub.rawKey !== null;
                    return (
                      <div key={sub.key} className="space-y-1.5">
                        {showSubHeading ? (
                          <div className="flex items-center gap-1.5 text-[11px] font-medium text-muted-foreground">
                            <span>{sub.label}</span>
                            {sub.rawKey ? (
                              <span className="font-mono text-[10px] opacity-75">{sub.rawKey}</span>
                            ) : null}
                          </div>
                        ) : null}

                        <div className="grid grid-cols-1 gap-1.5 lg:grid-cols-2">
                          {sub.items.map((item) => (
                            <div
                              key={item.code}
                              className="flex items-start justify-between gap-2 rounded-md border bg-card/60 px-2.5 py-1.5"
                            >
                              <div className="min-w-0">
                                <p className="truncate font-mono text-xs font-medium text-foreground">
                                  {item.code}
                                </p>
                                {item.description ? (
                                  <p className="mt-0.5 text-xs text-muted-foreground">
                                    {item.description}
                                  </p>
                                ) : null}
                              </div>
                              {item.highRisk ? (
                                <Badge variant="destructive" className="shrink-0 text-[10px]">
                                  高危
                                </Badge>
                              ) : null}
                            </div>
                          ))}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </section>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
