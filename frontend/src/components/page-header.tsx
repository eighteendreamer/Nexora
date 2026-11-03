import type { ReactNode } from "react";

import { cn } from "@/lib/utils";

/**
 * 页面标题区。
 *
 * <h2>⚠️ 为什么必须是一个组件</h2>
 *
 * 改造前 93 个页面各自写 `<h1 className="text-lg font-semibold">` + 一段说明 +
 * 右侧按钮，于是同一个层级的东西在**每页高度不同**（说明文字长的页面把标题挤上去，
 * 短的页面又显得空）。统一成一个组件之后，「标题多大、说明几行、按钮在哪」
 * 只有一处定义。
 *
 * <h2>⚠️ 说明文字限制一行</h2>
 *
 * 说明是**辅助信息**，不是正文。改造前 `audit/logs` 的说明长到占满半行宽度，
 * 把「筛选区」整体往下推了 20px —— 一屏只能看到 3 条记录。
 * 超长说明请改写，而不是让它换行。
 */
export interface PageHeaderProps {
  /** 页面标题。 */
  title: string;
  /** 一句话说明（可选，**请控制在 60 字以内**，超长会被省略）。 */
  description?: string;
  /** 右侧操作区（最多两个主操作，其余收进「更多」）。 */
  actions?: ReactNode;
  /** 标题上方的面包屑位（可选）。 */
  breadcrumb?: ReactNode;
  className?: string;
}

export function PageHeader({
  title,
  description,
  actions,
  breadcrumb,
  className,
}: PageHeaderProps) {
  return (
    <div className={cn("mb-4 flex items-start gap-4", className)}>
      <div className="min-w-0 flex-1">
        {breadcrumb ? <div className="mb-1.5">{breadcrumb}</div> : null}
        <h1 className="truncate text-xl font-semibold tracking-tight">{title}</h1>
        {description ? (
          <p
            className="mt-1 truncate text-[13px] text-muted-foreground"
            title={description}
          >
            {description}
          </p>
        ) : null}
      </div>
      {actions ? <div className="flex shrink-0 items-center gap-2">{actions}</div> : null}
    </div>
  );
}
