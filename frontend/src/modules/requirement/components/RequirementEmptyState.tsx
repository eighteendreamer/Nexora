import { FilePlus2 } from "lucide-react";

import { Button } from "@/components/ui/button";

/**
 * 需求列表的空态**补充内容**（提示 + 主操作）。
 *
 * 与 M06 的 `ProjectEmptyState` 同构：标题那一行由 `DataTable` 的 `emptyText`
 * 渲染（它已经把空态容器、虚线边框与标题排版做完了），本组件只补两件它表达不了的事：
 *
 * 1. **区分「无数据」与「筛选无结果」**（`07-ui-pages.md` §4.1 的三态表）：
 *    筛选无结果时给「清空筛选」而不是「创建第一个需求」——后者会误导用户
 *    以为系统里没有需求，于是又建一条重复的；
 * 2. **有条件的创建按钮**：无 `requirement:create` 权限时**不显示按钮**，
 *    但显示一句可读说明——不让用户对着一片空白猜测。
 *
 * `hint` 由调用方给出：需求池的空态要解释「可见范围由数据范围决定」，
 * 项目内列表的空态要解释「这个项目还没有需求」。两者原因不同，
 * 用同一句话会把用户引到错误的排查方向上（与 M06 的同一取舍）。
 */
export interface RequirementEmptyStateProps {
  /** 是否存在筛选条件。 */
  hasFilters: boolean;
  /** 是否有创建权限。 */
  canCreate: boolean;
  /** 清除筛选。 */
  onClearFilters: () => void;
  /** 打开创建对话框。 */
  onCreate: () => void;
  /** 「没有数据」时的补充说明。 */
  hint?: string;
  /** 创建按钮的禁用原因（如项目已归档）；给出时按钮渲染为禁用 + `title`。 */
  createDisabledReason?: string;
}

export function RequirementEmptyState({
  hasFilters,
  canCreate,
  onClearFilters,
  onCreate,
  hint,
  createDisabledReason,
}: RequirementEmptyStateProps) {
  if (hasFilters) {
    return (
      <Button variant="outline" size="sm" onClick={onClearFilters}>
        清空筛选
      </Button>
    );
  }

  const disabled = createDisabledReason !== undefined;

  return (
    <div className="flex flex-col items-center gap-2">
      {hint !== undefined ? (
        <p className="max-w-md text-center text-xs text-muted-foreground">{hint}</p>
      ) : null}

      {canCreate ? (
        <Button size="sm" disabled={disabled} title={createDisabledReason} onClick={onCreate}>
          <FilePlus2 />
          新建需求
        </Button>
      ) : (
        <p className="text-xs text-muted-foreground">
          创建需求需要权限「创建需求」（requirement:create），请联系管理员开通。
        </p>
      )}
    </div>
  );
}
