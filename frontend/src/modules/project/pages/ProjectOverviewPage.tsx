/**
 * 项目概览 `/projects/:id/overview`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.2。本页只读（写操作在「设置」页），
 * 唯一的例外是**文档链接**：契约里它挂在概览的信息流上（§4.2.1 的
 * `[打开] [编辑] [删除]`），因此编辑入口留在这里。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **统计区的免责说明必须显示**（决策 D68）：`GET /statistics` 只含 M06 自有数据，
 *    刻意没有 `taskCount` / `doneRate`。不说明的话用户会问「为什么任务数是 0」，
 *    而实际是「M06 不知道任务数」——**一行灰字比一个错误的 0 好**；
 * 2. **「我的身份」要如实显示治理者标记**：数据范围为 `ALL` 的调用方在后端被视作
 *    隐式 `OWNER`（决策 D78），项目详情**返回** `governor`。因此这里直接显示是 / 否，
 *    而不是写「接口未返回该标记」——旧文案在缺陷 O-25 修复后已不成立；
 * 3. **自定义字段无定义时整个区块不渲染**：渲染一个空区块会让人以为「加载失败」。
 *    这里的字段是**只读展示**，编辑统一在设置页（`PUT` 是整体替换，两处可写会互相覆盖）；
 * 4. **负责人不在在职成员中时要告警**：`project.ownerless` 的 UI 面。
 *    判据是「详情返回的成员里找不到这位负责人」——详情默认只带在职成员，
 *    因此这个判据能发现离职，但**无法区分「已离职」与「被移出项目」**，文案如实写「可能」。
 */
import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Link } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { DataState } from "@/components/data-state";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { requirementApi } from "@/modules/requirement/api";
import { REQUIREMENT_PERMISSIONS } from "@/modules/requirement/permissions";
import { taskApi } from "@/modules/task/api";
import { TASK_PERMISSIONS } from "@/modules/task/permissions";
import { testCaseApi } from "@/modules/testcase/api";
import { TESTCASE_PERMISSIONS } from "@/modules/testcase/permissions";

import { ProjectDocLinkList } from "../components/ProjectDocLinkList";
import { ProjectRoleBadge } from "../components/ProjectRoleBadge";
import { useProjectStatistics } from "../hooks/use-project-statistics";
import {
  displayEmployeeName,
  displayOrganizationName,
  formatDateTime,
  formatLocalDate,
  formatPercent,
} from "../lib/project-format";
import { roleAtLeastOrGovernor } from "../permissions";
import { useProjectContext } from "../project-context";
import { PROJECT_HEALTH_STATUS_LABELS, PROJECT_TYPE_LABELS } from "../types";

/** 一行「标签 : 值」。 */
function InfoRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex gap-2 text-sm">
      <span className="w-20 shrink-0 text-muted-foreground">{label}</span>
      <span className="min-w-0 flex-1 break-words">{children}</span>
    </div>
  );
}

