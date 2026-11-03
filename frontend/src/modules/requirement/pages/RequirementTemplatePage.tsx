import { useState } from "react";
import { useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { RequirementDegradationNotice } from "../components/RequirementDegradationNotice";
import { RequirementErrorState } from "../components/RequirementErrorState";
import { RequirementSkeleton } from "../components/RequirementSkeleton";
import { RequirementTemplateCard } from "../components/RequirementTemplateCard";
import { RequirementTemplateFormDialog } from "../components/RequirementTemplateFormDialog";
import { useRequirementPriorities } from "../hooks/use-requirement-priorities";
import {
  useDeleteRequirementTemplate,
  useRequirementTemplates,
} from "../hooks/use-requirement-templates";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import type { RequirementTemplate } from "../types";

/**
 * 需求模板管理 `/requirements/templates`（`07-ui-pages.md` §4.3）。
 *
 * ## 作用域是「二选一」，不是「全部 / 租户级 / 项目级」三选一
 *
 * 后端的模板列表语义是「**不传 `projectId` 只返回租户级模板**；传了返回
 * 「该项目级模板 + 租户级模板」」，它**没有**「列出所有项目级模板」的能力
 * （仓储 `listAvailable(tenantId, projectId)`）。
 *
 * 因此这里的选择器只有两个选项：`租户级` 与「某个具体项目」。若做成三选一，
 * 「全部」这个选项要么撒谎（它只能列出租户级 + 某一个项目的），要么需要 N 次请求。
 * 界面必须把这一点写出来，否则用户会以为「项目级模板都不见了」。
 *
 * ## 作用域进 URL（与需求池同一做法）
 *
 * 只有 `project` 一个参数：**没有它 = 租户级**（默认），有它 = 该项目的视角。
 * 这样「某个项目的模板列表」是可分享、可刷新的，也与 §4.1 已确立的
 * 「URL 是已生效的条件」保持一致。
 *
 * ## 为什么没有「包含已停用」开关
 *
 * 后端传 `enabled=false` 直接 400（仓储恒定过滤 `enabled = TRUE`），
 * 且**没有任何接口能列出已停用的模板**。因此「停用」在界面上是单向操作：
 * 停用后再也找不到它。本页不提供该开关（表单里也不提供），并如实说明。
 *
 * ## 三态
 *
 * 加载中 = 卡片骨架屏；空 = 「还没有模板」+ 说明 + 创建入口（无 `template:manage`
 * 权限时**不显示按钮但给出可读说明**，不让用户对着一片空白猜）；错误 =
 * {@link RequirementErrorState}（含 403 / 503 / 追踪号）。
 */
export function RequirementTemplatePage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<RequirementTemplate | null>(null);
  const [deleting, setDeleting] = useState<RequirementTemplate | null>(null);

  /** 作用域：`undefined` 表示租户级（也是默认）。 */
  const scopeProjectId = parseScopeProjectId(searchParams.get("project"));

  const templates = useRequirementTemplates({ projectId: scopeProjectId });
  const visibleProjects = useVisibleProjects();
  const priorities = useRequirementPriorities();
  const remove = useDeleteRequirementTemplate();

  const items = templates.data?.data.items ?? [];
  const degradations = templates.data?.degradations;

  /** 优先级 code → 中文标签（M04 字典不可用时为空，卡片会退回显示原始 code）。 */
  const priorityLabels = new Map(priorities.options.map((option) => [option.code, option.label]));

  const setScope = (value: string) => {
    const next = new URLSearchParams(searchParams);
    if (value === TENANT_SCOPE) {
      next.delete("project");
    } else {
      next.set("project", value);
    }
    setSearchParams(next, { replace: true });
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">需求模板</h1>
          <p className="text-sm text-muted-foreground">
            模板为新建需求预填默认值（类型 / 优先级 / 负责人 / 截止日 / 自定义字段）。
            创建需求时可选，也可以完全不用模板。
          </p>
        </div>
        <Can permission={REQUIREMENT_PERMISSIONS.TEMPLATE_MANAGE}>
          <Button onClick={() => setCreateOpen(true)}>新建模板</Button>
        </Can>
      </div>

      <div className="flex flex-wrap items-end gap-3 rounded-lg border p-3">
        <div className="flex items-center gap-1.5">
          <Label htmlFor="template-scope-filter" className="shrink-0 text-xs text-muted-foreground">作用域</Label>
          <Select
            value={scopeProjectId === undefined ? TENANT_SCOPE : String(scopeProjectId)}
            onValueChange={setScope}
          >
            <SelectTrigger id="template-scope-filter" className="w-64">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={TENANT_SCOPE}>租户级（所有项目可用）</SelectItem>
              {visibleProjects.projects.map((project) => (
                <SelectItem key={project.id} value={String(project.id)}>
                  {project.code} · {project.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <p className="max-w-xl text-xs text-muted-foreground">
          「租户级」只列出所有项目都能用的模板；选定项目后列出的是
          <strong>该项目级模板 + 租户级模板</strong>。接口没有「列出全部项目级模板」的能力，
          因此这里没有「全部」选项——不是筛选没生效。
        </p>

        <span className="ml-auto text-sm text-muted-foreground">共 {items.length} 个模板</span>
      </div>

      <RequirementDegradationNotice
        degradations={degradations}
        scopeHint="模板列表的读取依赖 M06（项目）与 M04（字典），降级时部分字段会退回原始取值。"
      />

      {templates.isPending ? (
        <RequirementSkeleton variant="card" />
      ) : templates.isError ? (
        <RequirementErrorState
          error={templates.error}
          onRetry={() => void templates.refetch()}
          retrying={templates.isFetching}
          hint="模板是租户级配置。读取失败不影响已有需求——它们只保留了创建时用过的默认值。"
        />
      ) : items.length === 0 ? (
        <div className="flex flex-col items-center gap-2 rounded-lg border border-dashed px-4 py-12 text-center">
          <p className="text-sm font-medium">还没有模板</p>
          <p className="max-w-md text-xs text-muted-foreground">
            模板可以预填需求的默认值，创建需求时可选。当前作用域下没有可用模板——
            若你要找的模板属于另一个项目，请在上方切换作用域。
          </p>
          <Can
            permission={REQUIREMENT_PERMISSIONS.TEMPLATE_MANAGE}
            fallback={
              <p className="text-xs text-muted-foreground">
                创建模板需要权限「管理需求模板」（requirement:template:manage），请联系管理员开通。
              </p>
            }
          >
            <Button size="sm" onClick={() => setCreateOpen(true)}>
              创建模板
            </Button>
          </Can>
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((template) => (
            <RequirementTemplateCard
              key={template.id}
              template={template}
              projectName={projectNameOf(template.projectId, visibleProjects.projects)}
              priorityLabel={
                template.defaultPriority === null
                  ? null
                  : (priorityLabels.get(template.defaultPriority) ?? null)
              }
              onEdit={setEditing}
              onDelete={setDeleting}
            />
          ))}
        </div>
      )}

      <p className="text-xs text-muted-foreground">
        列表只返回<strong>启用中</strong>的模板：接口不接受{" "}
        <code className="font-mono">enabled=false</code>，因此界面上没有
        「包含已停用」开关，也没有「重新启用」的入口。停用是单向操作，需要时请由管理员直接调接口处理。
      </p>

      <RequirementTemplateFormDialog open={createOpen} onOpenChange={setCreateOpen} />

      <RequirementTemplateFormDialog
        open={editing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setEditing(null);
          }
        }}
        template={editing}
      />

      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) {
            setDeleting(null);
          }
        }}
        title="删除需求模板"
        description={
          <span>
            模板「{deleting?.name}」将被删除，且无法恢复。
            <strong>已经用这个模板创建的需求不受影响</strong>
            ——模板只在创建时提供默认值，删除它不会改动任何需求。
            需要继续使用它的项目将不再在「从模板创建」里看到它。
          </span>
        }
        destructive
        confirmText="确认删除"
        submitting={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (deleting === null) {
            return;
          }
          remove.mutate(deleting.id, { onSuccess: () => setDeleting(null) });
        }}
      />
    </div>
  );
}

/** 「租户级」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const TENANT_SCOPE = "__tenant__";

/**
 * 解析 URL 里的作用域。
 *
 * 非法值（`?project=abc`）当作**租户级**处理，而不是发一个 `projectId=NaN` 的请求
 * ——后者会得到一个与「这个项目不存在」无法区分的 404。
 */
function parseScopeProjectId(value: string | null): number | undefined {
  if (value === null || value.trim() === "") {
    return undefined;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
}

/** 项目名解析；项目级模板的项目不可见（或 M06 降级）时返回 `null`，卡片会显示 `项目 #id`。 */
function projectNameOf(
  projectId: number | null,
  projects: readonly { id: number; name: string }[],
): string | null {
  if (projectId === null) {
    return null;
  }
  return projects.find((project) => project.id === projectId)?.name ?? null;
}
