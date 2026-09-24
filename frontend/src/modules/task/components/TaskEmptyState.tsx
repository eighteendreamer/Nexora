import { FilePlus2 } from "lucide-react";

import { Button } from "@/components/ui/button";

import { TASK_PERMISSIONS } from "../permissions";

/**
 * 任务列表的空态**补充内容**（提示 + 主操作）。
 *
 * 与 M06 的 `ProjectEmptyState` / M07 的 `RequirementEmptyState` 同构：
 * 标题那一行由 `DataTable` 的 `emptyText` 渲染（它已经把空态容器、虚线边框与
 * 标题排版做完了），本组件只补两件它表达不了的事：
 *
 * 1. **区分「无数据」与「筛选无结果」**（`07-ui-pages.md` §4.1 的三态表）：
 *    筛选无结果时给「清空筛选」而不是「新建任务」——后者会误导用户
 *    以为系统里没有任务，于是又建一条重复的；
 * 2. **有条件的创建按钮**：无 `task:create` 权限时**不显示按钮**，
 *    但显示一句可读说明——不让用户对着一片空白猜测。
 *
 * `hint` 由调用方给出：任务池的空态要解释「可见范围由数据范围决定」，
 * 项目内列表的空态要解释「这个项目还没有任务」。两者原因不同，
 * 用同一句话会把用户引到错误的排查方向上（与 M06 的同一取舍）。
 *
 * ## ⚠️ 降级态**不在这里**
 *
 * M06 不可用时后端返回「空列表 + `degradations`」。若把降级也做成空态文案，
 * 用户会以为数据丢了。因此降级由 {@link TaskDegradationNotice} 单独渲染，
 * 且**与空态同时出现**（调用点不要把两者做成二选一）。
 */
export interface TaskEmptyStateProps {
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
  /** 创建按钮文案（缺陷列表传「新建缺陷」）。 */
  createLabel?: string;
}

export function TaskEmptyState({
  hasFilters,
  canCreate,
  onClearFilters,
  onCreate,
  hint,
  createDisabledReason,
  createLabel = "新建任务",
}: TaskEmptyStateProps) {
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
          {createLabel}
        </Button>
      ) : (
        <p className="text-xs text-muted-foreground">
          创建任务需要权限「创建任务」（{TASK_PERMISSIONS.CREATE}），请联系管理员开通。
        </p>
      )}
    </div>
  );
}
