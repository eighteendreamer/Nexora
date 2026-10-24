import * as React from "react";
import { ChevronLeft, ChevronRight, MoreHorizontal } from "lucide-react";
import { cn } from "cn";

import { Button, buttonVariants } from "@/components/ui/button";

/**
 * 分页原语（shadcn/ui 官方 `pagination`，实施文档 §35 的标准组件）。
 *
 * <h2>⚠️ 为什么需要它（2026-10-25 补）</h2>
 * <p>§35「页面组件统一规则」把 {@code Pagination} 列在**优先使用 shadcn/ui** 的清单里，
 * 但本仓库的 {@code components/ui/} 此前**没有它** —— 于是 **13 处各自实现**了
 * 「上一页 / 下一页」按钮（涉及 9 个模块），且**行为已经分叉**：
 * 有的用 {@code Math.max(1, page - 1)} 做兜底、有的直接 {@code page - 1}；
 * 两处（testcase）**连 shadcn 的 {@code Button} 都没用**，是手写的
 * {@code className="rounded border px-3 py-1 disabled:opacity-50"}。
 *
 * <p>⇒ 违反 `AGENTS.md`「同一规则、状态机、事件流、权限判定、配置读取逻辑
 * 只能有一个可信实现」。本文件照官方实现补上原语，共享的翻页控件见
 * {@code @/components/list-pagination}。
 *
 * <p><strong>与官方实现的差异（只有一处）</strong>：官方用 {@code <a>}（它默认配合路由），
 * 这里保留 {@code <a>} 以**不改变官方形状** —— 但本平台的翻页控件是**受控按钮**语义
 * （页码在 React state 里），因此 {@link ListPagination} 用的是 {@link Button}
 * 而不是 {@code PaginationLink}（见那里的说明）。
 *
 * <h2>⚠️ 来源与许可</h2>
 * <p>照 <a href="https://github.com/shadcn-ui/ui">shadcn-ui/ui</a> 的
 * {@code apps/v4/registry/new-york-v4/ui/pagination.tsx}（main 分支，2026-10-25 取）补入，
 * 只改了文案（{@code Previous/Next/More pages} → 中文）与图标导入名。
 * ⚠️ shadcn/ui 为 **MIT**；但按 `§53`「**禁止无授权复制代码**」，
 * 本仓库**只补标准组件（§35 清单内的）**，**不**照搬任何业务实现。
 */

function Pagination({ className, ...props }: React.ComponentProps<"nav">) {
  return (
    <nav
      role="navigation"
      aria-label="pagination"
      data-slot="pagination"
      className={cn("mx-auto flex w-full justify-center", className)}
      {...props}
    />
  );
}

function PaginationContent({ className, ...props }: React.ComponentProps<"ul">) {
  return (
    <ul
      data-slot="pagination-content"
      className={cn("flex flex-row items-center gap-1", className)}
      {...props}
    />
  );
}

function PaginationItem({ ...props }: React.ComponentProps<"li">) {
  return <li data-slot="pagination-item" {...props} />;
}

type PaginationLinkProps = {
  isActive?: boolean;
} & Pick<React.ComponentProps<typeof Button>, "size"> &
  React.ComponentProps<"a">;

function PaginationLink({ className, isActive, size = "icon", ...props }: PaginationLinkProps) {
  return (
    <a
      aria-current={isActive ? "page" : undefined}
      data-slot="pagination-link"
      data-active={isActive}
      className={cn(
        buttonVariants({
          variant: isActive ? "outline" : "ghost",
          size,
        }),
        className,
      )}
      {...props}
    />
  );
}

function PaginationPrevious({ className, ...props }: React.ComponentProps<typeof PaginationLink>) {
  return (
    <PaginationLink
      aria-label="Go to previous page"
      size="default"
      className={cn("gap-1 px-2.5 sm:pl-2.5", className)}
      {...props}
    >
      <ChevronLeft />
      <span className="hidden sm:block">上一页</span>
    </PaginationLink>
  );
}

function PaginationNext({ className, ...props }: React.ComponentProps<typeof PaginationLink>) {
  return (
    <PaginationLink
      aria-label="Go to next page"
      size="default"
      className={cn("gap-1 px-2.5 sm:pr-2.5", className)}
      {...props}
    >
      <span className="hidden sm:block">下一页</span>
      <ChevronRight />
    </PaginationLink>
  );
}

function PaginationEllipsis({ className, ...props }: React.ComponentProps<"span">) {
  return (
    <span
      aria-hidden
      data-slot="pagination-ellipsis"
      className={cn("flex size-9 items-center justify-center", className)}
      {...props}
    >
      <MoreHorizontal className="size-4" />
      <span className="sr-only">更多页</span>
    </span>
  );
}

export {
  Pagination,
  PaginationContent,
  PaginationLink,
  PaginationItem,
  PaginationPrevious,
  PaginationNext,
  PaginationEllipsis,
};
