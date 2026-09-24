import { useState } from "react";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";

import { useTaskChangeLogs } from "../hooks/use-task-change-logs";
import {
  changeFieldLabel,
  changeTypeLabel,
  describeChangeValues,
  displayEmployeeName,
  formatDateTime,
  groupChangeLogsByType,
  isGovernorChange,
} from "../lib/task-format";
import { TASK_SUB_PAGE_SIZE } from "../types";

/**
 * 变更记录列表（按 `changeType` 分组，**分组只针对本页**）。
 *
 * ## 分组在前端做，而且必须说明「只针对本页」
 *
 * 后端**不支持**按 `changeType` 筛选（传该参数直接 400：契约与实现不一致的
 * 第 6 处，`TaskChangeLogParams` 因此只是 `TaskPageParams`）。
 * 因此：
 *
 * - 分组只能对**当前页**的数据做；
 * - 「本页里有几组」**不代表**「这条任务一共有几组变更」。
 *
 * 不写这一句，用户会以为「历史里只有字段变更」——而真相是这一页里恰好只有它。
 *
 * ## 字段名由前端映射成中文
 *
 * 后端刻意返回字段名（`title` / `description` / ...）而不是中文名：
 * 中文名由前端映射，否则「字段名 ↔ 展示名」会有两处实现，字段改名后必然分叉。
 * 未知字段名**原样展示**（后端将来加字段时，界面显示 `someNewField` 而不是空白）。
 *
 * ## 值可能是 `null`
 *
 * `oldValue` / `newValue` 都可能是 `null`（新增字段、或描述变更），
 * 因此按可空处理，空值显示成「（空）」——它表达的是「值被清空了」，
 * 与表格里的 `—`（这一列没有数据）含义不同。
 *
 * ## 治理者标记
 *
 * `asRole === "GOVERNOR"` 时显示一枚徽标：治理者的操作**绕过项目成员关系**
 * （决策 D78），审计时需要一眼看出来，而不是靠读 `asRole` 字符串。
 */
export interface TaskChangeLogListProps {
  taskId: number;
  /** 是否发请求（只在「变更」标签激活时为真）。 */
  enabled: boolean;
}

export function TaskChangeLogList({ taskId, enabled }: TaskChangeLogListProps) {
  const [page, setPage] = useState(1);
  const query = useTaskChangeLogs(taskId, { page, pageSize: TASK_SUB_PAGE_SIZE }, enabled);

  // ⚠️ 契约说这里返回 `{items, total}`，但 `TaskChangeLogController` 实际返回的是
  // `PageResult`（`records` / `page` / `pageSize` / `total`）——**分页结构不一致的
  // 第 4 处**（评论与附件也各自不同，见 `types.ts` 的差异表）。
  const records = query.data?.records ?? [];
  const total = query.data?.total ?? 0;
  const pageSize = query.data?.pageSize ?? TASK_SUB_PAGE_SIZE;
  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const groups = groupChangeLogsByType(records);

  return (
    <div className="space-y-4">
      <p className="text-xs text-muted-foreground">
        变更记录按时间倒序（最近的在最前）。接口<strong>不支持按分类筛选</strong>
        （传分类会返回 400），因此下面的分组<strong>只针对本页数据</strong>
        ——本页没有某类变更，不代表整条任务没有。
      </p>

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={records.length === 0}
        emptyText="还没有变更记录。创建、修改、流转与移动都会留下记录。"
        onRetry={() => void query.refetch()}
        skeletonRows={4}
      >
        <div className="space-y-5">
          {groups.map((group) => (
            <section key={group.changeType} className="space-y-2">
              <h4 className="text-sm font-medium">
                {group.label}
                <span className="ml-2 text-xs font-normal text-muted-foreground">
                  本页 {group.logs.length} 条
                </span>
              </h4>

              <ul className="space-y-2">
                {group.logs.map((log) => (
                  <li key={log.id} className="rounded-lg border p-2 text-sm">
                    <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                      <span className="text-xs font-medium text-foreground">
                        {displayEmployeeName(log.operatorEmployeeId)}
                      </span>
                      <span className="font-mono" title="执行人的 IAM 用户标识">
                        用户 #{log.operatorId}
                      </span>
                      {log.asRole === null ? null : (
                        <span title="执行本次变更时使用的项目角色">以 {log.asRole} 身份</span>
                      )}
                      {isGovernorChange(log) ? (
                        <Badge
                          variant="outline"
                          className="border-amber-600/20 bg-amber-500/10 text-amber-700 dark:text-amber-400"
                          title="治理者的操作绕过了项目成员关系（数据范围为 ALL），审计时需重点关注"
                        >
                          治理者
                        </Badge>
                      ) : null}
                      <span>{formatDateTime(log.changedAt)}</span>
                      <span className="ml-auto font-mono">{changeTypeLabel(log.changeType)}</span>
                    </div>

                    <p className="mt-1">
                      {log.fieldName !== null ? (
                        <span className="mr-2 font-medium">{changeFieldLabel(log.fieldName)}</span>
                      ) : null}
                      <span className="whitespace-pre-wrap">{describeChangeValues(log)}</span>
                    </p>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      </DataState>

      {totalPages > 1 ? (
        <div className="flex items-center justify-between">
          <span className="text-sm text-muted-foreground">
            共 {total} 条 · 第 {page} / {totalPages} 页
          </span>
          <div className="flex gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={page <= 1}
              onClick={() => setPage(page - 1)}
            >
              上一页
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={page >= totalPages}
              onClick={() => setPage(page + 1)}
            >
              下一页
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
