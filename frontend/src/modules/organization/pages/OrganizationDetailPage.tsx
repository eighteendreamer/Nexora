/**
 * 企业详情页 `/organizations/:orgId`。
 *
 * 对应 07-ui-pages.md §4.2。设计稿列了四个 Tab（概览 / 部门 / 团队 / 岗位）；
 * 本实现额外增加「邀请」页签，因为邀请是后端已提供的独立子资源，且设计稿
 * 组件清单中也包含 `InvitationDialog`——单列页签比藏在对话框里更易发现。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useErrorToast } from "@/lib/use-error-toast";

import { InvitationPanel } from "../components/InvitationPanel";
import { OrganizationRolesTab } from "../components/OrganizationRolesTab";
import { OrganizationStatusBadge } from "../components/OrganizationStatusBadge";
import { PositionPanel } from "../components/PositionPanel";
import { TeamPanel } from "../components/TeamPanel";
import {
  useChangeOrganizationStatus,
  useOrganizationDetail,
  useOrganizationRoleAssignments,
  useUpdateOrganization,
} from "../hooks/use-organizations";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { OrganizationDetail } from "../types";
import { DepartmentPage } from "./DepartmentPage";

const updateSchema = z.object({
  name: z.string().min(1, "请填写企业名称").max(64, "名称不能超过 64 个字符"),
  shortName: z.string().max(64, "简称不能超过 64 个字符"),
  logoUrl: z.union([z.literal(""), z.url("Logo 地址必须是 http(s) 链接")]),
  industry: z.string().max(64, "行业不能超过 64 个字符"),
  scale: z.string().max(32, "规模不能超过 32 个字符"),
  legalName: z.string().max(128, "法定全称不能超过 128 个字符"),
  creditCode: z.string().max(64, "统一社会信用代码不能超过 64 个字符"),
  website: z.string().max(256, "官网不能超过 256 个字符"),
  address: z.string().max(256, "地址不能超过 256 个字符"),
  contactName: z.string().max(64, "联系人不能超过 64 个字符"),
});

type UpdateFormValues = z.infer<typeof updateSchema>;

function EditOrganizationDialog({
  open,
  onOpenChange,
  detail,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  detail: OrganizationDetail;
}) {
  const updateOrganization = useUpdateOrganization(detail.id);

  return (
    <FormDialog<UpdateFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title="修改企业信息"
      schema={updateSchema}
      defaultValues={{
        name: detail.name,
        shortName: detail.shortName ?? "",
        logoUrl: detail.logoUrl ?? "",
        industry: detail.industry ?? "",
        scale: detail.scale ?? "",
        legalName: detail.legalName ?? "",
        creditCode: detail.creditCode ?? "",
        website: detail.website ?? "",
        address: detail.address ?? "",
        contactName: detail.contactName ?? "",
      }}
      submitText="保存"
      submitting={updateOrganization.isPending}
      error={updateOrganization.error}
      onSubmit={(values) =>
        updateOrganization.mutate(
          {
            name: values.name,
            shortName: values.shortName.trim() || undefined,
            logoUrl: values.logoUrl.trim() || undefined,
            industry: values.industry.trim() || undefined,
            scale: values.scale.trim() || undefined,
            legalName: values.legalName.trim() || undefined,
            creditCode: values.creditCode.trim() || undefined,
            website: values.website.trim() || undefined,
            address: values.address.trim() || undefined,
            contactName: values.contactName.trim() || undefined,
          },
          { onSuccess: () => onOpenChange(false) },
        )
      }
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="organization-edit-name">企业名称</Label>
              <Input id="organization-edit-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-edit-short">简称</Label>
              <Input
                id="organization-edit-short"
                placeholder="可空"
                {...form.register("shortName")}
              />
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="organization-edit-logo">Logo 地址</Label>
            <Input
              id="organization-edit-logo"
              placeholder="https://…（可空）"
              {...form.register("logoUrl")}
            />
            {form.formState.errors.logoUrl ? (
              <p className="text-xs text-destructive">{form.formState.errors.logoUrl.message}</p>
            ) : null}
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="organization-edit-industry">行业</Label>
              <Input
                id="organization-edit-industry"
                placeholder="可空"
                {...form.register("industry")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-edit-scale">规模</Label>
              <Input id="organization-edit-scale" placeholder="可空" {...form.register("scale")} />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="organization-edit-legal">法定全称</Label>
              <Input
                id="organization-edit-legal"
                placeholder="例如 某某科技有限公司"
                {...form.register("legalName")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-edit-credit">统一社会信用代码</Label>
              <Input
                id="organization-edit-credit"
                placeholder="18 位信用代码"
                {...form.register("creditCode")}
              />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="organization-edit-contact">联系人</Label>
              <Input
                id="organization-edit-contact"
                placeholder="企业对接人"
                {...form.register("contactName")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="organization-edit-website">官网</Label>
              <Input
                id="organization-edit-website"
                placeholder="https://example.com"
                {...form.register("website")}
              />
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="organization-edit-address">办公地址</Label>
            <Input
              id="organization-edit-address"
              placeholder="注册或办公地址"
              {...form.register("address")}
            />
          </div>
        </>
      )}
    </FormDialog>
  );
}

export function OrganizationDetailPage() {
  const params = useParams<{ orgId: string }>();
  const organizationId = Number(params.orgId);

  const detail = useOrganizationDetail(organizationId);
  const { can } = usePermission();
  const canViewRoles = can("iam:user:view");
  const roleAssignments = useOrganizationRoleAssignments(organizationId, canViewRoles);
  const changeStatus = useChangeOrganizationStatus(organizationId);

  const [editOpen, setEditOpen] = useState(false);
  const [statusAction, setStatusAction] = useState<"disable" | "enable" | null>(null);

  const invalidOrganizationId = !Number.isFinite(organizationId) || organizationId <= 0;
  // 路由参数不合法也是「失败提示」，走 toast；此时页面没有可信数据可画。
  useErrorToast(
    invalidOrganizationId ? `invalid-org-id:${params.orgId ?? ""}` : undefined,
    invalidOrganizationId ? "企业标识不合法" : undefined,
  );

  if (invalidOrganizationId) {
    return null;
  }

  return (
    <div className="space-y-4">
      <DataState
        loading={detail.isLoading}
        error={detail.error}
        empty={!detail.data}
        emptyText="企业不存在"
        onRetry={() => void detail.refetch()}
        skeletonRows={3}
      >
        {detail.data ? (
          <>
            <div className="flex items-center gap-3">
              <h1 className="text-xl font-semibold tracking-tight">{detail.data.name}</h1>
              <OrganizationStatusBadge status={detail.data.status} />
              <span className="font-mono text-xs text-muted-foreground">{detail.data.code}</span>
            </div>

            <Tabs defaultValue="overview">
              <TabsList>
                <TabsTrigger value="overview">概览</TabsTrigger>
                <TabsTrigger value="departments">部门</TabsTrigger>
                <TabsTrigger value="teams">团队</TabsTrigger>
                <TabsTrigger value="positions">岗位</TabsTrigger>
                <TabsTrigger value="invitations">邀请</TabsTrigger>
                <Can permission="iam:user:view">
                  <TabsTrigger value="roles">角色</TabsTrigger>
                </Can>
              </TabsList>

              <TabsContent value="overview" className="space-y-4">
                <OverviewTab
                  detail={detail.data}
                  roleCount={new Set((roleAssignments.data ?? []).map((item) => item.roleId)).size}
                  onEdit={() => setEditOpen(true)}
                  onChangeStatus={setStatusAction}
                />
              </TabsContent>

              <TabsContent value="departments">
                <DepartmentPage />
              </TabsContent>

              <TabsContent value="teams">
                <TeamPanel organizationId={organizationId} />
              </TabsContent>

              <TabsContent value="positions">
                <PositionPanel organizationId={organizationId} />
              </TabsContent>

              <TabsContent value="invitations">
                <InvitationPanel organizationId={organizationId} />
              </TabsContent>

              <Can permission="iam:user:view">
                <TabsContent value="roles">
                  <OrganizationRolesTab organizationId={organizationId} query={roleAssignments} />
                </TabsContent>
              </Can>
            </Tabs>

            <EditOrganizationDialog
              key={editOpen ? "open" : "closed"}
              open={editOpen}
              onOpenChange={setEditOpen}
              detail={detail.data}
            />

            <ConfirmDialog
              open={statusAction !== null}
              onOpenChange={(open) => {
                if (!open) {
                  changeStatus.reset();
                  setStatusAction(null);
                }
              }}
              title={statusAction === "disable" ? "停用企业" : "启用企业"}
              description={
                statusAction === "disable"
                  ? "停用后该企业下不可新增部门、团队与员工；已有数据仍可查询。"
                  : "启用后恢复该企业的写入能力。"
              }
              destructive={statusAction === "disable"}
              requireReason
              reasonLabel="操作原因"
              confirmText={statusAction === "disable" ? "确认停用" : "确认启用"}
              submitting={changeStatus.isPending}
              error={changeStatus.error}
              onConfirm={(reason) => {
                if (statusAction) {
                  changeStatus.mutate(
                    { action: statusAction, payload: { reason, confirmed: true } },
                    { onSuccess: () => setStatusAction(null) },
                  );
                }
              }}
            />
          </>
        ) : null}
      </DataState>
    </div>
  );
}

function OverviewTab({
  detail,
  onEdit,
  onChangeStatus,
  roleCount,
}: {
  detail: OrganizationDetail;
  roleCount: number;
  onEdit: () => void;
  onChangeStatus: (action: "disable" | "enable") => void;
}) {
  const stats = [
    { label: "部门数", value: detail.departmentCount },
    { label: "团队数", value: detail.teamCount },
    { label: "岗位数", value: detail.positionCount },
    { label: "在职员工", value: detail.activeEmployeeCount },
    { label: "企业角色", value: roleCount },
  ];

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader className="flex-row items-center justify-between">
          <CardTitle className="text-sm">基本信息</CardTitle>
          <Can permission={ORGANIZATION_PERMISSIONS.UPDATE}>
            <Button variant="outline" size="sm" onClick={onEdit}>
              修改
            </Button>
          </Can>
        </CardHeader>
        <CardContent className="grid grid-cols-2 gap-4 text-sm">
          <Field label="企业编码" value={detail.code} mono />
          <Field label="企业名称" value={detail.name} />
          <Field label="简称" value={detail.shortName ?? "—"} />
          <Field label="行业" value={detail.industry ?? "—"} />
          <Field label="规模" value={detail.scale ?? "—"} />
          <Field label="法定全称" value={detail.legalName ?? "—"} />
          <Field label="统一社会信用代码" value={detail.creditCode ?? "—"} mono />
          <Field label="联系人" value={detail.contactName ?? "—"} />
          <Field label="官网" value={detail.website ?? "—"} />
          <Field label="办公地址" value={detail.address ?? "—"} />
          <Field label="Logo" value={detail.logoUrl ?? "—"} />
          <Field label="创建时间" value={new Date(detail.createdAt).toLocaleString("zh-CN")} />
          <Field label="更新时间" value={new Date(detail.updatedAt).toLocaleString("zh-CN")} />
        </CardContent>
      </Card>

      <div className="grid grid-cols-2 gap-4 md:grid-cols-5">
        {stats.map((item) => (
          <Card key={item.label}>
            <CardContent className="pt-6">
              <p className="text-xs text-muted-foreground">{item.label}</p>
              <p className="text-2xl font-semibold tabular-nums">{item.value}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <Card className="border-destructive/40">
        <CardHeader>
          <CardTitle className="text-sm text-destructive">高危操作</CardTitle>
        </CardHeader>
        <CardContent className="flex gap-2">
          <Can permission={ORGANIZATION_PERMISSIONS.DISABLE}>
            {detail.status === "ACTIVE" ? (
              <Button variant="destructive" onClick={() => onChangeStatus("disable")}>
                停用企业
              </Button>
            ) : (
              <Button variant="outline" onClick={() => onChangeStatus("enable")}>
                启用企业
              </Button>
            )}
          </Can>
        </CardContent>
      </Card>
    </div>
  );
}

function Field({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div>
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={mono ? "font-mono text-sm" : "text-sm"}>{value}</p>
    </div>
  );
}
