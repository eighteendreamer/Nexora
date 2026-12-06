/**
 * 项目迭代 `/projects/:id/cycles`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.3 与 {@code 04-api-contract.md} §4。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **同一时间只能有一个进行中迭代**：由库层的部分唯一索引保证。界面必须
 *    **在按钮上体现**——已有活跃迭代时其它迭代的「激活」按钮**禁用**并给出原因，
 *    不让用户点了才收到 409（禁用是体验，409 是契约，两者都要有）；
 * 2. **「完成」列不显示**（决策 D109）：迭代内任务完成数在 M08，M06 不知道这个数。
 *    显示 0 会被当成「一个任务都没完成」；
 * 3. **关闭不可逆**（决策 D110）：`close` 后不能再激活，因此确认文案必须写清这一点，
 *    但**不需要输入编码那种级别的确认**——它不是破坏性操作（不删数据）；
 * 4. **关闭响应里的 `unfinishedHint` 要展示**：M06 不搬运未完成项，
 *    不说清会让用户以为「关了就自动搬好了」。
 *
 * <p>删除只对 `PLANNED` 开放（后端拒绝删除其它状态），界面同样只在该状态给出入口
 * ——删掉已关闭的迭代等于删掉历史事实。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";

import { ProjectCycleFormDialog } from "../components/ProjectCycleFormDialog";
import { ProjectRoleGuard } from "../components/ProjectRoleGuard";
import {
  useActivateCycle,
  useCloseCycle,
  useCycleList,
  useDeleteCycle,
} from "../hooks/use-project-cycles";
import {
  describeProjectError,
  formatDateRange,
  formatDateTime,
  hasActiveCycle,
  sortCyclesByStartDesc,
} from "../lib/project-format";
import { PROJECT_PERMISSIONS } from "../permissions";
import { useProjectContext } from "../project-context";
import { CYCLE_STATUS_LABELS, type CycleStatus, type ProjectCycle } from "../types";

/** 迭代状态徽标（中性色，与项目状态同一表达）。 */
function CycleStatusBadge({ status }: { status: string }) {
  const label = CYCLE_STATUS_LABELS[status as CycleStatus] ?? status;
  const dot = status === "ACTIVE" ? "●" : status === "COMPLETED" ? "⚫" : "○";
  return (
    <span className="text-sm">
      <span aria-hidden className="mr-1 text-muted-foreground">
        {dot}
      </span>
      {label}
    </span>
  );
}

export function ProjectCyclePage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const cycles = useCycleList(project.id);

  const activate = useActivateCycle(project.id);
  const close = useCloseCycle(project.id);
  const remove = useDeleteCycle(project.id);

  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectCycle | null>(null);
  const [closing, setClosing] = useState<ProjectCycle | null>(null);
  const [deleting, setDeleting] = useState<ProjectCycle | null>(null);
  const [closeHint, setCloseHint] = useState<string | null>(null);

  const rows = sortCyclesByStartDesc(cycles.data ?? []);
  const hasActive = hasActiveCycle(rows);
  const writable = !archived;

  const columns: DataTableColumn<ProjectCycle>[] = [
    {
      key: "name",
      header: "名称",
      cell: (row) => (
        <div className="space-y-0.5">
          <span>{row.name}</span>
          {row.goal === null || row.goal.trim() === "" ? null : (
            <p className="text-xs text-muted-foreground">{row.goal}</p>
          )}
        </div>
      ),
    },
    {
      key: "range",
      header: "起止",
      className: "text-xs text-muted-foreground",
      cell: (row) => formatDateRange(row.startDate, row.endDate),
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-32",
      cell: (row) => <CycleStatusBadge status={row.status} />,
    },
    {
      key: "completedAt",
      header: "关闭时间",
      className: "text-xs text-muted-foreground",
      cell: (row) => formatDateTime(row.closedAt),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-56",
      cell: (row) => (
        <Can permission={PROJECT_PERMISSIONS.CYCLE_MANAGE}>
          <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
            {() => (
              <div className="flex flex-wrap items-center gap-2">
                {row.status === "PLANNED" ? (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable || hasActive || activate.isPending}
                    title={
                      writable
                        ? hasActive
                          ? "已有一个进行中的迭代，请先关闭它再激活本迭代"
                          : undefined
                        : "项目已归档，内容为只读"
                    }
                    onClick={() => activate.mutate(row.id)}
                  >
                    激活
                  </Button>
                ) : null}

                {row.status === "ACTIVE" ? (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => setClosing(row)}
                  >
                    关闭
                  </Button>
                ) : null}

                {row.status === "COMPLETED" ? (
                  <span className="text-xs text-muted-foreground">—</span>
                ) : (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => setEditing(row)}
                  >
                    编辑
                  </Button>
                )}

                {row.status === "PLANNED" ? (
                  <Button
                    variant="ghost"
                    size="sm"
                    className="text-destructive"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => setDeleting(row)}
                  >
                    删除
                  </Button>
                ) : null}
              </div>
            )}
          </ProjectRoleGuard>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h1 className="text-xl font-semibold tracking-tight">迭代</h1>
        <Can permission={PROJECT_PERMISSIONS.CYCLE_MANAGE}>
          <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
            {() => (
              <Button
                disabled={!writable}
                title={writable ? undefined : "项目已归档，内容为只读"}
                onClick={() => setCreateOpen(true)}
              >
                创建迭代
              </Button>
            )}
          </ProjectRoleGuard>
        </Can>
      </div>

      {closeHint === null ? null : (
        <Alert>
          <AlertTitle>迭代已关闭</AlertTitle>
          <AlertDescription className="space-y-2">
            <p>{closeHint}</p>
            <Button variant="outline" size="sm" onClick={() => setCloseHint(null)}>
              知道了
            </Button>
          </AlertDescription>
        </Alert>
      )}

      {activate.error ? (
        <Alert variant="destructive">
          <AlertTitle>激活失败</AlertTitle>
          <AlertDescription>{describeProjectError(activate.error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={columns}
        rows={rows}
        rowKey={(row) => row.id}
        loading={cycles.isLoading}
        error={cycles.error}
        emptyText="暂无迭代"
        onRetry={() => void cycles.refetch()}
      />

      <ProjectCycleFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        projectId={project.id}
        existingCycles={rows}
      />

      <ProjectCycleFormDialog
        open={editing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setEditing(null);
          }
        }}
        projectId={project.id}
        cycle={editing}
        existingCycles={rows}
      />

      <ConfirmDialog
        open={closing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setClosing(null);
          }
        }}
        title="关闭迭代"
        description={
          <span>
            关闭后迭代「<span className="font-medium">{closing?.name}</span>
            」将变为已完成，且不能重新激活。
          </span>
        }
        confirmText="确认关闭"
        submitting={close.isPending}
        error={close.error}
        onConfirm={() => {
          if (closing === null) {
            return;
          }
          close.mutate(closing.id, {
            onSuccess: (result) => {
              setClosing(null);
              setCloseHint(result.unfinishedHint ?? "本迭代已关闭。");
            },
          });
        }}
      />

      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) {
            setDeleting(null);
          }
        }}
        title="删除迭代"
        description={<span>删除迭代「{deleting?.name}」后无法恢复。</span>}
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
