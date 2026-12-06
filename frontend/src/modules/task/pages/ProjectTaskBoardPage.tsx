import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useProjectContext } from "@/modules/project/project-context";

import { taskApi } from "../api";
import { TaskBoard } from "../components/TaskBoard";
import { TaskDegradationNotice } from "../components/TaskDegradationNotice";
import { TaskErrorState } from "../components/TaskErrorState";
import { TaskFilterBar } from "../components/TaskFilterBar";
import { TaskFormDialog } from "../components/TaskFormDialog";
import { TaskRoleGuard } from "../components/TaskRoleGuard";
import { TaskSkeleton } from "../components/TaskSkeleton";
import { useTaskBoard } from "../hooks/use-task-board";
import { taskKeys } from "../hooks/use-tasks";
import { describeTaskError, groupBoardTasks } from "../lib/task-format";
import { projectIssueListPath, projectTaskTreePath } from "../lib/task-paths";
import { roleAtLeastOrGovernor, TASK_PERMISSIONS } from "../permissions";
import {
  emptyTaskFilterDraft,
  hasTaskFilters,
  TASK_BOARD_PAGE_SIZE,
  TASK_STATUS_LABELS,
  type TaskBoardColumn,
  type TaskFilterDraft,
  type TaskStatus,
  type TaskSummary,
} from "../types";

/**
 * 项目内看板 `/projects/:id/board`（`07-ui-pages.md` §4.3）。
 *
 * ## 列的来源是**前端常量**，不是后端返回（决策 D19 / D84）
 *
 * `TASK_BOARD_COLUMNS = [TODO, IN_PROGRESS, REVIEW, DONE]`。
 * 「后端算列」意味着引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
 * 而 `00-scope` §18 没有它。**前端常量是 4 行代码；看板配置是一张表 +
 * 一套权限点 + 一个页面。**
 *
 * 某一列没有任务**也要渲染空列**（由 `TaskBoard` 保证）——否则用户会以为
 * 「这个状态不存在」。
 *
 * ## ★ 不做拖拽（决策 D83）
 *
 * 拖拽需要「拖到某列 = 调用对应的流转端点」，而 `TODO → DONE` 是**非法跳步**。
 * 拖拽会让用户**物理上能做出非法操作**，然后收到 409 —— 体验很差。
 * 正确做法是「点卡片 → 打开详情 → 用 `allowedActions` 驱动的按钮」。
 * 因此**卡片上没有动作按钮**（§7.2：第 ③ 层守卫只在详情页需要）。
 *
 * ## `CANCELLED` / `REOPENED` / `VERIFIED` 不显示为列，但**不丢弃**
 *
 * 看板只看「活的任务」（4 列）。落在 4 列之外的任务由 `groupBoardTasks` 放进
 * `unplaced`，本页渲染一行「另有 N 条不在看板上」并给出入口——
 * 直接过滤会让用户以为任务丢了。
 *
 * ## 一次看全，不分页（决策 D93）
 *
 * `pageSize = 100`。超过 100 时显示「仅显示前 100 条」提示，
 * **不静默截断**——静默截断会让用户以为「这个项目就这么多任务」。
 *
 * ## 筛选只有「迭代」与「负责人」（§4.3 的布局）
 *
 * 看板接口（`TaskBoardParams`）**只有** `cycleId` 与 `assigneeEmployeeId`
 * 两个筛选参数。因此本页**不渲染**「我负责的 / 我提的」两个快捷筛选
 * ——「我提的」需要 `reporterEmployeeId`，而看板接口根本不接受它，
 * 渲染一个点了不生效的按钮比不渲染更糟。
 *
 * ## 项目上下文来自 M06 的 Layout，不重复请求
 *
 * 本页是 `/projects/:id/*` 下的子路由，因此自动获得项目头部、Tab 导航、
 * 归档横幅与 `ProjectContext`。「新建任务」的角色门禁必须带上 `governor`，
 * 否则治理者会被界面挡住（缺陷 O-25）。
 *
 * ## 归档项目：看板可读，写操作禁用并说明原因
 *
 * 「新建任务」在后端会被拒（409 `TASK_PROJECT_ARCHIVED`），因此按钮
 * **渲染为禁用 + Tooltip**，而不是让用户填完整张表单才失败。
 */
