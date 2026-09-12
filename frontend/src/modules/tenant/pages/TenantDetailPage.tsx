/**
 * 租户详情页。
 *
 * 对应 docs/modules/Nexora_Tenant/07-ui-pages.md §4.3：四个 Tab
 * （概览 / 配置 / 功能开关 / 成员）。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";

import { DataState } from "@/components/data-state";
import { Alert, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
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
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api-client";
import { cn } from "@/lib/utils";

import { TenantStatusBadge } from "../components/TenantStatusBadge";
import {
  useChangeTenantStatus,
  useDeleteSetting,
  usePutFeature,
  usePutSetting,
  useTenantDetail,
  useTenantFeatures,
  useTenantMembers,
  useTenantSettings,
} from "../hooks/use-tenants";
import type { TenantStatusAction } from "../types";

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

  const detail = useTenantDetail(tenantId);

  if (!Number.isFinite(tenantId) || tenantId <= 0) {
    return <Alert variant="destructive"><AlertTitle>租户标识不合法</AlertTitle></Alert>;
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
              <h1 className="text-lg font-semibold">{detail.data.name}</h1>
              <TenantStatusBadge status={detail.data.status} expired={detail.data.expired} />
              <span className="font-mono text-xs text-muted-foreground">
                {detail.data.code}
              </span>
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

/** 概览：基本信息、统计与高危操作。 */
function OverviewTab({ tenantId }: { tenantId: number }) {
  const detail = useTenantDetail(tenantId);
  const [action, setAction] = useState<TenantStatusAction | null>(null);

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

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <CardTitle className="text-sm">基本信息</CardTitle>
        </CardHeader>
        <CardContent className="grid grid-cols-2 gap-4 text-sm">
          <Field label="租户编码" value={data.code} mono />
          <Field label="租户名称" value={data.name} />
          <Field
            label="到期时间"
            value={data.expiredAt ? new Date(data.expiredAt).toLocaleString("zh-CN") : "不过期"}
          />
          <Field label="创建时间" value={new Date(data.createdAt).toLocaleString("zh-CN")} />
        </CardContent>
      </Card>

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

      <StatusActionDialog
        tenantId={tenantId}
        action={action}
        onClose={() => setAction(null)}
      />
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
  const [reason, setReason] = useState("");
  const changeStatus = useChangeTenantStatus(tenantId);

  const apiError = changeStatus.error instanceof ApiError ? changeStatus.error : undefined;
  const title =
    action === "disable" ? "禁用租户" : action === "enable" ? "启用租户" : "归档租户";

  return (
    <Dialog
      open={action !== null}
      onOpenChange={(open) => {
        if (!open) {
          setReason("");
          changeStatus.reset();
          onClose();
        }
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          <DialogDescription>
            该操作属高危操作，需要填写原因并二次确认，操作记录会进入审计。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-2">
          <Label htmlFor="status-reason">操作原因</Label>
          <Input
            id="status-reason"
            value={reason}
            placeholder="例如：合同到期"
            onChange={(event) => setReason(event.target.value)}
          />
        </div>

        {apiError ? (
          <p className="text-sm text-destructive">
            {apiError.message}（{apiError.code}）
          </p>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            取消
          </Button>
          <Button
            variant={action === "archive" ? "destructive" : "default"}
            disabled={!reason || changeStatus.isPending}
            onClick={() => {
              if (!action) {
                return;
              }
              changeStatus.mutate(
                { action, reason, confirmed: true },
                {
                  onSuccess: () => {
                    setReason("");
                    onClose();
                  },
                },
              );
            }}
          >
            确认{title}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/** 配置 Tab：展示生效值与来源，支持覆盖与回退。 */
function SettingsTab({ tenantId }: { tenantId: number }) {
  const settings = useTenantSettings(tenantId);
  const putSetting = usePutSetting(tenantId);
  const deleteSetting = useDeleteSetting(tenantId);
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [draft, setDraft] = useState("");

  return (
    <DataState
      loading={settings.isLoading}
      error={settings.error}
      empty={(settings.data ?? []).length === 0}
      emptyText="暂无可配置项"
      onRetry={() => void settings.refetch()}
    >
      <div className="rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>配置键</TableHead>
              <TableHead>生效值</TableHead>
              <TableHead className="w-28">来源</TableHead>
              <TableHead className="w-40 text-right">操作</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {(settings.data ?? []).map((item) => (
              <TableRow key={item.key}>
                <TableCell className="font-mono text-xs">{item.key}</TableCell>
                <TableCell>
                  {editingKey === item.key ? (
                    <Input
                      value={draft}
                      onChange={(event) => setDraft(event.target.value)}
                      className="h-8 max-w-64"
                    />
                  ) : (
                    item.value
                  )}
                </TableCell>
                <TableCell>
                  <Badge variant={item.source === "TENANT" ? "default" : "outline"}>
                    {SOURCE_TEXT[item.source] ?? item.source}
                  </Badge>
                </TableCell>
                <TableCell className="text-right">
                  {editingKey === item.key ? (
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
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
    </DataState>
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
              <div className="space-y-1">
                <div className="flex items-center gap-2">
                  <span className="font-mono text-sm">{item.featureKey}</span>
                  <Badge variant={item.source === "TENANT" ? "default" : "outline"}>
                    {SOURCE_TEXT[item.source] ?? item.source}
                  </Badge>
                  {isHighRisk ? <Badge variant="destructive">高危</Badge> : null}
                </div>
                {isHighRisk ? (
                  <p className="text-xs text-muted-foreground">
                    该开关会放开终端 / 命令执行等敏感能力，开启前请确认影响范围
                  </p>
                ) : null}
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

      <Dialog
        open={pending !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPending(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>确认开启高危能力</DialogTitle>
            <DialogDescription>
              即将开启 {pending?.key}。该能力会放开敏感操作，请确认已评估风险。
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setPending(null)}>
              取消
            </Button>
            <Button
              variant="destructive"
              onClick={() => {
                if (pending) {
                  putFeature.mutate({ featureKey: pending.key, enabled: pending.next });
                }
                setPending(null);
              }}
            >
              确认开启
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </DataState>
  );
}

/** 成员 Tab。 */
function MembersTab({ tenantId }: { tenantId: number }) {
  const members = useTenantMembers(tenantId);
  const detail = useTenantDetail(tenantId);

  const ownerCount = detail.data?.ownerCount ?? 0;

  return (
    <DataState
      loading={members.isLoading}
      error={members.error}
      empty={(members.data ?? []).length === 0}
      emptyText="该租户暂无成员。"
      onRetry={() => void members.refetch()}
    >
      <div className="rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>用户标识</TableHead>
              <TableHead>成员类型</TableHead>
              <TableHead>加入时间</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {(members.data ?? []).map((member) => {
              const isLastOwner = member.memberType === "OWNER" && ownerCount <= 1;
              return (
                <TableRow key={member.userId}>
                  <TableCell className="font-mono text-xs">{member.userId}</TableCell>
                  <TableCell>
                    <Badge variant={member.memberType === "OWNER" ? "default" : "outline"}>
                      {member.memberType}
                    </Badge>
                    {isLastOwner ? (
                      <span className="ml-2 text-xs text-muted-foreground">
                        最后一个所有者，不可移除
                      </span>
                    ) : null}
                  </TableCell>
                  <TableCell className="text-sm text-muted-foreground">
                    {new Date(member.joinedAt).toLocaleString("zh-CN")}
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </div>
    </DataState>
  );
}

function Field({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div>
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={cn("text-sm", mono && "font-mono")}>{value}</p>
    </div>
  );
}
