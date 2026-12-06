/**
 * 项目视图 `/projects/:id/views`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.6 与 {@code 04-api-contract.md} §6。
 *
 * <p>四个不能省的呈现：
 *
 * 1. **视图不渲染内容**：本模块的视图是「保存的筛选配置」，它的内容（任务列表 / 看板）
 *    由任务模块渲染。这一点必须写在页面上，否则用户会以为功能没做完——
 *    空态文案与页脚都说明了它；
 * 2. **前端不能假设「列表里的视图都是我的」**：项目 `OWNER` 会看到他人的私有视图，
 *    因此每张卡片都显示归属（`私有 / 团队共享` + 创建者），
 *    编辑与删除也按「本人 或 项目负责人」判定；
 * 3. **筛选条件用键值对编辑器**（决策 D116）：`filter` 是任务模块的字段语义，
 *    本模块不解析，因此只能做通用的键值对编辑，并提示「字段名由任务模块定义」；
 * 4. **「打开」是只读展示配置**（决策 D111）：任务列表尚未交付，
 *    跳过去只会得到 404。第一阶段先在本页把配置的可读形式展示出来。
 */
import { useState } from "react";
import { useNavigate } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { ProjectRoleGuard } from "../components/ProjectRoleGuard";
import { ProjectViewFormDialog } from "../components/ProjectViewFormDialog";
import { useDeleteView, useViewList } from "../hooks/use-project-views";
import { describeViewOwnership, toFilterEntries } from "../lib/project-format";
import { PROJECT_PERMISSIONS, roleAtLeastOrGovernor } from "../permissions";
import { useProjectContext } from "../project-context";
import {
  PROJECT_LIMITS,
  VIEW_LAYOUT_LABELS,
  type ProjectSavedView,
  type ViewLayout,
} from "../types";

/** 把 `filter` 摊成一行可读文本；空对象表示「不筛选」。 */
function summarizeFilter(filter: Record<string, unknown> | null): string {
  const entries = toFilterEntries(filter);
  if (entries.length === 0) {
    return "全部（无筛选条件）";
  }
  return entries.map((row) => `${row.key} = ${row.value}`).join(" · ");
}

/** 按视图布局与筛选条件拼出目标路由，直接打开对应的看板或任务列表。 */
function buildViewTargetUrl(projectId: number, view: ProjectSavedView): string {
  const entries = toFilterEntries(view.filter);
  const params = new URLSearchParams();
  if (view.layout === "BOARD") {
    for (const { key, value } of entries) {
      if (key === "cycleId" || key === "cycle") {
        params.set("cycle", value);
      } else if (key === "assigneeEmployeeId" || key === "assignee") {
        params.set("assignee", value);
      }
    }
    const qs = params.toString();
    return qs ? `/projects/${projectId}/board?${qs}` : `/projects/${projectId}/board`;
  }

  params.set("project", String(projectId));
  for (const { key, value } of entries) {
    if (key === "status") {
      params.set("status", value);
    } else if (key === "taskType" || key === "type") {
      params.set("type", value);
    } else if (key === "assigneeEmployeeId" || key === "assignee") {
      params.set("assignee", value);
    } else if (key === "keyword") {
      params.set("keyword", value);
    } else if (key === "dueBefore") {
      params.set("dueBefore", value);
    }
  }
  return `/tasks?${params.toString()}`;
}

