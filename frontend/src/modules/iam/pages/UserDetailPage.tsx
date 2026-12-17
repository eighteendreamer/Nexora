/**
 * 用户详情页 `/system/iam/users/:userId`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.3，两个 Tab：档案 / 角色分配。
 *
 * <p>状态操作按当前状态显隐（LOCKED 才给解锁、DISABLED 才给启用）；
 * 禁用与重置密码都是高危操作，必须二次确认。
 */
import { Pencil } from "lucide-react";
import { useState } from "react";
import { useParams } from "react-router-dom";
import { z } from "zod";

import { PASSWORD_MAX_LENGTH, PASSWORD_MIN_LENGTH } from "@/lib/password";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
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
import { useErrorToast } from "@/lib/use-error-toast";
import { useDepartmentList } from "@/modules/organization/hooks/use-departments";
import { useOrganizationList } from "@/modules/organization/hooks/use-organizations";

import { useAuthStore } from "../auth/auth-store";
import { RoleScopeBadge } from "../components/RoleScopeBadge";
import { UserStatusBadge } from "../components/UserStatusBadge";
import { useGrantableRoles, useRoleList } from "../hooks/use-roles";
import {
  useAssignRole,
  useDisableUser,
  useEnableUser,
  useResetPassword,
  useRevokeRole,
  useUnlockUser,
  useUpdateUser,
  useUser,
  useUserRoles,
} from "../hooks/use-users";
import { IAM_PERMISSIONS } from "../permissions";
import type { DataScopeType, RoleScope, UserRole } from "../types";

const DATA_SCOPE_TEXT: Record<DataScopeType, string> = {
  ALL: "全部",
  ORGANIZATION: "指定企业",
  DEPARTMENT_AND_SUB: "本部门及下级",
  DEPARTMENT: "指定部门",
  SELF: "仅本人",
  CUSTOM: "自定义",
};

const editUserSchema = z.object({
  displayName: z.string().trim().min(1, "显示名不能为空").max(32, "显示名最多 32 个字符"),
  email: z.string().trim().email("邮箱格式不合法").max(128).or(z.literal("")),
  phone: z.string().trim().max(32, "手机号最多 32 个字符"),
});

type EditUserFormValues = z.infer<typeof editUserSchema>;

const resetSchema = z.object({
  newPassword: z
    .string()
    .min(PASSWORD_MIN_LENGTH, `密码至少 ${PASSWORD_MIN_LENGTH} 位`)
    .max(PASSWORD_MAX_LENGTH, "密码不能超过 64 个字符"),
});

type ResetFormValues = z.infer<typeof resetSchema>;

const assignSchema = z.object({
  roleId: z.string().min(1, "请选择角色"),
  scopeId: z.string(),
  dataScopeType: z.enum(["ALL", "ORGANIZATION", "DEPARTMENT_AND_SUB", "DEPARTMENT", "SELF"]),
  dataScopeValue: z.string(),
});

type AssignFormValues = z.infer<typeof assignSchema>;