export function ProjectTaskBoardPage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const { can } = usePermission();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const search = searchParams.toString();
  const applied = parseBoardSearch(new URLSearchParams(search));

  const [draft, setDraft] = useState<TaskFilterDraft>(applied.draft);
  const [createOpen, setCreateOpen] = useState(false);
  const [transitioningTaskId, setTransitioningTaskId] = useState<number | null>(null);
  const [dragMessage, setDragMessage] = useState<string | null>(null);
  const [rejectTarget, setRejectTarget] = useState<TaskSummary | null>(null);
  const [rejectReason, setRejectReason] = useState("");

  const memberNames = useMemo(() => {
    const map = new Map<number, string>();
    for (const member of project.members) {
      if (member.employeeName) {
        map.set(member.employeeId, member.employeeName);
      }
    }
    return map;
  }, [project.members]);

  const canDragTransition =
    !archived &&
    can(TASK_PERMISSIONS.UPDATE) &&
    roleAtLeastOrGovernor(myRole, "MEMBER", governor);

  const runBoardTransition = async (
    task: TaskSummary,
    targetColumn: TaskBoardColumn,
    reason?: string,
  ) => {
    setDragMessage(null);
    setTransitioningTaskId(task.id);
    try {
      const { data: detail } = await taskApi.detail(task.id);
      if (task.status === "TODO" && targetColumn === "IN_PROGRESS") {
        await taskApi.start(task.id, { version: detail.version });
      } else if (task.status === "IN_PROGRESS" && targetColumn === "REVIEW") {
        await taskApi.submitReview(task.id, { version: detail.version });
      } else if (task.status === "REVIEW" && targetColumn === "DONE") {
        await taskApi.complete(task.id, { version: detail.version });
      } else if (task.status === "REVIEW" && targetColumn === "IN_PROGRESS") {
        await taskApi.requestChanges(task.id, {
          version: detail.version,
          reason: (reason ?? "").trim(),
        });
      }
      await queryClient.invalidateQueries({ queryKey: taskKeys.all });
    } catch (error) {
      setDragMessage(describeTaskError(error));
    } finally {
      setTransitioningTaskId(null);
    }
  };

  const handleDropTask = (task: TaskSummary, targetColumn: TaskBoardColumn) => {
    if (task.status === "REVIEW" && targetColumn === "IN_PROGRESS") {
      setRejectReason("");
      setRejectTarget(task);
      return;
    }
    void runBoardTransition(task, targetColumn);
  };

  const handleInvalidDrop = (task: TaskSummary, targetColumn: TaskBoardColumn) => {
    const fromLabel = TASK_STATUS_LABELS[task.status as TaskStatus] ?? task.status;
    const toLabel = TASK_STATUS_LABELS[targetColumn] ?? targetColumn;
    setDragMessage(
      `${task.code} 当前为「${fromLabel}」，不可直接跨步流转至「${toLabel}」，请按状态流逐列推进。`,
    );
  };

  useEffect(() => {
    setDraft(parseBoardSearch(new URLSearchParams(search)).draft);
  }, [search]);

  const query = useTaskBoard(project.id, {
    cycleId: applied.draft.cycleId,
    assigneeEmployeeId: applied.draft.assigneeEmployeeId,
  });

  const items = query.data?.data.items ?? [];
  const total = query.data?.data.total ?? 0;
  const cycle = query.data?.data.cycle ?? null;
  const degradations = query.data?.degradations;

  const { groups, unplaced } = groupBoardTasks(items);
  const filtersActive = hasTaskFilters(applied.draft);
  const truncated = total > TASK_BOARD_PAGE_SIZE;

  const apply = (nextDraft: TaskFilterDraft) => {
    setSearchParams(buildBoardSearch(nextDraft), { replace: true });
  };

  const reset = () => {
    const empty = emptyTaskFilterDraft();
    setDraft(empty);
    apply(empty);
  };

  const archivedReason = "项目已归档，不能新建任务。如需继续推进，请先让项目负责人恢复归档。";

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <nav className="text-sm text-muted-foreground" aria-label="面包屑">
            <Link to={`/projects/${project.id}/overview`} className="hover:underline">
              {project.name}
            </Link>
            <span className="mx-1">/</span>
            <span className="text-foreground">看板</span>
          </nav>
          <h1 className="text-xl font-semibold tracking-tight">看板</h1>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <Link to={projectIssueListPath(project.id)}>缺陷列表</Link>
          </Button>
          <Button variant="outline" size="sm" asChild>
            <Link to={projectTaskTreePath(project.id)}>树视图</Link>
          </Button>

          <Can permission={TASK_PERMISSIONS.CREATE}>
            <TaskRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
              {() => (
                <Button
                  disabled={archived}
                  title={archived ? archivedReason : undefined}
                  onClick={() => setCreateOpen(true)}
                >
                  新建任务
                </Button>
              )}
            </TaskRoleGuard>
          </Can>
        </div>
      </div>

      <TaskDegradationNotice
        degradations={degradations}
        scopeHint="本页的可见范围由项目决定，不会因「可见项目过多」而收窄。"
      />

      <TaskFilterBar
        draft={draft}
        onChange={setDraft}
        onQuery={() => apply(draft)}
        onReset={reset}
        total={total}
        showKeyword={false}
        showCycle
        scopeProjectId={project.id}
      />

      {cycle !== null ? (
        <p className="text-xs text-muted-foreground">
          当前迭代：{cycle.name}
          {cycle.startDate === null ? "" : `（${cycle.startDate} ~ ${cycle.endDate ?? "未定"}）`}
        </p>
      ) : null}

      {truncated ? (
        <p className="text-xs text-muted-foreground">
          仅显示最近更新的前 {TASK_BOARD_PAGE_SIZE} 条（共 {total} 条）
        </p>
      ) : null}

      {unplaced.length > 0 ? (
        <p className="text-xs text-muted-foreground">
          另有 {unplaced.length} 条任务未在看板列中显示，可在
          <Link to={projectTaskTreePath(project.id)} className="mx-1 hover:underline">
            任务树
          </Link>
          查看。
        </p>
      ) : null}

      {dragMessage ? (
        <Alert variant="destructive">
          <AlertDescription>{dragMessage}</AlertDescription>
        </Alert>
      ) : null}

      {query.isError ? (
        <TaskErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
        />
      ) : query.isLoading ? (
        <TaskSkeleton variant="board" />
      ) : (
        <>
          <TaskBoard
            groups={groups}
            draggable={canDragTransition}
            transitioningTaskId={transitioningTaskId}
            memberNames={memberNames}
            onDropTask={handleDropTask}
            onInvalidDrop={handleInvalidDrop}
          />

          {items.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {filtersActive ? "没有符合条件的任务" : "暂无任务"}
            </p>
          ) : null}
        </>
      )}

      <Dialog
        open={rejectTarget !== null}
        onOpenChange={(open) => {
          if (!open) {
            setRejectTarget(null);
            setRejectReason("");
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>打回任务 · {rejectTarget?.code}</DialogTitle>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="board-reject-reason">打回理由（必填）</Label>
            <Input
              id="board-reject-reason"
              placeholder="请填写打回原因，执行人将据此继续处理"
              value={rejectReason}
              onChange={(event) => setRejectReason(event.target.value)}
            />
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setRejectTarget(null)}>
              取消
            </Button>
            <Button
              disabled={rejectReason.trim() === "" || transitioningTaskId !== null}
              onClick={() => {
                if (rejectTarget === null) {
                  return;
                }
                const target = rejectTarget;
                const reason = rejectReason;
                setRejectTarget(null);
                setRejectReason("");
                void runBoardTransition(target, "IN_PROGRESS", reason);
              }}
            >
              确认打回
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <TaskFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaults={{ projectId: project.id }}
      />
    </div>
  );
}

