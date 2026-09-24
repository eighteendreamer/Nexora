import { formatLocalDate, isOverdue } from "../lib/task-format";
import { isTerminalTaskStatus } from "../types";

/**
 * 截止日期单元格（**未完成且已过期 → 红色**）。
 *
 * `07-ui-pages.md` §5.1 的第 6 项要求「未完成且已过期 → 红色」。
 * 这里的判据必须**同时**看两个条件：
 *
 * | 状态 | 已过期 | 显示 |
 * |---|---|---|
 * | 未结束（`TODO` / `IN_PROGRESS` / `REVIEW` / `REOPENED`） | 是 | **红色 + 「已过期」** |
 * | 已结束（`DONE` / `CANCELLED` / `VERIFIED`） | 是 | 普通灰色 |
 *
 * 「已完成但截止日期在过去」不是异常，是常态——把它标红会让整张表看起来
 * 全是问题，红色就失去了信号价值。
 *
 * ⚠️ **`isTerminalTaskStatus` 只用于这个展示判断**，不用于「还能不能操作」：
 * 缺陷的 `DONE` 还能 `verify` / `reopen`，能不能操作由 `allowedActions` 决定
 * （`types.ts` 的 `isTerminalTaskStatus` 注释已写明这一点）。
 *
 * 日期是 `YYYY-MM-DD` 字符串，**直接透传不做时区解析**——把它转成 `Date`
 * 再格式化会让 `2026-09-30` 在东八区变成 `09-29` 或 `10-01`。
 */
export interface TaskDueDateCellProps {
  /** `YYYY-MM-DD`；`null` 表示未设置。 */
  dueDate: string | null;
  /** 任务状态（用于判断「已结束」）。 */
  status: string;
  /** 判定「今天」的基准时刻（测试用；默认当前时间）。 */
  now?: Date;
}

export function TaskDueDateCell({ dueDate, status, now }: TaskDueDateCellProps) {
  const overdue = !isTerminalTaskStatus(status) && isOverdue(dueDate, now);

  return (
    <span
      className={overdue ? "text-xs font-medium text-destructive" : "text-xs text-muted-foreground"}
      title={
        dueDate === null
          ? "未设置截止日期"
          : overdue
            ? `已过期（截止 ${dueDate}），任务尚未结束`
            : `截止 ${dueDate}`
      }
    >
      {formatLocalDate(dueDate)}
      {overdue ? "（已过期）" : ""}
    </span>
  );
}
