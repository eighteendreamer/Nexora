import { FolderPlus } from "lucide-react";

import { Button } from "@/components/ui/button";

/**
 * 项目列表的空态**补充内容**（提示 + 主操作）。
 *
 * 标题那一行由 `DataTable` 的 `emptyText` 渲染（它已经把空态容器、虚线边框与
 * 标题排版做完了），本组件只补两件它表达不了的事：
 *
 * 1. **数据范围提示**：**刻意不区分「本租户没有项目」与「没有你可见的项目」**
 *    （决策 D106）——区分它需要把「你的数据范围是什么」暴露给前端，
 *    而数据范围是**安全配置**，不应作为 UI 数据。因此统一提示
 *    「如果应该能看到，请联系管理员检查数据范围」，把不确定的那一半交回给能解释它的人；
 * 2. **有条件的创建按钮**：无 `project:create` 权限时**不显示按钮**，
 *    但显示一句可读说明——不让用户对着一片空白猜测。
 *
 * 三种空态（`07-ui-pages.md` §4.1.5）里的第三种（筛选无结果）由 `hasFilters` 区分。
 */
export interface ProjectEmptyStateProps {
  /** 是否存在筛选条件。 */
  hasFilters: boolean;
  /** 是否有创建权限。 */
  canCreate: boolean;
  /** 清除筛选。 */
  onClearFilters: () => void;
  /** 打开创建对话框。 */
  onCreate: () => void;
  /**
   * 「没有项目」时的补充说明。
   *
   * 由调用方给出而不是写死：`scope=all` 的空态要解释「可见范围由数据范围决定」，
   * 而 `scope=my` 的空态要解释「我的项目 = 你作为在职成员参与的项目」——
   * 两者原因不同，用同一句话会把用户引到错误的排查方向上。
   */
  hint?: string;
}

export function ProjectEmptyState({
  hasFilters,
  canCreate,
  onClearFilters,
  onCreate,
  hint = "如果你认为应该能看到项目，请联系管理员检查你的数据范围——项目的可见范围由数据范围决定，本页不做额外过滤。",
}: ProjectEmptyStateProps) {
  if (hasFilters) {
    return (
      <Button variant="outline" size="sm" onClick={onClearFilters}>
        清除筛选
      </Button>
    );
  }

  return (
    <div className="flex flex-col items-center gap-2">
      <p className="max-w-md text-center text-xs text-muted-foreground">{hint}</p>
      {canCreate ? (
        <Button size="sm" onClick={onCreate}>
          <FolderPlus />
          创建项目
        </Button>
      ) : (
        <p className="text-xs text-muted-foreground">
          创建项目需要「创建项目」权限，请联系管理员开通。
        </p>
      )}
    </div>
  );
}
