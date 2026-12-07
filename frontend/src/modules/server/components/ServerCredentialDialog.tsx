/**
 * 凭据管理对话框（**这是「第 5 个页面」的替代方案**）。
 *
 * ## ⚠️⚠️ 为什么凭据管理是对话框而不是页面
 *
 * `07-ui-pages.md` §一 的页面清单**只有 4 个**，且它来自 §34 的逐条归位
 * （§34 的「运维」段里属 M10 的就是 Servers / Server Detail / Terminal / Files）。
 * 加第 5 个页面会让「页面清单的权威来源是 §34」这句话失效 ——
 * 而那正是那份文档用来防止「顺手多做一个页面」的机制。
 *
 * ## 但凭据**必须有地方新建**，否则整个 M10 不可用
 *
 * §2.2 的区块 7 只写了「更换凭据（**只选不填**）」，
 * 于是「谁来建凭据」在 4 个页面里**没有落点** ——
 * 而「没有凭据 → 服务器连不上 → SSH 功能全废」。
 *
 * 因此本对话框补上这个缺口，**入口有两处**（见 `lib/server-paths.ts` 的说明）。
 * ⚠️ 已回写 `07-ui-pages.md` §2.5。
 *
 * ## ⚠️ 本组件**不显示任何密钥内容**
 *
 * 它能渲染的数据只有 {@link ServerCredential}（元数据）。
 * 明文只出现在**请求**里（`plaintext` 输入框），且**提交后立刻清空** ——
 * 留在组件状态里会让它出现在 React DevTools 与错误快照里。
 */
import { useState } from "react";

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
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { ApiError } from "@/lib/api-client";

import {
  useCreateCredential,
  useCredentials,
  useRetireCredential,
  useRotateCredential,
} from "../hooks/use-server-credentials";
import { formatDateTime } from "../lib/server-format";
import type { CredentialType, ServerCredential } from "../types";

export interface ServerCredentialDialogProps {
  /** 是否打开。 */
  open: boolean;
  /** 打开状态变更回调。 */
  onOpenChange: (open: boolean) => void;
  /** 是否允许新建（`server:credential:create`）。 */
  canCreate?: boolean;
  /** 是否允许轮换（`server:credential:rotate`）。 */
  canRotate?: boolean;
  /** 是否允许退役（`server:credential:retire`）。 */
  canRetire?: boolean;
}

/**
 * 凭据管理对话框。
 *
 * @param props 组件属性
 */
