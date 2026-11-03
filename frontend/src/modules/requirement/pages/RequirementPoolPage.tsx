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

import { RequirementDegradationNotice } from "../components/RequirementDegradationNotice";
import { RequirementEmptyState } from "../components/RequirementEmptyState";
import { RequirementErrorState } from "../components/RequirementErrorState";
import { RequirementFilters } from "../components/RequirementFilters";
import { RequirementFormDialog } from "../components/RequirementFormDialog";
import { RequirementTable } from "../components/RequirementTable";
import { useRequirementPriorities } from "../hooks/use-requirement-priorities";
import { useRequirementList } from "../hooks/use-requirements";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import { isVisibleScopeTruncated } from "../lib/requirement-format";
import { REQUIREMENT_TEMPLATES_PATH } from "../lib/requirement-paths";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import {
  REQUIREMENT_PAGE_SIZE,
  REQUIREMENT_PAGE_SIZE_OPTIONS,
  type RequirementFilterDraft,
} from "../types";

/**
 * 需求池 `/requirements`（**本模块的入口页**）。
 *
 * 对应 `07-ui-pages.md` §4.1。
 *
 * ## 筛选状态进 URL，但**持有者是页面**
 *
 * §4.1 要求「筛选后的列表可分享、可刷新」，§10 Q1 的查证结论是：M06 的
 * `ProjectFilters` 是**纯展示组件**（`grep useState` 命中 0 处），URL 状态由
 * `ProjectListPage` 持有。M07 **沿用同一做法**——否则会出现「M06 页面持有、
 * M07 组件持有」的第二套约定（一致性优先于「更好」）。
 *
 * 具体分工：
 * - **URL** 是「已生效的条件」（`useSearchParams`）——刷新与分享都靠它；
 * - **本地草稿** 是「正在编辑、还没点查询的条件」——输入框不该每敲一个字就改 URL；
 * - 点「查询」把草稿写进 URL；URL 变化（含浏览器前进/后退）时把草稿同步回来。
 *
 * 后一条需要一个 effect。它是**必要的同步**（不是可以用派生值替代的状态）：
 * 没有它，用户按浏览器「后退」后列表变了、筛选栏却还显示着上一组条件。
 *
 * ## 五个特有错误态里的四个在本页
 *
 * | 场景 | 表现 |
 * |---|---|
 * | 可见范围被收窄 | 中性提示条 + 「按项目筛选」（{@link RequirementDegradationNotice}） |
 * | M06 不可用 | **错误级**提示条：「显示的是与你相关的需求」（不是 503，接口降级为空列表） |
 * | M02 / M04 不可用 | 中性提示条（姓名 / 优先级退回原始取值） |
 * | 403 | `RequirementErrorState`（路由守卫已拦，这里是二道保险） |
 *
 * **第 1 条必须展示**：不展示的话，「依赖挂了 → 列表变空」会伪装成
 * 「系统里只有我的需求」，而用户会据此以为同事的需求丢了。
 *
 * ## 需求池与项目内列表不是同一个接口
 *
 * 本页用 `GET /requirements`（跨项目，可见性走 M06 的三分支，**可能**降级）；
 * `/projects/:id/requirements` 用 `GET /projects/{id}/requirements`
 * （可见性由路径决定，**永不**出现 `VISIBLE_SCOPE_TRUNCATED`）。
 * 两条路径共用 `RequirementTable`，但**不共用「有没有降级」的假设**。
 */
