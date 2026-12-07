/**
 * 服务器表单对话框（新建 / 编辑）。
 *
 * ## ⚠️ 编辑时的 `clearXxx` 规则收在 `lib/server-payload.ts`
 *
 * 本组件只负责收集表单值，**不做**「哪些字段该发」的判断 ——
 * 那条规则有 6 个分支，散在提交处必然写错（且写错**不报错**）。
 *
 * ## ⚠️ 端口留空 = 用后端默认（22），**不是 0**
 *
 * `parsePositiveInt("")` 返回 `null`，而 payload 构造器**不发** `null` 端口。
 * 发 0 会让后端抛 `SERVER_PORT_INVALID`（端口必须 1–65535）——
 * 那是一个可以避免的 400。
 *
 * ## ⚠️ 编辑时**不提供**「改地址会重置主机密钥」的额外确认
 *
 * 它是**幂等且可恢复**的（重新连接测试即可重新记录指纹），
 * 而后端已经在响应里带 `hostKeyReset` 的语义（清空指纹 + 状态回 `UNKNOWN`）。
 * 加一层确认会让「只想把 10.0.0.11 改成 10.0.0.12」变成两步操作，
 * 而真正的风险提示在**详情页**（指纹消失 + 状态变「未知」）。
 */
import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { usePermission } from "@/app/permissions/permission-context";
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

import { useCreateCredential } from "../hooks/use-server-credentials";
import { useCreateServer, useUpdateServer } from "../hooks/use-server-mutations";
import { buildServerCreatePayload, buildServerUpdatePayload } from "../lib/server-payload";
import type { ServerFormValues } from "../lib/server-payload";
import { SERVER_PERMISSIONS } from "../permissions";
import type { ServerDetail, ServerEnvironment } from "../types";

import { ServerCredentialSelect } from "./ServerCredentialSelect";
import { ServerGroupSelect } from "./ServerGroupSelect";
import { ServerTagSelect } from "./ServerTagSelect";

/** 表单校验规则。 */
const schema = z.object({
  name: z.string().trim().min(1, "名称不能为空").max(128, "名称不能超过 128 个字符"),
  host: z.string().trim().min(1, "地址不能为空").max(253, "地址不能超过 253 个字符"),
  port: z
    .string()
    .trim()
    .refine(
      (value) =>
        value === "" ||
        (Number.isInteger(Number(value)) && Number(value) >= 1 && Number(value) <= 65535),
      "端口必须是 1–65535 之间的整数（留空用默认 22）",
    ),
  sshUser: z.string().trim().min(1, "SSH 用户名不能为空").max(64, "用户名不能超过 64 个字符"),
  credentialId: z.string(),
  groupId: z.string(),
  environment: z.enum(["DEV", "STAGING", "PROD"]),
  description: z.string().max(2000, "描述不能超过 2000 个字符"),
  tagIds: z.array(z.number()),
  privateIp: z.string().max(64, "内网 IP 不能超过 64 个字符").optional(),
  cloudProvider: z.string().max(64, "云厂商不能超过 64 个字符").optional(),
  region: z.string().max(64, "地域不能超过 64 个字符").optional(),
  ownerName: z.string().max(64, "负责人不能超过 64 个字符").optional(),
});

/** 新建时的初始值。 */
const EMPTY: ServerFormValues = {
  name: "",
  host: "",
  port: "",
  sshUser: "",
  credentialId: "",
  groupId: "",
  environment: "DEV",
  description: "",
  tagIds: [],
  privateIp: "",
  cloudProvider: "",
  region: "",
  ownerName: "",
};

export interface ServerFormDialogProps {
  /** 是否打开。 */
  open: boolean;
  /** 打开状态变更回调。 */
  onOpenChange: (open: boolean) => void;
  /** 编辑时的现有服务器（`null` 表示新建）。 */
  existing?: ServerDetail | null;
  /** 创建成功回调（参数为新服务器 id）。 */
  onCreated?: (serverId: number) => void;
}