export function ServerCredentialDialog({
  open,
  onOpenChange,
  canCreate = false,
  canRotate = false,
  canRetire = false,
}: ServerCredentialDialogProps) {
  const { data: credentials = [], isPending } = useCredentials();
  const createMutation = useCreateCredential();
  const rotateMutation = useRotateCredential();
  const retireMutation = useRetireCredential();

  const [name, setName] = useState("");
  const [type, setType] = useState<CredentialType>("PASSWORD");
  const [plaintext, setPlaintext] = useState("");
  const [publicKey, setPublicKey] = useState("");
  const [rotating, setRotating] = useState<ServerCredential | null>(null);
  const [rotatePlaintext, setRotatePlaintext] = useState("");
  const [rotatePublicKey, setRotatePublicKey] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [isErrorMessage, setIsErrorMessage] = useState(false);

  /** 清空表单（**尤其是明文**）。 */
  const resetForm = () => {
    setName("");
    setPlaintext("");
    setPublicKey("");
    setRotating(null);
    setRotatePlaintext("");
    setRotatePublicKey("");
    setMessage(null);
    setIsErrorMessage(false);
  };

  /**
   * 提交新建。
   */
  const submitCreate = () => {
    setMessage(null);
    setIsErrorMessage(false);
    createMutation.mutate(
      {
        name: name.trim(),
        type,
        plaintext,
        publicKey: type === "SSH_KEY" ? publicKey.trim() : null,
      },
      {
        onSuccess: () => {
          resetForm();
          setMessage("凭据已创建");
          setIsErrorMessage(false);
        },
        onError: (error) => {
          setMessage(error instanceof ApiError ? error.message : "创建失败");
          setIsErrorMessage(true);
        },
      },
    );
  };

  /**
   * 提交轮换（按被轮换凭据自身类型发送明文与公钥）。
   */
  const submitRotate = () => {
    if (!rotating) {
      return;
    }
    setMessage(null);
    setIsErrorMessage(false);
    rotateMutation.mutate(
      {
        credentialId: rotating.id,
        version: rotating.version,
        plaintext: rotatePlaintext,
        publicKey: rotating.type === "SSH_KEY" ? rotatePublicKey.trim() : null,
      },
      {
        onSuccess: () => {
          setRotating(null);
          setRotatePlaintext("");
          setRotatePublicKey("");
          setMessage("凭据已轮换");
          setIsErrorMessage(false);
        },
        onError: (error) => {
          setMessage(error instanceof ApiError ? error.message : "轮换失败");
          setIsErrorMessage(true);
        },
      },
    );
  };

  /**
   * 退役一个凭据（**不可逆**）。
   *
   * @param credentialId 凭据标识
   * @param version      乐观锁版本
   */
  const retire = (credentialId: number, version: number) => {
    setMessage(null);
    setIsErrorMessage(false);
    retireMutation.mutate(
      { credentialId, version },
      {
        onSuccess: () => {
          setMessage("凭据已退役");
          setIsErrorMessage(false);
        },
        onError: (error) => {
          setMessage(error instanceof ApiError ? error.message : "退役失败");
          setIsErrorMessage(true);
        },
      },
    );
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          resetForm();
        }
        onOpenChange(next);
      }}
    >
      <DialogContent className="max-h-[90vh] max-w-3xl overflow-y-auto">
        <DialogHeader>
          <DialogTitle>凭据管理</DialogTitle>
          <DialogDescription>
            凭据的密钥内容<strong>只进不出</strong> —— 创建后无法再查看，只能轮换。
          </DialogDescription>
        </DialogHeader>

        {message ? (
          <Alert variant={isErrorMessage ? "destructive" : "default"}>
            <AlertDescription>{message}</AlertDescription>
          </Alert>
        ) : null}

        <div className="space-y-2">
          {isPending ? (
            <p className="text-sm text-muted-foreground">加载中…</p>
          ) : credentials.length === 0 ? (
            <p className="text-sm text-muted-foreground">暂无凭据</p>
          ) : (
            <table className="w-full text-sm">
              <thead className="text-muted-foreground">
                <tr className="border-b">
                  <th className="py-1 text-left font-medium">名称</th>
                  <th className="py-1 text-left font-medium">类型</th>
                  <th className="py-1 text-left font-medium">状态</th>
                  <th className="py-1 text-left font-medium">轮换</th>
                  <th className="py-1 text-left font-medium">引用</th>
                  <th className="py-1 text-left font-medium">主密钥</th>
                  <th className="py-1 text-left font-medium">更新时间</th>
                  <th className="py-1 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {credentials.map((credential) => (
                  <tr key={credential.id} className="border-b last:border-0">
                    <td className="py-1.5">{credential.name}</td>
                    <td className="py-1.5">{credential.type === "SSH_KEY" ? "密钥" : "密码"}</td>
                    <td className="py-1.5">
                      <Badge variant="outline">
                        {credential.status === "ACTIVE" ? "生效" : "已退役"}
                      </Badge>
                    </td>
                    <td className="py-1.5">#{credential.rotationNo}</td>
                    <td className="py-1.5">{credential.referencedByCount}</td>
                    <td className="py-1.5">{credential.keyVersion}</td>
                    <td className="py-1.5">{formatDateTime(credential.updatedAt)}</td>
                    <td className="py-1.5 text-right">
                      {canRotate && credential.status === "ACTIVE" ? (
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() => {
                            setRotating(credential);
                            setRotatePlaintext("");
                            setRotatePublicKey("");
                            setMessage(null);
                          }}
                        >
                          轮换
                        </Button>
                      ) : null}
                      {canRetire && credential.status === "ACTIVE" ? (
                        <Button
                          size="sm"
                          variant="ghost"
                          // ⚠️ 退役的前置条件是「无 ACTIVE 引用」——
                          //    提前禁用，而不是让用户点了才收到 409
                          disabled={credential.referencedByCount > 0}
                          title={
                            credential.referencedByCount > 0
                              ? `仍被 ${credential.referencedByCount} 台服务器引用，无法退役`
                              : "退役后不可恢复"
                          }
                          onClick={() => retire(credential.id, credential.version)}
                        >
                          退役
                        </Button>
                      ) : null}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {canRotate && rotating ? (
          <div className="space-y-3 rounded-lg border border-amber-300 bg-amber-50/40 p-3 dark:border-amber-800 dark:bg-amber-950/20">
            <div className="flex items-center justify-between">
              <p className="text-sm font-medium">
                轮换凭据：{rotating.name}（{rotating.type === "SSH_KEY" ? "SSH 密钥" : "密码"}）
              </p>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => {
                  setRotating(null);
                  setRotatePlaintext("");
                  setRotatePublicKey("");
                }}
              >
                取消轮换
              </Button>
            </div>
            <div className="space-y-2">
              <Label htmlFor="rotate-plaintext">
                {rotating.type === "SSH_KEY" ? "新私钥内容（PEM 格式，保留换行）" : "新密码"}
              </Label>
              {rotating.type === "SSH_KEY" ? (
                <textarea
                  id="rotate-plaintext"
                  rows={4}
                  value={rotatePlaintext}
                  placeholder="粘贴新的 PEM 私钥内容"
                  autoComplete="off"
                  className="w-full rounded-md border bg-background px-3 py-2 font-mono text-xs outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  onChange={(event) => setRotatePlaintext(event.target.value)}
                />
              ) : (
                <Input
                  id="rotate-plaintext"
                  type="password"
                  value={rotatePlaintext}
                  autoComplete="new-password"
                  onChange={(event) => setRotatePlaintext(event.target.value)}
                />
              )}
            </div>
            {rotating.type === "SSH_KEY" ? (
              <div className="space-y-2">
                <Label htmlFor="rotate-public-key">新公钥（必填，用于计算指纹）</Label>
                <Input
                  id="rotate-public-key"
                  value={rotatePublicKey}
                  placeholder="ssh-ed25519 AAAA..."
                  onChange={(event) => setRotatePublicKey(event.target.value)}
                />
              </div>
            ) : null}
            <div className="flex justify-end">
              <Button
                size="sm"
                disabled={
                  rotatePlaintext.trim() === "" ||
                  (rotating.type === "SSH_KEY" && rotatePublicKey.trim() === "") ||
                  rotateMutation.isPending
                }
                onClick={submitRotate}
              >
                {rotateMutation.isPending ? "轮换中…" : "确认轮换"}
              </Button>
            </div>
          </div>
        ) : null}

        {canCreate ? (
          <div className="space-y-3 rounded-lg border p-3">
            <p className="text-sm font-medium">新建凭据</p>
            <div className="flex flex-wrap items-end gap-3">
              <div className="space-y-2">
                <Label htmlFor="credential-name">名称</Label>
                <Input
                  id="credential-name"
                  value={name}
                  className="w-48"
                  onChange={(event) => setName(event.target.value)}
                />
              </div>
              <div className="space-y-2">
                <Label htmlFor="credential-type">类型</Label>
                <Select value={type} onValueChange={(next) => setType(next as CredentialType)}>
                  <SelectTrigger id="credential-type" className="w-32">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="PASSWORD">密码</SelectItem>
                    <SelectItem value="SSH_KEY">SSH 密钥</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className={type === "SSH_KEY" ? "w-full space-y-2" : "space-y-2"}>
                <Label htmlFor="credential-plaintext">
                  {type === "SSH_KEY" ? "私钥内容（PEM 格式，保留换行）" : "密码"}
                </Label>
                {type === "SSH_KEY" ? (
                  <textarea
                    id="credential-plaintext"
                    rows={5}
                    value={plaintext}
                    placeholder="粘贴完整的 PEM 格式私钥内容（保留首尾行与换行）"
                    autoComplete="off"
                    className="w-full rounded-md border bg-background px-3 py-2 font-mono text-xs outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                    onChange={(event) => setPlaintext(event.target.value)}
                  />
                ) : (
                  <Input
                    id="credential-plaintext"
                    type="password"
                    value={plaintext}
                    className="w-64"
                    autoComplete="new-password"
                    onChange={(event) => setPlaintext(event.target.value)}
                  />
                )}
              </div>
            </div>
            {type === "SSH_KEY" ? (
              <div className="space-y-2">
                <Label htmlFor="credential-public-key">公钥（必填，用于计算指纹）</Label>
                <Input
                  id="credential-public-key"
                  value={publicKey}
                  placeholder="ssh-ed25519 AAAA..."
                  onChange={(event) => setPublicKey(event.target.value)}
                />
              </div>
            ) : null}
          </div>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            关闭
          </Button>
          {canCreate ? (
            <Button
              disabled={
                name.trim() === "" ||
                plaintext.trim() === "" ||
                (type === "SSH_KEY" && publicKey.trim() === "") ||
                createMutation.isPending
              }
              onClick={submitCreate}
            >
              创建凭据
            </Button>
          ) : null}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
