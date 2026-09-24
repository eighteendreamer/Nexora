import { Skeleton } from "@/components/ui/skeleton";

/**
 * 任务相关页面的骨架屏（列表 / 详情 / 树 / 看板四种形态）。
 *
 * ## 为什么不做「一个通用的骨架」
 *
 * 骨架屏的作用是**让布局在加载时不跳动**。若所有页面都用「5 条等高的横条」，
 * 看板加载完会从 5 条横条变成「4 列卡片」，页面高度变化剧烈，
 * 用户会失去「我刚才在看哪里」的位置感。因此按页面形态给出不同的骨架，
 * 代价是几十行，收益是加载过程不跳。
 *
 * `07-ui-pages.md` §6.1 要求「每个页面都必须有三态」，骨架屏是加载态的载体。
 */
export interface TaskSkeletonProps {
  variant: "list" | "detail" | "tree" | "board";
  /** 行数 / 卡片数（`list` / `tree` / `board` 用），默认按形态取值。 */
  rows?: number;
}

export function TaskSkeleton({ variant, rows }: TaskSkeletonProps) {
  if (variant === "detail") {
    return (
      <div className="space-y-4">
        <div className="flex flex-wrap items-center gap-3">
          <Skeleton className="h-6 w-28" />
          <Skeleton className="h-6 w-16" />
          <Skeleton className="h-6 w-72" />
          <Skeleton className="h-7 w-20" />
          <Skeleton className="h-7 w-24" />
        </div>
        <Skeleton className="h-4 w-96" />
        <Skeleton className="h-8 w-80" />
        <div className="flex gap-2">
          <Skeleton className="h-7 w-16" />
          <Skeleton className="h-7 w-16" />
          <Skeleton className="h-7 w-16" />
          <Skeleton className="h-7 w-20" />
        </div>
        <Skeleton className="h-40 w-full" />
      </div>
    );
  }

  if (variant === "tree") {
    const count = rows ?? 6;
    return (
      <div className="space-y-2">
        {Array.from({ length: count }, (_, index) => (
          // 缩进按行号取模模拟三层树，让加载态就呈现出「这是一棵树」
          <Skeleton key={index} className="h-8" style={{ marginLeft: `${(index % 3) * 24}px` }} />
        ))}
      </div>
    );
  }

  if (variant === "board") {
    return (
      <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        {Array.from({ length: 4 }, (_, column) => (
          <div key={column} className="space-y-2">
            <Skeleton className="h-6 w-24" />
            {Array.from({ length: 3 }, (_, card) => (
              <Skeleton key={card} className="h-20 w-full" />
            ))}
          </div>
        ))}
      </div>
    );
  }

  const count = rows ?? 5;
  return (
    <div className="space-y-2">
      {Array.from({ length: count }, (_, index) => (
        <Skeleton key={index} className="h-9 w-full" />
      ))}
    </div>
  );
}
