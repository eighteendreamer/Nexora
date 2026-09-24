import type { ComponentProps } from "react";

import { cn } from "cn";

/**
 * 多行文本输入（**M08 局部补齐的一个 UI 原语**）。
 *
 * ## 为什么不是 `@/components/ui/textarea`
 *
 * `src/components/ui/` 里**没有 `textarea`**（只有 alert / badge / button / card /
 * dialog / dropdown-menu / input / label / select / separator / skeleton / switch /
 * table / tabs）。本次交付的硬约束是「只新增 task 模块下的文件、不新增依赖」，
 * 因此把这一层放在模块内，并**照抄 `Input` 的类名**保证观感一致
 * （同一套圆角、边框、焦点环、禁用态与 `aria-invalid` 处理）。
 *
 * ## 与 M07 的 `RequirementTextarea` 是同一份实现
 *
 * 类名逐字相同。**没有上提到共享目录**：上提必须改 M07 的文件（或新增
 * `src/components/ui/textarea.tsx`），而本次交付的硬约束是不动其它模块的文件。
 * 代价是两个模块各有一份 20 行的类名串；收益是不产生跨模块的改动。
 * 这与 `permissions.ts` 里「角色等级比较不上提」是同一取舍
 * （见 `../permissions.ts` 的跨模块待办注释）。
 *
 * ## 这里**没有** Markdown 渲染
 *
 * 决策 D108 要求「正文渲染必须转义」。前端**没有任何 Markdown 或净化库**，
 * 因此本模块的呈现方式是**纯文本 + `whitespace-pre-wrap`**：
 *
 * - `whitespace-pre-wrap` 保留换行与缩进，让 Markdown 源码至少是「可读的」；
 * - React 默认把字符串按文本节点渲染，**天然转义**，不存在 XSS 面；
 * - 不引入渲染库 = 不引入需要同步维护的净化配置。
 *
 * 任务页有 5 处需要多行输入：描述、打回理由、取消理由、重开理由、评论。
 * 各写一份 `className` 必然漂移，因此只留这一处。
 */
export function TaskTextarea({ className, ...props }: ComponentProps<"textarea">) {
  return (
    <textarea
      data-slot="task-textarea"
      className={cn(
        "min-h-20 w-full min-w-0 rounded-lg border border-input bg-transparent px-2.5 py-2 text-base transition-colors outline-none placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 disabled:pointer-events-none disabled:cursor-not-allowed disabled:bg-input/50 disabled:opacity-50 aria-invalid:border-destructive aria-invalid:ring-3 aria-invalid:ring-destructive/20 md:text-sm dark:bg-input/30 dark:disabled:bg-input/80",
        className,
      )}
      {...props}
    />
  );
}
