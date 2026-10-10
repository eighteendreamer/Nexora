/**
 * Provider Tab（`07-ui-pages` §二）。
 *
 * ## ⚠️⚠️ 表单里<u>没有</u>「密码 / 密钥」输入框（用例 195②）
 *
 * 接口**不接受** `password` / `secret` / `apiKey` / `token` —— 传了会 400
 * （`02` §四 第 4 条）。凭据只以 `credentialRef`（**密钥管理里的键名**）的形式出现。
 *
 * ⚠️ 因此界面上**只**有一个 `credentialRef` 文本框，并明确写出「这里是**键名**，不是凭据」。
 * 加一个 `type="password"` 的输入框会让用户**以为**平台在收凭据 ——
 * 而他填进去的东西会被后端**拒绝**（或者更糟：他填在 `config` 里，触发 400 而不知道为什么）。
 *
 * ## ⚠️⚠️ 两个写操作都是<u>高危</u>，必须二次确认
 *
 * 改 Provider 等于**改投递目标**：把 SMTP 指向攻击者的服务器，
 * 就能收到本平台发出的**所有邮件**。因此走 `ConfirmDialog`，
 * 并在请求里带 `confirmed: true`。
 *
 * ## ⚠️ 响应里**不回显凭据**
 *
 * 后端只回显 `hasCredentialRef`（**有没有**）。界面据此显示「已配置 / 未配置」，
 * 而**不显示它的值**（`04` §3.3）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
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
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { notificationApi } from "../api";
import { notificationKeys } from "../lib/notification-keys";
import { channelLabel, describeNotificationError } from "../lib/notification-format";
import { NOTIFICATION_PERMISSIONS } from "../permissions";
import type { NotificationProviderView, SaveProviderBody } from "../types";

/** 每页条数。 */
const PAGE_SIZE = 20;

/** 可配置的渠道（⚠️ **不含 `IN_APP`** —— 它不经过外部服务）。 */
const CONFIGURABLE_CHANNELS = ["EMAIL", "SMS", "WEBHOOK"] as const;

/** 可配置的渠道类型。 */
type ConfigurableChannel = (typeof CONFIGURABLE_CHANNELS)[number];

/**
 * Provider Tab。
 *
 * @returns 表格 + 表单 + 二次确认
 */