/**
 * 服务器表单对话框。
 *
 * @param props 组件属性
 */
export function ServerFormDialog({
  open,
  onOpenChange,
  existing = null,
  onCreated,
}: ServerFormDialogProps) {
  const isEdit = existing !== null;
  const { can } = usePermission();
  const canCreateCredential = can(SERVER_PERMISSIONS.CREDENTIAL_CREATE);
  const createMutation = useCreateServer();
  const updateMutation = useUpdateServer(existing?.id ?? 0);
  const createCredentialMutation = useCreateCredential();

  const [authMode, setAuthMode] = useState<"EXISTING" | "NEW_PASSWORD" | "NEW_SSH_KEY">("EXISTING");
  const [inlineCredName, setInlineCredName] = useState("");
  const [inlinePlaintext, setInlinePlaintext] = useState("");
  const [inlinePublicKey, setInlinePublicKey] = useState("");
  const [inlineError, setInlineError] = useState<string | null>(null);

  const form = useForm<ServerFormValues>({
    resolver: zodResolver(schema),
    defaultValues: EMPTY,
  });

  const initialValues: ServerFormValues = existing
    ? {
        name: existing.name,
        host: existing.host,
        port: String(existing.port),
        sshUser: existing.sshUser,
        credentialId: existing.credentialId === null ? "" : String(existing.credentialId),
        groupId: existing.groupId === null ? "" : String(existing.groupId),
        environment: existing.environment,
        description: existing.description ?? "",
        tagIds: existing.tagIds,
        privateIp: existing.privateIp ?? "",
        cloudProvider: existing.cloudProvider ?? "",
        region: existing.region ?? "",
        ownerName: existing.ownerName ?? "",
      }
    : EMPTY;

  /** 打开时重置表单与内联凭据明文（**新建与编辑共用一条路径**）。 */
  useEffect(() => {
    if (open) {
      form.reset(initialValues);
      setAuthMode("EXISTING");
      setInlineCredName("");
      setInlinePlaintext("");
      setInlinePublicKey("");
      setInlineError(null);
      createMutation.reset();
      updateMutation.reset();
      createCredentialMutation.reset();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, existing?.id]);

  const pending =
    createMutation.isPending || updateMutation.isPending || createCredentialMutation.isPending;
  const error = createCredentialMutation.error ?? createMutation.error ?? updateMutation.error;

  /**
   * 提交（若选择了直填 SSH 密码或私钥，先加密创建凭据再绑定服务器）。
   *
   * @param values 表单值
   */
  const onSubmit = form.handleSubmit(async (values) => {
    setInlineError(null);
    let finalValues = values;

    if (authMode === "NEW_PASSWORD" || authMode === "NEW_SSH_KEY") {
      if (inlinePlaintext.trim() === "") {
        setInlineError(authMode === "NEW_PASSWORD" ? "请输入 SSH 登录密码" : "请粘贴 SSH 私钥内容");
        return;
      }
      if (authMode === "NEW_SSH_KEY" && inlinePublicKey.trim() === "") {
        setInlineError("使用 SSH 私钥时必须同时填写公钥（用于指纹校验）");
        return;
      }
      const credName =
        inlineCredName.trim() ||
        `${values.name.trim()}-${authMode === "NEW_PASSWORD" ? "pwd" : "key"}-${Date.now().toString(36).slice(-4)}`;
      try {
        const createdCred = await createCredentialMutation.mutateAsync({
          name: credName.slice(0, 64),
          type: authMode === "NEW_PASSWORD" ? "PASSWORD" : "SSH_KEY",
          plaintext: inlinePlaintext,
          publicKey: authMode === "NEW_SSH_KEY" ? inlinePublicKey.trim() : null,
        });
        setInlinePlaintext("");
        setInlinePublicKey("");
        finalValues = { ...values, credentialId: String(createdCred.id) };
      } catch {
        return;
      }
    }

    if (isEdit && existing) {
      updateMutation.mutate(
        buildServerUpdatePayload(existing.version, finalValues, initialValues),
        {
          onSuccess: () => onOpenChange(false),
        },
      );
      return;
    }
    createMutation.mutate(buildServerCreatePayload(finalValues), {
      onSuccess: (created) => {
        onOpenChange(false);
        onCreated?.(created.id);
      },
    });
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] max-w-2xl overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{isEdit ? "编辑服务器" : "新建服务器"}</DialogTitle>
          <DialogDescription>
            {isEdit
              ? "改地址会重置主机密钥信任（下一次连接走首次接受流程）。可直接更换已有凭据或新填密码/私钥。"
              : "登记一台服务器，支持复用已有凭据或直接输入 SSH 密码 / 私钥（自动加密存入凭据库）。"}
          </DialogDescription>
        </DialogHeader>

        <form className="space-y-3" onSubmit={onSubmit}>
          <div className="flex flex-wrap gap-3">
            <div className="space-y-2">
              <Label htmlFor="server-name">名称</Label>
              <Input id="server-name" className="w-56" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-host">地址</Label>
              <Input
                id="server-host"
                className="w-56"
                placeholder="10.0.0.11"
                {...form.register("host")}
              />
              {form.formState.errors.host ? (
                <p className="text-xs text-destructive">{form.formState.errors.host.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-port">端口</Label>
              <Input
                id="server-port"
                className="w-24"
                placeholder="22"
                inputMode="numeric"
                {...form.register("port")}
              />
              {form.formState.errors.port ? (
                <p className="text-xs text-destructive">{form.formState.errors.port.message}</p>
              ) : null}
            </div>
          </div>

          <div className="flex flex-wrap gap-3">
            <div className="space-y-2">
              <Label htmlFor="server-ssh-user">SSH 用户</Label>
              <Input
                id="server-ssh-user"
                className="w-40"
                placeholder="deploy"
                {...form.register("sshUser")}
              />
              {form.formState.errors.sshUser ? (
                <p className="text-xs text-destructive">{form.formState.errors.sshUser.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-environment">环境</Label>
              <Select
                value={form.watch("environment")}
                onValueChange={(value) => form.setValue("environment", value as ServerEnvironment)}
              >
                <SelectTrigger id="server-environment" className="w-32">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="DEV">开发</SelectItem>
                  <SelectItem value="STAGING">预发</SelectItem>
                  <SelectItem value="PROD">生产</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="server-private-ip">内网 IP</Label>
              <Input
                id="server-private-ip"
                placeholder="例如 172.16.0.10"
                {...form.register("privateIp")}
              />
              {form.formState.errors.privateIp ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.privateIp.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-cloud-provider">云厂商 / 机房</Label>
              <Input
                id="server-cloud-provider"
                placeholder="例如 Aliyun / AWS / IDC"
                {...form.register("cloudProvider")}
              />
              {form.formState.errors.cloudProvider ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.cloudProvider.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-region">地域 / 可用区</Label>
              <Input
                id="server-region"
                placeholder="例如 cn-hangzhou-b"
                {...form.register("region")}
              />
              {form.formState.errors.region ? (
                <p className="text-xs text-destructive">{form.formState.errors.region.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-owner-name">资产负责人</Label>
              <Input
                id="server-owner-name"
                placeholder="例如 张三"
                {...form.register("ownerName")}
              />
              {form.formState.errors.ownerName ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.ownerName.message}
                </p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="server-description">描述</Label>
            <Input id="server-description" {...form.register("description")} />
            {form.formState.errors.description ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.description.message}
              </p>
            ) : null}
          </div>

          <div className="space-y-3 rounded-lg border p-3">
            <div className="flex flex-wrap items-end gap-3">
              <div className="space-y-2">
                <Label htmlFor="server-auth-mode">SSH 认证方式</Label>
                <Select
                  value={authMode}
                  onValueChange={(value) => {
                    setAuthMode(value as "EXISTING" | "NEW_PASSWORD" | "NEW_SSH_KEY");
                    setInlineError(null);
                  }}
                >
                  <SelectTrigger id="server-auth-mode" className="w-60">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="EXISTING">选择已有凭据 / 暂不绑定</SelectItem>
                    {canCreateCredential ? (
                      <>
                        <SelectItem value="NEW_PASSWORD">直接输入 SSH 密码</SelectItem>
                        <SelectItem value="NEW_SSH_KEY">直接输入 SSH 私钥与公钥</SelectItem>
                      </>
                    ) : null}
                  </SelectContent>
                </Select>
              </div>
              {authMode === "EXISTING" ? (
                <div className="space-y-2">
                  <Label htmlFor="server-credential">已有凭据</Label>
                  <ServerCredentialSelect
                    id="server-credential"
                    value={
                      form.watch("credentialId") === "" ? null : Number(form.watch("credentialId"))
                    }
                    onChange={(credentialId) =>
                      form.setValue(
                        "credentialId",
                        credentialId === null ? "" : String(credentialId),
                      )
                    }
                  />
                </div>
              ) : (
                <div className="space-y-2">
                  <Label htmlFor="server-inline-cred-name">凭据名称（留空自动生成）</Label>
                  <Input
                    id="server-inline-cred-name"
                    className="w-56"
                    placeholder="例如 prod-web-ssh"
                    value={inlineCredName}
                    onChange={(event) => setInlineCredName(event.target.value)}
                  />
                </div>
              )}
            </div>

            {authMode === "NEW_PASSWORD" ? (
              <div className="space-y-2">
                <Label htmlFor="server-inline-password">SSH 登录密码</Label>
                <Input
                  id="server-inline-password"
                  type="password"
                  autoComplete="new-password"
                  placeholder="输入 SSH 密码（仅用于加密存入凭据库，不回显）"
                  value={inlinePlaintext}
                  onChange={(event) => setInlinePlaintext(event.target.value)}
                />
              </div>
            ) : null}

            {authMode === "NEW_SSH_KEY" ? (
              <div className="space-y-3">
                <div className="space-y-2">
                  <Label htmlFor="server-inline-private-key">SSH 私钥内容（PEM 格式）</Label>
                  <textarea
                    id="server-inline-private-key"
                    rows={4}
                    autoComplete="off"
                    placeholder="粘贴完整的 PEM 私钥内容（含 BEGIN / END 行与换行）"
                    className="w-full rounded-md border bg-background px-3 py-2 font-mono text-xs outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                    value={inlinePlaintext}
                    onChange={(event) => setInlinePlaintext(event.target.value)}
                  />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="server-inline-public-key">SSH 公钥（必填，用于指纹校验）</Label>
                  <Input
                    id="server-inline-public-key"
                    placeholder="ssh-ed25519 AAAA... 或 ssh-rsa AAAA..."
                    value={inlinePublicKey}
                    onChange={(event) => setInlinePublicKey(event.target.value)}
                  />
                </div>
              </div>
            ) : null}
          </div>

          <div className="flex flex-wrap gap-3">
            <div className="space-y-2">
              <Label htmlFor="server-group">分组</Label>
              <ServerGroupSelect
                id="server-group"
                includeAll={false}
                value={form.watch("groupId") === "" ? null : Number(form.watch("groupId"))}
                onChange={(groupId) =>
                  form.setValue("groupId", groupId === null ? "" : String(groupId))
                }
              />
            </div>
          </div>

          {!isEdit ? (
            <div className="space-y-2">
              <Label>标签</Label>
              <ServerTagSelect
                value={form.watch("tagIds")}
                onChange={(tagIds) => form.setValue("tagIds", tagIds)}
              />
            </div>
          ) : null}

          {inlineError ? <p className="text-sm text-destructive">{inlineError}</p> : null}

          {error ? (
            <p className="text-sm text-destructive">
              {error instanceof ApiError
                ? `${error.message}（${error.code}）`
                : error instanceof Error
                  ? error.message
                  : "保存失败"}
            </p>
          ) : null}

          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              取消
            </Button>
            <Button type="submit" disabled={pending}>
              {isEdit ? "保存" : "创建"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
