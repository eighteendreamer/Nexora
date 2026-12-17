/**
 * 租户详情页。
 *
 * 对应 docs/modules/Nexora_Tenant/07-ui-pages.md §4.3：四个 Tab
 * （概览 / 配置 / 功能开关 / 成员）。
 */
import { useMutation } from "@tanstack/react-query";
import { Pencil, UserPlus } from "lucide-react";
import { useState } from "react";
import { useParams } from "react-router-dom";
import { toast } from "sonner";
import { z } from "zod";

import { PASSWORD_MAX_LENGTH, PASSWORD_MIN_LENGTH } from "@/lib/password";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { DataTable, type DataTableColumn } from "@/components/data-table";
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
import { useErrorToast } from "@/lib/use-error-toast";
import { cn } from "@/lib/utils";
import { iamApi } from "@/modules/iam/api";
import { IAM_PERMISSIONS } from "@/modules/iam/permissions";

import { TenantStatusBadge } from "../components/TenantStatusBadge";
import {
  useAddMember,
  useChangeTenantStatus,
  useDeleteSetting,
  usePutFeature,
  usePutSetting,
  useTenantDetail,
  useTenantFeatures,
  useTenantMembers,
  useTenantSettings,
  useUpdateTenant,
} from "../hooks/use-tenants";
import type { MemberType, TenantMember, TenantSetting, TenantStatusAction } from "../types";

/** 高危开关：开启前需要二次确认。与 05-permission-matrix.md §6 一致。 */
const HIGH_RISK_FEATURES = new Set(["server-terminal", "server-command", "ai-sql"]);

const SOURCE_TEXT: Record<string, string> = {
  TENANT: "租户覆盖",
  PLATFORM: "平台默认",
  CODE: "代码默认",
};

export function TenantDetailPage() {
  const params = useParams<{ tenantId: string }>();
  const tenantId = Number(params.tenantId);
  const invalidTenantId = !Number.isFinite(tenantId) || tenantId <= 0;

  const detail = useTenantDetail(tenantId);

  // 路由参数不合法也是「失败提示」，走 toast；此时页面没有可信数据可画。
  useErrorToast(
    invalidTenantId ? `invalid-tenant-id:${params.tenantId ?? ""}` : undefined,
    invalidTenantId ? "租户标识不合法" : undefined,
  );

  if (invalidTenantId) {
    return null;
  }

  return (
    <div className="space-y-4">
      <DataState
        loading={detail.isLoading}
        error={detail.error}
        empty={!detail.data}
        emptyText="租户不存在"
        onRetry={() => void detail.refetch()}
        skeletonRows={3}
      >
        {detail.data ? (
          <>
            <div className="flex items-center gap-3">
              <h1 className="text-xl font-semibold tracking-tight">{detail.data.name}</h1>
              <TenantStatusBadge status={detail.data.status} expired={detail.data.expired} />
              <span className="font-mono text-xs text-muted-foreground">{detail.data.code}</span>
            </div>

            <Tabs defaultValue="overview">
              <TabsList>
                <TabsTrigger value="overview">概览</TabsTrigger>
                <TabsTrigger value="settings">配置</TabsTrigger>
                <TabsTrigger value="features">功能开关</TabsTrigger>
                <TabsTrigger value="members">成员</TabsTrigger>
              </TabsList>

              <TabsContent value="overview" className="space-y-4">
                <OverviewTab tenantId={tenantId} />
              </TabsContent>
              <TabsContent value="settings">
                <SettingsTab tenantId={tenantId} />
              </TabsContent>
              <TabsContent value="features">
                <FeaturesTab tenantId={tenantId} />
              </TabsContent>
              <TabsContent value="members">
                <MembersTab tenantId={tenantId} />
              </TabsContent>
            </Tabs>
          </>
        ) : null}
      </DataState>
    </div>
  );
}

const editTenantSchema = z.object({
  name: z.string().trim().min(1, "租户名称不能为空").max(64, "租户名称最多 64 个字符"),
  expiredAt: z.string(),
  industry: z.string().max(64, "所属行业不能超过 64 个字符"),
  contactName: z.string().max(64, "联系人不能超过 64 个字符"),
  contactEmail: z.string().max(128, "联系邮箱不能超过 128 个字符"),
  contactPhone: z.string().max(32, "联系电话不能超过 32 个字符"),
  remark: z.string().max(500, "备注不能超过 500 个字符"),
});

