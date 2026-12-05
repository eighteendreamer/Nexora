import * as React from "react";
import { ChevronRightIcon, FileIcon, FolderIcon, FolderOpenIcon } from "lucide-react";

import { Button, buttonVariants } from "@/components/ui/button";
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from "@/components/ui/collapsible";
import { cn } from "@/lib/utils";

interface FileTreeContextValue {
  expandedPaths: ReadonlySet<string>;
  togglePath: (path: string) => void;
  selectedPath?: string;
  onSelect?: (path: string) => void;
}

const FileTreeContext = React.createContext<FileTreeContextValue | null>(null);

function useFileTreeContext() {
  const ctx = React.useContext(FileTreeContext);
  if (!ctx) {
    throw new Error("FileTreeFolder and FileTreeFile must be rendered inside <FileTree>.");
  }
  return ctx;
}

export interface FileTreeProps extends Omit<React.ComponentProps<"div">, "onSelect"> {
  /** 受控展开集合；省略时由组件内部管理。 */
  expanded?: ReadonlySet<string>;
  /** 非受控初始展开集合。 */
  defaultExpanded?: Iterable<string>;
  /** 展开状态变化回调。 */
  onExpandedChange?: (expanded: Set<string>) => void;
  /** 当前选中的节点路径。 */
  selectedPath?: string;
  /** 选中文件节点时的回调。 */
  onSelect?: (path: string) => void;
}

function FileTree({
  expanded,
  defaultExpanded,
  onExpandedChange,
  selectedPath,
  onSelect,
  className,
  children,
  ...props
}: FileTreeProps) {
  const [internalExpanded, setInternalExpanded] = React.useState<Set<string>>(
    () => new Set(defaultExpanded),
  );

  const expandedPaths = expanded ?? internalExpanded;

  const togglePath = React.useCallback(
    (path: string) => {
      const next = new Set(expandedPaths);
      if (next.has(path)) {
        next.delete(path);
      } else {
        next.add(path);
      }
      if (expanded === undefined) {
        setInternalExpanded(next);
      }
      onExpandedChange?.(next);
    },
    [expanded, expandedPaths, onExpandedChange],
  );

  const contextValue = React.useMemo<FileTreeContextValue>(
    () => ({
      expandedPaths,
      togglePath,
      selectedPath,
      onSelect,
    }),
    [expandedPaths, togglePath, selectedPath, onSelect],
  );

  return (
    <FileTreeContext.Provider value={contextValue}>
      <div
        role="tree"
        data-slot="file-tree"
        className={cn("flex flex-col gap-0.5 text-sm select-none", className)}
        {...props}
      >
        {children}
      </div>
    </FileTreeContext.Provider>
  );
}

export interface FileTreeFolderProps {
  /** 节点唯一路径标识（用于展开状态追踪）。 */
  path: string;
  /** 文件夹显示名称。 */
  name: string;
  /** 可选右侧数量/标签。 */
  badge?: React.ReactNode;
  /** 可选自定义收起态图标。 */
  icon?: React.ComponentType<{ className?: string }>;
  /** 可选自定义展开态图标。 */
  openIcon?: React.ComponentType<{ className?: string }>;
  /** 文件夹所在层级（0 表示顶层分组，用于区分视觉权重）。 */
  depth?: number;
  className?: string;
  triggerClassName?: string;
  children?: React.ReactNode;
}

