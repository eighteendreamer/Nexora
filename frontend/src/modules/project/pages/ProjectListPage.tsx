/**
 * 项目列表 `/projects`（**本模块最核心的页面**）。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.1 与 {@code 04-api-contract.md} §2 / §3.5。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **可见范围由后端算**：`GET /projects` 已按数据范围收窄，**前端不再过滤一行**
 *    ——重复判定只会引入「前端看得见、后端 404」这类不一致；
 * 2. **状态默认「活跃」而不是「全部」**：后端把 `null` 与 `ALL` 都归一为 `ACTIVE`，
 *    没有真正的「全部」取值。因此界面只给活跃 / 已归档两项，
 *    并在筛选栏写清「要查看归档项目请切换状态」——**不做假的「全部」**；
 * 3. **`scope=my` 是另一个接口**（`GET /projects/my`，返回数组、不分页、不接收筛选参数），
 *    与 `GET /projects` 语义不同。切换写进 URL（决策 D108）以便分享链接；
 * 4. **空态分三种**（§4.1.5）：筛选无结果 / 没有项目 / 没有参与的项目——
 *    后两者按 `scope` 给出不同的排查方向（决策 D106：不区分「数据范围收窄」）。
 *
 * <p>「全部项目」与「我的项目」共用同一张表与同一套列，因此只有一个列表实现。
 */