/** 概览：基本信息、统计与高危操作。 */
function OverviewTab({ tenantId }: { tenantId: number }) {
  const detail = useTenantDetail(tenantId);
  const updateTenant = useUpdateTenant(tenantId);
  const [action, setAction] = useState<TenantStatusAction | null>(null);
  const [editOpen, setEditOpen] = useState(false);

  const data = detail.data;
  if (!data) {
    return null;
  }

  const stats = [
    { label: "生效成员", value: data.memberCount },
    { label: "所有者", value: data.ownerCount },
    { label: "已覆盖配置", value: data.settingCount },
    { label: "已启用开关", value: data.enabledFeatureCount },
  ];

  const defaultExpiredAt = data.expiredAt ? toLocalDateTimeInput(data.expiredAt) : "";

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader className="flex flex-row items-center justify-between space-y-0">
          <CardTitle className="text-sm">基本信息</CardTitle>
          {data.status !== "ARCHIVED" ? (
            <Button
              variant="outline"
              size="sm"
              onClick={() => {
                updateTenant.reset();
                setEditOpen(true);
              }}
            >
              <Pencil className="mr-1 h-3.5 w-3.5" />
              编辑信息
            </Button>
          ) : null}
        </CardHeader>
        <CardContent className="grid grid-cols-2 gap-4 text-sm">
          <Field label="租户 ID（登录标识）" value={String(data.id)} mono />
          <Field label="租户编码" value={data.code} mono />
          <Field label="租户名称" value={data.name} />
          <Field label="所属行业" value={data.industry || "—"} />
          <Field label="联系人" value={data.contactName || "—"} />
          <Field label="联系邮箱" value={data.contactEmail || "—"} />
          <Field label="联系电话" value={data.contactPhone || "—"} />
          <Field
            label="到期时间"
            value={data.expiredAt ? new Date(data.expiredAt).toLocaleString("zh-CN") : "不过期"}
          />
          <Field label="创建时间" value={new Date(data.createdAt).toLocaleString("zh-CN")} />
          <div className="col-span-2">
            <Field label="备注" value={data.remark || "—"} />
          </div>
        </CardContent>
      </Card>

      <FormDialog
        key={`edit-tenant-${data.id}-${editOpen ? "open" : "closed"}`}
        open={editOpen}
        onOpenChange={(open) => {
          if (!open) {
            updateTenant.reset();
          }
          setEditOpen(open);
        }}
        title="编辑租户信息"
        submitText="保存"
        schema={editTenantSchema}
        defaultValues={{
          name: data.name,
          expiredAt: defaultExpiredAt,
          industry: data.industry ?? "",
          contactName: data.contactName ?? "",
          contactEmail: data.contactEmail ?? "",
          contactPhone: data.contactPhone ?? "",
          remark: data.remark ?? "",
        }}
        submitting={updateTenant.isPending}
        error={updateTenant.error}
        onSubmit={(values) => {
          const clearingExpired = data.expiredAt !== null && values.expiredAt.trim() === "";
          updateTenant.mutate(
            {
              name: values.name.trim(),
              expiredAt:
                values.expiredAt.trim() === "" ? null : new Date(values.expiredAt).toISOString(),
              clearExpiredAt: clearingExpired || undefined,
              industry: values.industry.trim(),
              contactName: values.contactName.trim(),
              contactEmail: values.contactEmail.trim(),
              contactPhone: values.contactPhone.trim(),
              remark: values.remark.trim(),
            },
            { onSuccess: () => setEditOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-1.5">
              <Label htmlFor="edit-tenant-name">租户名称</Label>
              <Input id="edit-tenant-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <Label htmlFor="edit-tenant-industry">所属行业</Label>
                <Input id="edit-tenant-industry" {...form.register("industry")} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="edit-tenant-contact-name">联系人</Label>
                <Input id="edit-tenant-contact-name" {...form.register("contactName")} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="edit-tenant-contact-email">联系邮箱</Label>
                <Input id="edit-tenant-contact-email" {...form.register("contactEmail")} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="edit-tenant-contact-phone">联系电话</Label>
                <Input id="edit-tenant-contact-phone" {...form.register("contactPhone")} />
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="edit-tenant-remark">备注</Label>
              <Input id="edit-tenant-remark" {...form.register("remark")} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="edit-tenant-expired">到期时间（留空表示不过期）</Label>
              <Input
                id="edit-tenant-expired"
                type="datetime-local"
                {...form.register("expiredAt")}
              />
            </div>
          </>
        )}
      </FormDialog>

      <div className="grid grid-cols-4 gap-4">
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
          {data.status === "ACTIVE" && (
            <Button variant="outline" onClick={() => setAction("disable")}>
              禁用租户
            </Button>
          )}
          {data.status === "DISABLED" && (
            <Button variant="outline" onClick={() => setAction("enable")}>
              启用租户
            </Button>
          )}
          {data.status !== "ARCHIVED" && (
            <Button variant="destructive" onClick={() => setAction("archive")}>
              归档租户
            </Button>
          )}
          {data.status === "ARCHIVED" && (
            <p className="text-sm text-muted-foreground">租户已归档，为终态，不可再变更。</p>
          )}
        </CardContent>
      </Card>

      <StatusActionDialog tenantId={tenantId} action={action} onClose={() => setAction(null)} />
    </div>
  );
}

/** 高危操作确认对话框。 */
function StatusActionDialog({
  tenantId,
  action,
  onClose,
}: {
  tenantId: number;
  action: TenantStatusAction | null;
  onClose: () => void;
}) {
  const changeStatus = useChangeTenantStatus(tenantId);

  const title = action === "disable" ? "禁用租户" : action === "enable" ? "启用租户" : "归档租户";

  return (
    <ConfirmDialog
      open={action !== null}
      onOpenChange={(open) => {
        if (!open) {
          changeStatus.reset();
          onClose();
        }
      }}
      title={title}
      description="该操作属高危操作，需要填写原因并二次确认，操作记录会进入审计。"
      destructive={action === "archive"}
      requireReason
      confirmText={`确认${title}`}
      submitting={changeStatus.isPending}
      error={changeStatus.error}
      onConfirm={(reason) => {
        if (!action) {
          return;
        }
        changeStatus.mutate({ action, reason, confirmed: true }, { onSuccess: () => onClose() });
      }}
    />
  );
}

/** 配置 Tab：展示生效值与来源，支持覆盖与回退。 */
function SettingsTab({ tenantId }: { tenantId: number }) {
  const settings = useTenantSettings(tenantId);
  const putSetting = usePutSetting(tenantId);
  const deleteSetting = useDeleteSetting(tenantId);
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [draft, setDraft] = useState("");

  const columns: DataTableColumn<TenantSetting>[] = [
    { key: "key", header: "配置键", className: "font-mono text-xs", cell: (item) => item.key },
    {
      key: "value",
      header: "生效值",
      cell: (item) =>
        editingKey === item.key ? (
          <Input
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            className="h-8 max-w-64"
          />
        ) : (
          item.value
        ),
    },
    {
      key: "source",
      header: "来源",
      headClassName: "w-28",
      cell: (item) => (
        <Badge variant={item.source === "TENANT" ? "default" : "outline"}>
          {SOURCE_TEXT[item.source] ?? item.source}
        </Badge>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-40 text-right",
      className: "text-right",
      cell: (item) =>
        editingKey === item.key ? (
          <div className="flex justify-end gap-2">
            <Button variant="ghost" size="sm" onClick={() => setEditingKey(null)}>
              取消
            </Button>
            <Button
              size="sm"
              disabled={putSetting.isPending}
              onClick={() =>
                putSetting.mutate(
                  { key: item.key, value: draft, valueType: item.type },
                  { onSuccess: () => setEditingKey(null) },
                )
              }
            >
              保存
            </Button>
          </div>
        ) : (
          <div className="flex justify-end gap-2">
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setEditingKey(item.key);
                setDraft(item.value);
              }}
            >
              修改
            </Button>
            {item.source === "TENANT" && (
              <Button
                variant="ghost"
                size="sm"
                className="text-muted-foreground"
                onClick={() => deleteSetting.mutate(item.key)}
              >
                恢复默认
              </Button>
            )}
          </div>
        ),
    },
  ];

  return (
    <DataTable
      columns={columns}
      rows={settings.data ?? []}
      rowKey={(item) => item.key}
      loading={settings.isLoading}
      error={settings.error}
      emptyText="暂无可配置项"
      onRetry={() => void settings.refetch()}
    />
  );
}

