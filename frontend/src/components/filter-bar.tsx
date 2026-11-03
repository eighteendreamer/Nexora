import type { ReactNode } from "react";

import { cn } from "@/lib/utils";

/**
 * 筛选条：**单行**，高度上限 64px。
 *
 * <h2>⚠️ 为什么要限高</h2>
 *
 * 改造前三种形态并存：`/projects` 约 100px（卡片内三字段）、`/audit/logs` **250px**
 * （两行八字段，比表格首屏还高）、`/iam/users` 单行两字段。同一类页面高度差 2.5 倍，
 * 用户的「列表页」心智模型无法建立。
 *
 * 规则：**超过 4 个字段就折叠**，第 5 个起放进「更多筛选」。折叠而不是换行 ——
 * 换行会把高度变成「字段数 × 行高」，没有上限。
 */
export interface FilterBarProps {
  /** 筛选字段（建议 ≤ 4 个；更多请用 `more`）。 */
  children: ReactNode;
  /** 折叠区（点「更多筛选」后展开）。 */
  more?: ReactNode;
  /** 右端的汇总文案，如「共 137 个项目」。 */
  summary?: ReactNode;
  /** 右端的操作按钮（查询 / 重置）。 */
  actions?: ReactNode;
  className?: string;
}

export function FilterBar({ children, more, summary, actions, className }: FilterBarProps) {
  return (
    <div className={cn("mb-3 rounded-lg border bg-card", className)}>
      <div className="flex min-h-14 flex-wrap items-center gap-2 px-3 py-2">
        {children}
        <div className="ml-auto flex items-center gap-2">
          {summary ? (
            <span className="whitespace-nowrap text-xs text-muted-foreground">{summary}</span>
          ) : null}
          {actions}
        </div>
      </div>
      {more ? (
        <details className="group border-t px-3">
          <summary className="flex h-9 cursor-pointer list-none items-center gap-1.5 text-xs text-muted-foreground hover:text-foreground">
            <span className="transition-transform group-open:rotate-90">▸</span>
            更多筛选
          </summary>
          <div className="flex flex-wrap items-center gap-2 pb-3">{more}</div>
        </details>
      ) : null}
    </div>
  );
}

/**
 * 单个筛选字段：`标签 + 控件` 横排。
 *
 * ⚠️ 标签在左、控件在右（不是上下堆叠）—— 上下堆叠会让每个字段占 56px，
 * 四个字段就 224px，单行约束立刻失效。
 *
 * ⚠️ **必须保留 `htmlFor`**：现有页面的测试大量用 `getByLabelText("范围")` 定位控件。
 * 用 `<label>` 直接包裹 `SelectTrigger`（它渲染成 `<button>`）不会建立 label 关联，
 * 那批测试会一起红 —— 而它们红的原因是「可访问性标签丢了」，不是「功能坏了」。
 */
export function FilterField({
  label,
  htmlFor,
  children,
  className,
}: {
  label: string;
  htmlFor?: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("flex items-center gap-1.5 whitespace-nowrap", className)}>
      {/* ⚠️ `shrink-0` 不能省：主区字段多时 label 会被 flex 压成半个词
          （实测「优先级」显示成「优先」），而标签截断比换行更难被发现。 */}
      <label htmlFor={htmlFor} className="shrink-0 text-xs text-muted-foreground">
        {label}
      </label>
      {children}
    </div>
  );
}