function FileTreeFolder({
  path,
  name,
  badge,
  icon: ClosedIcon = FolderIcon,
  openIcon: OpenIcon = FolderOpenIcon,
  depth = 0,
  className,
  triggerClassName,
  children,
}: FileTreeFolderProps) {
  const { expandedPaths, togglePath } = useFileTreeContext();
  const isExpanded = expandedPaths.has(path);
  const Icon = isExpanded ? OpenIcon : ClosedIcon;

  return (
    <Collapsible
      open={isExpanded}
      onOpenChange={() => togglePath(path)}
      data-slot="file-tree-folder"
      className={cn("group/folder", depth === 0 && "mb-1", className)}
    >
      <CollapsibleTrigger asChild>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          role="treeitem"
          aria-expanded={isExpanded}
          data-depth={depth}
          className={cn(
            "h-8 w-full justify-start gap-1.5 rounded-md px-2 font-normal transition-colors hover:bg-accent hover:text-foreground aria-expanded:bg-transparent aria-expanded:hover:bg-accent",
            depth === 0
              ? "text-xs font-semibold text-foreground/90"
              : "text-[13px] font-medium text-foreground/85",
            triggerClassName,
          )}
        >
          <ChevronRightIcon
            className={cn(
              "size-3.5 shrink-0 text-muted-foreground transition-transform duration-150",
              isExpanded && "rotate-90",
            )}
          />
          <Icon className="size-3.5 shrink-0 text-muted-foreground" />
          <span className="truncate">{name}</span>
          {badge !== undefined ? (
            <span className="ml-auto shrink-0 text-[11px] font-normal text-muted-foreground/80">
              {badge}
            </span>
          ) : null}
        </Button>
      </CollapsibleTrigger>
      <CollapsibleContent data-slot="file-tree-folder-content">
        <div
          role="group"
          className="ml-3.5 mt-0.5 flex flex-col gap-0.5 border-l border-border/75 pl-2.5"
        >
          {children}
        </div>
      </CollapsibleContent>
    </Collapsible>
  );
}

export interface FileTreeFileProps {
  /** 文件唯一路径标识（用于选中态匹配）。 */
  path: string;
  /** 文件显示名称。 */
  name: string;
  /** 可选自定义图标（默认使用 FileIcon）。 */
  icon?: React.ComponentType<{ className?: string }>;
  /** 同级存在文件夹时预留折叠箭头宽度，使文件图标与同级文件夹图标垂直对齐。 */
  alignWithFolders?: boolean;
  className?: string;
  onClick?: () => void;
  /** 可选渲染器（如接入路由 `<Link>`），保留原生链接行为。 */
  renderItem?: (props: {
    className: string;
    children: React.ReactNode;
    isSelected: boolean;
    onClick: () => void;
  }) => React.ReactNode;
}

function FileTreeFile({
  path,
  name,
  icon: Icon = FileIcon,
  alignWithFolders = false,
  className,
  onClick,
  renderItem,
}: FileTreeFileProps) {
  const { selectedPath, onSelect } = useFileTreeContext();
  const isSelected = selectedPath === path;

  const handleSelect = () => {
    onSelect?.(path);
    onClick?.();
  };

  const itemClassName = cn(
    buttonVariants({ variant: "ghost", size: "sm" }),
    "h-8 w-full justify-start gap-1.5 rounded-md px-2 text-[13px] font-normal transition-colors",
    isSelected
      ? "bg-primary font-medium text-primary-foreground hover:bg-primary/90 hover:text-primary-foreground"
      : "text-foreground/80 hover:bg-accent hover:text-foreground",
    className,
  );

  const content = (
    <>
      {alignWithFolders ? <span className="size-3.5 shrink-0" aria-hidden="true" /> : null}
      <Icon
        className={cn(
          "size-3.5 shrink-0",
          isSelected ? "text-primary-foreground" : "text-muted-foreground",
        )}
      />
      <span className="truncate">{name}</span>
    </>
  );

  if (renderItem) {
    return (
      <div role="treeitem" aria-selected={isSelected} data-slot="file-tree-file">
        {renderItem({
          className: itemClassName,
          children: content,
          isSelected,
          onClick: handleSelect,
        })}
      </div>
    );
  }

  return (
    <Button
      type="button"
      variant="ghost"
      size="sm"
      role="treeitem"
      aria-selected={isSelected}
      data-slot="file-tree-file"
      onClick={handleSelect}
      className={itemClassName}
    >
      {content}
    </Button>
  );
}

export { FileTree, FileTreeFile, FileTreeFolder };
