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
import type { ReactNode } from "react";

import { DataState } from "@/components/data-state";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";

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
import { PROJECT_PERMISSIONS, roleAtLeastOrGovernor } from "../permissions";
import { useProjectContext } from "../project-context";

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
  const statistics = useProjectStatistics(project.id);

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
                {governor ? (
                  <span>是（数据范围为「全部」，本项目内等同负责人）</span>
                ) : (
                  <span className="text-muted-foreground">否</span>
                )}
              </InfoRow>
              <p className="text-xs text-muted-foreground">
                数据范围为「全部」的调用方在后端会被当作本项目的隐式负责人（可执行归档等操作）。
                这一事实由后端在项目详情里返回（{governor ? "当前为是" : "当前为否"}），
                因此界面上的写操作按钮与它保持一致——不再出现「按钮点不动而后端其实放行」。
              </p>
              <Separator />
              <p className="text-xs text-muted-foreground">
                加入时间未显示：详情响应没有返回当前用户对应的员工标识，无法定位到成员行。
              </p>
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
            详情返回的在职成员里找不到这位负责人（可能已离职，也可能已被移出项目）。
            建议尽快在「设置 → 危险操作」中转移负责人——负责人缺失会影响成员管理与归档。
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
            <p className="text-xs text-muted-foreground">
              取值编辑在「设置」页：写接口是整体替换，两处都能改会互相覆盖。
            </p>
          </CardContent>
        </Card>
      )}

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
                  （这是项目自身的更新时间，不是任务最后更新时间）
                </p>
                <p className="text-xs text-muted-foreground">
                  本区块只含项目自身数据；任务 / 缺陷 / 需求 / 测试用例的统计由对应模块提供。
                  这里不显示这些数字——不是 0，而是本模块不知道。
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

      {roleAtLeastOrGovernor(myRole, "MEMBER", governor) ? null : (
        <p className="text-xs text-muted-foreground">
          文档链接的增删改需要「项目成员」及以上角色（权限点 {PROJECT_PERMISSIONS.UPDATE}）。
          你可以正常查看已有链接。
        </p>
      )}
    </div>
  );
}
