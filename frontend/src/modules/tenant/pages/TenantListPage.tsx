/**
 * 租户列表页。
 *
 * 对应 docs/modules/Nexora_Tenant/07-ui-pages.md §4.1 与 §4.2。
 */
import { useState } from "react";
import { Link } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { ApiError } from "@/lib/api-client";

import { TenantStatusBadge } from "../components/TenantStatusBadge";
import { useCreateTenant, useTenantList } from "../hooks/use-tenants";
import { TENANT_PERMISSIONS } from "../permissions";
import type { Tenant, TenantStatus } from "../types";

const ALL = "ALL";

/** 列定义与组件状态无关，提到组件外避免每次渲染重建。 */
const columns: DataTableColumn<Tenant>[] = [
  { key: "code", header: "编码", className: "font-mono text-xs", cell: (tenant) => tenant.code },
  { key: "name", header: "名称", cell: (tenant) => tenant.name },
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
        <div>
          <h1 className="text-lg font-semibold">租户管理</h1>
          <p className="text-sm text-muted-foreground">平台级租户的创建、配置与生命周期管理</p>
        </div>
        <Can permission={TENANT_PERMISSIONS.CREATE}>
          <Button onClick={() => setCreateOpen(true)}>新建租户</Button>
        </Can>
      </div>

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
        emptyText="还没有租户。创建第一个租户，开始使用 Nexora。"
        emptyAction={
          <Can permission={TENANT_PERMISSIONS.CREATE}>
            <Button onClick={() => setCreateOpen(true)}>新建租户</Button>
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

      <CreateTenantDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}

interface CreateTenantDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/** 新建租户对话框。对应 07-ui-pages.md §4.2。 */
function CreateTenantDialog({ open, onOpenChange }: CreateTenantDialogProps) {
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [ownerUserId, setOwnerUserId] = useState("");
  const createTenant = useCreateTenant();

  const error = createTenant.error;
  const apiError = error instanceof ApiError ? error : undefined;

  const reset = () => {
    setCode("");
    setName("");
    setOwnerUserId("");
    createTenant.reset();
  };

  const submit = () => {
    createTenant.mutate(
      { code, name, ownerUserId },
      {
        onSuccess: () => {
          reset();
          onOpenChange(false);
        },
      },
    );
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          reset();
        }
        onOpenChange(next);
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>新建租户</DialogTitle>
          <DialogDescription>租户编码创建后不可修改，请谨慎填写。</DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor="tenant-code">租户编码</Label>
            <Input
              id="tenant-code"
              value={code}
              placeholder="acme"
              onChange={(event) => setCode(event.target.value)}
            />
            <p className="text-xs text-muted-foreground">
              小写字母开头，可含小写字母、数字与连字符，长度 3–32
            </p>
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-name">租户名称</Label>
            <Input
              id="tenant-name"
              value={name}
              placeholder="ACME 科技"
              onChange={(event) => setName(event.target.value)}
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="tenant-owner">所有者用户标识</Label>
            <Input
              id="tenant-owner"
              value={ownerUserId}
              placeholder="u-10086"
              onChange={(event) => setOwnerUserId(event.target.value)}
            />
            <p className="text-xs text-muted-foreground">
              用户校验依赖 Nexora_IAM（M03），当前尚未接入
            </p>
          </div>

          {apiError ? (
            <p className="text-sm text-destructive">
              {apiError.message}（{apiError.code}）
            </p>
          ) : null}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            disabled={!code || !name || !ownerUserId || createTenant.isPending}
            onClick={submit}
          >
            {createTenant.isPending ? "创建中…" : "创建"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
