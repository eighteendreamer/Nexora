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
import { useEffect } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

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

import { useCreateServer, useUpdateServer } from "../hooks/use-server-mutations";
import { buildServerCreatePayload, buildServerUpdatePayload } from "../lib/server-payload";
import type { ServerFormValues } from "../lib/server-payload";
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
  const createMutation = useCreateServer();
  const updateMutation = useUpdateServer(existing?.id ?? 0);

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

  /** 打开时重置表单（**新建与编辑共用一条路径**）。 */
  useEffect(() => {
    if (open) {
      form.reset(initialValues);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, existing?.id]);

  const pending = createMutation.isPending || updateMutation.isPending;
  const error = createMutation.error ?? updateMutation.error;

  /**
   * 提交。
   *
   * @param values 表单值
   */
  const onSubmit = form.handleSubmit((values) => {
    if (isEdit && existing) {
      updateMutation.mutate(buildServerUpdatePayload(existing.version, values, initialValues), {
        onSuccess: () => onOpenChange(false),
      });
      return;
    }
    createMutation.mutate(buildServerCreatePayload(values), {
      onSuccess: (created) => {
        onOpenChange(false);
        onCreated?.(created.id);
      },
    });
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>{isEdit ? "编辑服务器" : "新建服务器"}</DialogTitle>
          <DialogDescription>
            {isEdit
              ? "改地址会重置主机密钥信任（下一次连接走首次接受流程）。"
              : "登记一台服务器。凭据可以稍后再配 —— 未配凭据时无法连接。"}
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
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-cloud-provider">云厂商 / 机房</Label>
              <Input
                id="server-cloud-provider"
                placeholder="例如 Aliyun / AWS / IDC"
                {...form.register("cloudProvider")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-region">地域 / 可用区</Label>
              <Input
                id="server-region"
                placeholder="例如 cn-hangzhou-b"
                {...form.register("region")}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="server-owner-name">资产负责人</Label>
              <Input
                id="server-owner-name"
                placeholder="例如 张三"
                {...form.register("ownerName")}
              />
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

          <div className="flex flex-wrap gap-3">
            <div className="space-y-2">
              <Label htmlFor="server-credential">凭据</Label>
              <ServerCredentialSelect
                id="server-credential"
                value={
                  form.watch("credentialId") === "" ? null : Number(form.watch("credentialId"))
                }
                onChange={(credentialId) =>
                  form.setValue("credentialId", credentialId === null ? "" : String(credentialId))
                }
              />
            </div>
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

          {error ? (
            <p className="text-sm text-destructive">
              {error instanceof ApiError ? error.message : "保存失败"}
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
