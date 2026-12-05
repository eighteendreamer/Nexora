/**
 * 我的资料页 `/profile`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.6：展示本人身份 + 自助改密。
 *
 * <p>改密成功后后端会**强制失效该用户其它会话**，因此这里提示用户需要重新登录——
 * 如果不说，用户会在下一个请求莫名其妙地 401。
 */
import { useState } from "react";
import { z } from "zod";

import { useMutation } from "@tanstack/react-query";
import { usePermission } from "@/app/permissions/permission-context";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { iamApi } from "../api";
import { useAuthStore } from "../auth/auth-store";
import { EffectivePermissionViewer } from "../components/EffectivePermissionViewer";
import { RoleScopeBadge } from "../components/RoleScopeBadge";
import { UserStatusBadge } from "../components/UserStatusBadge";
import { usePermissions } from "../hooks/use-roles";
import { IAM_PERMISSIONS } from "../permissions";

const changeSchema = z
  .object({
    oldPassword: z.string().min(1, "请填写原密码"),
    newPassword: z.string().min(12, "新密码至少 12 位").max(64, "新密码不能超过 64 个字符"),
    confirmPassword: z.string().min(1, "请再次输入新密码"),
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    message: "两次输入的新密码不一致",
    path: ["confirmPassword"],
  });

type ChangeFormValues = z.infer<typeof changeSchema>;

export function ProfilePage() {
  const user = useAuthStore((state) => state.user);
  const roles = useAuthStore((state) => state.roles);
  const permissions = useAuthStore((state) => state.permissions);
  const logout = useAuthStore((state) => state.logout);
  const { can } = usePermission();
  const canReadPermissionCatalog = can(IAM_PERMISSIONS.ROLE_VIEW);
  const permissionCatalog = usePermissions(undefined, canReadPermissionCatalog);
  const [open, setOpen] = useState(false);

  const changePassword = useMutation({
    mutationFn: (payload: { oldPassword: string; newPassword: string }) =>
      iamApi.changePassword(payload),
  });

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">我的资料</h1>
        <p className="text-sm text-muted-foreground">
          这里是你的登录身份与生效权限；权限由角色决定，需要变更请联系管理员
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">身份</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3 text-sm">
          {user ? (
            <div className="flex items-center gap-3">
              <span className="font-medium">{user.displayName}</span>
              <span className="font-mono text-xs text-muted-foreground">{user.username}</span>
              <UserStatusBadge status={user.status} />
            </div>
          ) : (
            <p className="text-muted-foreground">未登录。</p>
          )}

          <div>
            <p className="text-xs text-muted-foreground">生效角色</p>
            {roles.length === 0 ? (
              <p className="text-muted-foreground">暂无角色</p>
            ) : (
              <ul className="mt-1 space-y-1">
                {roles.map((role) => (
                  <li key={`${role.code}-${role.scopeId}`} className="flex items-center gap-2">
                    <span className="font-mono text-xs">{role.code}</span>
                    <RoleScopeBadge scope={role.scope} />
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div>
            <p className="text-xs text-muted-foreground">生效权限点（{permissions.length} 项）</p>
            <EffectivePermissionViewer permissions={permissions} catalog={permissionCatalog.data} />
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">安全</CardTitle>
        </CardHeader>
        <CardContent className="flex flex-wrap items-center gap-3">
          <Button variant="outline" onClick={() => setOpen(true)}>
            修改密码
          </Button>
          <Button variant="ghost" onClick={() => void logout()}>
            退出登录
          </Button>
          <p className="text-xs text-muted-foreground">修改密码后你在其它设备上的会话会立即失效</p>
        </CardContent>
      </Card>

      <FormDialog<ChangeFormValues>
        key={open ? "open" : "closed"}
        open={open}
        onOpenChange={setOpen}
        title="修改密码"
        description="修改成功后，你在其它设备上的会话会被强制失效，需要重新登录。"
        schema={changeSchema}
        defaultValues={{ oldPassword: "", newPassword: "", confirmPassword: "" }}
        submitText="确认修改"
        submitting={changePassword.isPending}
        error={changePassword.error}
        onSubmit={(values) =>
          changePassword.mutate(
            { oldPassword: values.oldPassword, newPassword: values.newPassword },
            {
              onSuccess: () => {
                setOpen(false);
                // 后端已失效其它会话；本地也退出，避免留在「看起来还登录着」的状态
                void logout();
              },
            },
          )
        }
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="iam-old-password">原密码</Label>
              <Input
                id="iam-old-password"
                type="password"
                autoComplete="current-password"
                {...form.register("oldPassword")}
              />
              {form.formState.errors.oldPassword ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.oldPassword.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="iam-new-password">新密码</Label>
              <Input
                id="iam-new-password"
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
            <div className="space-y-2">
              <Label htmlFor="iam-confirm-password">确认新密码</Label>
              <Input
                id="iam-confirm-password"
                type="password"
                autoComplete="new-password"
                {...form.register("confirmPassword")}
              />
              {form.formState.errors.confirmPassword ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.confirmPassword.message}
                </p>
              ) : null}
            </div>
          </>
        )}
      </FormDialog>
    </div>
  );
}