export function ProjectOverviewPage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const { can } = usePermission();
  const statistics = useProjectStatistics(project.id);

  const canReq = can(REQUIREMENT_PERMISSIONS.VIEW);
  const canTask = can(TASK_PERMISSIONS.VIEW);
  const canTestCase = can(TESTCASE_PERMISSIONS.VIEW);

  const reqStats = useQuery({
    queryKey: ["project", project.id, "cross-stats", "requirements"],
    queryFn: () => requirementApi.list({ projectId: project.id, page: 1, pageSize: 1 }),
    enabled: canReq,
    staleTime: 60_000,
  });
  const taskOverview = useQuery({
    queryKey: ["project", project.id, "cross-stats", "tasks-overview"],
    queryFn: () => taskApi.projectOverview(project.id),
    enabled: canTask,
    staleTime: 60_000,
  });
  const issueStats = useQuery({
    queryKey: ["project", project.id, "cross-stats", "issues"],
    queryFn: () => taskApi.projectIssues(project.id, { page: 1, pageSize: 1 }),
    enabled: canTask,
    staleTime: 60_000,
  });
  const caseStats = useQuery({
    queryKey: ["project", project.id, "cross-stats", "testcases"],
    queryFn: () => testCaseApi.listProjectTestCases(project.id, { pageNumber: 1, pageSize: 1 }),
    enabled: canTestCase,
    staleTime: 60_000,
  });

  const leadMember = project.members.find((member) => member.employeeId === project.leadEmployeeId);
  const leadLeft = project.leadEmployeeId !== null && leadMember === undefined;
  const leadDisplay = displayEmployeeName(project.leadEmployeeId, project.leadEmployeeName);

  return (
    <div className="space-y-4">
      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">基本信息</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            <InfoRow label="编码">
              <span className="font-mono">{project.code}</span>
            </InfoRow>
            <InfoRow label="名称">{project.name}</InfoRow>
            <InfoRow label="企业">
              {displayOrganizationName(project.organizationId, project.organizationName)}
            </InfoRow>
            <InfoRow label="负责人">
              <span className={leadLeft ? "text-destructive" : undefined}>{leadDisplay}</span>
              <span className="ml-2 text-xs text-muted-foreground">
                员工标识 #{project.leadEmployeeId ?? "—"}
              </span>
            </InfoRow>
            <InfoRow label="开始日期">{formatLocalDate(project.startDate)}</InfoRow>
            <InfoRow label="目标日期">{formatLocalDate(project.targetDate)}</InfoRow>
            <InfoRow label="研发模式">
              {project.projectType
                ? (PROJECT_TYPE_LABELS[project.projectType] ?? project.projectType)
                : "Scrum 敏捷"}
            </InfoRow>
            <InfoRow label="健康度">
              {project.healthStatus
                ? (PROJECT_HEALTH_STATUS_LABELS[project.healthStatus] ?? project.healthStatus)
                : "正常推进"}
            </InfoRow>
            <InfoRow label="代码仓库">
              {project.repoUrl ? (
                <span className="font-mono text-xs">{project.repoUrl}</span>
              ) : (
                <span className="text-muted-foreground">未填写</span>
              )}
            </InfoRow>
            <InfoRow label="描述">
              {project.description === null || project.description.trim() === "" ? (
                <span className="text-muted-foreground">未填写</span>
              ) : (
                project.description
              )}
            </InfoRow>
          </CardContent>
        </Card>

        <div className="space-y-4">
          <Card>
            <CardHeader>
              <CardTitle className="text-sm">我的身份</CardTitle>
            </CardHeader>
            <CardContent className="space-y-2">
              <InfoRow label="项目角色">
                <ProjectRoleBadge role={myRole} />
              </InfoRow>
              <InfoRow label="治理者">
                {governor ? <span>是</span> : <span className="text-muted-foreground">否</span>}
              </InfoRow>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-sm">时间</CardTitle>
            </CardHeader>
            <CardContent className="space-y-2">
              <InfoRow label="创建于">{formatDateTime(project.createdAt)}</InfoRow>
              <InfoRow label="更新于">{formatDateTime(project.updatedAt)}</InfoRow>
              {project.archivedAt === null ? null : (
                <InfoRow label="归档于">{formatDateTime(project.archivedAt)}</InfoRow>
              )}
            </CardContent>
          </Card>
        </div>
      </div>

      {leadLeft ? (
        <div className="rounded-lg border border-destructive/40 p-3 text-sm">
          <p className="font-medium">负责人可能已不在项目内</p>
          <p className="text-muted-foreground">
            该负责人不在当前在职成员中，请尽快在「设置」中转移负责人。
          </p>
        </div>
      ) : null}

      {project.customFields.length === 0 ? null : (
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">自定义字段</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {project.customFields.map((field) => (
              <InfoRow key={field.fieldId} label={field.label}>
                {field.value === null || field.value === "" ? (
                  <span className="text-muted-foreground">未填写</span>
                ) : (
                  field.value
                )}
                <span className="ml-2 font-mono text-xs text-muted-foreground">{field.code}</span>
              </InfoRow>
            ))}
          </CardContent>
        </Card>
      )}

      {canReq || canTask || canTestCase ? (
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">研发交付统计</CardTitle>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              {canReq ? (
                <Link
                  to={`/projects/${project.id}/requirements`}
                  className="rounded-md border p-3 transition-colors hover:bg-accent/50"
                >
                  <p className="text-xs text-muted-foreground">需求总数</p>
                  <p className="mt-1 text-xl font-semibold tabular-nums">
                    {reqStats.isLoading ? "…" : (reqStats.data?.data.total ?? "—")}
                  </p>
                </Link>
              ) : null}
              {canTask ? (
                <Link
                  to={`/projects/${project.id}/tasks/tree`}
                  className="rounded-md border p-3 transition-colors hover:bg-accent/50"
                >
                  <p className="text-xs text-muted-foreground">任务总数</p>
                  <p className="mt-1 text-xl font-semibold tabular-nums">
                    {taskOverview.isLoading ? "…" : (taskOverview.data?.total ?? "—")}
                  </p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    已完成 {taskOverview.data?.completed ?? "—"}
                  </p>
                </Link>
              ) : null}
              {canTask ? (
                <Link
                  to={`/projects/${project.id}/issues`}
                  className="rounded-md border p-3 transition-colors hover:bg-accent/50"
                >
                  <p className="text-xs text-muted-foreground">缺陷总数</p>
                  <p className="mt-1 text-xl font-semibold tabular-nums">
                    {issueStats.isLoading ? "…" : (issueStats.data?.total ?? "—")}
                  </p>
                </Link>
              ) : null}
              {canTestCase ? (
                <Link
                  to={`/projects/${project.id}/testcases`}
                  className="rounded-md border p-3 transition-colors hover:bg-accent/50"
                >
                  <p className="text-xs text-muted-foreground">测试用例数</p>
                  <p className="mt-1 text-xl font-semibold tabular-nums">
                    {caseStats.isLoading ? "…" : (caseStats.data?.data.total ?? "—")}
                  </p>
                </Link>
              ) : null}
            </div>
            {canTask ? (
              <DataState
                loading={taskOverview.isLoading}
                error={taskOverview.error}
                empty={false}
                emptyText=""
                onRetry={() => void taskOverview.refetch()}
                skeletonRows={2}
              >
                {taskOverview.data ? (
                  <div className="mt-4 space-y-2 text-sm">
                    <p>
                      完成率：{formatPercent(taskOverview.data.completionRate)} · 逾期任务：
                      {taskOverview.data.overdue}
                    </p>
                    {taskOverview.data.assignees.length > 0 ? (
                      <div className="overflow-x-auto">
                        <table className="w-full text-left text-xs">
                          <thead className="text-muted-foreground">
                            <tr>
                              <th className="py-1">负责人</th>
                              <th>总数</th>
                              <th>完成</th>
                              <th>逾期</th>
                            </tr>
                          </thead>
                          <tbody>
                            {taskOverview.data.assignees.map((assignee) => (
                              <tr key={assignee.employeeId ?? "unassigned"} className="border-t">
                                <td className="py-1">{assignee.name}</td>
                                <td>{assignee.total}</td>
                                <td>{assignee.completed}</td>
                                <td>{assignee.overdue}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    ) : null}
                  </div>
                ) : null}
              </DataState>
            ) : null}
          </CardContent>
        </Card>
      ) : null}

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">统计</CardTitle>
        </CardHeader>
        <CardContent>
          <DataState
            loading={statistics.isLoading}
            error={statistics.error}
            empty={false}
            emptyText=""
            onRetry={() => void statistics.refetch()}
            skeletonRows={2}
          >
            {statistics.data === undefined ? (
              <Skeleton className="h-9 w-full" />
            ) : (
              <div className="space-y-2">
                <p className="text-sm">
                  成员 {statistics.data.memberCount}（在职 {statistics.data.activeMemberCount} ·
                  负责人 {statistics.data.ownerCount}） · 迭代 {statistics.data.cycleCount}
                  {statistics.data.activeCycle === null
                    ? "（无进行中）"
                    : `（进行中：${statistics.data.activeCycle.name}）`}{" "}
                  · 里程碑 {statistics.data.milestoneTotal}（完成{" "}
                  {statistics.data.milestoneCompleted} · 完成率{" "}
                  {formatPercent(statistics.data.milestoneCompletionRate)}） · 文档链接{" "}
                  {statistics.data.docLinkCount} · 必填字段完成率{" "}
                  {formatPercent(statistics.data.customFieldCompletionRate)}
                </p>
                <p className="text-xs text-muted-foreground">
                  最后活动 {formatDateTime(statistics.data.lastActivityAt)}
                </p>
              </div>
            )}
          </DataState>
        </CardContent>
      </Card>

      <ProjectDocLinkList
        projectId={project.id}
        links={project.docLinks}
        writable={!archived && roleAtLeastOrGovernor(myRole, "MEMBER", governor)}
      />
    </div>
  );
}
