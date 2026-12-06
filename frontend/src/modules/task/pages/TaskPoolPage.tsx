import { useEffect, useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";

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

import { TaskDegradationNotice } from "../components/TaskDegradationNotice";
import { TaskEmptyState } from "../components/TaskEmptyState";
import { TaskErrorState } from "../components/TaskErrorState";
import { TaskFilterBar } from "../components/TaskFilterBar";
import { TaskFormDialog } from "../components/TaskFormDialog";
import { TaskTable } from "../components/TaskTable";
import { useCurrentEmployeeId } from "../hooks/use-current-employee";
import { useTaskList } from "../hooks/use-tasks";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import { TASK_PERMISSIONS } from "../permissions";
import {
  emptyTaskFilterDraft,
  hasTaskFilters,
  TASK_PAGE_SIZE,
  TASK_PAGE_SIZE_OPTIONS,
  type TaskFilterDraft,
} from "../types";

/**
 * 任务池 `/tasks`（**本模块的入口页**）。
 *
 * 对应 `07-ui-pages.md` §4.1。
 *
 * ## 筛选状态进 URL，但**持有者是页面**
 *
 * `TaskFilterBar` 是**纯展示组件**（无 `useState` / `useSearchParams`），
 * URL 状态由本页持有。这与 M06 的 `ProjectListPage`、M07 的 `RequirementPoolPage`
 * 是同一做法——否则会出现「M06 页面持有、M07 组件持有、M08 页面持有」的三套约定，
 * 而一致性优先于「更好」。
 *
 * 具体分工：
 * - **URL** 是「已生效的条件」——刷新与分享都靠它；
 * - **本地草稿** 是「正在编辑、还没点查询的条件」——输入框不该每敲一个字就改 URL；
 * - 点「查询」把草稿写进 URL；URL 变化（含浏览器前进 / 后退）时把草稿同步回来。
 *
 * 后一条需要一个 effect。它是**必要的同步**（不是可以用派生值替代的状态）：
 * 没有它，用户按浏览器「后退」后列表变了、筛选栏却还显示着上一组条件。
 *
 * ## 状态与类型是**单值**（与 M07 的关键差异）
 *
 * 后端 `TaskWebSupport.statusesOf` / `typesOf` **只接受一个值**，传逗号分隔的
 * 多值会 **400**。因此 URL 里的 `status` / `type` 是**单值**，与 M07 的
 * `status=A,B` 写法不同。前端必须跟住各自的写法。
 *
 * ## 降级态与空态必须区分（**本页最重要的一条**）
 *
 * `GET /tasks` 在 M06 不可用时返回**空列表 + `degradations`**（不是 503）。
 * 若界面只看到「空列表」就渲染「没有符合条件的任务」，用户会以为**数据丢了**。
 * 因此 {@link TaskDegradationNotice} 渲染在表格**之上**，两者同时出现。
 *
 * ## 「我负责的 / 我提的」为什么默认不可用
 *
 * 后端只有 `assigneeEmployeeId` / `reporterEmployeeId` 两个**员工标识**参数
 * （**没有** M07 那样的 `mine` 标志），而会话里只有 IAM 用户标识。任务池跨多个
 * 项目、无法一次确定「我是哪个员工」，因此这两个快捷筛选**默认禁用并说明原因**
 * （`use-current-employee.ts`）。
 *
 * **选中一个项目后即可解析**（项目成员列表里同时有 `userId` 与 `employeeId`），
 * 因此本页把「已生效的项目」传给该 hook——这让两个按钮在「按项目收窄」之后
 * 真的可用，而不是永远灰着。
 *
 * ## 本页**不做**的事
 *
 * | 不做 | 理由 |
 * |---|---|
 * | 表头点击排序 | 后端固定 `updated_at DESC`，没有排序参数（契约 §1.5） |
 * | 卡片上的动作按钮 | 状态流转只在详情页（`07-ui-pages.md` §7.2 的第 ③ 层） |
 * | 「我的任务」独立页 | 用本页的两个快捷筛选（决策 D88） |
 */
export function TaskPoolPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const search = searchParams.toString();
  const applied = parsePoolSearch(new URLSearchParams(search));

  const [draft, setDraft] = useState<TaskFilterDraft>(applied.draft);
  const [createOpen, setCreateOpen] = useState(false);

  const { can } = usePermission();
  const visibleProjects = useVisibleProjects();

  /**
   * 「我是哪个员工」。
   *
   * 传**已生效的项目**（而不是本地草稿）：草稿里的项目还没查询，用它解析出来的
   * 员工会被用于一个尚未生效的筛选，用户会看到「筛选条件与列表不一致」。
   * 未选项目时该 hook 返回 `resolvable: false` 并给出原因，两个快捷按钮据此禁用。
   */
  const currentEmployee = useCurrentEmployeeId(applied.draft.projectId ?? null);

  const selectedProjectMembers = useMemberList(applied.draft.projectId ?? 0, {
    status: "ACTIVE",
    page: 1,
    pageSize: 100,
  });

  const projectNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const project of visibleProjects.projects) {
      map.set(project.id, `${project.code} · ${project.name}`);
    }
    return map;
  }, [visibleProjects.projects]);

  const employeeNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const member of selectedProjectMembers.data?.records ?? []) {
      if (member.employeeName) {
        map.set(member.employeeId, member.employeeName);
      }
    }
    return map;
  }, [selectedProjectMembers.data]);

  /**
   * URL 变化时把草稿同步回来（浏览器前进 / 后退，以及点「查询」之后的归一）。
   *
   * 依赖 `search` 字符串（而不是 `applied.draft` 对象）：后者每次解析都是新引用，
   * 会让 effect 每次都跑。`parsePoolSearch` 是模块级函数，引用稳定。
   */
  useEffect(() => {
    setDraft(parsePoolSearch(new URLSearchParams(search)).draft);
  }, [search]);

  /**
   * 「我负责的 / 我提的」与手动选的负责人**互斥**。
   *
   * 两者最终都落到 `assigneeEmployeeId` 这一个查询参数上。若不归一，用户先手选
   * 「张三」再点「我负责的」，URL 里会同时出现两个意图，而实际生效的是其中一个
   * ——用户会看到「筛选栏说张三、列表却是我的」，且无从解释。
   * 因此勾上快捷筛选时清掉手选值，语义只有一个。
   */
  const handleDraftChange = (next: TaskFilterDraft) => {
    const normalized = { ...next };
    if (next.mineAssignee) {
      normalized.assigneeEmployeeId = undefined;
    }
    setDraft(normalized);
  };

  const effectiveAssigneeId = applied.draft.mineAssignee
    ? (currentEmployee.employeeId ?? undefined)
    : applied.draft.assigneeEmployeeId;
  const effectiveReporterId = applied.draft.mineReporter
    ? (currentEmployee.employeeId ?? undefined)
    : undefined;

  const query = useTaskList({
    projectId: applied.draft.projectId,
    status: applied.draft.status,
    taskType: applied.draft.taskType,
    assigneeEmployeeId: effectiveAssigneeId,
    reporterEmployeeId: effectiveReporterId,
    keyword: applied.draft.keyword,
    dueBefore: applied.draft.dueBefore,
    page: applied.page,
    pageSize: applied.pageSize,
  });

  const rows = query.data?.data.records ?? [];
  const total = query.data?.data.total ?? 0;
  const degradations = query.data?.degradations;

  const filtersActive = hasTaskFilters(applied.draft);

  const apply = (nextDraft: TaskFilterDraft, nextPage = 1, nextPageSize = applied.pageSize) => {
    setSearchParams(buildPoolSearch(nextDraft, nextPage, nextPageSize), { replace: true });
  };

  const reset = () => {
    const empty = emptyTaskFilterDraft();
    setDraft(empty);
    apply(empty);
  };

  const canCreate = can(TASK_PERMISSIONS.CREATE);
  const noVisibleProjects = !visibleProjects.loading && visibleProjects.projects.length === 0;
  const createDisabledReason = noVisibleProjects
    ? "当前没有可见的活动项目。任务必须属于一个项目，请先让管理员把你加入项目，或新建一个项目。"
    : undefined;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h1 className="text-xl font-semibold tracking-tight">任务池</h1>
        <Can permission={TASK_PERMISSIONS.CREATE}>
          <Button
            disabled={createDisabledReason !== undefined}
            title={createDisabledReason}
            onClick={() => setCreateOpen(true)}
          >
            新建任务
          </Button>
        </Can>
      </div>

      {/*
        降级提示渲染在表格<strong>之上</strong>，与空态<strong>同时存在</strong>（§4.1 的 ★ 条）：
        任务池在 M06 不可用时返回「空列表 + degradations」，
        把降级显示成「没有任务」会让用户以为数据丢了。
      */}
      <TaskDegradationNotice
        degradations={degradations}
        scopeHint="当前列表只包含「与你相关」的任务，并不是全部任务。"
        onFilterByProject={() => {
          window.scrollTo({ top: 0, behavior: "smooth" });
        }}
      />

      <TaskFilterBar
        draft={draft}
        onChange={handleDraftChange}
        onQuery={() => apply(draft)}
        onReset={reset}
        total={total}
        showProject
        showDueBefore
        showMine
        projects={visibleProjects.projects}
        scopeProjectId={applied.draft.projectId ?? null}
        mineAvailable={currentEmployee.resolvable && currentEmployee.employeeId !== null}
        mineUnavailableReason={currentEmployee.reason}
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
            page: query.data?.data.page ?? applied.page,
            pageSize: query.data?.data.pageSize ?? applied.pageSize,
            total,
            onPageChange: (nextPage) => apply(applied.draft, nextPage),
          }}
          emptyText={filtersActive ? "没有符合条件的任务" : "还没有任务"}
          emptyAction={
            <TaskEmptyState
              hasFilters={filtersActive}
              canCreate={canCreate}
              onClearFilters={reset}
              onCreate={() => setCreateOpen(true)}
              createDisabledReason={createDisabledReason}
            />
          }
          showProject
          projectNameMap={projectNameMap}
          employeeNameMap={employeeNameMap}
        />
      )}

      <TaskFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaults={{ projectId: applied.draft.projectId ?? null }}
      />
    </div>
  );
}

