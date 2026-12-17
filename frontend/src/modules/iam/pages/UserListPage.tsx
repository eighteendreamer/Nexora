/**
 * 用户列表页 `/system/iam/users`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.2。状态色与操作按状态显隐。
 */
import { useState } from "react";
import { Link } from "react-router-dom";
import { z } from "zod";

import { PASSWORD_MAX_LENGTH, PASSWORD_MIN_LENGTH } from "@/lib/password";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { UserStatusBadge } from "../components/UserStatusBadge";
import { useAssignmentOrganizations, useGrantableRoles } from "../hooks/use-roles";
import { useCreateUser, useUserList } from "../hooks/use-users";
import { IAM_PERMISSIONS } from "../permissions";
import type { User, UserStatus } from "../types";

const ALL = "ALL";

const createSchema = z
  .object({
    username: z
      .string()
      .regex(/^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$/, "字母开头，可含字母数字与 _ . -，长度 4–32"),
    displayName: z.string().min(1, "请填写显示名").max(32, "显示名不能超过 32 个字符"),
    password: z
      .string()
      .min(PASSWORD_MIN_LENGTH, `密码至少 ${PASSWORD_MIN_LENGTH} 位`)
      .max(PASSWORD_MAX_LENGTH, "密码不能超过 64 个字符"),
    email: z.union([z.literal(""), z.email("邮箱格式不合法")]),
    phone: z.string().max(32, "手机号不能超过 32 个字符"),
    roleIds: z.array(z.string()),
    organizationId: z.string(),
  })
  .superRefine((values, ctx) => {
    if (values.roleIds.length > 0 && values.organizationId === "") {
      ctx.addIssue({
        code: "custom",
        path: ["organizationId"],
        message: "选择企业级角色时必须选择企业",
      });
    }
  });

type CreateFormValues = z.infer<typeof createSchema>;

function CreateUserDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const createUser = useCreateUser();
  const grantableRoles = useGrantableRoles(open);
  const organizations = useAssignmentOrganizations(open);
  const roles = grantableRoles.data ?? [];
  const organizationRoles = roles.filter((role) => role.scope === "ORGANIZATION");

  return (
    <FormDialog<CreateFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title="新建用户"
      description={`登录名创建后不可修改。密码至少 ${PASSWORD_MIN_LENGTH} 位且不能是纯数字或纯字母。`}
      schema={createSchema}
      defaultValues={{
        username: "",
        displayName: "",
        password: "",
        email: "",
        phone: "",
        roleIds: [],
        organizationId: "",
      }}
      submitText="创建"
      submitting={createUser.isPending}
      error={createUser.error}
      onSubmit={(values) =>
        createUser.mutate(
          {
            username: values.username,
            displayName: values.displayName,
            password: values.password,
            email: values.email.trim() || undefined,
            phone: values.phone.trim() || undefined,
            assignments: values.roleIds.map((roleId) => {
              const role = roles.find((item) => item.id === Number(roleId));
              return role?.scope === "ORGANIZATION"
                ? { roleId: Number(roleId), organizationId: Number(values.organizationId) }
                : { roleId: Number(roleId) };
            }),
          },
          { onSuccess: () => onOpenChange(false) },
        )
      }
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="iam-user-username">登录名</Label>
              <Input id="iam-user-username" placeholder="zhangsan" {...form.register("username")} />
              {form.formState.errors.username ? (
                <p className="text-xs text-destructive">{form.formState.errors.username.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="iam-user-display">显示名</Label>
              <Input id="iam-user-display" placeholder="张三" {...form.register("displayName")} />
              {form.formState.errors.displayName ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.displayName.message}
                </p>
              ) : null}
            </div>
          </div>

          <div className="space-y-3 rounded-md border p-3">
            <Label>初始角色（可选）</Label>
            {roles.map((role) => (
              <label key={role.id} className="flex items-center gap-2 text-sm">
                <input type="checkbox" value={role.id} {...form.register("roleIds")} />
                <span>
                  {role.name}（{role.scope === "TENANT" ? "租户级" : "企业级"}）
                </span>
              </label>
            ))}
            {organizationRoles.length > 0 &&
            form
              .watch("roleIds")
              .some((id) => organizationRoles.some((role) => String(role.id) === id)) ? (
              <Select
                value={form.watch("organizationId")}
                onValueChange={(value) =>
                  form.setValue("organizationId", value, { shouldValidate: true })
                }
              >
                <SelectTrigger>
                  <SelectValue placeholder="选择所属企业" />
                </SelectTrigger>
                <SelectContent>
                  {(organizations.data?.records ?? []).map((org) => (
                    <SelectItem key={org.id} value={String(org.id)}>
                      {org.name}（{org.code}）
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            ) : null}
            {form.formState.errors.organizationId ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.organizationId.message}
              </p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="iam-user-password">初始密码</Label>
            <Input
              id="iam-user-password"
              type="password"
              autoComplete="new-password"
              {...form.register("password")}
            />
            {form.formState.errors.password ? (
              <p className="text-xs text-destructive">{form.formState.errors.password.message}</p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="iam-user-email">邮箱</Label>
              <Input id="iam-user-email" placeholder="可空" {...form.register("email")} />
              {form.formState.errors.email ? (
                <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="iam-user-phone">手机号</Label>
              <Input id="iam-user-phone" placeholder="可空" {...form.register("phone")} />
            </div>
          </div>
        </>
      )}
    </FormDialog>
  );
}

const columns: DataTableColumn<User>[] = [
  {
    key: "username",
    header: "登录名",
    className: "font-mono text-xs",
    cell: (row) => row.username,
  },
  { key: "displayName", header: "显示名", cell: (row) => row.displayName },
  {
    key: "email",
    header: "邮箱",
    className: "text-sm text-muted-foreground",
    cell: (row) => row.email ?? "—",
  },
  {
    key: "status",
    header: "状态",
    headClassName: "w-24",
    cell: (row) => <UserStatusBadge status={row.status} />,
  },
  {
    key: "lastLoginAt",
    header: "最近登录",
    className: "text-sm text-muted-foreground",
    cell: (row) =>
      row.lastLoginAt ? new Date(row.lastLoginAt).toLocaleString("zh-CN") : "从未登录",
  },
  {
    key: "actions",
    header: "操作",
    headClassName: "w-24 text-right",
    className: "text-right",
    cell: (row) => (
      <Button variant="ghost" size="sm" asChild>
        <Link to={`/system/iam/users/${row.id}`}>详情</Link>
      </Button>
    ),
  },
];

export function UserListPage() {
  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<UserStatus | typeof ALL>(ALL);
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);

  const { data, isLoading, error, refetch } = useUserList({
    keyword: keyword || undefined,
    status: status === ALL ? undefined : status,
    page,
    pageSize: 20,
  });

  const records = data?.records ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">用户账号</h1>
        <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
          <Button onClick={() => setCreateOpen(true)}>新建用户</Button>
        </Can>
      </div>

      <div className="flex items-center gap-3">
        <Input
          placeholder="搜索登录名或显示名"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPage(1);
          }}
          className="max-w-64"
        />
        <Select
          value={status}
          onValueChange={(value) => {
            setStatus(value as UserStatus | typeof ALL);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-32">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部状态</SelectItem>
            <SelectItem value="ACTIVE">正常</SelectItem>
            <SelectItem value="DISABLED">已禁用</SelectItem>
            <SelectItem value="LOCKED">已锁定</SelectItem>
          </SelectContent>
        </Select>
        {keyword || status !== ALL ? (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setKeyword("");
              setStatus(ALL);
              setPage(1);
            }}
          >
            重置
          </Button>
        ) : null}
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="还没有用户。"
        emptyAction={
          <Can permission={IAM_PERMISSIONS.USER_MANAGE}>
            <Button onClick={() => setCreateOpen(true)}>新建用户</Button>
          </Can>
        }
        onRetry={() => void refetch()}
        pagination={{
          page,
          pageSize: data?.pageSize ?? 20,
          total: data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <CreateUserDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}
