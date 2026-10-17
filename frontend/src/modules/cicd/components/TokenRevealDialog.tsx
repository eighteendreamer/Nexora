/**
 * Webhook token 的一次性回显对话框 —— ⚠️⚠️ 本模块的**承重交互**（`07-ui-pages.md` §7.2）。
 *
 * ## 为什么值得单独一个组件
 *
 * 端点 2（建仓）与端点 5（轮换）的响应**全生命周期只出现这一次** `webhookToken`
 * （库里只有哈希）。「关掉就不再显示」不是缺陷 —— **仪式感是设计的一部分**：
 * 它逼着用户当场复制到安全的地方，而不是留一个「稍后再看」的按钮
 * （那会让 token 在界面上长期可见，等于把「只在创建时给一次」的语义作废）。
 *
 * ## ⚠️ 三条硬要求
 *
 * 1. **不做「重新显示 token」的按钮** —— 不存在的东西不要画入口（形状纪律）；
 * 2. **`webhookUrl` 的 host 由前端拼**（`window.location.origin` + 后端回的**相对路径**）
 *    —— 后端**不猜部署域名**（`04` §3.1）；
 * 3. **复制失败要有回落**：`navigator.clipboard` 在非安全上下文 / 权限被拒时不可用 ——
 *    提示用户手工选中复制（而不是静默失败）。
 */
import { Copy } from "lucide-react";
import { useState } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";

export interface TokenRevealDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 明文 token（null = 尚未拿到 —— 对话框显示等待态）。 */
  token: string | null;
  /** 后端返回的**相对**路径（如 `/api/v1/ci/webhooks/gitea/whk_…`）。 */
  webhookPath: string | null;
  /** 提供商（决定「事件头名」的说明文案）。 */
  providerKind: string | null;
}

/** 提供商的 webhook 事件头名（说明文案用）。 */
function eventHeaderOf(providerKind: string | null): string {
  switch (providerKind) {
    case "GITLAB":
      return "X-Gitlab-Event";
    case "GITHUB":
      return "X-GitHub-Event";
    default:
      return "X-Gitea-Event";
  }
}

/**
 * 一次性 token 回显。
 *
 * @param props 见 {@link TokenRevealDialogProps}
 * @returns 对话框
 */
export function TokenRevealDialog({
  open,
  onOpenChange,
  token,
  webhookPath,
  providerKind,
}: TokenRevealDialogProps) {
  const [copyState, setCopyState] = useState<"idle" | "ok" | "failed">("idle");

  const webhookUrl = webhookPath === null ? null : `${window.location.origin}${webhookPath}`;

  async function copy(text: string | null) {
    if (text === null) {
      return;
    }
    try {
      await navigator.clipboard.writeText(text);
      setCopyState("ok");
    } catch {
      // ⚠️ 非安全上下文 / 权限被拒 —— 提示手工复制，不静默失败
      setCopyState("failed");
    }
  }

  function handleOpenChange(next: boolean) {
    if (!next) {
      setCopyState("idle");
    }
    onOpenChange(next);
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-w-xl">
        <DialogHeader>
          <DialogTitle>Webhook 凭据（只显示这一次）</DialogTitle>
          <DialogDescription>
            把它配置到你的 Git 仓库的 Webhook 设置里。关闭本窗口后<strong>不再显示</strong>。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-1">
            <Label>Token</Label>
            <div className="flex items-center gap-2">
              <code className="bg-muted flex-1 truncate rounded-md px-2 py-1.5 font-mono text-xs">
                {token ?? "（未取得）"}
              </code>
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={token === null}
                onClick={() => void copy(token)}
              >
                <Copy className="mr-1 size-3.5" />
                复制
              </Button>
            </div>
          </div>

          <div className="space-y-1">
            <Label>Payload URL</Label>
            <div className="flex items-center gap-2">
              <code className="bg-muted flex-1 truncate rounded-md px-2 py-1.5 font-mono text-xs">
                {webhookUrl ?? "（未取得）"}
              </code>
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={webhookUrl === null}
                onClick={() => void copy(webhookUrl)}
              >
                <Copy className="mr-1 size-3.5" />
                复制
              </Button>
            </div>
            <p className="text-muted-foreground text-xs">
              地址前缀取自当前浏览器地址 —— 请确认它与外部能访问到的域名一致。
            </p>
          </div>

          {copyState === "failed" ? (
            <Alert>
              <AlertDescription>
                复制失败（浏览器不允许写入剪贴板）—— 请手工选中上面的文本复制。
              </AlertDescription>
            </Alert>
          ) : null}
          {copyState === "ok" ? <p className="text-xs text-emerald-600">已复制到剪贴板。</p> : null}

          <Alert>
            <AlertTitle>配置指引</AlertTitle>
            <AlertDescription className="space-y-1 text-xs">
              <p>
                到该仓库的「Webhooks」设置里：Payload URL 填上面的地址；Content type 选
                application/json。
              </p>
              <p>
                事件头名是 <code className="font-mono">{eventHeaderOf(providerKind)}</code>
                —— 勾选的事件要与流水线的 Webhook 触发配置一致（push / tag / pull_request）。
              </p>
            </AlertDescription>
          </Alert>

          <Alert variant="destructive">
            <AlertTitle>⚠️ 关闭后不再显示</AlertTitle>
            <AlertDescription className="text-xs">
              现在复制并保存到安全的地方。丢失只能<strong>轮换</strong>（旧 token 会立即失效）。
            </AlertDescription>
          </Alert>
        </div>

        <DialogFooter>
          <Button onClick={() => handleOpenChange(false)}>我已保存</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