/** 功能开关 Tab。高危开关切换前二次确认。 */
function FeaturesTab({ tenantId }: { tenantId: number }) {
  const features = useTenantFeatures(tenantId);
  const putFeature = usePutFeature(tenantId);
  const [pending, setPending] = useState<{ key: string; next: boolean } | null>(null);

  return (
    <DataState
      loading={features.isLoading}
      error={features.error}
      empty={(features.data ?? []).length === 0}
      emptyText="暂无可配置开关"
      onRetry={() => void features.refetch()}
    >
      <div className="space-y-2">
        {(features.data ?? []).map((item) => {
          const isHighRisk = HIGH_RISK_FEATURES.has(item.featureKey);
          return (
            <div
              key={item.featureKey}
              className="flex items-center justify-between rounded-lg border px-4 py-3"
            >
              <div className="flex items-center gap-2">
                <span className="font-mono text-sm">{item.featureKey}</span>
                <Badge variant={item.source === "TENANT" ? "default" : "outline"}>
                  {SOURCE_TEXT[item.source] ?? item.source}
                </Badge>
                {isHighRisk ? <Badge variant="destructive">高危</Badge> : null}
              </div>

              <Button
                variant={item.enabled ? "default" : "outline"}
                size="sm"
                onClick={() => {
                  const next = !item.enabled;
                  if (isHighRisk && next) {
                    setPending({ key: item.featureKey, next });
                    return;
                  }
                  putFeature.mutate({ featureKey: item.featureKey, enabled: next });
                }}
              >
                {item.enabled ? "已启用" : "已关闭"}
              </Button>
            </div>
          );
        })}
      </div>

      <ConfirmDialog
        open={pending !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPending(null);
          }
        }}
        title="确认开启高危能力"
        description={`即将开启 ${pending?.key}。该能力会放开敏感操作，请确认已评估风险。`}
        destructive
        confirmText="确认开启"
        onConfirm={() => {
          if (pending) {
            putFeature.mutate({ featureKey: pending.key, enabled: pending.next });
          }
          setPending(null);
        }}
      />
    </DataState>
  );
}

