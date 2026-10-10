import type { ComponentProps } from "react";

import { cn } from "cn";

/**
 * 多行文本输入（**M20 局部补齐的一个 UI 原语**）。
 *
 * ## 为什么不是 `@/components/ui/textarea`
 *
 * `src/components/ui/` 里**没有 `textarea`**，而 `07-ui-pages.md` §六 有一条硬约束：
 * 「**不新增 `components/ui/` 下的组件**」——
 * 为一个界面引入新的 shadcn 组件会让本模块成为「ui 目录的第二个来源」。
 * 因此这一层放在**模块内**，并**照抄 `Input` 的类名**保证观感一致。
 *
 * ⚠️ 与 M07 的 `RequirementTextarea` 是**同一处理**（不是重复造轮子：
 * 那是需求模块的局部原语，本模块不该 import 它 —— 跨模块引用实现类会打破边界）。
 *
 * ## ⚠️ 这里**没有** Monaco（`07` §六 明确写了「不引 Monaco」）
 *
 * 模板正文是**纯文本 + `${变量}` 替换**（`01` D104），不是代码。
 * 引 Monaco 会让「模板正文」看起来像「可以写代码的地方」——
 * 而 D104 的边界正是「**不做模板语言**」。
 */
export function NotificationTextarea({ className, ...props }: ComponentProps<"textarea">) {
  return (
    <textarea
      data-slot="notification-textarea"
      className={cn(
        "min-h-20 w-full min-w-0 rounded-lg border border-input bg-transparent px-2.5 py-2 font-mono text-sm transition-colors outline-none placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 disabled:pointer-events-none disabled:cursor-not-allowed disabled:bg-input/50 disabled:opacity-50 aria-invalid:border-destructive aria-invalid:ring-3 aria-invalid:ring-destructive/20 dark:bg-input/30 dark:disabled:bg-input/80",
        className,
      )}
      {...props}
    />
  );
}
