/**
 * 部门页 `/organizations/:orgId/departments`。
 *
 * 左树右详情的双栏布局（07-ui-pages.md §4.3）：比「表格 + 展开行」更能表达层级。
 * 移动部门走显式对话框，不做拖拽。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { useErrorToast } from "@/lib/use-error-toast";

import { DepartmentFormDialog } from "../components/DepartmentFormDialog";
import { DepartmentMoveDialog } from "../components/DepartmentMoveDialog";
import { DepartmentTree } from "../components/DepartmentTree";
import {
  useDepartmentList,
  useDepartmentTree,
  useDisableDepartment,
} from "../hooks/use-departments";
import { findTreeNode } from "../lib/tree";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Department, DepartmentTreeNode } from "../types";

type DialogState =
  | { kind: "create"; parentId: number | null }
  | { kind: "edit"; department: Department }
  | { kind: "move"; department: Department }
  | { kind: "disable"; department: Department }
  | null;

export function DepartmentPage() {
  const params = useParams<{ orgId: string }>();
  const organizationId = Number(params.orgId);

  const tree = useDepartmentTree(organizationId);
  const flat = useDepartmentList(organizationId);
  const disableDepartment = useDisableDepartment(organizationId);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [dialog, setDialog] = useState<DialogState>(null);

  const invalidOrganizationId = !Number.isFinite(organizationId) || organizationId <= 0;
  // 路由参数不合法也是「失败提示」，走 toast；此时页面没有可信数据可画。
  useErrorToast(
    invalidOrganizationId ? `invalid-org-id:${params.orgId ?? ""}` : undefined,
    invalidOrganizationId ? "企业标识不合法" : undefined,
  );

  if (invalidOrganizationId) {
    return null;
  }

  const nodes: DepartmentTreeNode[] = tree.data ?? [];
  const selected = selectedId === null ? null : findTreeNode(nodes, selectedId);

  /** 树节点 → 完整 Department（编辑/移动/停用对话框需要 path 等完整字段）。 */
  const toDepartment = (node: DepartmentTreeNode): Department | undefined =>
    (flat.data ?? []).find((item) => item.id === node.id);

  const openFor = (node: DepartmentTreeNode, kind: "edit" | "move" | "disable") => {
    const department = toDepartment(node);
    if (!department) {
      return;
    }
    setDialog({ kind, department } as DialogState);
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">部门树</h1>
        <Can permission={ORGANIZATION_PERMISSIONS.DEPARTMENT_MANAGE}>
          <Button onClick={() => setDialog({ kind: "create", parentId: null })}>新建根部门</Button>
        </Can>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(280px,360px)_1fr]">
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">部门结构</CardTitle>
          </CardHeader>
          <CardContent>
            <DataState
              loading={tree.isLoading}
              error={tree.error}
              empty={nodes.length === 0}
              emptyText="该企业还没有部门。"
              emptyAction={
                <Can permission={ORGANIZATION_PERMISSIONS.DEPARTMENT_MANAGE}>
                  <Button size="sm" onClick={() => setDialog({ kind: "create", parentId: null })}>
                    新建根部门
                  </Button>
                </Can>
              }
              onRetry={() => void tree.refetch()}
              skeletonRows={6}
            >
              <DepartmentTree
                nodes={nodes}
                selectedId={selectedId}
                onSelect={(node) => setSelectedId(node.id)}
                onCreateChild={(node) => setDialog({ kind: "create", parentId: node.id })}
                onRename={(node) => openFor(node, "edit")}
                onMove={(node) => openFor(node, "move")}
                onDisable={(node) => openFor(node, "disable")}
              />
            </DataState>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="text-sm">部门详情</CardTitle>
          </CardHeader>
          <CardContent>
            {selected ? (
              <div className="space-y-4">
                <div className="flex items-center gap-2">
                  <span className="text-base font-semibold">{selected.name}</span>
                  <span className="font-mono text-xs text-muted-foreground">{selected.code}</span>
                  <Badge variant={selected.status === "ACTIVE" ? "default" : "secondary"}>
                    {selected.status === "ACTIVE" ? "正常" : "已停用"}
                  </Badge>
                </div>

                <dl className="grid grid-cols-2 gap-3 text-sm">
                  <div>
                    <dt className="text-xs text-muted-foreground">层级</dt>
                    <dd>{selected.level}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">排序值</dt>
                    <dd>{selected.sortOrder}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">负责人</dt>
                    <dd>
                      {selected.leader
                        ? `${selected.leader.name ?? "未知"}（${selected.leader.employeeId}）`
                        : "未设置"}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">下级部门数</dt>
                    <dd>{selected.children.length}</dd>
                  </div>
                </dl>

                <div className="flex flex-wrap gap-2">
                  <Can permission={ORGANIZATION_PERMISSIONS.DEPARTMENT_MANAGE}>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setDialog({ kind: "create", parentId: selected.id })}
                    >
                      新建下级
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => openFor(selected, "edit")}>
                      修改
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => openFor(selected, "move")}>
                      移动到…
                    </Button>
                    <Button
                      variant="destructive"
                      size="sm"
                      onClick={() => openFor(selected, "disable")}
                    >
                      停用
                    </Button>
                  </Can>
                </div>
              </div>
            ) : (
              <p className="text-sm text-muted-foreground">在左侧选择一个部门查看详情。</p>
            )}
          </CardContent>
        </Card>
      </div>

      <DepartmentFormDialog
        key={`create-${dialog?.kind === "create" ? (dialog.parentId ?? "root") : "none"}-${dialog?.kind ?? "none"}`}
        open={dialog?.kind === "create"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        organizationId={organizationId}
        parentId={dialog?.kind === "create" ? dialog.parentId : null}
      />

      <DepartmentFormDialog
        key={`edit-${dialog?.kind === "edit" ? dialog.department.id : "none"}`}
        open={dialog?.kind === "edit"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        organizationId={organizationId}
        department={dialog?.kind === "edit" ? dialog.department : null}
      />

      {dialog?.kind === "move" ? (
        <DepartmentMoveDialog
          key={`move-${dialog.department.id}`}
          open
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
          organizationId={organizationId}
          department={dialog.department}
        />
      ) : null}

      <ConfirmDialog
        open={dialog?.kind === "disable"}
        onOpenChange={(open) => {
          if (!open) {
            disableDepartment.reset();
            setDialog(null);
          }
        }}
        title="停用部门"
        description={`停用「${dialog?.kind === "disable" ? dialog.department.name : ""}」前请确认其下已无下级部门与在职员工——后端不会级联处理。`}
        destructive
        requireReason
        reasonLabel="停用原因"
        confirmText="确认停用"
        submitting={disableDepartment.isPending}
        error={disableDepartment.error}
        onConfirm={(reason) => {
          if (dialog?.kind === "disable") {
            disableDepartment.mutate(
              { departmentId: dialog.department.id, payload: { reason, confirmed: true } },
              { onSuccess: () => setDialog(null) },
            );
          }
        }}
      />
    </div>
  );
}