const provisionUserSchema = z.object({
  username: z
    .string()
    .regex(/^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$/, "字母开头，4–32 位，可含字母、数字、_ . -"),
  displayName: z.string().trim().min(1, "显示名不能为空").max(32, "显示名最多 32 个字符"),
  password: z
    .string()
    .min(PASSWORD_MIN_LENGTH, `初始密码至少 ${PASSWORD_MIN_LENGTH} 位（且不能为纯数字或纯字母）`)
    .max(PASSWORD_MAX_LENGTH, `初始密码不能超过 ${PASSWORD_MAX_LENGTH} 位`),
  email: z.string().trim().email("邮箱格式不合法").max(128).or(z.literal("")),
  phone: z.string().trim().max(32, "手机号最多 32 个字符"),
  roleCode: z.enum(["TENANT_OWNER", "TENANT_ADMIN", "TENANT_MEMBER"]),
});

const ROLE_TO_MEMBER_TYPE: Record<"TENANT_OWNER" | "TENANT_ADMIN" | "TENANT_MEMBER", MemberType> = {
  TENANT_OWNER: "OWNER",
  TENANT_ADMIN: "ADMIN",
  TENANT_MEMBER: "MEMBER",
};

/** 成员 Tab。 */
function MembersTab({ tenantId }: { tenantId: number }) {
  const members = useTenantMembers(tenantId);
  const detail = useTenantDetail(tenantId);
  const addMember = useAddMember(tenantId);
  const [provisionOpen, setProvisionOpen] = useState(false);

  const provisionMutation = useMutation({
    mutationFn: async (values: {
      username: string;
      displayName: string;
      password: string;
      email: string;
      phone: string;
      roleCode: string;
    }) => {
      const roleCode =
        values.roleCode === "TENANT_ADMIN" || values.roleCode === "TENANT_MEMBER"
          ? values.roleCode
          : "TENANT_OWNER";
      const created = await iamApi.provisionTenantUser(tenantId, {
        username: values.username.trim(),
        displayName: values.displayName.trim(),
        password: values.password,
        email: values.email.trim() === "" ? null : values.email.trim(),
        phone: values.phone.trim() === "" ? null : values.phone.trim(),
        roleCodes: [roleCode],
        confirmed: true,
      });
      let memberSynced = true;
      try {
        await addMember.mutateAsync({
          userId: String(created.id),
          memberType: ROLE_TO_MEMBER_TYPE[roleCode],
        });
      } catch {
        memberSynced = false;
      }
      return { created, roleCode, memberSynced };
    },
    onSuccess: ({ created, roleCode, memberSynced }) => {
      setProvisionOpen(false);
      // 开通结果走全局提示：这段文案带着「怎么登录进去」的下一步，放宽时长让它可被读完。
      toast.success(
        `已为租户 #${tenantId} 开通账号「${created.username}」（用户 ID ${created.id}，角色 ${roleCode}）` +
          (memberSynced
            ? "，并已加入租户成员列表。"
            : "；账号已可登录，请按需在成员表中同步登记。") +
          `退出当前会话后，在登录页填写租户标识「${tenantId}」与账号「${created.username}」即可登录该业务租户。`,
        { duration: 12_000 },
      );
    },
  });

  const ownerCount = detail.data?.ownerCount ?? 0;

  const columns: DataTableColumn<TenantMember>[] = [
    {
      key: "userId",
      header: "用户标识",
      className: "font-mono text-xs",
      cell: (member) => member.userId,
    },
    {
      key: "memberType",
      header: "成员类型",
      cell: (member) => {
        const isLastOwner = member.memberType === "OWNER" && ownerCount <= 1;
        return (
          <>
            <Badge variant={member.memberType === "OWNER" ? "default" : "outline"}>
              {member.memberType}
            </Badge>
            {isLastOwner ? (
              <span className="ml-2 text-xs text-muted-foreground">最后一个所有者，不可移除</span>
            ) : null}
          </>
        );
      },
    },
    {
      key: "joinedAt",
      header: "加入时间",
      className: "text-sm text-muted-foreground",
      cell: (member) => new Date(member.joinedAt).toLocaleString("zh-CN"),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-end">
        <Can permission={IAM_PERMISSIONS.PLATFORM_MANAGE}>
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              provisionMutation.reset();
              setProvisionOpen(true);
            }}
          >
            <UserPlus className="mr-1 h-4 w-4" />
            开通租户账号
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={members.data ?? []}
        rowKey={(member) => member.userId}
        loading={members.isLoading}
        error={members.error}
        emptyText="该租户暂无成员。"
        onRetry={() => void members.refetch()}
      />

      <FormDialog
        open={provisionOpen}
        onOpenChange={(open) => {
          if (!open) {
            provisionMutation.reset();
          }
          setProvisionOpen(open);
        }}
        title="开通租户账号"
        description={`将在租户 #${tenantId} 内创建登录账号并授予对应租户角色（高危操作，记入平台审计）。`}
        submitText="确认开通"
        schema={provisionUserSchema}
        defaultValues={{
          username: "",
          displayName: "",
          password: "",
          email: "",
          phone: "",
          roleCode: "TENANT_OWNER",
        }}
        submitting={provisionMutation.isPending}
        error={provisionMutation.error}
        onSubmit={(values) => provisionMutation.mutate(values)}
      >
        {(form) => (
          <>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <Label htmlFor="provision-username">登录名</Label>
                <Input
                  id="provision-username"
                  placeholder="owner01"
                  {...form.register("username")}
                />
                {form.formState.errors.username ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.username.message}
                  </p>
                ) : null}
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="provision-display-name">显示名</Label>
                <Input
                  id="provision-display-name"
                  placeholder="租户负责人"
                  {...form.register("displayName")}
                />
                {form.formState.errors.displayName ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.displayName.message}
                  </p>
                ) : null}
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="provision-password">初始密码</Label>
              <Input
                id="provision-password"
                type="password"
                autoComplete="new-password"
                {...form.register("password")}
              />
              {form.formState.errors.password ? (
                <p className="text-xs text-destructive">{form.formState.errors.password.message}</p>
              ) : null}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="provision-role">租户角色</Label>
              <Select
                value={form.watch("roleCode")}
                onValueChange={(value) =>
                  form.setValue(
                    "roleCode",
                    value as "TENANT_OWNER" | "TENANT_ADMIN" | "TENANT_MEMBER",
                    { shouldValidate: true },
                  )
                }
              >
                <SelectTrigger id="provision-role">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="TENANT_OWNER">租户所有者（TENANT_OWNER）</SelectItem>
                  <SelectItem value="TENANT_ADMIN">租户管理员（TENANT_ADMIN）</SelectItem>
                  <SelectItem value="TENANT_MEMBER">租户成员（TENANT_MEMBER）</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <Label htmlFor="provision-email">邮箱（可选）</Label>
                <Input id="provision-email" {...form.register("email")} />
                {form.formState.errors.email ? (
                  <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>
                ) : null}
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="provision-phone">手机号（可选）</Label>
                <Input id="provision-phone" {...form.register("phone")} />
                {form.formState.errors.phone ? (
                  <p className="text-xs text-destructive">{form.formState.errors.phone.message}</p>
                ) : null}
              </div>
            </div>
          </>
        )}
      </FormDialog>
    </div>
  );
}

/** 将 ISO UTC 时间戳格式化为本地 `datetime-local` 输入值，避免反复保存产生时区偏移。 */
function toLocalDateTimeInput(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function Field({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div>
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={cn("text-sm", mono && "font-mono")}>{value}</p>
    </div>
  );
}