export function ProviderTab() {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<NotificationProviderView | null>(null);
  const [creating, setCreating] = useState(false);
  const [pendingBody, setPendingBody] = useState<SaveProviderBody | null>(null);
  const [pendingId, setPendingId] = useState<number | null>(null);

  const query = useQuery({
    queryKey: notificationKeys.providers(null, 1, PAGE_SIZE),
    queryFn: () => notificationApi.listProviders(null, 1, PAGE_SIZE),
  });

  const save = useMutation({
    mutationFn: ({ id, body }: { id: number | null; body: SaveProviderBody }) =>
      id === null ? notificationApi.createProvider(body) : notificationApi.updateProvider(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: notificationKeys.providers(null, 1, PAGE_SIZE),
      });
      setPendingBody(null);
      setPendingId(null);
      setCreating(false);
      setEditing(null);
    },
  });

  const rows = query.data?.records ?? [];
  return (
    <div className="space-y-3">
      <Can permission={NOTIFICATION_PERMISSIONS.PROVIDER_MANAGE}>
        <div className="flex justify-end">
          <Button size="sm" onClick={() => setCreating(true)} data-testid="provider-create">
            <Plus className="size-4" />
            新建 Provider
          </Button>
        </div>
      </Can>

      {query.isLoading ? (
        <div className="py-6 text-center text-sm text-muted-foreground">加载中…</div>
      ) : rows.length === 0 ? (
        <div className="py-6 text-center text-sm text-muted-foreground">还没有 Provider。</div>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>渠道</TableHead>
              <TableHead>编码</TableHead>
              <TableHead>凭据</TableHead>
              <TableHead>状态</TableHead>
              <TableHead className="w-16" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((provider) => (
              <TableRow key={provider.id}>
                <TableCell>{channelLabel(provider.channel)}</TableCell>
                <TableCell className="font-mono text-xs">{provider.code}</TableCell>
                <TableCell>
                  {/* ⚠️ 只显示「有没有」，不显示它的值 */}
                  <Badge variant={provider.hasCredentialRef ? "default" : "secondary"}>
                    {provider.hasCredentialRef ? "已配置" : "未配置"}
                  </Badge>
                </TableCell>
                <TableCell>
                  <Badge variant={provider.enabled ? "default" : "secondary"}>
                    {provider.enabled ? "启用" : "停用"}
                  </Badge>
                </TableCell>
                <TableCell>
                  <Can permission={NOTIFICATION_PERMISSIONS.PROVIDER_MANAGE}>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`编辑 ${provider.code}`}
                      onClick={() => setEditing(provider)}
                    >
                      <Pencil className="size-4" />
                    </Button>
                    {/* ⚠️ 停用/启用 Provider 也是**高危**（它改的是投递目标是否生效）
                        → 与编辑走**同一个** ConfirmDialog */}
                    <Button
                      variant="ghost"
                      size="sm"
                      className="h-7 px-2 text-xs"
                      onClick={() => {
                        setPendingId(provider.id);
                        setPendingBody({
                          channel: provider.channel,
                          config: provider.config,
                          enabled: !provider.enabled,
                          confirmed: false,
                          version: provider.version,
                        });
                      }}
                    >
                      {provider.enabled ? "停用" : "启用"}
                    </Button>
                  </Can>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      {/* ⚠️ 文案来自 NOTIFICATION_ERROR_MESSAGES —— 每个 400 都带「然后我该做什么」 */}
      {save.error ? (
        <Alert variant="destructive">
          <AlertDescription>{describeNotificationError(save.error)}</AlertDescription>
        </Alert>
      ) : null}

      <ProviderFormDialog
        open={creating || editing !== null}
        provider={editing}
        submitting={save.isPending}
        onOpenChange={(next) => {
          if (!next) {
            setCreating(false);
            setEditing(null);
          }
        }}
        onSubmit={(body) => {
          setPendingId(editing?.id ?? null);
          setPendingBody(body);
        }}
      />

      {/* ⚠️ 高危操作必须二次确认 —— 改 Provider 等于改投递目标 */}
      <ConfirmDialog
        open={pendingBody !== null}
        onOpenChange={(next) => {
          if (!next) {
            setPendingBody(null);
            setPendingId(null);
          }
        }}
        title="确认修改投递 Provider？"
        description="改 Provider 等于改投递目标 —— 配置错误会让通知发到错误的地方。"
        confirmText="确认保存"
        submitting={save.isPending}
        error={save.error instanceof Error ? save.error.message : undefined}
        onConfirm={() => {
          if (pendingBody) {
            save.mutate({ id: pendingId, body: { ...pendingBody, confirmed: true } });
          }
        }}
      />
    </div>
  );
}

/**
 * Provider 表单对话框（⚠️ **不含任何凭据输入框**）。
 *
 * @param props.open         是否打开
 * @param props.provider     编辑目标；`null` 表示新建
 * @param props.submitting   是否提交中
 * @param props.onOpenChange 打开状态变化
 * @param props.onSubmit     提交（交给外层的二次确认）
 * @returns 对话框
 */
function ProviderFormDialog({
  open,
  provider,
  submitting,
  onOpenChange,
  onSubmit,
}: {
  open: boolean;
  provider: NotificationProviderView | null;
  submitting: boolean;
  onOpenChange: (open: boolean) => void;
  onSubmit: (body: SaveProviderBody) => void;
}) {
  const isEdit = provider !== null;
  const [channel, setChannel] = useState<ConfigurableChannel>("EMAIL");
  const [code, setCode] = useState("");
  const [host, setHost] = useState("");
  const [port, setPort] = useState("");
  const [from, setFrom] = useState("");
  const [url, setUrl] = useState("");
  const [credentialRef, setCredentialRef] = useState("");

  const [lastKey, setLastKey] = useState<string | null>(null);
  const currentKey = `${open}|${provider?.id ?? "new"}|${provider?.version ?? 0}`;
  if (open && lastKey !== currentKey) {
    setLastKey(currentKey);
    setChannel((provider?.channel as ConfigurableChannel) ?? "EMAIL");
    setCode(provider?.code ?? "");
    setHost(provider?.config?.host ?? "");
    setPort(provider?.config?.port ?? "");
    setFrom(provider?.config?.from ?? "");
    setUrl(provider?.config?.url ?? "");
    // ⚠️ 不回填 credentialRef 的值 —— 后端不返回它（只返回 hasCredentialRef）
    setCredentialRef("");
  }

  const buildBody = (): SaveProviderBody => {
    const config: Record<string, string> = {};
    if (channel === "WEBHOOK") {
      config.url = url;
    } else {
      config.host = host;
      if (port) {
        config.port = port;
      }
      if (channel === "EMAIL") {
        config.from = from;
      }
    }
    return {
      channel,
      ...(isEdit ? {} : { code }),
      config,
      // ⚠️ 留空 = 不改凭据引用（编辑时后端不回显它）
      ...(credentialRef ? { credentialRef } : {}),
      confirmed: false,
      ...(isEdit ? { version: provider.version } : {}),
    };
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>{isEdit ? `编辑 Provider：${provider.code}` : "新建 Provider"}</DialogTitle>
          <DialogDescription>改 Provider 等于改投递目标，保存前会再确认一次。</DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <div className="space-y-1">
            <Label htmlFor="provider-channel">渠道</Label>
            <select
              id="provider-channel"
              className="h-8 w-full rounded-lg border border-input bg-transparent px-2.5 text-sm"
              value={channel}
              disabled={isEdit}
              onChange={(event) => setChannel(event.target.value as ConfigurableChannel)}
            >
              {CONFIGURABLE_CHANNELS.map((item) => (
                <option key={item} value={item}>
                  {channelLabel(item)}
                </option>
              ))}
            </select>
          </div>

          {!isEdit ? (
            <div className="space-y-1">
              <Label htmlFor="provider-code">编码</Label>
              <Input
                id="provider-code"
                value={code}
                onChange={(event) => setCode(event.target.value)}
                placeholder="smtp-1"
              />
            </div>
          ) : null}

          {channel === "WEBHOOK" ? (
            <div className="space-y-1">
              <Label htmlFor="provider-url">目标地址（https）</Label>
              <Input
                id="provider-url"
                value={url}
                onChange={(event) => setUrl(event.target.value)}
                placeholder="https://example.com/hook"
              />
            </div>
          ) : (
            <>
              <div className="space-y-1">
                <Label htmlFor="provider-host">服务器</Label>
                <Input
                  id="provider-host"
                  value={host}
                  onChange={(event) => setHost(event.target.value)}
                />
              </div>
              <div className="space-y-1">
                <Label htmlFor="provider-port">端口</Label>
                <Input
                  id="provider-port"
                  value={port}
                  onChange={(event) => setPort(event.target.value)}
                  placeholder="25"
                />
              </div>
              {channel === "EMAIL" ? (
                <div className="space-y-1">
                  <Label htmlFor="provider-from">发件人</Label>
                  <Input
                    id="provider-from"
                    value={from}
                    onChange={(event) => setFrom(event.target.value)}
                    placeholder="noreply@example.com"
                  />
                </div>
              ) : null}
            </>
          )}

          {/* ⚠️⚠️ 这里是**键名**，不是凭据 —— 界面上绝不出现 type="password" 的输入框 */}
          <div className="space-y-1">
            <Label htmlFor="provider-credential">凭据引用（键名）</Label>
            <Input
              id="provider-credential"
              value={credentialRef}
              onChange={(event) => setCredentialRef(event.target.value)}
              placeholder="notification/smtp/main"
            />
            <p className="text-xs text-muted-foreground">
              填<strong>密钥管理里的键名</strong>，不是凭据本身 —— 平台不接受密码 / 密钥字段。
            </p>
          </div>

          <Alert>
            <AlertDescription>
              平台目前<strong>还没有接入密钥库</strong> —— 配了凭据引用的 Provider
              在投递时会返回「环境未就绪」。
            </AlertDescription>
          </Alert>
        </div>

        <DialogFooter className="gap-2">
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            onClick={() => onSubmit(buildBody())}
            disabled={submitting}
            data-testid="provider-submit"
          >
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