export function RequirementPoolPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const search = searchParams.toString();
  const applied = parsePoolSearch(new URLSearchParams(search));

  const [draft, setDraft] = useState<RequirementFilterDraft>(applied.draft);
  const [createOpen, setCreateOpen] = useState(false);
  const [projectHint, setProjectHint] = useState(false);

  /**
   * URL 变化时把草稿同步回来（浏览器前进 / 后退、以及点「查询」之后的归一）。
   *
   * 这是**必要的同步**而不是可以用派生值替代的状态：没有它，用户按浏览器「后退」
   * 后列表变了、筛选栏却还显示着上一组条件。
   *
   * 依赖 `search` 字符串（而不是 `applied.draft` 对象）：后者每次解析都是新引用，
   * 会让 effect 每次都跑。`parsePoolSearch` 是模块级函数，引用稳定。
   */
  useEffect(() => {
    setDraft(parsePoolSearch(new URLSearchParams(search)).draft);
  }, [search]);

  const priorities = useRequirementPriorities();
  const visibleProjects = useVisibleProjects();
  const { can } = usePermission();

  const keyword = applied.draft.keyword.trim();
  const query = useRequirementList({
    statuses: applied.draft.statuses,
    types: applied.draft.types,
    priorities: applied.draft.priorities,
    ownerEmployeeId: applied.draft.ownerEmployeeId,
    projectId: applied.draft.projectId,
    dueAfter: applied.draft.dueAfter === "" ? undefined : applied.draft.dueAfter,
    dueBefore: applied.draft.dueBefore === "" ? undefined : applied.draft.dueBefore,
    keyword: keyword === "" ? undefined : keyword,
    mine: applied.draft.mine,
    page: applied.page,
    pageSize: applied.pageSize,
  });

  const rows = query.data?.data.records ?? [];
  const total = query.data?.data.total ?? 0;
  const degradations = query.data?.degradations;

  const hasFilters =
    applied.draft.statuses.length > 0 ||
    applied.draft.types.length > 0 ||
    applied.draft.priorities.length > 0 ||
    applied.draft.ownerEmployeeId !== undefined ||
    applied.draft.projectId !== undefined ||
    applied.draft.dueAfter !== "" ||
    applied.draft.dueBefore !== "" ||
    keyword !== "" ||
    applied.draft.mine;

  /** 负责人筛选的候选企业：由**选中的项目**决定（未选项目时禁用并说明）。 */
  const selectedProject = visibleProjects.projects.find(
    (project) => project.id === applied.draft.projectId,
  );

  const apply = (
    nextDraft: RequirementFilterDraft,
    nextPage = 1,
    nextPageSize = applied.pageSize,
  ) => {
    setSearchParams(buildPoolSearch(nextDraft, nextPage, nextPageSize), { replace: true });
  };

  const reset = () => {
    const empty = emptyDraft();
    setDraft(empty);
    apply(empty);
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">需求池</h1>
          <p className="text-sm text-muted-foreground">
            跨项目的需求列表。可见范围由数据范围决定，本页不做任何额外过滤。
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {/* 模板管理是租户级配置、不属于任何项目，因此入口放在需求池头部（§4.1 的布局） */}
          <Button variant="outline" asChild>
            <Link to={REQUIREMENT_TEMPLATES_PATH}>模板管理</Link>
          </Button>
          <Can permission={REQUIREMENT_PERMISSIONS.CREATE}>
            <Button onClick={() => setCreateOpen(true)}>新建需求</Button>
          </Can>
        </div>
      </div>

      <RequirementDegradationNotice
        degradations={degradations}
        scopeHint="当前列表只包含「与我相关」的需求，并不是全部需求。"
        onFilterByProject={() => {
          setProjectHint(true);
          window.scrollTo({ top: 0, behavior: "smooth" });
        }}
      />

      {projectHint && isVisibleScopeTruncated(degradations) ? (
        <p className="text-xs text-muted-foreground">
          请在下方筛选栏的「项目」里选择具体项目后点「查询」——可见范围会从「与我相关」
          变成「这个项目」。注意：如果同时打开了「仅看我相关的」，两个条件是<strong>叠加</strong>
          的， 仍然可能看不到该项目里的全部需求。
        </p>
      ) : null}

      <RequirementFilters
        draft={draft}
        onChange={setDraft}
        onQuery={() => apply(draft)}
        onReset={reset}
        total={total}
        showProject
        projects={visibleProjects.projects}
        priorityOptions={priorities.options}
        priorityUnavailable={priorities.unavailable}
        ownerOrganizationId={selectedProject?.organizationId ?? null}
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
          hint="列表条件仍然保留在地址栏里，重试不会丢失当前的筛选。"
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
          emptyText={hasFilters ? "没有符合条件的需求" : "还没有需求"}
          emptyAction={
            <RequirementEmptyState
              hasFilters={hasFilters}
              canCreate={can(REQUIREMENT_PERMISSIONS.CREATE)}
              onClearFilters={reset}
              onCreate={() => setCreateOpen(true)}
              hint={
                hasFilters
                  ? undefined
                  : "需求池是跨项目的列表，因此只显示你有权看到的项目里的需求。若你看不到某条需求，通常是可见范围或筛选条件的问题，而不是它不存在。"
              }
            />
          }
          showProject
        />
      )}

      <RequirementFormDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}

/** 需求池筛选条件的 URL 形态。 */
interface PoolSearch {
  draft: RequirementFilterDraft;
  page: number;
  pageSize: number;
}

/** 空的筛选草稿（默认每页 {@link REQUIREMENT_PAGE_SIZE} 条）。 */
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

/** 逗号分隔的多值参数 → 数组（丢弃空项）。 */
function parseMulti(value: string | null): string[] {
  if (value === null || value.trim() === "") {
    return [];
  }
  return value
    .split(",")
    .map((item) => item.trim())
    .filter((item) => item !== "");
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
function parsePoolSearch(params: URLSearchParams): PoolSearch {
  const page = parseOptionalNumber(params.get("page")) ?? 1;
  const pageSize = parseOptionalNumber(params.get("pageSize")) ?? REQUIREMENT_PAGE_SIZE;

  return {
    draft: {
      statuses: parseMulti(params.get("status")),
      types: parseMulti(params.get("type")),
      priorities: parseMulti(params.get("priority")),
      ownerEmployeeId: parseOptionalNumber(params.get("owner")),
      projectId: parseOptionalNumber(params.get("project")),
      dueAfter: params.get("dueAfter") ?? "",
      dueBefore: params.get("dueBefore") ?? "",
      keyword: params.get("keyword") ?? "",
      mine: params.get("mine") === "1",
    },
    page: page > 0 ? page : 1,
    pageSize: REQUIREMENT_PAGE_SIZE_OPTIONS.includes(pageSize) ? pageSize : REQUIREMENT_PAGE_SIZE,
  };
}

/**
 * 把筛选条件与分页写回查询串。
 *
 * **空值一律不写**：地址栏里出现 `?mine=false&keyword=` 这类噪音会让
 * 「可分享的链接」变长且难读，而它们在语义上与「不提供」完全相同。
 */
function buildPoolSearch(
  draft: RequirementFilterDraft,
  page: number,
  pageSize: number,
): URLSearchParams {
  const params = new URLSearchParams();
  if (draft.statuses.length > 0) {
    params.set("status", draft.statuses.join(","));
  }
  if (draft.types.length > 0) {
    params.set("type", draft.types.join(","));
  }
  if (draft.priorities.length > 0) {
    params.set("priority", draft.priorities.join(","));
  }
  if (draft.ownerEmployeeId !== undefined) {
    params.set("owner", String(draft.ownerEmployeeId));
  }
  if (draft.projectId !== undefined) {
    params.set("project", String(draft.projectId));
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
