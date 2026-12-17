/**
 * 角色详情页 `/system/iam/roles/:roleId`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.5，四个 Tab：权限点 / 菜单权限 / 继承 / 基本信息。
 *
 * <p>权限点是**全量替换**语义：一次提交一个完整集合，比逐个增删更容易审计与回滚。
 * 保存前二次确认——改一个角色的权限点会同时改变**所有持有该角色的人**的权限。
 *
 * <p>菜单权限同样按**编码**全量替换：菜单目录的权威来源是 M04 System
 * （`GET /system/menus/tree`），保存时提交 `menuCodes`。刻意不用菜单 id——
 * id 会随菜单重建变化，用它保存的配置会在重建后静默失效。
 */
import { useEffect, useMemo, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";

import { useAuthStore } from "../auth/auth-store";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { FormDialog } from "@/components/form/form-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useErrorToast, useQueryErrorToast } from "@/lib/use-error-toast";

import { MenuPermissionTree } from "../components/MenuPermissionTree";
import { PermissionTree } from "../components/PermissionTree";
import { RoleScopeBadge } from "../components/RoleScopeBadge";
import {
  useAddInheritance,
  useDeleteRole,
  useMenuTree,
  usePermissions,
  useRemoveInheritance,
  useReplaceRoleMenus,
  useReplaceRolePermissions,
  useRoleDetail,
  useRoleList,
  useUpdateRole,
} from "../hooks/use-roles";
import { IAM_PERMISSIONS } from "../permissions";

const PICK = "PICK";

const updateSchema = z.object({
  name: z.string().min(1, "请填写角色名称").max(32, "名称不能超过 32 个字符"),
  description: z.string().max(512, "描述不能超过 512 个字符"),
});

type UpdateFormValues = z.infer<typeof updateSchema>;

export function RoleDetailPage() {
  const params = useParams<{ roleId: string }>();
  const navigate = useNavigate();
  const roleId = Number(params.roleId);
  const { can } = usePermission();
  const canManageRoles = can(IAM_PERMISSIONS.ROLE_MANAGE);
  const tenantId = useAuthStore((state) => state.tenantId) ?? 0;

  const detail = useRoleDetail(roleId);
  const isTemplate = detail.data?.role.tenantId === 0 && tenantId !== 0;
  const canEditRole = canManageRoles && !isTemplate;
  const canConfigureMenus = canEditRole && can("system:menu:view");
  const allPermissions = usePermissions();
  const menuTree = useMenuTree(canConfigureMenus);
  const allRoles = useRoleList();
  const updateRole = useUpdateRole(roleId);
  const deleteRole = useDeleteRole(roleId);
  const replacePermissions = useReplaceRolePermissions(roleId);
  const replaceMenus = useReplaceRoleMenus(roleId);
  const addInheritance = useAddInheritance(roleId);
  const removeInheritance = useRemoveInheritance(roleId);

  const [editOpen, setEditOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [savePermissionsOpen, setSavePermissionsOpen] = useState(false);
  const [saveMenusOpen, setSaveMenusOpen] = useState(false);
  const [draftPermissions, setDraftPermissions] = useState<string[]>([]);
  const [draftMenus, setDraftMenus] = useState<string[]>([]);
  const [parentToAdd, setParentToAdd] = useState(PICK);

  const granted = useMemo(() => detail.data?.permissions ?? [], [detail.data]);

  const invalidRoleId = !Number.isFinite(roleId) || roleId <= 0;
  // 提示统一走全局消息：路由参数不合法、菜单目录加载失败、添加继承失败都不占页面。
  useErrorToast(
    invalidRoleId ? `invalid-role-id:${params.roleId ?? ""}` : undefined,
    invalidRoleId ? "角色标识不合法" : undefined,
  );
  useQueryErrorToast(menuTree, (error) => `菜单目录加载失败：${String(error)}`);
  useErrorToast(
    addInheritance.error,
    addInheritance.error ? `添加失败：${String(addInheritance.error)}` : undefined,
  );

  // 服务端数据到达后初始化编辑态（全量替换语义要求先拿到完整集合）
  useEffect(() => {
    setDraftPermissions(detail.data ? [...detail.data.permissions] : []);
    setDraftMenus(detail.data ? [...detail.data.menuCodes] : []);
  }, [detail.data]);

  const candidateParents = useMemo(() => {
    const current = detail.data?.role;
    if (!current) {
      return [];
    }
    const existing = new Set(detail.data?.parentRoles.map((role) => role.id) ?? []);
    // 排除自身：后端也会拒绝自环，前端提前过滤是体验优化
    return (allRoles.data ?? []).filter((role) => role.id !== current.id && !existing.has(role.id));
  }, [allRoles.data, detail.data]);

  if (!Number.isFinite(roleId) || roleId <= 0) {
    return null;
  }

  const draftSet = new Set(draftPermissions);
  const permissionsChanged =
    draftPermissions.length !== granted.length || granted.some((code) => !draftSet.has(code));

  const menuCount = (detail.data?.menuCodes ?? []).length;
  const draftMenuSet = new Set(draftMenus);
  const menusChanged =
    draftMenus.length !== menuCount ||
    (detail.data?.menuCodes ?? []).some((code) => !draftMenuSet.has(code));

  return (
    <div className="space-y-4">
      <DataState
        loading={detail.isLoading}
        error={detail.error}
        empty={!detail.data}
        emptyText="角色不存在"
        onRetry={() => void detail.refetch()}
        skeletonRows={3}
      >
        {detail.data ? (
          <>
            <div className="flex items-center gap-3">
              <h1 className="text-xl font-semibold tracking-tight">{detail.data.role.name}</h1>
              <RoleScopeBadge scope={detail.data.role.scope} />
              {detail.data.role.builtIn ? <Badge variant="outline">内置</Badge> : null}
              {isTemplate ? <Badge variant="outline">平台模板 · 只读</Badge> : null}
              <span className="font-mono text-xs text-muted-foreground">
                {detail.data.role.code}
              </span>
            </div>

            <Tabs defaultValue="permissions">
              <TabsList>
                <TabsTrigger value="permissions">权限点</TabsTrigger>
                {canConfigureMenus ? <TabsTrigger value="menus">菜单权限</TabsTrigger> : null}
                <TabsTrigger value="inheritance">继承</TabsTrigger>
                <TabsTrigger value="basic">基本信息</TabsTrigger>
              </TabsList>

              <TabsContent value="permissions">
                <Card>
                  <CardHeader className="flex-row items-center justify-between">
                    <CardTitle className="text-sm">权限点</CardTitle>
                    <Can
                      permission={
                        canEditRole ? IAM_PERMISSIONS.ROLE_MANAGE : "__role_template_readonly__"
                      }
                    >
                      <Button
                        size="sm"
                        disabled={!permissionsChanged || replacePermissions.isPending}
                        onClick={() => setSavePermissionsOpen(true)}
                      >
                        保存权限点
                      </Button>
                    </Can>
                  </CardHeader>
                  <CardContent>
                    <PermissionTree
                      permissions={allPermissions.data ?? []}
                      selected={draftPermissions}
                      onChange={setDraftPermissions}
                    />
                  </CardContent>
                </Card>
              </TabsContent>

              {canConfigureMenus ? (
                <TabsContent value="menus">
                  <Card>
                    <CardHeader className="flex-row items-center justify-between">
                      <CardTitle className="text-sm">菜单可见性</CardTitle>
                      <Can
                        permission={
                          canEditRole ? IAM_PERMISSIONS.ROLE_MANAGE : "__role_template_readonly__"
                        }
                      >
                        <Button
                          size="sm"
                          disabled={!menusChanged || replaceMenus.isPending}
                          onClick={() => setSaveMenusOpen(true)}
                        >
                          保存菜单
                        </Button>
                      </Can>
                    </CardHeader>
                    <CardContent>
                      {/* 加载失败已转成全局提示；失败时不能显示「暂无可用菜单」——那是假话 */}
                      {menuTree.data && menuTree.data.length > 0 ? (
                        <MenuPermissionTree
                          nodes={menuTree.data}
                          selected={draftMenuSet}
                          onChange={setDraftMenus}
                        />
                      ) : menuTree.isError ? null : (
                        <p className="text-sm text-muted-foreground">暂无可用菜单</p>
                      )}
                    </CardContent>
                  </Card>
                </TabsContent>
              ) : null}

              <TabsContent value="inheritance">
                <Card>
                  <CardHeader>
                    <CardTitle className="text-sm">继承的父角色</CardTitle>
                  </CardHeader>
                  <CardContent className="space-y-3">
                    {detail.data.parentRoles.length === 0 ? (
                      <p className="text-sm text-muted-foreground">未继承任何角色。</p>
                    ) : (
                      <ul className="space-y-2">
                        {detail.data.parentRoles.map((role) => (
                          <li key={role.id} className="flex items-center gap-2 text-sm">
                            <span>{role.name}</span>
                            <span className="font-mono text-xs text-muted-foreground">
                              {role.code}
                            </span>
                            <Can
                              permission={
                                canEditRole
                                  ? IAM_PERMISSIONS.ROLE_MANAGE
                                  : "__role_template_readonly__"
                              }
                            >
                              <Button
                                variant="ghost"
                                size="sm"
                                className="text-muted-foreground"
                                disabled={removeInheritance.isPending}
                                onClick={() => removeInheritance.mutate(role.id)}
                              >
                                解除
                              </Button>
                            </Can>
                          </li>
                        ))}
                      </ul>
                    )}

                    <div className="flex items-center gap-2">
                      <Select value={parentToAdd} onValueChange={setParentToAdd}>
                        <SelectTrigger className="w-64">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value={PICK}>选择父角色…</SelectItem>
                          {candidateParents.map((role) => (
                            <SelectItem key={role.id} value={String(role.id)}>
                              {role.name}（{role.code}）
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                      <Can
                        permission={
                          canEditRole ? IAM_PERMISSIONS.ROLE_MANAGE : "__role_template_readonly__"
                        }
                      >
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={parentToAdd === PICK || addInheritance.isPending}
                          onClick={() =>
                            addInheritance.mutate(Number(parentToAdd), {
                              onSuccess: () => setParentToAdd(PICK),
                            })
                          }
                        >
                          添加继承
                        </Button>
                      </Can>
                    </div>
                  </CardContent>
                </Card>
              </TabsContent>

              <TabsContent value="basic" className="space-y-3">
                <Card>
                  <CardHeader className="flex-row items-center justify-between">
                    <CardTitle className="text-sm">基本信息</CardTitle>
                    <Can
                      permission={
                        canEditRole ? IAM_PERMISSIONS.ROLE_MANAGE : "__role_template_readonly__"
                      }
                    >
                      <Button variant="outline" size="sm" onClick={() => setEditOpen(true)}>
                        修改
                      </Button>
                    </Can>
                  </CardHeader>
                  <CardContent className="grid grid-cols-2 gap-4 text-sm">
                    <div>
                      <p className="text-xs text-muted-foreground">角色编码</p>
                      <p className="font-mono">{detail.data.role.code}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">作用域</p>
                      <p>{detail.data.role.scope}</p>
                    </div>
                    <div className="col-span-2">
                      <p className="text-xs text-muted-foreground">描述</p>
                      <p>{detail.data.role.description ?? "—"}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">已授权限点数</p>
                      <p>{granted.length}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">可见菜单数</p>
                      <p>{menuCount}</p>
                    </div>
                  </CardContent>
                </Card>

                {!detail.data.role.builtIn ? (
                  <Card className="border-destructive/40">
                    <CardHeader>
                      <CardTitle className="text-sm text-destructive">高危操作</CardTitle>
                    </CardHeader>
                    <CardContent>
                      <Can
                        permission={
                          canEditRole ? IAM_PERMISSIONS.ROLE_MANAGE : "__role_template_readonly__"
                        }
                      >
                        <Button variant="destructive" onClick={() => setDeleteOpen(true)}>
                          删除角色
                        </Button>
                      </Can>
                    </CardContent>
                  </Card>
                ) : null}
              </TabsContent>
            </Tabs>

            <ConfirmDialog
              open={savePermissionsOpen}
              onOpenChange={(open) => {
                if (!open) {
                  replacePermissions.reset();
                  setSavePermissionsOpen(false);
                }
              }}
              title="保存权限点"
              description={`将「${detail.data.role.name}」的权限点替换为 ${draftPermissions.length} 项。所有持有该角色的用户权限会立即随之变化。`}
              confirmText="确认保存"
              submitting={replacePermissions.isPending}
              error={replacePermissions.error}
              onConfirm={() =>
                replacePermissions.mutate(
                  { permissions: draftPermissions, confirmed: true },
                  { onSuccess: () => setSavePermissionsOpen(false) },
                )
              }
            />

            <ConfirmDialog
              open={saveMenusOpen}
              onOpenChange={(open) => {
                if (!open) {
                  replaceMenus.reset();
                  setSaveMenusOpen(false);
                }
              }}
              title="保存菜单可见性"
              description={`将「${detail.data.role.name}」的可见菜单替换为 ${draftMenus.length} 项。`}
              confirmText="确认保存"
              submitting={replaceMenus.isPending}
              error={replaceMenus.error}
              onConfirm={() =>
                replaceMenus.mutate(
                  { menuCodes: draftMenus },
                  { onSuccess: () => setSaveMenusOpen(false) },
                )
              }
            />

            <FormDialog<UpdateFormValues>
              key={editOpen ? "open" : "closed"}
              open={editOpen}
              onOpenChange={setEditOpen}
              title="修改角色"
              schema={updateSchema}
              defaultValues={{
                name: detail.data.role.name,
                description: detail.data.role.description ?? "",
              }}
              submitText="保存"
              submitting={updateRole.isPending}
              error={updateRole.error}
              onSubmit={(values) =>
                updateRole.mutate(
                  { name: values.name, description: values.description.trim() || undefined },
                  { onSuccess: () => setEditOpen(false) },
                )
              }
            >
              {(form) => (
                <>
                  <div className="space-y-2">
                    <Label htmlFor="iam-role-edit-name">角色名称</Label>
                    <Input id="iam-role-edit-name" {...form.register("name")} />
                    {form.formState.errors.name ? (
                      <p className="text-xs text-destructive">
                        {form.formState.errors.name.message}
                      </p>
                    ) : null}
                  </div>
                  <div className="space-y-2">
                    <Label htmlFor="iam-role-edit-desc">描述</Label>
                    <Input
                      id="iam-role-edit-desc"
                      placeholder="可空"
                      {...form.register("description")}
                    />
                  </div>
                </>
              )}
            </FormDialog>

            <ConfirmDialog
              open={deleteOpen}
              onOpenChange={(open) => {
                if (!open) {
                  deleteRole.reset();
                  setDeleteOpen(false);
                }
              }}
              title="删除角色"
              description={`删除「${detail.data.role.name}」会移除所有用户对该角色的持有关系，此操作不可撤销。`}
              destructive
              confirmText="确认删除"
              submitting={deleteRole.isPending}
              error={deleteRole.error}
              onConfirm={() => {
                deleteRole.mutate(true, {
                  onSuccess: () => {
                    setDeleteOpen(false);
                    navigate("/system/iam/roles", { replace: true });
                  },
                });
              }}
            />
          </>
        ) : null}
      </DataState>
    </div>
  );
}
