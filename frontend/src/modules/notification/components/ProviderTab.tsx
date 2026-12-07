/**
 * Provider Tab（`07-ui-pages` §二）。
 *
 * ## ⚠️⚠️ 凭据：**写后不回显**，只显示「已配置 / 未配置」
 *
 * 2026-10-31（O-49）起，凭据是<strong>加密存库的口令</strong>
 * （`notification_provider.encrypted_secret`，由 `SecretCipher` 加密）。
 *
 * - 表单里是**一个** `type="password"` 输入框，**留空 = 不修改**；
 * - 编辑时**绝不回填**（后端只回 `hasSecret`，连掩码都不给 ——
 *   回显掩码会诱导「把掩码当值提交」从而覆盖真口令）；
 * - 列表里只显示 `hasSecret` 的徽标。
 *
 * ## ⚠️⚠️ 两个写操作都是<u>高危</u>，必须二次确认
 *
 * 改 Provider 等于**改投递目标**：把 SMTP 指向攻击者的服务器，
 * 就能收到本平台发出的**所有邮件**。因此走 `ConfirmDialog`，
 * 并在请求里带 `confirmed: true`。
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
                  {/* ⚠️ 只显示「有没有」，不显示它的值（连掩码都不给） */}
                  <Badge variant={provider.hasSecret ? "default" : "secondary"}>
                    {provider.hasSecret ? "已配置" : "未配置"}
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
            save.reset();
            setPendingBody(null);
            setPendingId(null);
          }
        }}
        title="确认修改投递 Provider？"
        description="改 Provider 等于改投递目标 —— 配置错误会让通知发到错误的地方。"
        confirmText="确认保存"
        submitting={save.isPending}
        error={save.error}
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
  const [username, setUsername] = useState("");
  const [url, setUrl] = useState("");
  const [secret, setSecret] = useState("");

  const [lastKey, setLastKey] = useState<string | null>(null);
  const currentKey = `${open}|${provider?.id ?? "new"}|${provider?.version ?? 0}`;
  if (!open && lastKey !== null) {
    setLastKey(null);
  } else if (open && lastKey !== currentKey) {
    setLastKey(currentKey);
    setChannel((provider?.channel as ConfigurableChannel) ?? "EMAIL");
    setCode(provider?.code ?? "");
    setHost(provider?.config?.host ?? "");
    setPort(provider?.config?.port ?? "");
    setFrom(provider?.config?.from ?? "");
    setUsername(provider?.config?.username ?? "");
    setUrl(provider?.config?.url ?? "");
    // ⚠️ 不回填口令 —— 后端不返回它（只返回 hasSecret），
    //    回填一个空串会让「留空 = 不改」这条语义变得无法表达
    setSecret("");
  }

  const buildBody = (): SaveProviderBody => {
    const config: Record<string, string> =
      provider?.config && channel === provider.channel ? { ...provider.config } : {};
    if (channel === "WEBHOOK") {
      config.url = url;
    } else {
      config.host = host;
      if (port) {
        config.port = port;
      } else {
        delete config.port;
      }
      if (channel === "EMAIL") {
        config.from = from;
        if (username.trim()) {
          config.username = username.trim();
        }
      }
    }
    return {
      channel,
      ...(isEdit ? {} : { code }),
      config,
      // ⚠️ 留空 = **不改**凭据（编辑时后端不回显它）。
      //    要「清空」是另一种动作（提交空串），界面上有独立入口 ——
      //    让「留空」同时表示两件事，运维会以为清了其实没清
      ...(secret ? { secret } : {}),
      confirmed: false,
      ...(isEdit ? { version: provider.version } : {}),
    };
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>{isEdit ? `编辑 Provider：${provider.code}` : "新建 Provider"}</DialogTitle>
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
                <>
                  <div className="space-y-1">
                    <Label htmlFor="provider-from">发件人</Label>
                    <Input
                      id="provider-from"
                      value={from}
                      onChange={(event) => setFrom(event.target.value)}
                      placeholder="noreply@example.com"
                    />
                  </div>
                  <div className="space-y-1">
                    <Label htmlFor="provider-username">SMTP 用户名（留空默认发件人）</Label>
                    <Input
                      id="provider-username"
                      value={username}
                      onChange={(event) => setUsername(event.target.value)}
                      placeholder="noreply@example.com"
                    />
                  </div>
                </>
              ) : null}
            </>
          )}

          {/* ⚠️⚠️ 写后不回显：留空 = 不修改，绝不回填掩码（掩码会被当值提交，覆盖真口令） */}
          <div className="space-y-1">
            <Label htmlFor="provider-secret">
              {channel === "EMAIL" ? "SMTP 口令" : "凭据口令"}
            </Label>
            <Input
              id="provider-secret"
              type="password"
              autoComplete="new-password"
              value={secret}
              onChange={(event) => setSecret(event.target.value)}
              placeholder={isEdit ? "留空 = 不修改" : "可留空"}
              data-testid="provider-secret"
            />
          </div>

          {isEdit && provider.hasSecret ? (
            <Alert>
              <AlertDescription>
                当前<strong>已配置</strong>口令。填新口令会覆盖它；留空则保持不变。
              </AlertDescription>
            </Alert>
          ) : null}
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
