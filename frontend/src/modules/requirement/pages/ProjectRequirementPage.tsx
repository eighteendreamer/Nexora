import { useEffect, useState } from "react";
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
import { useProjectContext } from "@/modules/project/project-context";

import { RequirementDegradationNotice } from "../components/RequirementDegradationNotice";
import { RequirementEmptyState } from "../components/RequirementEmptyState";
import { RequirementErrorState } from "../components/RequirementErrorState";
import { RequirementFilters } from "../components/RequirementFilters";
import { RequirementFormDialog } from "../components/RequirementFormDialog";
import { RequirementRoleGuard } from "../components/RequirementRoleGuard";
import { RequirementTable } from "../components/RequirementTable";
import { useRequirementPriorities } from "../hooks/use-requirement-priorities";
import { useProjectRequirementList } from "../hooks/use-requirements";
import { parseMultiParam, serializeMultiParam } from "../lib/requirement-format";
import { projectRequirementTreePath } from "../lib/requirement-paths";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import {
  REQUIREMENT_PAGE_SIZE,
  REQUIREMENT_PAGE_SIZE_OPTIONS,
  type RequirementFilterDraft,
} from "../types";

/**
 * 项目内需求列表 `/projects/:id/requirements`（`07-ui-pages.md` §4.4）。
 *
 * ## 与需求池的四处差异（不是同一个接口）
 *
 * | 项 | 需求池 | 本页 |
 * |---|---|---|
 * | 数据源 | `GET /requirements`（跨项目） | `GET /projects/{id}/requirements`（项目由路径决定） |
 * | 项目筛选器 | 有 | **无**（项目由路径决定，再筛一次是自相矛盾） |
 * | 可见性降级 | 可能出现 `VISIBLE_SCOPE_TRUNCATED` | **永不**（可见性由路径决定，不存在跨项目收窄） |
 * | 头部 | 「需求池」+ 模板入口 | 面包屑「项目名 / 需求」+ 树视图切换 |
 *
 * 「永不降级」不等于「不用渲染降级提示」：依赖模块（M06 / M02 / M04）不可用时，
 * 列表仍会带上 `degradations`（姓名退回标识、优先级退回原始 code）。因此照常渲染
 * {@link RequirementDegradationNotice}，只是**不提供**「按项目筛选」那个动作
 * ——在这个页面上它没有意义。
 *
 * ## 项目上下文来自 M06 的 Layout，不重复请求
 *
 * 本页是 `/projects/:id/*` 下的子路由，因此自动获得项目头部、Tab 导航、归档横幅与
 * `ProjectContext`。`useProjectContext()` 的 `project` / `myRole` / `governor` /
 * `archived` 就是**同一个** `GET /projects/{id}` 的结果——本页不再发一次请求。
 * 「新建需求」的角色门禁必须带上 `governor`，否则治理者会被界面挡住（缺陷 O-25）。
 *
 * ## 归档项目：列表可读，写操作禁用并说明原因
 *
 * 「新建需求」在后端会被拒（409 `REQUIREMENT_PROJECT_ARCHIVED`），因此按钮
 * **渲染为禁用 + Tooltip**，而不是让用户填完整张表单才失败。
 *
 * ## 筛选状态由页面持有（与需求池同一做法）
 *
 * `RequirementFilters` 是**纯展示组件**（M06 已确立、§10 Q1 已查证），
 * URL 状态由页面持有。两页的 URL 参数名相同（`status` / `type` / `priority` /
 * `owner` / `dueAfter` / `dueBefore` / `keyword` / `mine` / `page` / `pageSize`），
 * 差别只在需求池多一个 `project`——因为它才有项目筛选器。
 */
