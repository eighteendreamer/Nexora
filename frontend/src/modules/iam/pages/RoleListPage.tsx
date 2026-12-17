/**
 * 角色列表页 `/system/iam/roles`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.4。按作用域分组展示，内置角色带标记且不提供删除。
 */
import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Link } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Badge } from "@/components/ui/badge";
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

import { RoleScopeBadge } from "../components/RoleScopeBadge";
import { useCreateRole, useRoleList } from "../hooks/use-roles";
import { useAuthStore } from "../auth/auth-store";
import { IAM_PERMISSIONS } from "../permissions";
import type { Role, RoleScope } from "../types";

const ALL = "ALL";

const createSchema = z.object({
  code: z
    .string()
    .regex(/^[A-Z][A-Z0-9_]{1,31}$/, "大写字母开头，可含大写字母、数字与下划线，长度 2–32"),
  name: z.string().min(1, "请填写角色名称").max(32, "名称不能超过 32 个字符"),
  scope: z.enum(["PLATFORM", "TENANT", "ORGANIZATION"]),
  description: z.string().max(512, "描述不能超过 512 个字符"),
});

type CreateFormValues = z.infer<typeof createSchema>;

function CreateRoleDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const createRole = useCreateRole();

  return (
    <FormDialog<CreateFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title="新建角色"
      schema={createSchema}
      defaultValues={{ code: "", name: "", scope: "ORGANIZATION", description: "" }}
      submitText="创建"
      submitting={createRole.isPending}
      error={createRole.error}
      onSubmit={(values) =>
        createRole.mutate(
          {
            code: values.code,
            name: values.name,
            scope: values.scope,
            description: values.description.trim() || undefined,
          },
          { onSuccess: () => onOpenChange(false) },
        )
      }
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="iam-role-code">角色编码</Label>
              <Input id="iam-role-code" placeholder="PROJECT_LEAD" {...form.register("code")} />
              {form.formState.errors.code ? (
                <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="iam-role-name">角色名称</Label>
              <Input id="iam-role-name" placeholder="项目负责人" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="iam-role-scope">作用域</Label>
            <Select
              value={form.watch("scope")}
              onValueChange={(value) =>
                form.setValue("scope", value as "PLATFORM" | "TENANT" | "ORGANIZATION")
              }
            >
              <SelectTrigger id="iam-role-scope">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="PLATFORM">平台级（跨租户）</SelectItem>
                <SelectItem value="TENANT">租户级</SelectItem>
                <SelectItem value="ORGANIZATION">企业级</SelectItem>
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-2">
            <Label htmlFor="iam-role-description">描述</Label>
            <Input id="iam-role-description" placeholder="可空" {...form.register("description")} />
          </div>
        </>
      )}
    </FormDialog>
  );
}

const columns = (tenantId: number): DataTableColumn<Role>[] => [
  { key: "code", header: "编码", className: "font-mono text-xs", cell: (row) => row.code },
  {
    key: "name",
    header: "名称",
    cell: (row) => (
      <span className="flex items-center gap-2">
        <span>{row.name}</span>
        {row.builtIn ? <Badge variant="outline">内置</Badge> : null}
      </span>
    ),
  },
  {
    key: "scope",
    header: "作用域",
    headClassName: "w-24",
    cell: (row) => <RoleScopeBadge scope={row.scope} />,
  },
  {
    key: "description",
    header: "描述",
    className: "text-sm text-muted-foreground",
    cell: (row) =>
      row.tenantId === 0 && tenantId !== 0 ? (
        <Badge variant="outline">平台模板 · 只读</Badge>
      ) : (
        (row.description ?? "—")
      ),
  },
  {
    key: "actions",
    header: "操作",
    headClassName: "w-24 text-right",
    className: "text-right",
    cell: (row) => (
      <Button variant="ghost" size="sm" asChild>
        <Link to={`/system/iam/roles/${row.id}`}>配置</Link>
      </Button>
    ),
  },
];

export function RoleListPage() {
  const tenantId = useAuthStore((state) => state.tenantId) ?? 0;
  const [searchParams, setSearchParams] = useSearchParams();
  const initialScope = searchParams.get("scope") === "ORGANIZATION" ? "ORGANIZATION" : ALL;
  const [scope, setScope] = useState<RoleScope | typeof ALL>(initialScope);
  const [createOpen, setCreateOpen] = useState(false);

  const { data, isLoading, error, refetch } = useRoleList(scope === ALL ? undefined : scope);
  const roles = data ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">角色</h1>
        <Can permission={IAM_PERMISSIONS.ROLE_MANAGE}>
          <Button onClick={() => setCreateOpen(true)}>新建角色</Button>
        </Can>
      </div>

      <div className="flex items-center gap-3">
        <Select
          value={scope}
          onValueChange={(value) => {
            const next = value as RoleScope | typeof ALL;
            setScope(next);
            void setSearchParams(next === ALL ? {} : { scope: next });
          }}
        >
          <SelectTrigger className="w-36">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部作用域</SelectItem>
            {tenantId === 0 ? <SelectItem value="PLATFORM">平台级</SelectItem> : null}
            <SelectItem value="TENANT">租户级</SelectItem>
            <SelectItem value="ORGANIZATION">企业级</SelectItem>
          </SelectContent>
        </Select>
      </div>

      <DataTable
        columns={columns(tenantId)}
        rows={roles}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="还没有自定义角色。"
        emptyAction={
          <Can permission={IAM_PERMISSIONS.ROLE_MANAGE}>
            <Button onClick={() => setCreateOpen(true)}>新建角色</Button>
          </Can>
        }
        onRetry={() => void refetch()}
      />

      <CreateRoleDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}