export function UserDetailPage() {
  const params = useParams<{ userId: string }>();
  const userId = Number(params.userId);

  const currentTenantId = useAuthStore((state) => state.tenantId) ?? 0;
  const detail = useUser(userId);
  const assignments = useUserRoles(userId);
  const allRoles = useRoleList(undefined, true);
  const organizations = useOrganizationList({ page: 1, pageSize: 100 });
  const orgList = organizations.data?.records ?? [];
  const orgMap = new Map(orgList.map((org) => [org.id, org]));

  const updateUser = useUpdateUser(userId);
  const disableUser = useDisableUser(userId);
  const enableUser = useEnableUser(userId);
  const unlockUser = useUnlockUser(userId);
  const resetPassword = useResetPassword(userId);
  const assignRole = useAssignRole(userId);
  const revokeRole = useRevokeRole(userId);

  const [editOpen, setEditOpen] = useState(false);
  const [disableOpen, setDisableOpen] = useState(false);
  const [resetOpen, setResetOpen] = useState(false);
  const [assignOpen, setAssignOpen] = useState(false);
  const [deptOrgId, setDeptOrgId] = useState<number>(0);
  const [selectedScopeIds, setSelectedScopeIds] = useState<number[]>([]);
  const [revoking, setRevoking] = useState<UserRole | null>(null);
  const roles = useGrantableRoles(assignOpen);

  const departments = useDepartmentList(deptOrgId, "ACTIVE");
  const deptList = departments.data ?? [];

  const invalidUserId = !Number.isFinite(userId) || userId <= 0;
  // 路由参数不合法也是「失败提示」，走 toast；此时页面没有可信数据可画。
  useErrorToast(
    invalidUserId ? `invalid-user-id:${params.userId ?? ""}` : undefined,
    invalidUserId ? "用户标识不合法" : undefined,
  );

  const toggleScopeTarget = (id: number) => {
    setSelectedScopeIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    );
  };

  if (!Number.isFinite(userId) || userId <= 0) {
    return null;
  }

  const assignmentColumns: DataTableColumn<UserRole>[] = [
    {
      key: "role",
      header: "角色",
      cell: (row) => {
        const role = (allRoles.data ?? []).find((item) => item.id === row.roleId);
        return (
          <span className="flex items-center gap-2">
            <span>{role?.name ?? `#${row.roleId}`}</span>
            {role ? <RoleScopeBadge scope={role.scope} /> : null}
          </span>
        );
      },
    },
    {
      key: "scope",
      header: "作用域",
      className: "text-sm text-muted-foreground",
      cell: (row) => {
        if (row.scopeType === "ORGANIZATION") {
          const org = orgMap.get(row.scopeId);
          return org ? `${org.name}（${org.code}）` : `企业 #${row.scopeId}`;
        }
        return row.scopeType;
      },
    },
    {
      key: "dataScope",
      header: "数据范围",
      className: "text-sm text-muted-foreground",
      cell: (row) =>
        `${DATA_SCOPE_TEXT[row.dataScopeType]}${row.dataScopeValue ? ` ${row.dataScopeValue}` : ""}`,
    },
    {
      key: "grantedAt",
      header: "授予时间",
      className: "text-sm text-muted-foreground",
      cell: (row) => new Date(row.grantedAt).toLocaleString("zh-CN"),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-24 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={IAM_PERMISSIONS.ROLE_ASSIGN}>
          <Button
            variant="ghost"
            size="sm"
            className="text-muted-foreground"
            onClick={() => setRevoking(row)}
          >
            撤销
          </Button>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <DataState
        loading={detail.isLoading}
        error={detail.error}
        empty={!detail.data}
        emptyText="用户不存在"
        onRetry={() => void detail.refetch()}
        skeletonRows={3}
      >
        {detail.data ? (
          <>
            <div className="flex items-center gap-3">
              <h1 className="text-xl font-semibold tracking-tight">{detail.data.displayName}</h1>
              <UserStatusBadge status={detail.data.status} />
              <span className="font-mono text-xs text-muted-foreground">
                {detail.data.username}
              </span>
            </div>

            <Tabs defaultValue="profile">
              <TabsList>
                <TabsTrigger value="profile">档案</TabsTrigger>
                <TabsTrigger value="roles">角色分配</TabsTrigger>
              </TabsList>

              <TabsContent value="profile" className="space-y-4">
                <Card>
                  <CardHeader className="flex flex-row items-center justify-between space-y-0">
                    <CardTitle className="text-sm">基本信息</CardTitle>
                    <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={() => {
                          updateUser.reset();
                          setEditOpen(true);
                        }}
                      >
                        <Pencil className="mr-1 h-3.5 w-3.5" />
                        编辑信息
                      </Button>
                    </Can>
                  </CardHeader>
                  <CardContent className="grid grid-cols-2 gap-4 text-sm">
                    <div>
                      <p className="text-xs text-muted-foreground">登录名</p>
                      <p className="font-mono">{detail.data.username}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">显示名</p>
                      <p>{detail.data.displayName}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">邮箱</p>
                      <p>{detail.data.email ?? "—"}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">手机号</p>
                      <p>{detail.data.phone ?? "—"}</p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">最近登录</p>
                      <p>
                        {detail.data.lastLoginAt
                          ? new Date(detail.data.lastLoginAt).toLocaleString("zh-CN")
                          : "从未登录"}
                      </p>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">连续失败次数</p>
                      <p>{detail.data.failedAttempts}</p>
                    </div>
                    {detail.data.lockedUntil ? (
                      <div className="col-span-2">
                        <p className="text-xs text-muted-foreground">锁定至</p>
                        <p>{new Date(detail.data.lockedUntil).toLocaleString("zh-CN")}</p>
                      </div>
                    ) : null}
                  </CardContent>
                </Card>

                <Card>
                  <CardHeader>
                    <CardTitle className="text-sm">状态操作</CardTitle>
                  </CardHeader>
                  <CardContent className="flex flex-wrap gap-2">
                    {detail.data.status === "ACTIVE" ? (
                      <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
                        <Button variant="outline" onClick={() => setDisableOpen(true)}>
                          禁用账号
                        </Button>
                      </Can>
                    ) : null}

                    {detail.data.status === "DISABLED" ? (
                      <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
                        <Button
                          variant="outline"
                          disabled={enableUser.isPending}
                          onClick={() => enableUser.mutate()}
                        >
                          启用账号
                        </Button>
                      </Can>
                    ) : null}

                    {detail.data.status === "LOCKED" ? (
                      <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
                        <Button
                          variant="outline"
                          disabled={unlockUser.isPending}
                          onClick={() => unlockUser.mutate()}
                        >
                          解锁账号
                        </Button>
                      </Can>
                    ) : null}

                    <Can permission={IAM_PERMISSIONS.USER_RESET_PASSWORD}>
                      <Button variant="destructive" onClick={() => setResetOpen(true)}>
                        重置密码
                      </Button>
                    </Can>
                  </CardContent>
                </Card>
              </TabsContent>

              <TabsContent value="roles" className="space-y-3">
                <div className="flex justify-end">
                  <Can permission={IAM_PERMISSIONS.ROLE_ASSIGN}>
                    <Button
                      size="sm"
                      onClick={() => {
                        setSelectedScopeIds([]);
                        setDeptOrgId(orgList[0]?.id ?? 0);
                        assignRole.reset();
                        setAssignOpen(true);
                      }}
                    >
                      授予角色
                    </Button>
                  </Can>
                </div>

                <DataTable
                  columns={assignmentColumns}
                  rows={assignments.data ?? []}
                  rowKey={(row) => row.id}
                  loading={assignments.isLoading}
                  error={assignments.error}
                  emptyText="该用户暂无角色分配。"
                  onRetry={() => void assignments.refetch()}
                />
              </TabsContent>
            </Tabs>

            <FormDialog<EditUserFormValues>
              key={`edit-user-${editOpen ? "open" : "closed"}`}
              open={editOpen}
              onOpenChange={(open) => {
                if (!open) {
                  updateUser.reset();
                }
                setEditOpen(open);
              }}
              title="编辑用户信息"
              submitText="保存"
              schema={editUserSchema}
              defaultValues={{
                displayName: detail.data.displayName,
                email: detail.data.email ?? "",
                phone: detail.data.phone ?? "",
              }}
              submitting={updateUser.isPending}
              error={updateUser.error}
              onSubmit={(values) => {
                updateUser.mutate(
                  {
                    displayName: values.displayName.trim(),
                    email: values.email.trim() || undefined,
                    phone: values.phone.trim() || undefined,
                  },
                  { onSuccess: () => setEditOpen(false) },
                );
              }}
            >
              {(form) => (
                <>
                  <div className="space-y-1.5">
                    <Label htmlFor="iam-edit-displayname">显示名</Label>
                    <Input id="iam-edit-displayname" {...form.register("displayName")} />
                    {form.formState.errors.displayName ? (
                      <p className="text-xs text-destructive">
                        {form.formState.errors.displayName.message}
                      </p>
                    ) : null}
                  </div>
                  <div className="space-y-1.5">
                    <Label htmlFor="iam-edit-email">邮箱（可选）</Label>
                    <Input id="iam-edit-email" {...form.register("email")} />
                    {form.formState.errors.email ? (
                      <p className="text-xs text-destructive">
                        {form.formState.errors.email.message}
                      </p>
                    ) : null}
                  </div>
                  <div className="space-y-1.5">
                    <Label htmlFor="iam-edit-phone">手机号（可选）</Label>
                    <Input id="iam-edit-phone" {...form.register("phone")} />
                    {form.formState.errors.phone ? (
                      <p className="text-xs text-destructive">
                        {form.formState.errors.phone.message}
                      </p>
                    ) : null}
                  </div>
                </>
              )}
            </FormDialog>

            <ConfirmDialog
              open={disableOpen}
              onOpenChange={(open) => {
                if (!open) {
                  disableUser.reset();
                  setDisableOpen(false);
                }
              }}
              title="禁用账号"
              description="禁用后该用户无法登录，但账号与权限配置保留。"
              destructive
              requireReason
              reasonLabel="禁用原因"
              confirmText="确认禁用"
              submitting={disableUser.isPending}
              error={disableUser.error}
              onConfirm={(reason) => {
                disableUser.mutate(
                  { reason, confirmed: true },
                  {
                    onSuccess: () => setDisableOpen(false),
                  },
                );
              }}
            />

            {/* key 必须带对话框自身的标识：本页有两个对话框，若都用
                「open/closed」当 key，同时处于关闭态就会撞成重复 key（React 告警）。
                保留 open/closed 维度，以维持「开关一次即重挂载、表单随之重置」的语义。 */}
            <FormDialog<ResetFormValues>
              key={`reset-password-${resetOpen ? "open" : "closed"}`}
              open={resetOpen}
              onOpenChange={setResetOpen}
              title="重置密码"
              description="重置后该用户的其它会话会被强制失效，需要重新登录。新密码不会回显，请线下告知本人。"
              schema={resetSchema}
              defaultValues={{ newPassword: "" }}
              submitText="确认重置"
              submitting={resetPassword.isPending}
              error={resetPassword.error}
              onSubmit={(values) =>
                resetPassword.mutate(
                  { newPassword: values.newPassword, confirmed: true },
                  { onSuccess: () => setResetOpen(false) },
                )
              }
            >
              {(form) => (
                <div className="space-y-2">
                  <Label htmlFor="iam-reset-password">新密码</Label>
                  <Input
                    id="iam-reset-password"
                    type="password"
                    autoComplete="new-password"
                    {...form.register("newPassword")}
                  />
                  {form.formState.errors.newPassword ? (
                    <p className="text-xs text-destructive">
                      {form.formState.errors.newPassword.message}
                    </p>
                  ) : null}
                </div>
              )}
            </FormDialog>

            <FormDialog<AssignFormValues>
              key={`assign-role-${assignOpen ? "open" : "closed"}`}
              open={assignOpen}
              onOpenChange={setAssignOpen}
              title="授予角色"
              description="作用域按角色类型自动确定；企业级角色请从下拉列表选择具体企业。"
              schema={assignSchema}
              defaultValues={{
                roleId: "",
                scopeId: "",
                dataScopeType: "ALL",
                dataScopeValue: "",
              }}
              submitText="授予"
              submitting={assignRole.isPending}
              error={assignRole.error}
              onSubmit={(values) => {
                const role = (roles.data ?? []).find((item) => item.id === Number(values.roleId));
                if (!role) {
                  return;
                }
                const resolvedScopeId =
                  role.scope === "PLATFORM"
                    ? 0
                    : role.scope === "TENANT"
                      ? currentTenantId
                      : Number(values.scopeId || 0);
                const needsScopeValue =
                  values.dataScopeType === "ORGANIZATION" ||
                  values.dataScopeType === "DEPARTMENT" ||
                  values.dataScopeType === "DEPARTMENT_AND_SUB";
                const resolvedDataScopeValue = needsScopeValue
                  ? selectedScopeIds.length > 0
                    ? JSON.stringify(selectedScopeIds)
                    : null
                  : null;
                assignRole.mutate(
                  {
                    roleId: role.id,
                    scopeType: role.scope as RoleScope,
                    scopeId: resolvedScopeId,
                    dataScopeType: values.dataScopeType,
                    dataScopeValue: resolvedDataScopeValue,
                    confirmed: true,
                  },
                  { onSuccess: () => setAssignOpen(false) },
                );
              }}
            >
              {(form) => {
                const selectedRole = (roles.data ?? []).find(
                  (item) => String(item.id) === form.watch("roleId"),
                );
                const dataScopeType = form.watch("dataScopeType");
                const isDeptScope =
                  dataScopeType === "DEPARTMENT" || dataScopeType === "DEPARTMENT_AND_SUB";
                return (
                  <>
                    <div className="space-y-2">
                      <Label htmlFor="iam-assign-role">角色</Label>
                      <Select
                        value={form.watch("roleId")}
                        onValueChange={(value) => {
                          form.setValue("roleId", value, { shouldValidate: true });
                          const picked = (roles.data ?? []).find(
                            (item) => String(item.id) === value,
                          );
                          if (picked?.scope === "PLATFORM") {
                            form.setValue("scopeId", "0");
                          } else if (picked?.scope === "TENANT") {
                            form.setValue("scopeId", String(currentTenantId));
                          } else {
                            form.setValue("scopeId", "");
                          }
                        }}
                      >
                        <SelectTrigger id="iam-assign-role">
                          <SelectValue placeholder="选择角色" />
                        </SelectTrigger>
                        <SelectContent>
                          {(roles.data ?? []).map((role) => (
                            <SelectItem key={role.id} value={String(role.id)}>
                              {role.name}（{role.code}）
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                      {form.formState.errors.roleId ? (
                        <p className="text-xs text-destructive">
                          {form.formState.errors.roleId.message}
                        </p>
                      ) : null}
                    </div>

                    <div className="grid grid-cols-2 gap-4">
                      <div className="space-y-2">
                        <Label htmlFor="iam-assign-scope">作用域</Label>
                        {selectedRole?.scope === "ORGANIZATION" ? (
                          <Select
                            value={form.watch("scopeId")}
                            onValueChange={(value) => {
                              form.setValue("scopeId", value);
                              setDeptOrgId(Number(value));
                            }}
                          >
                            <SelectTrigger id="iam-assign-scope">
                              <SelectValue placeholder="选择企业" />
                            </SelectTrigger>
                            <SelectContent>
                              {orgList.map((org) => (
                                <SelectItem key={org.id} value={String(org.id)}>
                                  {org.name}（{org.code}）
                                </SelectItem>
                              ))}
                            </SelectContent>
                          </Select>
                        ) : (
                          <Input
                            id="iam-assign-scope"
                            disabled
                            value={
                              selectedRole?.scope === "PLATFORM"
                                ? "平台级（0）"
                                : selectedRole?.scope === "TENANT"
                                  ? `当前租户（#${currentTenantId}）`
                                  : "请先选择角色"
                            }
                          />
                        )}
                      </div>
                      <div className="space-y-2">
                        <Label htmlFor="iam-assign-datascope">数据范围</Label>
                        <Select
                          value={dataScopeType}
                          onValueChange={(value) => {
                            form.setValue(
                              "dataScopeType",
                              value as AssignFormValues["dataScopeType"],
                            );
                            setSelectedScopeIds([]);
                          }}
                        >
                          <SelectTrigger id="iam-assign-datascope">
                            <SelectValue />
                          </SelectTrigger>
                          <SelectContent>
                            <SelectItem value="ALL">全部</SelectItem>
                            <SelectItem value="ORGANIZATION">指定企业</SelectItem>
                            <SelectItem value="DEPARTMENT_AND_SUB">本部门及下级</SelectItem>
                            <SelectItem value="DEPARTMENT">指定部门</SelectItem>
                            <SelectItem value="SELF">仅本人</SelectItem>
                          </SelectContent>
                        </Select>
                      </div>
                    </div>

                    {dataScopeType === "ORGANIZATION" ? (
                      <div className="space-y-2">
                        <Label>选择企业（已选 {selectedScopeIds.length} 项）</Label>
                        {orgList.length === 0 ? (
                          <p className="text-xs text-muted-foreground">暂无可选企业</p>
                        ) : (
                          <div className="max-h-36 space-y-1 overflow-y-auto rounded-md border p-2">
                            {orgList.map((org) => (
                              <label
                                key={org.id}
                                className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-sm hover:bg-muted"
                              >
                                <input
                                  type="checkbox"
                                  checked={selectedScopeIds.includes(org.id)}
                                  onChange={() => toggleScopeTarget(org.id)}
                                />
                                <span>
                                  {org.name}（{org.code}）
                                </span>
                              </label>
                            ))}
                          </div>
                        )}
                      </div>
                    ) : null}

                    {isDeptScope ? (
                      <div className="space-y-2">
                        <div className="flex items-center justify-between gap-2">
                          <Label>选择部门（已选 {selectedScopeIds.length} 项）</Label>
                          {orgList.length > 0 ? (
                            <Select
                              value={deptOrgId > 0 ? String(deptOrgId) : ""}
                              onValueChange={(value) => {
                                setDeptOrgId(Number(value));
                                setSelectedScopeIds([]);
                              }}
                            >
                              <SelectTrigger className="h-7 w-44 text-xs">
                                <SelectValue placeholder="切换企业" />
                              </SelectTrigger>
                              <SelectContent>
                                {orgList.map((org) => (
                                  <SelectItem key={org.id} value={String(org.id)}>
                                    {org.name}
                                  </SelectItem>
                                ))}
                              </SelectContent>
                            </Select>
                          ) : null}
                        </div>
                        {deptList.length === 0 ? (
                          <p className="text-xs text-muted-foreground">当前企业暂无可选部门</p>
                        ) : (
                          <div className="max-h-36 space-y-1 overflow-y-auto rounded-md border p-2">
                            {deptList.map((dept) => (
                              <label
                                key={dept.id}
                                className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-sm hover:bg-muted"
                              >
                                <input
                                  type="checkbox"
                                  checked={selectedScopeIds.includes(dept.id)}
                                  onChange={() => toggleScopeTarget(dept.id)}
                                />
                                <span>
                                  {dept.name}（{dept.code}）
                                </span>
                              </label>
                            ))}
                          </div>
                        )}
                      </div>
                    ) : null}
                  </>
                );
              }}
            </FormDialog>

            <ConfirmDialog
              open={revoking !== null}
              onOpenChange={(open) => {
                if (!open) {
                  revokeRole.reset();
                  setRevoking(null);
                }
              }}
              title="撤销角色分配"
              description="撤销后该用户立即失去该角色带来的权限。"
              destructive
              confirmText="确认撤销"
              submitting={revokeRole.isPending}
              error={revokeRole.error}
              onConfirm={() => {
                if (revoking) {
                  revokeRole.mutate(revoking.id, { onSuccess: () => setRevoking(null) });
                }
              }}
            />
          </>
        ) : null}
      </DataState>
    </div>
  );
}
