/**
 * 用户详情页 `/system/iam/users/:userId`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.3，两个 Tab：档案 / 角色分配。
 *
 * <p>状态操作按当前状态显隐（LOCKED 才给解锁、DISABLED 才给启用）；
 * 禁用与重置密码都是高危操作，必须二次确认。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertTitle } from "@/components/ui/alert";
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

import { RoleScopeBadge } from "../components/RoleScopeBadge";
import { UserStatusBadge } from "../components/UserStatusBadge";
import { useRoleList } from "../hooks/use-roles";
import {
  useAssignRole,
  useDisableUser,
  useEnableUser,
  useResetPassword,
  useRevokeRole,
  useUnlockUser,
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

const resetSchema = z.object({
  newPassword: z.string().min(12, "密码至少 12 位").max(64, "密码不能超过 64 个字符"),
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

  const detail = useUser(userId);
  const assignments = useUserRoles(userId);
  const roles = useRoleList();
  const disableUser = useDisableUser(userId);
  const enableUser = useEnableUser(userId);
  const unlockUser = useUnlockUser(userId);
  const resetPassword = useResetPassword(userId);
  const assignRole = useAssignRole(userId);
  const revokeRole = useRevokeRole(userId);

  const [disableOpen, setDisableOpen] = useState(false);
  const [resetOpen, setResetOpen] = useState(false);
  const [assignOpen, setAssignOpen] = useState(false);
  const [revoking, setRevoking] = useState<UserRole | null>(null);

  if (!Number.isFinite(userId) || userId <= 0) {
    return (
      <Alert variant="destructive">
        <AlertTitle>用户标识不合法</AlertTitle>
      </Alert>
    );
  }

  const assignmentColumns: DataTableColumn<UserRole>[] = [
    {
      key: "role",
      header: "角色",
      cell: (row) => {
        const role = (roles.data ?? []).find((item) => item.id === row.roleId);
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
      cell: (row) => (row.scopeType === "ORGANIZATION" ? `企业 #${row.scopeId}` : row.scopeType),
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
                  <CardHeader>
                    <CardTitle className="text-sm">基本信息</CardTitle>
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
                <div className="flex items-center justify-between">
                  <p className="text-sm text-muted-foreground">
                    角色决定「能做什么」，数据范围决定「能操作哪些数据」；两者在分配时一起确定。
                  </p>
                  <Can permission={IAM_PERMISSIONS.ROLE_ASSIGN}>
                    <Button size="sm" onClick={() => setAssignOpen(true)}>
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
              description="作用域必须与角色作用域一致；企业级角色需要给出具体企业标识。"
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
                assignRole.mutate(
                  {
                    roleId: role.id,
                    scopeType: role.scope as RoleScope,
                    scopeId: values.scopeId.trim() ? Number(values.scopeId) : 0,
                    dataScopeType: values.dataScopeType,
                    dataScopeValue: values.dataScopeValue.trim() || null,
                    confirmed: true,
                  },
                  { onSuccess: () => setAssignOpen(false) },
                );
              }}
            >
              {(form) => (
                <>
                  <div className="space-y-2">
                    <Label htmlFor="iam-assign-role">角色</Label>
                    <Select
                      value={form.watch("roleId")}
                      onValueChange={(value) => form.setValue("roleId", value)}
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
                      <Label htmlFor="iam-assign-scope">作用域标识</Label>
                      <Input
                        id="iam-assign-scope"
                        inputMode="numeric"
                        placeholder="平台=0，租户=租户标识，企业=企业标识"
                        {...form.register("scopeId")}
                      />
                    </div>
                    <div className="space-y-2">
                      <Label htmlFor="iam-assign-datascope">数据范围</Label>
                      <Select
                        value={form.watch("dataScopeType")}
                        onValueChange={(value) =>
                          form.setValue("dataScopeType", value as AssignFormValues["dataScopeType"])
                        }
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

                  <div className="space-y-2">
                    <Label htmlFor="iam-assign-scopevalue">数据范围参数</Label>
                    <Input
                      id="iam-assign-scopevalue"
                      placeholder="企业或部门 id 的 JSON 数组，如 [10,11]；ALL 与 SELF 留空"
                      {...form.register("dataScopeValue")}
                    />
                  </div>
                </>
              )}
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