export function ProjectRequirementPage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const [searchParams, setSearchParams] = useSearchParams();
  const search = searchParams.toString();
  const applied = parseProjectSearch(new URLSearchParams(search));

  const [draft, setDraft] = useState<RequirementFilterDraft>(applied.draft);
  const [createOpen, setCreateOpen] = useState(false);

  const { can } = usePermission();
  const priorities = useRequirementPriorities();

  /**
   * URL 变化时把草稿同步回来（浏览器前进 / 后退，以及点「查询」之后的归一）。
   *
   * 与需求池同一处理：这是**必要的同步**，不是可以用派生值替代的状态——
   * 没有它，用户按「后退」后列表变了、筛选栏却还显示着上一组条件。
   */
  useEffect(() => {
    setDraft(parseProjectSearch(new URLSearchParams(search)).draft);
  }, [search]);

  const keyword = applied.draft.keyword.trim();
  const query = useProjectRequirementList(project.id, {
    statuses: applied.draft.statuses,
    types: applied.draft.types,
    priorities: applied.draft.priorities,
    ownerEmployeeId: applied.draft.ownerEmployeeId,
    dueAfter: applied.draft.dueAfter === "" ? undefined : applied.draft.dueAfter,
    dueBefore: applied.draft.dueBefore === "" ? undefined : applied.draft.dueBefore,
    keyword: keyword === "" ? undefined : keyword,
    mine: applied.draft.mine,
    page: applied.page,
    pageSize: applied.pageSize,
  });

  const rows = query.data?.data.records ?? [];
  const total = query.data?.data.total ?? 0;

  const hasFilters =
    applied.draft.statuses.length > 0 ||
    applied.draft.types.length > 0 ||
    applied.draft.priorities.length > 0 ||
    applied.draft.ownerEmployeeId !== undefined ||
    applied.draft.dueAfter !== "" ||
    applied.draft.dueBefore !== "" ||
    keyword !== "" ||
    applied.draft.mine;

  const apply = (
    nextDraft: RequirementFilterDraft,
    nextPage = 1,
    nextPageSize = applied.pageSize,
  ) => {
    setSearchParams(buildProjectSearch(nextDraft, nextPage, nextPageSize), { replace: true });
  };

  const reset = () => {
    const empty = emptyDraft();
    setDraft(empty);
    apply(empty);
  };

  const archivedReason = "项目已归档，不能新建需求。如需继续推进，请先让项目负责人恢复归档。";

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <nav className="text-sm text-muted-foreground" aria-label="面包屑">
            <Link to={`/projects/${project.id}/overview`} className="hover:underline">
              {project.name}
            </Link>
            <span className="mx-1">/</span>
            <span className="text-foreground">需求</span>
          </nav>
          <h1 className="text-xl font-semibold tracking-tight">需求</h1>
          <p className="text-sm text-muted-foreground">
            这个项目里的需求。可见性由项目决定，因此这里不受「可见项目过多」的影响。
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <Link to={projectRequirementTreePath(project.id)}>树视图</Link>
          </Button>

          <Can permission={REQUIREMENT_PERMISSIONS.CREATE}>
            <RequirementRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
              {() => (
                <Button
                  disabled={archived}
                  title={archived ? archivedReason : undefined}
                  onClick={() => setCreateOpen(true)}
                >
                  新建需求
                </Button>
              )}
            </RequirementRoleGuard>
          </Can>
        </div>
      </div>

      {archived ? (
        <p className="text-xs text-muted-foreground">
          项目已归档：需求仍可查看，但不能新建或流转。归档横幅在上方（由 M06 的项目容器渲染）。
        </p>
      ) : null}

      <RequirementDegradationNotice
        degradations={query.data?.degradations}
        scopeHint="本页的可见范围由项目决定，不会因「可见项目过多」而收窄。"
      />

      <RequirementFilters
        draft={draft}
        onChange={setDraft}
        onQuery={() => apply(draft)}
        onReset={reset}
        total={total}
        priorityOptions={priorities.options}
        priorityUnavailable={priorities.unavailable}
        ownerOrganizationId={project.organizationId}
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
            {REQUIREMENT_PAGE_SIZE_OPTIONS.map((size) => (
              <SelectItem key={size} value={String(size)}>
                {size}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      {query.isError ? (
        <RequirementErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
          hint="筛选条件仍然保留在地址栏里，重试不会丢失它们。"
        />
      ) : (
        <RequirementTable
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
          emptyText={hasFilters ? "没有符合条件的需求" : "这个项目还没有需求"}
          emptyAction={
            <RequirementEmptyState
              hasFilters={hasFilters}
              canCreate={can(REQUIREMENT_PERMISSIONS.CREATE)}
              onClearFilters={reset}
              onCreate={() => setCreateOpen(true)}
              hint="这个项目还没有需求。把工作拆成需求后，谁在做、做到哪一步都会体现在这里。"
              createDisabledReason={archived ? archivedReason : undefined}
            />
          }
        />
      )}

      <RequirementFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaults={{ projectId: project.id }}
        fallbackOrganizationId={project.organizationId}
      />
    </div>
  );
}

/** 项目内列表筛选条件的 URL 形态。 */
interface ProjectSearch {
  draft: RequirementFilterDraft;
  page: number;
  pageSize: number;
}

/** 空的筛选草稿（项目内列表没有 `projectId` 这一项）。 */
function emptyDraft(): RequirementFilterDraft {
  return {
    statuses: [],
    types: [],
    priorities: [],
    ownerEmployeeId: undefined,
    projectId: undefined,
    dueAfter: "",
    dueBefore: "",
    keyword: "",
    mine: false,
  };
}

/** 可选数字参数 → `number | undefined`（非法值当作未提供，而不是 `NaN`）。 */
function parseOptionalNumber(value: string | null): number | undefined {
  if (value === null || value.trim() === "") {
    return undefined;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : undefined;
}

/** 把查询串解析成筛选条件与分页。 */
function parseProjectSearch(params: URLSearchParams): ProjectSearch {
  const page = parseOptionalNumber(params.get("page")) ?? 1;
  const pageSize = parseOptionalNumber(params.get("pageSize")) ?? REQUIREMENT_PAGE_SIZE;

  return {
    draft: {
      statuses: parseMultiParam(params.get("status")),
      types: parseMultiParam(params.get("type")),
      priorities: parseMultiParam(params.get("priority")),
      ownerEmployeeId: parseOptionalNumber(params.get("owner")),
      projectId: undefined,
      dueAfter: params.get("dueAfter") ?? "",
      dueBefore: params.get("dueBefore") ?? "",
      keyword: params.get("keyword") ?? "",
      mine: params.get("mine") === "1",
    },
    page: page > 0 ? page : 1,
    pageSize: REQUIREMENT_PAGE_SIZE_OPTIONS.includes(pageSize) ? pageSize : REQUIREMENT_PAGE_SIZE,
  };
}

/** 把筛选条件与分页写回查询串（空值一律不写，保持可分享链接干净）。 */
function buildProjectSearch(
  draft: RequirementFilterDraft,
  page: number,
  pageSize: number,
): URLSearchParams {
  const params = new URLSearchParams();
  const status = serializeMultiParam(draft.statuses);
  const type = serializeMultiParam(draft.types);
  const priority = serializeMultiParam(draft.priorities);

  if (status !== undefined) {
    params.set("status", status);
  }
  if (type !== undefined) {
    params.set("type", type);
  }
  if (priority !== undefined) {
    params.set("priority", priority);
  }
  if (draft.ownerEmployeeId !== undefined) {
    params.set("owner", String(draft.ownerEmployeeId));
  }
  if (draft.dueAfter !== "") {
    params.set("dueAfter", draft.dueAfter);
  }
  if (draft.dueBefore !== "") {
    params.set("dueBefore", draft.dueBefore);
  }
  if (draft.keyword.trim() !== "") {
    params.set("keyword", draft.keyword.trim());
  }
  if (draft.mine) {
    params.set("mine", "1");
  }
  if (page > 1) {
    params.set("page", String(page));
  }
  if (pageSize !== REQUIREMENT_PAGE_SIZE) {
    params.set("pageSize", String(pageSize));
  }
  return params;
}
