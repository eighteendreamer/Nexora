/**
 * 项目设置 `/projects/:id/settings`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.7 与 {@code 04-api-contract.md} §2.4 / §7 / §8。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **编码显示为只读文本**：编码是团队的口头标识，改了会让所有引用失效，
 *    且更新接口根本不接受 `code`（收到非空值直接返回 `PROJECT_CODE_INVALID`）。
 *    这里不做「看起来能改但一提交就报错」的输入框；
 * 2. **危险操作独立分区 + 中性边框**：不用红色背景——状态色只用于成功 / 警告 / 错误，
 *    而「归档」不是错误，它是正常生命周期操作。用分隔线与标题区分即可；
 * 3. **基本信息复用创建 / 编辑对话框**：更新请求要带 `version`（乐观锁）并映射一堆
 *    可选字段，本页再实现一遍就等于有两份可能不一致的实现。因此这里是只读展示 +
 *    一个「编辑项目」入口，写逻辑只有一份；
 * 4. **自定义字段整体保存**：`PUT` 是整体替换，所有字段一起提交，
 *    **不做单字段即时保存**（否则两次并发保存会互相覆盖）。
 *
 * <p>权限：路由已要求 `project:update`。页内再按区块收窄——
 * 自定义字段要 `project:custom-field:manage`，危险操作要 `≥ OWNER`。
 */
import { useState, type ReactNode } from "react";

import { Can } from "@/app/permissions/Can";
import { DataState } from "@/components/data-state";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Separator } from "@/components/ui/separator";

import { ProjectArchiveDialog } from "../components/ProjectArchiveDialog";
import { ProjectCustomFieldForm } from "../components/ProjectCustomFieldForm";
import { ProjectFormDialog } from "../components/ProjectFormDialog";
import { ProjectLabelManager } from "../components/ProjectLabelManager";
import { ProjectRoleGuard } from "../components/ProjectRoleGuard";
import { ProjectTransferLeadDialog } from "../components/ProjectTransferLeadDialog";
import { useLabelList } from "../hooks/use-project-labels";
import {
  displayEmployeeName,
  displayOrganizationName,
  formatDateTime,
  formatLocalDate,
} from "../lib/project-format";
import { PROJECT_PERMISSIONS } from "../permissions";
import { useProjectContext } from "../project-context";
import { PROJECT_HEALTH_STATUS_LABELS, PROJECT_TYPE_LABELS } from "../types";

/** 只读的「标签 : 值」行。 */
function FieldRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex gap-2 text-sm">
      <span className="w-20 shrink-0 text-muted-foreground">{label}</span>
      <span className="min-w-0 flex-1 break-words">{children}</span>
    </div>
  );
}

export function ProjectSettingsPage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const labels = useLabelList(project.id);

  const [editOpen, setEditOpen] = useState(false);
  const [transferOpen, setTransferOpen] = useState(false);
  const [archiveOpen, setArchiveOpen] = useState(false);

  const writable = !archived;

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold tracking-tight">设置</h1>

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">基本信息</CardTitle>
        </CardHeader>
        <CardContent className="space-y-2">
          <FieldRow label="编码">
            <span className="font-mono" title="编码创建后不可修改（更新接口也不接受该字段）">
              {project.code}
            </span>
          </FieldRow>
          <FieldRow label="名称">{project.name}</FieldRow>
          <FieldRow label="归属企业">
            {displayOrganizationName(project.organizationId, project.organizationName)}
          </FieldRow>
          <FieldRow label="负责人">
            {displayEmployeeName(project.leadEmployeeId, project.leadEmployeeName)}
          </FieldRow>
          <FieldRow label="开始日期">{formatLocalDate(project.startDate)}</FieldRow>
          <FieldRow label="目标日期">{formatLocalDate(project.targetDate)}</FieldRow>
          <FieldRow label="研发模式">
            {project.projectType
              ? (PROJECT_TYPE_LABELS[project.projectType] ?? project.projectType)
              : "Scrum 敏捷"}
          </FieldRow>
          <FieldRow label="健康度">
            {project.healthStatus
              ? (PROJECT_HEALTH_STATUS_LABELS[project.healthStatus] ?? project.healthStatus)
              : "正常推进"}
          </FieldRow>
          <FieldRow label="代码仓库">
            {project.repoUrl ? (
              <span className="font-mono text-xs">{project.repoUrl}</span>
            ) : (
              <span className="text-muted-foreground">未填写</span>
            )}
          </FieldRow>
          <FieldRow label="描述">
            {project.description === null || project.description.trim() === "" ? (
              <span className="text-muted-foreground">未填写</span>
            ) : (
              project.description
            )}
          </FieldRow>
          <FieldRow label="更新时间">{formatDateTime(project.updatedAt)}</FieldRow>

          <div className="pt-1">
            <Can permission={PROJECT_PERMISSIONS.UPDATE}>
              <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
                {() => (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => setEditOpen(true)}
                  >
                    编辑项目
                  </Button>
                )}
              </ProjectRoleGuard>
            </Can>
          </div>
        </CardContent>
      </Card>

      <Can permission={PROJECT_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
        <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
          {() =>
            project.customFields.length === 0 ? null : (
              <ProjectCustomFieldForm projectId={project.id} fields={project.customFields} />
            )
          }
        </ProjectRoleGuard>
      </Can>

      <DataState
        loading={labels.isLoading}
        error={labels.error}
        empty={false}
        emptyText=""
        onRetry={() => void labels.refetch()}
        skeletonRows={3}
      >
        <ProjectLabelManager
          projectId={project.id}
          labels={labels.data ?? []}
          writable={writable}
        />
      </DataState>

      <Separator />

      <section className="space-y-3">
        <h2 className="text-sm font-medium">危险操作</h2>

        <div className="space-y-3 rounded-lg border p-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <p className="text-sm font-medium">转移负责人</p>
              <p className="text-xs text-muted-foreground">将项目控制权转移给其他在职成员。</p>
            </div>
            <Can permission={PROJECT_PERMISSIONS.UPDATE}>
              <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
                {() => (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，内容为只读"}
                    onClick={() => setTransferOpen(true)}
                  >
                    转移负责人
                  </Button>
                )}
              </ProjectRoleGuard>
            </Can>
          </div>

          <Separator />

          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <p className="text-sm font-medium">归档项目</p>
              <p className="text-xs text-muted-foreground">
                归档后项目内容将变为只读，可随时恢复。
              </p>
            </div>
            <Can permission={PROJECT_PERMISSIONS.ARCHIVE}>
              <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
                {() => (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={!writable}
                    title={writable ? undefined : "项目已归档，恢复入口在页面顶部的横幅里"}
                    onClick={() => setArchiveOpen(true)}
                  >
                    归档项目
                  </Button>
                )}
              </ProjectRoleGuard>
            </Can>
          </div>
        </div>
      </section>

      <ProjectFormDialog open={editOpen} onOpenChange={setEditOpen} project={project} />

      <ProjectTransferLeadDialog
        project={transferOpen ? project : null}
        onOpenChange={setTransferOpen}
      />

      <ProjectArchiveDialog project={archiveOpen ? project : null} onOpenChange={setArchiveOpen} />
    </div>
  );
}
