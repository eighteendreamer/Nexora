/**
 * 需求详情「关联溯源」面板：双向展示与本需求关联的研发任务（M08）和测试用例（M09）。
 */
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { taskApi } from "@/modules/task/api";
import { TASK_PERMISSIONS } from "@/modules/task/permissions";
import { TASK_STATUS_LABELS } from "@/modules/task/types";
import { testCaseApi } from "@/modules/testcase/api";
import { TESTCASE_PATHS } from "@/modules/testcase/lib/testcase-paths";
import { TESTCASE_PERMISSIONS } from "@/modules/testcase/permissions";

export interface RequirementTraceabilityPanelProps {
  requirementId: number;
  enabled: boolean;
  canSplitTask: boolean;
  onSplitTask: () => void;
}

export function RequirementTraceabilityPanel({
  requirementId,
  enabled,
  canSplitTask,
  onSplitTask,
}: RequirementTraceabilityPanelProps) {
  const { can } = usePermission();
  const canTask = can(TASK_PERMISSIONS.VIEW);
  const canTestCase = can(TESTCASE_PERMISSIONS.VIEW);

  const linkedTasks = useQuery({
    queryKey: ["requirement", requirementId, "traceability", "tasks"],
    queryFn: () => taskApi.list({ requirementId, page: 1, pageSize: 50 }),
    enabled: enabled && canTask && requirementId > 0,
  });

  const taskSummary = useQuery({
    queryKey: ["requirement", requirementId, "traceability", "task-summary"],
    queryFn: () => taskApi.requirementSummary(requirementId),
    enabled: enabled && canTask && requirementId > 0,
  });

  const linkedCases = useQuery({
    queryKey: ["requirement", requirementId, "traceability", "testcases"],
    queryFn: () => testCaseApi.listPoolTestCases({ requirementId, pageNumber: 1, pageSize: 50 }),
    enabled: enabled && canTestCase && requirementId > 0,
  });

  const tasks = linkedTasks.data?.data.records ?? [];
  const cases = linkedCases.data?.data.records ?? [];

  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <section className="space-y-2 rounded-lg border p-4">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-medium">
            关联研发任务{taskSummary.data ? `（${taskSummary.data.total}）` : ""}
          </h3>
          {taskSummary.data ? (
            <p className="text-xs text-muted-foreground">
              已完成 {taskSummary.data.completed} / {taskSummary.data.total}
            </p>
          ) : null}
          {canSplitTask ? (
            <Button size="sm" variant="outline" onClick={onSplitTask}>
              拆分为任务
            </Button>
          ) : null}
        </div>
        {!canTask ? (
          <p className="text-xs text-muted-foreground">无任务查看权限（task:view）</p>
        ) : linkedTasks.isPending ? (
          <p className="text-xs text-muted-foreground">加载中…</p>
        ) : tasks.length === 0 ? (
          <p className="text-xs text-muted-foreground">暂无关联研发任务</p>
        ) : (
          <ul className="divide-y rounded border">
            {tasks.map((task) => (
              <li
                key={task.id}
                className="flex items-center justify-between gap-2 px-3 py-2 text-sm"
              >
                <Link
                  to={`/tasks/${task.id}`}
                  className="flex min-w-0 items-center gap-2 hover:underline"
                >
                  <span className="shrink-0 font-mono text-xs text-muted-foreground">
                    {task.code}
                  </span>
                  <span className="truncate">{task.title}</span>
                </Link>
                <Badge variant="outline" className="shrink-0 text-xs">
                  {(TASK_STATUS_LABELS as Record<string, string>)[task.status] ?? task.status}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="space-y-2 rounded-lg border p-4">
        <h3 className="text-sm font-medium">
          关联测试用例{linkedCases.data ? `（${linkedCases.data.data.total}）` : ""}
        </h3>
        {linkedCases.data ? (
          <p className="text-xs text-muted-foreground">
            仅展示已关联用例总数；当前没有按需求汇总 TestRun 执行结果，未显示通过率。
          </p>
        ) : null}
        {!canTestCase ? (
          <p className="text-xs text-muted-foreground">无测试用例查看权限（testcase:view）</p>
        ) : linkedCases.isPending ? (
          <p className="text-xs text-muted-foreground">加载中…</p>
        ) : cases.length === 0 ? (
          <p className="text-xs text-muted-foreground">暂无关联测试用例</p>
        ) : (
          <ul className="divide-y rounded border">
            {cases.map((tc) => (
              <li key={tc.id} className="flex items-center justify-between gap-2 px-3 py-2 text-sm">
                <Link
                  to={TESTCASE_PATHS.caseDetail(tc.id)}
                  className="flex min-w-0 items-center gap-2 hover:underline"
                >
                  <span className="shrink-0 font-mono text-xs text-muted-foreground">
                    {tc.code}
                  </span>
                  <span className="truncate">{tc.title}</span>
                </Link>
                <Badge variant="outline" className="shrink-0 text-xs">
                  {tc.status}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
