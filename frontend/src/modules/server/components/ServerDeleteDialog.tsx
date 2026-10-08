/**
 * 服务器删除确认对话框。
 *
 * ## ⚠️⚠️ `PROD` 环境要求**输入服务器名**才能确认
 *
 * 这是 M10 与 M09 的一处**刻意差异**（`07-ui-pages.md` §4.2）：
 * M09 的删除是「归档一条用例」（可恢复语义、有终态保护），
 * 而 M10 的 `PROD` 删除是「**从平台移除一台生产机**」——
 * 删掉之后平台上再也看不到它，而它**还在生产环境里跑着**。
 *
 * 因此确认强度与「GitHub 删仓库」同形：**输入名字**，而不是点一下「确认」。
 * 点一下的确认在肌肉记忆下等于没有确认。
 *
 * ## ⚠️ 非 `PROD` 不要求输入名字
 *
 * 那会变成「所有删除都很麻烦」，而用户会开始**无脑复制粘贴名字** ——
 * 于是 `PROD` 的那一层也就失效了。
 * **只在最危险的那一档加摩擦**，摩擦才有意义。
 *
 * ## ⚠️ 后端**不依赖**这个对话框
 *
 * `PROD` 的二次确认在服务端由 `CommandSupport.requireConfirmed` 强制
 * （`ServerCommandService.delete`）。前端这层只是**体验** ——
 * 绕过它直接调接口同样会被 428 拒。
 */
import { useEffect, useState } from "react";

import { Alert, AlertDescription } from "@/components/ui/alert";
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
import { ApiError } from "@/lib/api-client";

import { useDeleteServer } from "../hooks/use-server-mutations";
import { conflictSnapshot } from "../lib/server-format";
import type { ServerDetail } from "../types";

export interface ServerDeleteDialogProps {
  /** 是否打开。 */
  open: boolean;
  /** 打开状态变更回调。 */
  onOpenChange: (open: boolean) => void;
  /** 要删除的服务器。 */
  server: ServerDetail;
  /** 删除成功回调。 */
  onDeleted?: () => void;
}

/**
 * 删除确认对话框。
 *
 * @param props 组件属性
 */
export function ServerDeleteDialog({
  open,
  onOpenChange,
  server,
  onDeleted,
}: ServerDeleteDialogProps) {
  const isProd = server.environment === "PROD";
  const [typed, setTyped] = useState("");
  const mutation = useDeleteServer();

  /** 每次打开时清空输入。 */
  useEffect(() => {
    if (open) {
      setTyped("");
      mutation.reset();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const confirmed = !isProd || typed.trim() === server.name;
  const conflict = conflictSnapshot(mutation.error);

  /**
   * 提交删除。
   */
  const submit = () => {
    mutation.mutate(
      { serverId: server.id, version: server.version, confirmed: true },
      {
        onSuccess: () => {
          onOpenChange(false);
          onDeleted?.();
        },
      },
    );
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>删除服务器「{server.name}」</DialogTitle>
          <DialogDescription>
            这是<strong>软删除</strong>：平台不再显示它，但数据库里的记录仍在（可审计）。 ⚠️ 它
            <strong>不会</strong>停止服务器上的任何进程 —— 机器还在那里跑着。
          </DialogDescription>
        </DialogHeader>

        {isProd ? (
          <Alert variant="destructive">
            <AlertDescription>
              这是<strong>生产环境</strong>的服务器。请输入它的名字{" "}
              <code className="font-mono">{server.name}</code> 以确认。
            </AlertDescription>
          </Alert>
        ) : null}

        {isProd ? (
          <div className="space-y-2">
            <Label htmlFor="delete-confirm-name">服务器名称</Label>
            <Input
              id="delete-confirm-name"
              value={typed}
              autoComplete="off"
              onChange={(event) => setTyped(event.target.value)}
            />
          </div>
        ) : null}

        {mutation.error ? (
          <Alert variant="destructive">
            <AlertDescription>
              {conflict
                ? `服务器已被他人修改（当前版本 ${conflict.version}），请刷新后重试。`
                : mutation.error instanceof ApiError
                  ? mutation.error.message
                  : "删除失败"}
            </AlertDescription>
          </Alert>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            variant="destructive"
            disabled={!confirmed || mutation.isPending}
            onClick={submit}
          >
            删除
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
