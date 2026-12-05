/**
 * 生效权限树查看器（用于「我的资料」等只读权限展示场景）。
 *
 * 复用 shadcn/ui Radix `Collapsible` 树形视觉语法，将扁平权限码组织为：
 * 「业务域（我的工作 / 研发交付 / 运维观测 / 平台管理）→ 模块 → 子资源（≥2 项）→ 权限点」
 * 四级可折叠权限树，支持关键词实时检索、高危过滤与一键展开/收起。
 */
import {
  ChevronRightIcon,
  ChevronsDownUp,
  ChevronsUpDown,
  FolderIcon,
  FolderOpenIcon,
  KeyRound,
  Search,
  ShieldAlert,
  X,
} from "lucide-react";
import { useMemo, useState } from "react";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from "@/components/ui/collapsible";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

import {
  buildPermissionTree,
  collectPermissionFolderIds,
  filterPermissionTree,
  type PermissionTreeFolderNode,
  type PermissionTreeLeafNode,
  type PermissionTreeNode,
} from "../lib/permission-format";
import type { Permission } from "../types";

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

  const fullTree = useMemo(() => buildPermissionTree(permissions, catalog), [permissions, catalog]);

  // 默认只展开第一个顶层业务域（与侧边栏保持一致），避免一屏堆满
  const defaultExpandedIds = useMemo(
    () => (fullTree.length > 0 ? [fullTree[0].id] : []),
    [fullTree],
  );
  const [manualExpanded, setManualExpanded] = useState<Set<string> | null>(null);

  const totalCount = useMemo(
    () => fullTree.reduce((sum, domain) => sum + domain.totalCount, 0),
    [fullTree],
  );

  const totalModuleCount = useMemo(
    () => fullTree.reduce((sum, domain) => sum + domain.children.length, 0),
    [fullTree],
  );

  const totalHighRiskCount = useMemo(
    () => fullTree.reduce((sum, domain) => sum + domain.highRiskCount, 0),
    [fullTree],
  );

  const isFiltering = query.trim().length > 0 || highRiskOnly;

  const visibleTree = useMemo(
    () => (isFiltering ? filterPermissionTree(fullTree, query, highRiskOnly) : fullTree),
    [fullTree, isFiltering, query, highRiskOnly],
  );

  const visibleCount = useMemo(
    () => visibleTree.reduce((sum, domain) => sum + domain.totalCount, 0),
    [visibleTree],
  );

  const allVisibleFolderIds = useMemo(() => collectPermissionFolderIds(visibleTree), [visibleTree]);

  // 检索或高危筛选生效时默认自动展开全部命中分支，清空筛选后恢复手动折叠态
  const expandedSet = useMemo(() => {
    if (isFiltering) {
      return new Set(allVisibleFolderIds);
    }
    return manualExpanded ?? new Set(defaultExpandedIds);
  }, [isFiltering, allVisibleFolderIds, manualExpanded, defaultExpandedIds]);

  const toggleFolder = (id: string) => {
    const base = new Set(expandedSet);
    if (base.has(id)) {
      base.delete(id);
    } else {
      base.add(id);
    }
    setManualExpanded(base);
  };

  const expandAll = () => {
    setManualExpanded(new Set(allVisibleFolderIds));
  };

  const collapseAll = () => {
    setManualExpanded(new Set());
  };

  const allExpanded =
    allVisibleFolderIds.length > 0 && allVisibleFolderIds.every((id) => expandedSet.has(id));

  if (totalCount === 0) {
    return <p className="text-sm text-muted-foreground">暂无权限</p>;
  }

  return (
    <div className={cn("overflow-hidden rounded-lg border bg-background", className)}>
      {/* 顶栏：搜索 + 高危筛选 + 全部展开/收起 + 汇总 */}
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

        {!isFiltering ? (
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={allExpanded ? collapseAll : expandAll}
            className="h-8 gap-1 text-xs"
          >
            {allExpanded ? (
              <>
                <ChevronsDownUp className="size-3.5" />
                全部收起
              </>
            ) : (
              <>
                <ChevronsUpDown className="size-3.5" />
                全部展开
              </>
            )}
          </Button>
        ) : null}

        <span className="ml-auto text-xs text-muted-foreground">
          {visibleCount === totalCount
            ? `共 ${totalCount} 项 · ${totalModuleCount} 个模块`
            : `命中 ${visibleCount} / ${totalCount} 项`}
        </span>
      </div>

      {/* 权限树主体 */}
      {visibleTree.length === 0 ? (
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
        <div
          role="tree"
          aria-label="生效权限树"
          className="max-h-[520px] space-y-1 overflow-y-auto p-2.5"
        >
          {visibleTree.map((domainNode) => (
            <PermissionTreeFolder
              key={domainNode.id}
              node={domainNode}
              depth={0}
              expandedSet={expandedSet}
              onToggle={toggleFolder}
            />
          ))}
        </div>
      )}
    </div>
  );
}

