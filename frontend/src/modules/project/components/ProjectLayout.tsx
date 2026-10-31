import { ArrowLeft } from "lucide-react";
import { Outlet, useLocation, useNavigate, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api-client";

import { useProjectDetail } from "../hooks/use-project";
import { useProjectTabs } from "../hooks/use-project-tabs";
import { useUnarchiveProject } from "../hooks/use-projects";
import {
  describeDegradations,
  isArchivedProject,
  isForbidden,
  isProjectNotFound,
} from "../lib/project-format";
import { PROJECT_PERMISSIONS, roleAtLeastOrGovernor } from "../permissions";
import { ProjectContext } from "../project-context";

import { ArchivedBanner } from "./ArchivedBanner";
import { DegradationNotice } from "./DegradationNotice";
import { ProjectRoleBadge } from "./ProjectRoleBadge";
import { ProjectStatusBadge } from "./ProjectStatusBadge";

/**
 * 项目详情页的容器（**所有 `/projects/:id/*` 页面的共用外壳**）。
 *
 * 职责（`07-ui-pages.md` §5.1）：
 *
 * 1. 加载项目详情（`GET /projects/{id}`）——404 时显示
 *    「项目不存在或你没有访问权限」；
 * 2. 渲染头部：编码（等宽）+ 名称 + 状态徽标 + 我的角色徽标；
 * 3. 渲染二级 Tabs（从 `REGISTERED_MODULES` 的 `projectTabs` 收集，见 §2.4）；
 * 4. 归档时渲染归档横幅；
 * 5. 降级时渲染降级提示（数据来源是详情信封顶层的 `degradations`，
 *    **不是**「名称为 `null`」的反推 —— 见 `describeDegradations` 的注释）；
 * 6. 通过 React Context 向下提供 `{ project, myRole, governor, archived }`，
 *    **避免每个 Tab 页重复请求**（4 个 Tab = 4 次请求 + 切换闪烁）。
 *    `governor` 是「数据范围为全部 → 本项目内等同 OWNER」的标记（决策 D78），
 *    各 Tab 页的角色门禁必须带上它（缺陷 O-25）。
 *
 * **本容器不做权限守卫**：可见性由后端的数据范围决定（不可见 → 404），
 * 前端没有数据范围信息，重复判定只会引入不一致。各 Tab 页与按钮各自守卫。
 *
 * **404 与 403 的区分**：404 用统一文案「不存在或你没有访问权限」——**不区分两种情况**
 * （决策 D58：区分等于确认「这个 id 存在」，可被用来枚举项目）。403 是权限点不足，
 * 与 `RequirePermission` 的 403 语义一致，因此额外给出「请联系管理员」的指引。
 */
export function ProjectLayout() {
  const params = useParams();
  const projectId = Number(params.id);
  const location = useLocation();
  const navigate = useNavigate();

  const query = useProjectDetail(projectId);
  const { tabs } = useProjectTabs();
  const unarchive = useUnarchiveProject();
  const { can } = usePermission();

  const backToList = (
    <Button variant="outline" size="sm" onClick={() => void navigate("/projects")}>
      <ArrowLeft />
      返回项目列表
    </Button>
  );

  if (query.isLoading) {
    return (
      <div className="space-y-3">
        <Skeleton className="h-8 w-64" />
        <Skeleton className="h-8 w-96" />
        <Skeleton className="h-64 w-full" />
      </div>
    );
  }

  if (query.error) {
    const apiError = query.error instanceof ApiError ? query.error : undefined;

    if (isProjectNotFound(query.error)) {
      return (
        <div className="flex flex-col items-center justify-center gap-3 py-24 text-center">
          <p className="text-lg font-semibold">项目不存在或你没有访问权限</p>
          <p className="max-w-md text-sm text-muted-foreground">
            出于安全考虑，两种情况返回同一个提示：如果提示「不存在」就说明不可见，那么
            知道一个项目标识是否存在就足以枚举出项目。请确认链接是否正确，或联系管理员确认你的数据范围。
          </p>
          {backToList}
        </div>
      );
    }

    if (isForbidden(query.error)) {
      return (
        <div className="flex flex-col items-center justify-center gap-3 py-24 text-center">
          <p className="text-2xl font-semibold">403</p>
          <p className="text-sm text-muted-foreground">
            你缺少查看项目的权限（需要 project:view）。请确认链接是否正确，或联系管理员开通权限。
          </p>
          {apiError?.traceId ? (
            <p className="text-xs text-muted-foreground">追踪号 {apiError.traceId}</p>
          ) : null}
          {backToList}
        </div>
      );
    }

    return (
      <div className="flex flex-col items-center justify-center gap-3 py-24 text-center">
        <p className="text-sm text-destructive">
          {apiError?.message ?? "项目详情加载失败，请稍后重试。"}
        </p>
        {apiError ? (
          <p className="text-xs text-muted-foreground">
            错误码 {apiError.code}
            {apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}
          </p>
        ) : null}
        <div className="flex gap-2">
          <Button variant="outline" size="sm" onClick={() => void query.refetch()}>
            重试
          </Button>
          {backToList}
        </div>
      </div>
    );
  }

  const project = query.data?.data;
  if (project === undefined) {
    return null;
  }

  const archived = isArchivedProject(project);
  const myRole = project.myRole;
  const governor = project.governor;
  const activeTab = location.pathname.split("/")[3] ?? "overview";

  // ★ 降级提示的数据来源是**真实的 `degradations`**，不是「名称为 `null`」。
  //   此前这里写的是 `describeNameDegradation({ organization: name === null, ... })`，
  //   它把「企业本来没填名字」与「组织模块挂了」混为一谈 —— 那正是「读不到当没有」。
  //   现在名称为 `null` 只影响**显示**（退化为「企业 #7」），不再附带任何猜测。
  const degradationText = describeDegradations(query.data?.degradations);

  return (
    <ProjectContext.Provider
      value={{
        project,
        myRole,
        governor,
        archived,
        refresh: () => void query.refetch(),
        refreshing: query.isFetching,
      }}
    >
      <div className="space-y-4">
        <header className="space-y-2">
          <div className="flex flex-wrap items-center gap-3">
            <span
              className="font-mono text-lg font-semibold"
              title="项目编码：创建后不可修改，且始终显示（它是团队内的口头标识）"
            >
              {project.code}
            </span>
            <span className="text-lg">{project.name}</span>
            <ProjectStatusBadge status={project.status} />
            <ProjectRoleBadge role={myRole} />
            {myRole !== null ? null : governor ? (
              <span className="text-xs text-muted-foreground">
                你不是本项目成员，但你的数据范围是「全部」：后端按「治理者」把你在本项目内
                视作负责人，写操作会被放行（并记入审计）。界面上的写操作按钮已按此放开。
              </span>
            ) : (
              <span className="text-xs text-muted-foreground">
                你不是本项目成员：界面上的写操作按钮会被隐藏。如需操作本项目，请让项目负责人把你加为成员。
              </span>
            )}
          </div>

          <Tabs
            value={activeTab}
            onValueChange={(value) => void navigate(`/projects/${project.id}/${value}`)}
          >
            <TabsList variant="line" className="flex-wrap">
              {tabs.map((tab) => {
                const trigger = (
                  <TabsTrigger key={tab.path} value={tab.path}>
                    {tab.label}
                  </TabsTrigger>
                );
                if (tab.permission === undefined) {
                  return trigger;
                }
                return (
                  <Can key={tab.path} permission={tab.permission}>
                    {trigger}
                  </Can>
                );
              })}
            </TabsList>
          </Tabs>
        </header>

        {archived ? (
          <ArchivedBanner
            // 恢复归档需要「权限点 AND 项目角色」两层都满足（`project:archive` + `≥ OWNER`）。
            // 治理者（数据范围为全部）在后端等同 OWNER，因此这里也必须算上（缺陷 O-25）。
            canRestore={
              can(PROJECT_PERMISSIONS.ARCHIVE) && roleAtLeastOrGovernor(myRole, "OWNER", governor)
            }
            restoring={unarchive.isPending}
            onRestore={() => unarchive.mutate(project.id)}
          />
        ) : null}

        <DegradationNotice text={degradationText} />

        <Outlet />
      </div>
    </ProjectContext.Provider>
  );
}
