/**
 * 项目里程碑 `/projects/:id/milestones`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.4 与 {@code 04-api-contract.md} §5。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **用时间轴而不是表格**：里程碑的核心语义是「在时间上的位置」，
 *    表格会把时间降级成一列文字，丢掉这个语义；
 * 2. **「未设日期」单独分组**：不按 `target_date = null` 混排——那会依赖数据库的
 *    NULL 排序规则，不同数据库结果不同（本模块的分组在前端算，与数据库无关）；
 * 3. **「完成」与「重开」都不要二次确认**：它们是可逆的低风险操作，
 *    加确认是噪音（决策：只有破坏性操作才要求二次确认）；
 * 4. **没有进度字段**：进度由任务模块根据任务推导，M06 不存也不猜。
 *    表单里没有它，时间轴上也不显示它。
 *
 * <p>删除是破坏性操作，走二次确认。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";

import { ProjectMilestoneFormDialog } from "../components/ProjectMilestoneFormDialog";
import { ProjectRoleGuard } from "../components/ProjectRoleGuard";
import {
  useCompleteMilestone,
  useDeleteMilestone,
  useMilestoneList,
  useReopenMilestone,
} from "../hooks/use-project-milestones";
import {
  describeProjectError,
  formatDateTime,
  formatLocalDate,
  isMilestoneCompleted,
  milestoneStatusLabel,
  splitMilestonesByTargetDate,
} from "../lib/project-format";
import { PROJECT_PERMISSIONS } from "../permissions";
import { useProjectContext } from "../project-context";
import type { ProjectMilestone } from "../types";

export function ProjectMilestonePage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const milestones = useMilestoneList(project.id);

  const complete = useCompleteMilestone(project.id);
  const reopen = useReopenMilestone(project.id);
  const remove = useDeleteMilestone(project.id);

  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectMilestone | null>(null);
  const [deleting, setDeleting] = useState<ProjectMilestone | null>(null);

  const rows = milestones.data ?? [];
  const { dated, undated } = splitMilestonesByTargetDate(rows);
  const writable = !archived;
  const actionError = complete.error ?? reopen.error;

  const renderRow = (milestone: ProjectMilestone, dateLabel: string) => {
    const completed = isMilestoneCompleted(milestone);
    return (
      <li
        key={milestone.id}
        className="flex flex-wrap items-center gap-3 border-b py-3 last:border-b-0"
      >
        <span aria-hidden className="text-muted-foreground">
          {completed ? "●" : "○"}
        </span>
        <span className="w-24 shrink-0 text-xs text-muted-foreground">{dateLabel}</span>
        <div className="min-w-0 flex-1 space-y-0.5">
          <p className={completed ? "text-muted-foreground line-through" : undefined}>
            {milestone.name}
          </p>
          {milestone.description === null || milestone.description.trim() === "" ? null : (
            <p className="text-xs text-muted-foreground">{milestone.description}</p>
          )}
          {completed && milestone.completedAt !== null ? (
            <p className="text-xs text-muted-foreground">
              {formatDateTime(milestone.completedAt)} 完成
            </p>
          ) : null}
        </div>
        <span className="text-sm">{milestoneStatusLabel(milestone.status)}</span>
        <Can permission={PROJECT_PERMISSIONS.MILESTONE_MANAGE}>
          <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
            {() => (
              <div className="flex shrink-0 items-center gap-2">
                {completed ? (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable || reopen.isPending}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => reopen.mutate(milestone.id)}
                  >
                    重开
                  </Button>
                ) : (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable || complete.isPending}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => complete.mutate(milestone.id)}
                  >
                    完成
                  </Button>
                )}
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!writable}
                  title={writable ? undefined : "项目已归档，内容为只读"}
                  onClick={() => setEditing(milestone)}
                >
                  编辑
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  className="text-destructive"
                  disabled={!writable}
                  title={writable ? undefined : "项目已归档，内容为只读"}
                  onClick={() => setDeleting(milestone)}
                >
                  删除
                </Button>
              </div>
            )}
          </ProjectRoleGuard>
        </Can>
      </li>
    );
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">里程碑</h1>
          <p className="text-sm text-muted-foreground">
            按目标日期排列；完成与重开都可以来回切换（误标完成是常见操作）。
          </p>
        </div>
        <Can permission={PROJECT_PERMISSIONS.MILESTONE_MANAGE}>
          <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
            {() => (
              <Button
                disabled={!writable}
                title={writable ? undefined : "项目已归档，内容为只读"}
                onClick={() => setCreateOpen(true)}
              >
                创建里程碑
              </Button>
            )}
          </ProjectRoleGuard>
        </Can>
      </div>

      {actionError ? (
        <Alert variant="destructive">
          <AlertTitle>操作未完成</AlertTitle>
          <AlertDescription>{describeProjectError(actionError)}</AlertDescription>
        </Alert>
      ) : null}

      <DataState
        loading={milestones.isLoading}
        error={milestones.error}
        empty={rows.length === 0}
        emptyText="还没有里程碑。里程碑用来标记时间轴上的关键节点，例如版本发布或内测。"
        onRetry={() => void milestones.refetch()}
        skeletonRows={4}
      >
        <div className="rounded-lg border px-4">
          {dated.map((milestone) => renderRow(milestone, formatLocalDate(milestone.targetDate)))}
          {undated.length === 0 ? null : (
            <>
              <p className="pt-3 text-xs text-muted-foreground">
                未设目标日期（单独分组：不按空日期混排，避免依赖数据库的 NULL 排序规则）
              </p>
              {undated.map((milestone) => renderRow(milestone, "未设日期"))}
            </>
          )}
        </div>
      </DataState>

      <p className="text-xs text-muted-foreground">
        这里没有「进度」字段：里程碑的进度由任务模块根据任务推导，本项目模块不持有它。
      </p>

      <ProjectMilestoneFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        projectId={project.id}
      />

      <ProjectMilestoneFormDialog
        open={editing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setEditing(null);
          }
        }}
        projectId={project.id}
        milestone={editing}
      />

      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) {
            setDeleting(null);
          }
        }}
        title="删除里程碑"
        description={
          <span>
            里程碑「{deleting?.name}」将被删除。它不承载业务数据（任务不挂在里程碑上），
            因此删除不会影响任务，但删除后无法恢复。
          </span>
        }
        destructive
        confirmText="确认删除"
        submitting={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (deleting === null) {
            return;
          }
          remove.mutate(deleting.id, { onSuccess: () => setDeleting(null) });
        }}
      />
    </div>
  );
}
