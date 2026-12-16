/**
 * 租户列表页。
 *
 * 对应 docs/modules/Nexora_Tenant/07-ui-pages.md §4.1 与 §4.2。
 */
import { useState } from "react";
import { Link } from "react-router-dom";
import { z } from "zod";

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

import { TenantStatusBadge } from "../components/TenantStatusBadge";
import { useCreateTenantWithAdmin, useTenantList } from "../hooks/use-tenants";
import { TENANT_PERMISSIONS } from "../permissions";
import type { Tenant, TenantStatus } from "../types";

const ALL = "ALL";

/** 列定义与组件状态无关，提到组件外避免每次渲染重建。 */
const columns: DataTableColumn<Tenant>[] = [
  {
    key: "id",
    header: "租户 ID",
    headClassName: "w-24",
    className: "font-mono text-xs font-medium",
    cell: (tenant) => String(tenant.id),
  },
  { key: "code", header: "编码", className: "font-mono text-xs", cell: (tenant) => tenant.code },
  { key: "name", header: "名称", cell: (tenant) => tenant.name },
  {
    key: "industry",
    header: "行业",
    className: "text-sm text-muted-foreground",
    cell: (tenant) => tenant.industry || "—",
  },
  {
    key: "contactName",
    header: "联系人",
    className: "text-sm text-muted-foreground",
    cell: (tenant) => tenant.contactName || "—",
  },
  {
    key: "status",
    header: "状态",
    cell: (tenant) => <TenantStatusBadge status={tenant.status} expired={tenant.expired} />,
  },
  {
    key: "expiredAt",
    header: "到期时间",
    className: "text-sm text-muted-foreground",
    cell: (tenant) =>
      tenant.expiredAt ? new Date(tenant.expiredAt).toLocaleDateString("zh-CN") : "不过期",
  },
  {
    key: "actions",
    header: "操作",
    headClassName: "w-24 text-right",
    className: "text-right",
    cell: (tenant) => (
      <Button variant="ghost" size="sm" asChild>
        <Link to={`/system/tenants/${tenant.id}`}>查看</Link>
      </Button>
    ),
  },
];

export function TenantListPage() {
  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<TenantStatus | typeof ALL>(ALL);
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);
  const [notice, setNotice] = useState<TenantNotice | null>(null);

  const { data, isLoading, error, refetch } = useTenantList({
    keyword: keyword || undefined,
    status: status === ALL ? undefined : status,
    page,
    pageSize: 20,
  });

  const records = data?.records ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">租户管理</h1>
        <Can permission={TENANT_PERMISSIONS.CREATE}>
          <Button onClick={() => setCreateOpen(true)}>开通租户</Button>
        </Can>
      </div>

      {notice ? (
        <div
          role="status"
          className={
            notice.kind === "success"
              ? "rounded-md border border-emerald-300 bg-emerald-50/70 px-3 py-2 text-xs text-emerald-900 dark:border-emerald-800 dark:bg-emerald-950/40 dark:text-emerald-200"
              : "rounded-md border border-amber-300 bg-amber-50/70 px-3 py-2 text-xs text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200"
          }
        >
          <div className="flex items-start justify-between gap-3">
            <div className="space-y-1">
              {notice.kind === "success" ? (
                <>
                  <p className="font-medium">
                    租户「{notice.tenant.name}」已开通（租户 ID {notice.tenant.id}）。
                  </p>
                  <p>
                    所有者账号：{notice.username}。退出当前会话后，在登录页填写租户 ID「
                    {notice.tenant.id}」与该账号即可进入业务租户。
                  </p>
                  {notice.memberSynced ? null : (
                    <p>
                      成员表未同步（账号仍可登录）。如需「最后一个所有者」保护，请到该租户详情 →
                      成员 补齐。
                    </p>
                  )}
                </>
              ) : (
                <>
                  <p className="font-medium">
                    租户「{notice.tenant.name}」已建成（租户 ID {notice.tenant.id}
                    ），但所有者账号未开通。
                  </p>
                  <p>失败原因：{notice.message}</p>
                  <p>请到该租户详情页的「成员」页签重新开通账号，不要重复创建租户。</p>
                </>
              )}
            </div>
            <div className="flex shrink-0 items-center gap-2">
              {notice.kind === "partial" ? (
                <Link
                  to={`/system/tenants/${notice.tenant.id}`}
                  className="font-medium underline underline-offset-4"
                >
                  前往补齐
                </Link>
              ) : null}
              <button
                type="button"
                onClick={() => setNotice(null)}
                className="underline underline-offset-4"
              >
                关闭
              </button>
            </div>
          </div>
        </div>
      ) : null}

      <div className="flex items-center gap-3">
        <Input
          placeholder="搜索编码或名称"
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
            setStatus(value as TenantStatus | typeof ALL);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-36">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部状态</SelectItem>
            <SelectItem value="ACTIVE">正常</SelectItem>
            <SelectItem value="DISABLED">已禁用</SelectItem>
            <SelectItem value="ARCHIVED">已归档</SelectItem>
          </SelectContent>
        </Select>
        {(keyword || status !== ALL) && (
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
        )}
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(tenant) => tenant.id}
        loading={isLoading}
        error={error}
        emptyText="暂无租户"
        emptyAction={
          <Can permission={TENANT_PERMISSIONS.CREATE}>
            <Button onClick={() => setCreateOpen(true)}>开通租户</Button>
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

      <CreateTenantDialog open={createOpen} onOpenChange={setCreateOpen} onFinished={setNotice} />
    </div>
  );
}