/** 任务池筛选条件的 URL 形态。 */
interface PoolSearch {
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
 * `status` / `type` 是**单值**：URL 里出现 `status=TODO,IN_PROGRESS` 时
 * 只取第一个值——后端会 400，而「静默取第一个」至少能让页面可用，
 * 并在筛选栏里如实显示生效的那一个。
 */
function parsePoolSearch(params: URLSearchParams): PoolSearch {
  const page = parseOptionalNumber(params.get("page")) ?? 1;
  const pageSize = parseOptionalNumber(params.get("pageSize")) ?? TASK_PAGE_SIZE;

  const status = (params.get("status") ?? "").split(",")[0]?.trim() ?? "";
  const taskType = (params.get("type") ?? "").split(",")[0]?.trim() ?? "";

  return {
    draft: {
      keyword: params.get("keyword") ?? "",
      status,
      taskType,
      assigneeEmployeeId: parseOptionalNumber(params.get("assignee")),
      cycleId: undefined,
      dueBefore: params.get("dueBefore") ?? "",
      projectId: parseOptionalNumber(params.get("project")),
      mineAssignee: params.get("mineAssignee") === "1",
      mineReporter: params.get("mineReporter") === "1",
    },
    page: page > 0 ? page : 1,
    pageSize: TASK_PAGE_SIZE_OPTIONS.includes(pageSize) ? pageSize : TASK_PAGE_SIZE,
  };
}

/**
 * 把筛选条件与分页写回查询串。
 *
 * **空值一律不写**：地址栏里出现 `?mineAssignee=false&dueBefore=` 这类噪音会让
 * 「可分享的链接」变长且难读，而它们在语义上与「不提供」完全相同。
 */
function buildPoolSearch(draft: TaskFilterDraft, page: number, pageSize: number): URLSearchParams {
  const params = new URLSearchParams();
  if (draft.keyword.trim() !== "") {
    params.set("keyword", draft.keyword.trim());
  }
  if (draft.status !== "") {
    params.set("status", draft.status);
  }
  if (draft.taskType !== "") {
    params.set("type", draft.taskType);
  }
  if (draft.assigneeEmployeeId !== undefined) {
    params.set("assignee", String(draft.assigneeEmployeeId));
  }
  if (draft.projectId !== undefined) {
    params.set("project", String(draft.projectId));
  }
  if (draft.dueBefore !== "") {
    params.set("dueBefore", draft.dueBefore);
  }
  if (draft.mineAssignee) {
    params.set("mineAssignee", "1");
  }
  if (draft.mineReporter) {
    params.set("mineReporter", "1");
  }
  if (page > 1) {
    params.set("page", String(page));
  }
  if (pageSize !== TASK_PAGE_SIZE) {
    params.set("pageSize", String(pageSize));
  }
  return params;
}