function PermissionTreeFolder({
  node,
  depth,
  expandedSet,
  onToggle,
}: {
  node: PermissionTreeFolderNode;
  depth: number;
  expandedSet: ReadonlySet<string>;
  onToggle: (id: string) => void;
}) {
  const isExpanded = expandedSet.has(node.id);
  const FolderGraphic = isExpanded ? FolderOpenIcon : FolderIcon;
  const hasSiblingFolders = node.children.some((child) => child.type === "folder");

  return (
    <Collapsible
      open={isExpanded}
      onOpenChange={() => onToggle(node.id)}
      className={cn("group/folder", depth === 0 && "mb-1")}
    >
      <CollapsibleTrigger asChild>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          role="treeitem"
          aria-expanded={isExpanded}
          className={cn(
            "h-8 w-full justify-start gap-1.5 rounded-md px-2 transition-colors hover:bg-accent hover:text-foreground aria-expanded:bg-transparent aria-expanded:hover:bg-accent",
            depth === 0
              ? "text-xs font-semibold text-foreground"
              : depth === 1
                ? "text-[13px] font-medium text-foreground/90"
                : "text-xs font-medium text-muted-foreground",
          )}
        >
          <ChevronRightIcon className="size-3.5 shrink-0 text-muted-foreground transition-transform duration-150 group-data-[state=open]/folder:rotate-90" />
          <FolderGraphic className="size-3.5 shrink-0 text-muted-foreground" />
          <span className="truncate">{node.label}</span>
          {node.code ? (
            <span className="truncate font-mono text-[11px] font-normal text-muted-foreground/80">
              {node.code}
            </span>
          ) : null}

          <span className="ml-auto flex shrink-0 items-center gap-1.5">
            {node.highRiskCount > 0 ? (
              <span
                title={`包含 ${node.highRiskCount} 项高危权限`}
                className="inline-flex items-center gap-1 rounded bg-destructive/10 px-1.5 py-0.5 text-[10px] font-medium text-destructive"
              >
                高危 {node.highRiskCount}
              </span>
            ) : null}
            <span className="rounded bg-muted px-1.5 py-0.5 text-[11px] font-normal tabular-nums text-muted-foreground">
              {node.totalCount} 项
            </span>
          </span>
        </Button>
      </CollapsibleTrigger>

      <CollapsibleContent>
        <div
          role="group"
          className="ml-3.5 mt-0.5 flex flex-col gap-0.5 border-l border-border/75 pl-2.5"
        >
          {node.children.map((child) => (
            <PermissionTreeBranch
              key={child.id}
              node={child}
              depth={depth + 1}
              alignWithFolders={hasSiblingFolders}
              expandedSet={expandedSet}
              onToggle={onToggle}
            />
          ))}
        </div>
      </CollapsibleContent>
    </Collapsible>
  );
}

function PermissionTreeBranch({
  node,
  depth,
  alignWithFolders,
  expandedSet,
  onToggle,
}: {
  node: PermissionTreeNode;
  depth: number;
  alignWithFolders: boolean;
  expandedSet: ReadonlySet<string>;
  onToggle: (id: string) => void;
}) {
  if (node.type === "folder") {
    return (
      <PermissionTreeFolder
        node={node}
        depth={depth}
        expandedSet={expandedSet}
        onToggle={onToggle}
      />
    );
  }
  return <PermissionTreeLeaf node={node} alignWithFolders={alignWithFolders} />;
}

function PermissionTreeLeaf({
  node,
  alignWithFolders,
}: {
  node: PermissionTreeLeafNode;
  alignWithFolders: boolean;
}) {
  const { item } = node;
  const Icon = item.highRisk ? ShieldAlert : KeyRound;

  return (
    <div
      role="treeitem"
      aria-selected={false}
      className="flex items-start gap-2 rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-muted/50"
    >
      {alignWithFolders ? <span className="size-3.5 shrink-0" aria-hidden="true" /> : null}
      <Icon
        className={cn(
          "mt-0.5 size-3.5 shrink-0",
          item.highRisk ? "text-destructive" : "text-muted-foreground/80",
        )}
      />
      <div className="flex min-w-0 flex-1 flex-col gap-0.5 sm:flex-row sm:items-baseline sm:gap-2.5">
        <span className="flex shrink-0 items-center gap-1.5">
          <span className="font-mono font-medium text-foreground">{item.code}</span>
          {item.highRisk ? (
            <Badge variant="destructive" className="h-4 px-1 text-[10px]">
              高危
            </Badge>
          ) : null}
        </span>
        {item.description ? (
          <span className="text-muted-foreground">{item.description}</span>
        ) : null}
      </div>
    </div>
  );
}
