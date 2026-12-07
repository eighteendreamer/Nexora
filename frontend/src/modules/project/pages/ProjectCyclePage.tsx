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
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { taskApi } from "@/modules/task/api";
import { TASK_PERMISSIONS } from "@/modules/task/permissions";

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

const TERMINAL_TASK_STATUSES = new Set(["DONE", "VERIFIED", "CANCELLED"]);

export function ProjectCyclePage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const { can } = usePermission();
  const queryClient = useQueryClient();
  const canViewTasks = can(TASK_PERMISSIONS.VIEW);
  const canUpdateTasks = can(TASK_PERMISSIONS.UPDATE);
  const cycles = useCycleList(project.id);

  const activate = useActivateCycle(project.id);
  const close = useCloseCycle(project.id);
  const remove = useDeleteCycle(project.id);

  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectCycle | null>(null);
  const [closing, setClosing] = useState<ProjectCycle | null>(null);
  const [rolloverAction, setRolloverAction] = useState<string>("keep");
  const [closingInProgress, setClosingInProgress] = useState(false);
  const [rolloverError, setRolloverError] = useState<string | null>(null);
  const [deleting, setDeleting] = useState<ProjectCycle | null>(null);
  const [closeHint, setCloseHint] = useState<string | null>(null);

  const rows = sortCyclesByStartDesc(cycles.data ?? []);
  const plannedCycles = rows.filter((row) => row.status === "PLANNED" && row.id !== closing?.id);
  const hasActive = hasActiveCycle(rows);
  const writable = !archived;

  const closingTasks = useQuery({
    queryKey: ["projects", project.id, "cycles", closing?.id ?? 0, "unfinished-tasks"],
    queryFn: () =>
      taskApi.projectTasks(project.id, {
        cycleId: closing!.id,
        page: 1,
        pageSize: 100,
      }),
    enabled: closing !== null && canViewTasks,
  });

  const unfinishedTasks = (closingTasks.data?.records ?? []).filter(
    (task) => !TERMINAL_TASK_STATUSES.has(task.status),
  );

  function openCloseDialog(cycle: ProjectCycle) {
    setClosing(cycle);
    setRolloverAction("keep");
    setRolloverError(null);
    close.reset();
  }

  async function handleConfirmClose() {
    if (closing === null || closingInProgress) {
      return;
    }
    setRolloverError(null);
    setClosingInProgress(true);
    try {
      let movedCount = 0;
      let targetLabel = "";
      if (rolloverAction !== "keep" && unfinishedTasks.length > 0 && canUpdateTasks) {
        const isBacklog = rolloverAction === "backlog";
        const targetCycleId = isBacklog ? null : Number(rolloverAction.slice("cycle:".length));
        targetLabel = isBacklog
          ? "待办池"
          : (plannedCycles.find((c) => c.id === targetCycleId)?.name ?? `迭代 #${targetCycleId}`);
        let failedCount = 0;
        for (const task of unfinishedTasks) {
          try {
            const detail = (await taskApi.detail(task.id)).data;
            await taskApi.update(
              task.id,
              isBacklog
                ? { version: detail.version, clearCycle: true }
                : { version: detail.version, cycleId: targetCycleId! },
            );
            movedCount += 1;
          } catch {
            failedCount += 1;
          }
        }
        if (failedCount > 0) {
          setRolloverError(
            `未完成任务迁移部分失败（成功 ${movedCount} 个，失败 ${failedCount} 个），为防止数据不一致，迭代尚未关闭，请检查后重试。`,
          );
          return;
        }
        void queryClient.invalidateQueries({ queryKey: ["tasks"] });
      }

      const result = await close.mutateAsync(closing.id);
      setClosing(null);
      if (movedCount > 0) {
        setCloseHint(`本迭代已关闭，并将 ${movedCount} 个未完成任务移至「${targetLabel}」。`);
      } else {
        setCloseHint(result.unfinishedHint ?? "本迭代已关闭。");
      }
    } catch (error) {
      setRolloverError(error instanceof Error ? error.message : "关闭迭代失败，请重试。");
    } finally {
      setClosingInProgress(false);
    }
  }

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
                    onClick={() => openCloseDialog(row)}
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
        key={editing ? `edit-${editing.id}` : "edit-closed"}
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

      <Dialog
        open={closing !== null}
        onOpenChange={(open) => {
          if (!open && !closingInProgress) {
            setClosing(null);
            setRolloverError(null);
          }
        }}
      >
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>关闭迭代</DialogTitle>
            <DialogDescription>
              关闭后迭代「<span className="font-medium">{closing?.name}</span>
              」将变为已完成，且不能重新激活。
            </DialogDescription>
          </DialogHeader>

          <div className="space-y-3 text-sm">
            {!canViewTasks ? (
              <p className="text-muted-foreground text-xs">
                当前账号无任务查看权限，跳过未完成任务检查，关闭操作仍可继续。
              </p>
            ) : closingTasks.isLoading ? (
              <p className="text-muted-foreground text-xs">正在检查本迭代内未完成任务…</p>
            ) : closingTasks.isError ? (
              <p className="text-muted-foreground text-xs">
                未能读取本迭代任务列表（关闭操作仍可继续）。
              </p>
            ) : unfinishedTasks.length === 0 ? (
              <p className="text-xs text-emerald-700">本迭代内已无未完成任务，可直接关闭。</p>
            ) : (
              <div className="space-y-2 rounded-md border p-3">
                <p className="text-xs font-medium">
                  检测到 {unfinishedTasks.length} 个未完成任务
                  {(closingTasks.data?.total ?? 0) > 100 ? "（仅统计前 100 条）" : ""}：
                </p>
                <ul className="text-muted-foreground max-h-28 space-y-1 overflow-y-auto text-xs">
                  {unfinishedTasks.slice(0, 5).map((task) => (
                    <li key={task.id} className="truncate">
                      <span className="font-mono">{task.code}</span> · {task.title}
                    </li>
                  ))}
                  {unfinishedTasks.length > 5 ? (
                    <li>…… 其余 {unfinishedTasks.length - 5} 个任务</li>
                  ) : null}
                </ul>
                <div className="space-y-1 pt-1">
                  <Label htmlFor="cycle-rollover-action">未完成任务处置方式</Label>
                  <Select
                    value={rolloverAction}
                    disabled={!canUpdateTasks || closingInProgress}
                    onValueChange={setRolloverAction}
                  >
                    <SelectTrigger id="cycle-rollover-action">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="keep">保留在当前迭代（不移动）</SelectItem>
                      <SelectItem value="backlog">移回待办池（清空所属迭代）</SelectItem>
                      {plannedCycles.map((planned) => (
                        <SelectItem key={planned.id} value={`cycle:${planned.id}`}>
                          顺延至计划迭代：{planned.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  {!canUpdateTasks ? (
                    <p className="text-muted-foreground text-xs">
                      需要任务编辑权限（task:update）才可批量迁移未完成任务。
                    </p>
                  ) : null}
                </div>
              </div>
            )}

            {rolloverError ? (
              <Alert variant="destructive">
                <AlertDescription>{rolloverError}</AlertDescription>
              </Alert>
            ) : null}
            {close.error ? (
              <Alert variant="destructive">
                <AlertDescription>{describeProjectError(close.error)}</AlertDescription>
              </Alert>
            ) : null}
          </div>

          <DialogFooter>
            <Button
              variant="outline"
              disabled={closingInProgress}
              onClick={() => setClosing(null)}
            >
              取消
            </Button>
            <Button disabled={closingInProgress} onClick={() => void handleConfirmClose()}>
              {closingInProgress ? "处理中…" : "确认关闭"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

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
