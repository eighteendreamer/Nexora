import { useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useMemberList } from "@/modules/project/hooks/use-project-members";
import { useProjectContext } from "@/modules/project/project-context";

import { TaskEmptyState } from "../components/TaskEmptyState";
import { TaskErrorState } from "../components/TaskErrorState";
import { TaskFilterBar } from "../components/TaskFilterBar";
import { TaskFormDialog } from "../components/TaskFormDialog";
import { TaskRoleGuard } from "../components/TaskRoleGuard";
import { TaskTable } from "../components/TaskTable";
import { useProjectIssueList } from "../hooks/use-tasks";
import { projectTaskBoardPath, projectTaskTreePath } from "../lib/task-paths";
import { TASK_PERMISSIONS } from "../permissions";
import {
  emptyTaskFilterDraft,
  hasTaskFilters,
  TASK_ISSUE_TYPES,
  TASK_PAGE_SIZE,
  TASK_PAGE_SIZE_OPTIONS,
  type TaskFilterDraft,
} from "../types";

/**
 * 项目内缺陷列表 `/projects/:id/issues`（`07-ui-pages.md` §4.4）。
 *
 * ## ★ 「缺陷列表」不是「另一个资源」
 *
 * `04-api-contract.md` §5.2：`GET /projects/{id}/issues` 的**响应形状与项目内
 * 任务列表逐字相同**——后端只是强制加上了四类 `taskType` 的 `IN` 条件。
 * 因此本页**复用 `TaskTable`**，只是数据源不同、默认 `taskType` 不同。
 * **不写两套表格**（写两套会让「加一列」变成要改两处）。
 *
 * ## 与看板的区别
 *
 * | | 看板 | 缺陷列表 |
 * |---|---|---|
 * | 覆盖范围 | **全部类型** | **四类 Issue**（`BUG` / `INCIDENT` / `IMPROVEMENT` / `TECHNICAL_DEBT`） |
 * | 呈现 | 按状态分列 | 表格（可排序之外的固定顺序） |
 * | 用途 | 「现在在做什么」 | 「出了什么问题」 |
 *
 * ## 「+ 新建缺陷」就是同一个「新建任务」Dialog
 *
 * 打开 `TaskFormDialog` 并把 `taskType` 默认值设为 `BUG`（决策 D90）。
 * **没有独立的「新建缺陷页」**——那会变成两套创建表单，而字段完全一样。
 *
 * ## 类型筛选只列四类
 *
 * `TaskFilterBar` 的 `taskTypes` 传 `TASK_ISSUE_TYPES`，因此下拉里不会出现
 * 「任务」——在这个页面上选「任务」会得到必然为空的结果。
 *
 * ## 分页与**降级提示为什么没有**
 *
 * 本接口**没有** `degradations`：逐字核对 `TaskProjectController.issues`，
 * 它直接返回 `PageResult`（用 `api.get`），不像 `GET /tasks` 与看板 / 树那样
 * 调 `queryService.degradations()`。这是**第 10 处契约与实现不一致**
 * （契约 §3.3 说详情与列表都带 `degradations`）。
 *
 * 因此本页**不渲染** `TaskDegradationNotice`：渲染一个永远读到 `undefined`
 * 的组件是死代码，而且会让下一个读代码的人以为这里**应该**有降级提示。
 * 项目内的可见性由路径决定，本来也不存在「可见项目过多而被收窄」这一档。
 */