/** 看板筛选条件的 URL 形态（只有迭代与负责人，分页固定）。 */
interface BoardSearch {
  draft: TaskFilterDraft;
}

/** 可选数字参数 → `number | undefined`（非法值当作未提供，而不是 `NaN`）。 */
function parseOptionalNumber(value: string | null): number | undefined {
  if (value === null || value.trim() === "") {
    return undefined;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : undefined;
}

/** 把查询串解析成筛选条件。 */
function parseBoardSearch(params: URLSearchParams): BoardSearch {
  return {
    draft: {
      keyword: "",
      status: "",
      taskType: "",
      assigneeEmployeeId: parseOptionalNumber(params.get("assignee")),
      cycleId: parseOptionalNumber(params.get("cycle")),
      dueBefore: "",
      projectId: undefined,
      mineAssignee: false,
      mineReporter: false,
    },
  };
}

/** 把筛选条件写回查询串（空值一律不写，保持可分享链接干净）。 */
function buildBoardSearch(draft: TaskFilterDraft): URLSearchParams {
  const params = new URLSearchParams();
  if (draft.assigneeEmployeeId !== undefined) {
    params.set("assignee", String(draft.assigneeEmployeeId));
  }
  if (draft.cycleId !== undefined) {
    params.set("cycle", String(draft.cycleId));
  }
  return params;
}