/** 校验规则与后端 TenantCode 的 ^[a-z][a-z0-9-]{2,31}$ 保持一致。 */
const createTenantSchema = z.object({
  code: z
    .string()
    .regex(/^[a-z][a-z0-9-]{2,31}$/, "小写字母开头，可含小写字母、数字与连字符，长度 3–32"),
  name: z.string().min(1, "请填写租户名称"),
  adminUsername: z
    .string()
    .regex(/^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$/, "字母开头，4–32 位，可含字母、数字、_ . -"),
  adminPassword: z.string().min(12, "初始密码至少 12 位").max(64, "初始密码不能超过 64 位"),
  adminDisplayName: z.string().trim().max(32, "显示名最多 32 个字符"),
  industry: z.string().max(64, "所属行业不能超过 64 个字符"),
  contactName: z.string().max(64, "联系人不能超过 64 个字符"),
  contactEmail: z.string().max(128, "联系邮箱不能超过 128 个字符"),
  contactPhone: z.string().max(32, "联系电话不能超过 32 个字符"),
  remark: z.string().max(500, "备注不能超过 500 个字符"),
});

type CreateTenantValues = z.infer<typeof createTenantSchema>;

/** 常量默认值，保证引用稳定（FormDialog 依赖它判断重置）。 */
const CREATE_TENANT_DEFAULTS: CreateTenantValues = {
  code: "",
  name: "",
  adminUsername: "",
  adminPassword: "",
  adminDisplayName: "",
  industry: "",
  contactName: "",
  contactEmail: "",
  contactPhone: "",
  remark: "",
};

/** 开通结果的页面级提示：成功与「租户已建、账号未建」的中间态各一种。 */
type TenantNotice =
  | { kind: "success"; tenant: Tenant; username: string; memberSynced: boolean }
  | { kind: "partial"; tenant: Tenant; message: string };

function describeError(error: unknown): string {
  if (error instanceof Error && error.message.trim() !== "") {
    return error.message;
  }
  return String(error);
}

interface CreateTenantDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 开通结束（含「租户已建、账号未建」的中间态）后回调，由页面展示结果。 */
  onFinished: (notice: TenantNotice) => void;
}

/** 开通租户对话框：一次提交同时建出租户与它的所有者账号。 */
function CreateTenantDialog({ open, onOpenChange, onFinished }: CreateTenantDialogProps) {
  const createTenant = useCreateTenantWithAdmin();

  return (
    <FormDialog<CreateTenantValues>
      open={open}
      onOpenChange={onOpenChange}
      title="开通租户"
      description="一次提交会建出租户，并在该租户内开通所有者账号。租户编码创建后不可修改。"
      schema={createTenantSchema}
      defaultValues={CREATE_TENANT_DEFAULTS}
      submitText="开通"
      submitting={createTenant.isPending}
      error={createTenant.error}
      onSubmit={async (values) => {
        const result = await createTenant.mutateAsync({
          tenant: {
            code: values.code.trim(),
            name: values.name.trim(),
            industry: values.industry.trim(),
            contactName: values.contactName.trim(),
            contactEmail: values.contactEmail.trim(),
            contactPhone: values.contactPhone.trim(),
            remark: values.remark.trim(),
          },
          admin: {
            username: values.adminUsername,
            password: values.adminPassword,
            displayName: values.adminDisplayName,
          },
        });
        onOpenChange(false);
        onFinished(
          result.status === "created"
            ? {
                kind: "success",
                tenant: result.tenant,
                username: result.username,
                memberSynced: result.memberSynced,
              }
            : { kind: "partial", tenant: result.tenant, message: describeError(result.error) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="tenant-code">租户编码</Label>
            <Input id="tenant-code" placeholder="acme" {...form.register("code")} />
            <p className="text-xs text-muted-foreground">
              小写字母开头，可含小写字母、数字与连字符，长度 3–32
            </p>
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-name">租户名称</Label>
            <Input id="tenant-name" placeholder="ACME 科技" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-admin-username">所有者登录名</Label>
            <Input
              id="tenant-admin-username"
              placeholder="acme-admin"
              {...form.register("adminUsername")}
            />
            <p className="text-xs text-muted-foreground">
              字母开头，4–32 位，可含字母、数字、_ . -。开通后用它登录该租户。
            </p>
            {form.formState.errors.adminUsername ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.adminUsername.message}
              </p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-admin-password">所有者初始密码</Label>
            <Input
              id="tenant-admin-password"
              type="password"
              autoComplete="new-password"
              {...form.register("adminPassword")}
            />
            <p className="text-xs text-muted-foreground">
              至少 12 位。请立即记下，开通后用它完成首次登录。
            </p>
            {form.formState.errors.adminPassword ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.adminPassword.message}
              </p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-admin-display">所有者显示名（可选）</Label>
            <Input
              id="tenant-admin-display"
              placeholder="留空则与登录名相同"
              {...form.register("adminDisplayName")}
            />
            {form.formState.errors.adminDisplayName ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.adminDisplayName.message}
              </p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label htmlFor="tenant-industry">所属行业</Label>
              <Input
                id="tenant-industry"
                placeholder="如 互联网 / 金融"
                {...form.register("industry")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="tenant-contact-name">联系人</Label>
              <Input
                id="tenant-contact-name"
                placeholder="张三"
                {...form.register("contactName")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="tenant-contact-email">联系邮箱</Label>
              <Input
                id="tenant-contact-email"
                placeholder="ops@example.com"
                {...form.register("contactEmail")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="tenant-contact-phone">联系电话</Label>
              <Input
                id="tenant-contact-phone"
                placeholder="13800138000"
                {...form.register("contactPhone")}
              />
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-remark">备注</Label>
            <Input id="tenant-remark" placeholder="可选备注说明" {...form.register("remark")} />
          </div>
        </>
      )}
    </FormDialog>
  );
}