export function ProjectViewPage() {
  const navigate = useNavigate();
  const { project, myRole, governor, archived } = useProjectContext();
  const currentUserId = useAuthStore((state) => state.user?.id);
  const currentUserIdText = currentUserId === undefined ? undefined : String(currentUserId);

  const views = useViewList(project.id);
  const remove = useDeleteView(project.id);

  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectSavedView | null>(null);
  const [deleting, setDeleting] = useState<ProjectSavedView | null>(null);
  const [opening, setOpening] = useState<ProjectSavedView | null>(null);

  const rows = views.data ?? [];
  const writable = !archived;
  const limitReached = rows.length >= PROJECT_LIMITS.VIEW_MAX_COUNT;

  /** 本人创建的视图，或当前用户是项目负责人（可以管理他人的视图）。 */
  const canManage = (view: ProjectSavedView) =>
    (currentUserIdText !== undefined && view.ownerId === currentUserIdText) ||
    roleAtLeastOrGovernor(myRole, "OWNER", governor);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h1 className="text-xl font-semibold tracking-tight">
          视图（{rows.length} / 上限 {PROJECT_LIMITS.VIEW_MAX_COUNT}）
        </h1>
        <Can permission={PROJECT_PERMISSIONS.VIEW_CONFIG_MANAGE}>
          <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
            {() => (
              <Button
                disabled={!writable || limitReached}
                title={
                  writable
                    ? limitReached
                      ? "视图数已达上限，请先删除不再使用的视图"
                      : undefined
                    : "项目已归档，内容为只读"
                }
                onClick={() => setCreateOpen(true)}
              >
                创建视图
              </Button>
            )}
          </ProjectRoleGuard>
        </Can>
      </div>

      <DataState
        loading={views.isLoading}
        error={views.error}
        empty={rows.length === 0}
        emptyText="暂无视图"
        onRetry={() => void views.refetch()}
        skeletonRows={3}
      >
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {rows.map((view) => {
            const manageable = canManage(view);
            return (
              <Card key={view.id}>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2 text-sm">
                    <span className="min-w-0 truncate" title={view.name}>
                      {view.name}
                    </span>
                    <Badge variant="outline">{view.shared ? "团队共享" : "私有"}</Badge>
                  </CardTitle>
                </CardHeader>
                <CardContent className="space-y-2">
                  <p className="text-sm">
                    <span className="text-muted-foreground">布局：</span>
                    {VIEW_LAYOUT_LABELS[view.layout as ViewLayout] ?? view.layout}
                  </p>
                  <p className="text-sm">
                    <span className="text-muted-foreground">筛选：</span>
                    <span className="break-words">{summarizeFilter(view.filter)}</span>
                  </p>
                  {view.groupBy === null || view.groupBy === "" ? null : (
                    <p className="text-sm">
                      <span className="text-muted-foreground">分组：</span>
                      {view.groupBy}
                    </p>
                  )}
                  <p className="text-xs text-muted-foreground">
                    {describeViewOwnership(view.shared, view.ownerId, currentUserIdText)}
                  </p>

                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <Button
                      variant="default"
                      size="sm"
                      onClick={() => void navigate(buildViewTargetUrl(project.id, view))}
                    >
                      打开
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => setOpening(view)}>
                      配置
                    </Button>
                    <Can permission={PROJECT_PERMISSIONS.VIEW_CONFIG_MANAGE}>
                      <ProjectRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
                        {() => (
                          <>
                            <Button
                              variant="outline"
                              size="sm"
                              disabled={!writable || !manageable}
                              title={
                                writable
                                  ? manageable
                                    ? undefined
                                    : "只有视图创建者或项目负责人可以修改他人的视图"
                                  : "项目已归档，内容为只读"
                              }
                              onClick={() => setEditing(view)}
                            >
                              编辑
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              className="text-destructive"
                              disabled={!writable || !manageable}
                              title={
                                writable
                                  ? manageable
                                    ? undefined
                                    : "只有视图创建者或项目负责人可以删除他人的视图"
                                  : "项目已归档，内容为只读"
                              }
                              onClick={() => setDeleting(view)}
                            >
                              删除
                            </Button>
                          </>
                        )}
                      </ProjectRoleGuard>
                    </Can>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      </DataState>

      <ProjectViewFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        projectId={project.id}
      />

      <ProjectViewFormDialog
        key={editing ? `edit-${editing.id}` : "edit-closed"}
        open={editing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setEditing(null);
          }
        }}
        projectId={project.id}
        view={editing}
      />

      <Dialog
        open={opening !== null}
        onOpenChange={(open) => {
          if (!open) {
            setOpening(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>视图配置：{opening?.name}</DialogTitle>
          </DialogHeader>

          {opening === null ? null : (
            <div className="space-y-2 text-sm">
              <p>
                <span className="text-muted-foreground">布局：</span>
                {VIEW_LAYOUT_LABELS[opening.layout as ViewLayout] ?? opening.layout}
              </p>
              <p>
                <span className="text-muted-foreground">共享：</span>
                {opening.shared ? "团队共享" : "私有"}
              </p>
              <p>
                <span className="text-muted-foreground">归属：</span>
                {describeViewOwnership(opening.shared, opening.ownerId, currentUserIdText)}
              </p>
              <p>
                <span className="text-muted-foreground">分组：</span>
                {opening.groupBy ?? "未设置"}
              </p>
              <p>
                <span className="text-muted-foreground">排序：</span>
                {opening.sortSpec ?? "未设置"}
              </p>
              <div>
                <p className="text-muted-foreground">筛选条件</p>
                {toFilterEntries(opening.filter).length === 0 ? (
                  <p className="text-muted-foreground">无</p>
                ) : (
                  <ul className="mt-1 space-y-1">
                    {toFilterEntries(opening.filter).map((row) => (
                      <li key={row.key} className="flex gap-2 font-mono text-xs">
                        <span className="text-muted-foreground">{row.key}</span>
                        <span>=</span>
                        <span className="break-all">{row.value}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          )}

          <DialogFooter>
            <Button variant="outline" onClick={() => setOpening(null)}>
              关闭
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) {
            setDeleting(null);
          }
        }}
        title="删除视图"
        description={<span>删除视图「{deleting?.name}」后无法恢复。</span>}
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
