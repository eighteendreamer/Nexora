/**
 * 企业列表页 `/organizations`。
 *
 * 对应 07-ui-pages.md §4.1。
 *
 * 说明：后端列表接口 `OrganizationResponse` 不含部门数 / 在职人数（只有详情接口
 * `OrganizationDetailResponse` 才有），故列表不展示这两列，避免发起 N 次详情请求。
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

import { OrganizationStatusBadge } from "../components/OrganizationStatusBadge";
import { useCreateOrganization, useOrganizationList } from "../hooks/use-organizations";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Organization, OrganizationStatus } from "../types";

const ALL = "ALL";

const columns: DataTableColumn<Organization>[] = [
  { key: "code", header: "编码", className: "font-mono text-xs", cell: (row) => row.code },
  { key: "name", header: "名称", cell: (row) => row.name },
  { key: "shortName", header: "简称", cell: (row) => row.shortName ?? "—" },
  {
    key: "status",
    header: "状态",
    headClassName: "w-24",
    cell: (row) => <OrganizationStatusBadge status={row.status} />,
  },
  {
    key: "actions",
    header: "操作",
    headClassName: "w-40 text-right",
    className: "text-right",
    cell: (row) => (
      <div className="flex justify-end gap-2">
        <Button variant="ghost" size="sm" asChild>
          <Link to={`/organizations/${row.id}`}>概览</Link>
        </Button>
        <Button variant="ghost" size="sm" asChild>
          <Link to={`/organizations/${row.id}/employees`}>员工</Link>
        </Button>
      </div>
    ),
  },
];

const createSchema = z.object({
  code: z
    .string()
    .regex(/^[a-z][a-z0-9-]{1,31}$/, "小写字母开头，可含小写字母、数字与连字符，长度 2–32"),
  name: z.string().min(1, "请填写企业名称").max(64, "名称不能超过 64 个字符"),
  shortName: z.string().max(64, "简称不能超过 64 个字符"),
  industry: z.string().max(64, "行业不能超过 64 个字符"),
  scale: z.string().max(32, "规模不能超过 32 个字符"),
});

type CreateFormValues = z.infer<typeof createSchema>;

function CreateOrganizationDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const createOrganization = useCreateOrganization();

  return (
    <FormDialog<CreateFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title="新建企业"
      description="企业编码创建后不可修改，请谨慎填写。"
      schema={createSchema}
      defaultValues={{ code: "", name: "", shortName: "", industry: "", scale: "" }}
      submitText="创建"
      submitting={createOrganization.isPending}
      error={createOrganization.error}
      onSubmit={(values) =>
        createOrganization.mutate(
          {
            code: values.code,
            name: values.name,
            shortName: values.shortName.trim() || undefined,
            industry: values.industry.trim() || undefined,
            scale: values.scale.trim() || undefined,
          },
          { onSuccess: () => onOpenChange(false) },
        )
      }
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="organization-code">企业编码</Label>
            <Input id="organization-code" placeholder="acme-hq" {...form.register("code")} />
            <p className="text-xs text-muted-foreground">
              小写字母开头，可含小写字母、数字与连字符，长度 2–32
            </p>
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="organization-name">企业名称</Label>
              <Input
                id="organization-name"
                placeholder="ACME 集团总部"
                {...form.register("name")}
              />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-short">简称</Label>
              <Input id="organization-short" placeholder="可空" {...form.register("shortName")} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-industry">行业</Label>
              <Input id="organization-industry" placeholder="可空" {...form.register("industry")} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-scale">规模</Label>
              <Input id="organization-scale" placeholder="可空" {...form.register("scale")} />
            </div>
          </div>
        </>
      )}
    </FormDialog>
  );
}

export function OrganizationListPage() {
  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<OrganizationStatus | typeof ALL>(ALL);
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);

  const { data, isLoading, error, refetch } = useOrganizationList({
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
          <h1 className="text-xl font-semibold tracking-tight">企业管理</h1>
          <p className="text-sm text-muted-foreground">
            企业是租户内部的组织实体；一个租户可以有多个企业
          </p>
        </div>
        <Can permission={ORGANIZATION_PERMISSIONS.CREATE}>
          <Button onClick={() => setCreateOpen(true)}>新建企业</Button>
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
            setStatus(value as OrganizationStatus | typeof ALL);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-36">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部状态</SelectItem>
            <SelectItem value="ACTIVE">正常</SelectItem>
            <SelectItem value="DISABLED">已停用</SelectItem>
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
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="还没有企业。创建第一个企业，开始搭建组织结构。"
        emptyAction={
          <Can permission={ORGANIZATION_PERMISSIONS.CREATE}>
            <Button onClick={() => setCreateOpen(true)}>新建企业</Button>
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

      <CreateOrganizationDialog open={createOpen} onOpenChange={setCreateOpen} />
    </div>
  );
}