export function ProjectIssueListPage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const [searchParams, setSearchParams] = useSearchParams();
  const search = searchParams.toString();
  const applied = parseIssueSearch(new URLSearchParams(search));

  const [draft, setDraft] = useState<TaskFilterDraft>(applied.draft);
  const [createOpen, setCreateOpen] = useState(false);

  const { can } = usePermission();

  useEffect(() => {
    setDraft(parseIssueSearch(new URLSearchParams(search)).draft);
  }, [search]);

  const members = useMemberList(project.id, {
    status: "ACTIVE",
    page: 1,
    pageSize: 100,
  });

  const employeeNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const member of members.data?.records ?? []) {
      if (member.employeeName) {
        map.set(member.employeeId, member.employeeName);
      }
    }
    return map;
  }, [members.data]);

  const query = useProjectIssueList(project.id, {
    taskType: applied.draft.taskType,
    status: applied.draft.status,
    assigneeEmployeeId: applied.draft.assigneeEmployeeId,
    keyword: applied.draft.keyword,
    page: applied.page,
    pageSize: applied.pageSize,
  });

  const rows = query.data?.records ?? [];
  const total = query.data?.total ?? 0;

  const filtersActive = hasTaskFilters(applied.draft);

  const apply = (nextDraft: TaskFilterDraft, nextPage = 1, nextPageSize = applied.pageSize) => {
    setSearchParams(buildIssueSearch(nextDraft, nextPage, nextPageSize), { replace: true });
  };

  const reset = () => {
    const empty = emptyTaskFilterDraft();
    setDraft(empty);
    apply(empty);
  };

  const canCreate = can(TASK_PERMISSIONS.CREATE);
  const archivedReason = "项目已归档，不能新建缺陷。如需继续推进，请先让项目负责人恢复归档。";

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <nav className="text-sm text-muted-foreground" aria-label="面包屑">
            <Link to={`/projects/${project.id}/overview`} className="hover:underline">
              {project.name}
            </Link>
            <span className="mx-1">/</span>
            <span className="text-foreground">缺陷</span>
          </nav>
          <h1 className="text-xl font-semibold tracking-tight">缺陷</h1>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <Link to={projectTaskBoardPath(project.id)}>看板</Link>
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
                  新建缺陷
                </Button>
              )}
            </TaskRoleGuard>
          </Can>
        </div>
      </div>

      <TaskFilterBar
        draft={draft}
        onChange={setDraft}
        onQuery={() => apply(draft)}
        onReset={reset}
        total={total}
        scopeProjectId={project.id}
        taskTypes={TASK_ISSUE_TYPES}
      />

      <div className="flex items-center justify-end gap-2">
        <span className="text-sm text-muted-foreground">每页</span>
        <Select
          value={String(applied.pageSize)}
          onValueChange={(value) => apply(applied.draft, 1, Number(value))}
        >
          <SelectTrigger className="w-24" aria-label="每页条数">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {TASK_PAGE_SIZE_OPTIONS.map((size) => (
              <SelectItem key={size} value={String(size)}>
                {size}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      {query.isError ? (
        <TaskErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
        />
      ) : (
        <TaskTable
          rows={rows}
          loading={query.isLoading}
          error={null}
          onRetry={() => void query.refetch()}
          pagination={{
            page: query.data?.page ?? applied.page,
            pageSize: query.data?.pageSize ?? applied.pageSize,
            total,
            onPageChange: (nextPage) => apply(applied.draft, nextPage),
          }}
          emptyText={filtersActive ? "没有符合条件的缺陷" : "这个项目还没有缺陷"}
          emptyAction={
            <TaskEmptyState
              hasFilters={filtersActive}
              canCreate={canCreate}
              onClearFilters={reset}
              onCreate={() => setCreateOpen(true)}
              createLabel="新建缺陷"
              createDisabledReason={archived ? archivedReason : undefined}
            />
          }
          employeeNameMap={employeeNameMap}
        />
      )}

      <TaskFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaults={{ projectId: project.id, taskType: "BUG" }}
        createLabel="新建缺陷"
      />
    </div>
  );
}

/** 缺陷列表筛选条件的 URL 形态。 */
interface IssueSearch {
  draft: TaskFilterDraft;
  page: number;
  pageSize: number;
}

/** 可选数字参数 → `number | undefined`（非法值当作未提供，而不是 `NaN`）。 */
function parseOptionalNumber(value: string | null): number | undefined {
  if (value === null || value.trim() === "") {
    return undefined;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : undefined;
}

/**
 * 把查询串解析成筛选条件与分页。
 *
 * `type` 只接受**四类缺陷之一**：URL 里出现 `type=TASK`（或任何非缺陷类型）时
 * 忽略它并回到「全部四类」——把 `TASK` 发给后端虽然合法，但结果必然为空，
 * 而用户会以为「这个项目没有缺陷」。
 */
function parseIssueSearch(params: URLSearchParams): IssueSearch {
  const page = parseOptionalNumber(params.get("page")) ?? 1;
  const pageSize = parseOptionalNumber(params.get("pageSize")) ?? TASK_PAGE_SIZE;
  const rawType = (params.get("type") ?? "").split(",")[0]?.trim() ?? "";
  const taskType = (TASK_ISSUE_TYPES as readonly string[]).includes(rawType) ? rawType : "";
  const rawStatus = (params.get("status") ?? "").split(",")[0]?.trim() ?? "";

  return {
    draft: {
      keyword: params.get("keyword") ?? "",
      status: rawStatus,
      taskType,
      assigneeEmployeeId: parseOptionalNumber(params.get("assignee")),
      cycleId: undefined,
      dueBefore: "",
      projectId: undefined,
      mineAssignee: false,
      mineReporter: false,
    },
    page: page > 0 ? page : 1,
    pageSize: TASK_PAGE_SIZE_OPTIONS.includes(pageSize) ? pageSize : TASK_PAGE_SIZE,
  };
}

/** 把筛选条件与分页写回查询串（空值一律不写，保持可分享链接干净）。 */
function buildIssueSearch(draft: TaskFilterDraft, page: number, pageSize: number): URLSearchParams {
  const params = new URLSearchParams();
  if (draft.keyword.trim() !== "") {
    params.set("keyword", draft.keyword.trim());
  }
  if (draft.taskType !== "") {
    params.set("type", draft.taskType);
  }
  if (draft.status !== "") {
    params.set("status", draft.status);
  }
  if (draft.assigneeEmployeeId !== undefined) {
    params.set("assignee", String(draft.assigneeEmployeeId));
  }
  if (page > 1) {
    params.set("page", String(page));
  }
  if (pageSize !== TASK_PAGE_SIZE) {
    params.set("pageSize", String(pageSize));
  }
  return params;
}