import { FolderPlus } from "lucide-react";
import { useState } from "react";
import { useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { DegradationNotice } from "../components/DegradationNotice";
import { ProjectEmptyState } from "../components/ProjectEmptyState";
import { ProjectFilters } from "../components/ProjectFilters";
import { ProjectFormDialog } from "../components/ProjectFormDialog";
import { ProjectTable } from "../components/ProjectTable";
import { useMyProjects, useProjectList } from "../hooks/use-projects";
import { describeDegradations } from "../lib/project-format";
import { PROJECT_PERMISSIONS } from "../permissions";
import {
  PROJECT_PAGE_SIZE,
  PROJECT_PAGE_SIZE_OPTIONS,
  type ProjectFilterDraft,
  type ProjectListItem,
  type ProjectScope,
  type ProjectStatus,
} from "../types";

/** 列表条件的界面草稿（不含 `scope`，它由 URL 持有）。 */
interface ListDraft {
  status: ProjectStatus;
  keyword: string;
}

const DEFAULT_DRAFT: ListDraft = { status: "ACTIVE", keyword: "" };

export function ProjectListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const scope: ProjectScope = searchParams.get("scope") === "my" ? "my" : "all";

  const [draft, setDraft] = useState<ListDraft>(DEFAULT_DRAFT);
  const [applied, setApplied] = useState<ListDraft>(DEFAULT_DRAFT);
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(PROJECT_PAGE_SIZE);
  const [createOpen, setCreateOpen] = useState(false);

  const { can } = usePermission();
  const tenantId = useAuthStore((state) => state.tenantId);
  const hasBusinessTenant = tenantId != null && tenantId > 0;

  const keyword = applied.keyword.trim();
  const listQuery = useProjectList({
    status: applied.status,
    keyword: keyword === "" ? undefined : keyword,
    page,
    pageSize,
  });
  const myQuery = useMyProjects(scope === "my");

  const query = scope === "my" ? myQuery : listQuery;
  // ⚠️ 两个接口都返回**信封**（`{data, degradations, traceId}`），这里取 `.data`。
  //    直接写 `listQuery.data?.records` 会把信封当载荷，`rows` 恒为空数组
  //    ——「列表永远是空的」而不报错，是最难发现的一类接线错误。
  const rows: ProjectListItem[] =
    scope === "my" ? (myQuery.data?.data ?? []) : (listQuery.data?.data?.records ?? []);
  const total = scope === "my" ? rows.length : (listQuery.data?.data?.total ?? 0);
  const degradations = scope === "my" ? myQuery.data?.degradations : listQuery.data?.degradations;
  const hasFilters = keyword !== "" || applied.status !== "ACTIVE";

  /** 切换范围写进 URL（决策 D108）；其余条件留在本地草稿里。 */
  const handleFiltersChange = (next: ProjectFilterDraft) => {
    setDraft({ status: next.status, keyword: next.keyword });
    if (next.scope !== scope) {
      const params = new URLSearchParams(searchParams);
      if (next.scope === "my") {
        params.set("scope", "my");
      } else {
        params.delete("scope");
      }
      setSearchParams(params, { replace: true });
      setPage(1);
    }
  };

  const handleReset = () => {
    setDraft(DEFAULT_DRAFT);
    setApplied(DEFAULT_DRAFT);
    setPage(1);
    setPageSize(PROJECT_PAGE_SIZE);
    if (scope !== "all") {
      const params = new URLSearchParams(searchParams);
      params.delete("scope");
      setSearchParams(params, { replace: true });
    }
  };

  const emptyText = hasFilters
    ? "没有符合条件的项目"
    : scope === "my"
      ? "你还没有参与任何项目"
      : "还没有项目";

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">项目</h1>
          <p className="text-sm text-muted-foreground">
            列表只显示你有权看到的项目——可见范围由数据范围决定，本页不做任何额外过滤。
          </p>
        </div>
        {hasBusinessTenant ? (
          <Can permission={PROJECT_PERMISSIONS.CREATE}>
            <Button onClick={() => setCreateOpen(true)}>
              <FolderPlus />
              创建项目
            </Button>
          </Can>
        ) : null}
      </div>

      {!hasBusinessTenant ? (
        <p className="rounded-md border border-dashed px-3 py-2 text-sm text-muted-foreground">
          平台上下文可以查看项目，但不能创建租户项目。请使用目标租户中有项目创建权限的账号登录。
        </p>
      ) : null}

      <ProjectFilters
        draft={{ ...draft, scope }}
        onChange={handleFiltersChange}
        onQuery={() => {
          setApplied(draft);
          setPage(1);
        }}
        onReset={handleReset}
        total={total}
      />

      {scope === "all" ? (
        <div className="flex items-center justify-end gap-2">
          <span className="text-sm text-muted-foreground">每页</span>{" "}
          <Select
            value={String(pageSize)}
            onValueChange={(value) => {
              setPageSize(Number(value));
              setPage(1);
            }}
          >
            <SelectTrigger className="w-24" aria-label="每页条数">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {PROJECT_PAGE_SIZE_OPTIONS.map((size) => (
                <SelectItem key={size} value={String(size)}>
                  {size}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      ) : null}

      {/* ★ 降级提示必须渲染在表格 / 空态**之上**，且与它们**并列**。
          M02 不可用时后端返回空列表 + `degradations`（不是 503）：
          只看到空列表就渲染「还没有项目」会让用户以为数据丢了。 */}
      <DegradationNotice text={describeDegradations(degradations)} />

      <ProjectTable
        rows={rows}
        loading={query.isLoading}
        error={query.error}
        onRetry={() => void query.refetch()}
        pagination={
          scope === "my"
            ? // 「我的项目」返回数组而不是分页：把 total 与 pageSize 设成相等，
              // DataTable 便不会渲染分页条（总页数恒为 1），也不需要假的翻页回调。
              {
                page: 1,
                pageSize: rows.length === 0 ? 1 : rows.length,
                total: rows.length,
                onPageChange: () => undefined,
              }
            : {
                page,
                pageSize: listQuery.data?.data?.pageSize ?? pageSize,
                total,
                onPageChange: setPage,
              }
        }
        emptyText={emptyText}
        emptyAction={
          <ProjectEmptyState
            hasFilters={hasFilters}
            canCreate={hasBusinessTenant && can(PROJECT_PERMISSIONS.CREATE)}
            onClearFilters={handleReset}
            onCreate={() => setCreateOpen(true)}
            hint={
              scope === "my"
                ? "「我的项目」= 你作为在职成员参与的项目。若你确实参与了项目却看不到，请确认你的员工档案是否已绑定当前账号。"
                : undefined
            }
          />
        }
      />

      <ProjectFormDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}
