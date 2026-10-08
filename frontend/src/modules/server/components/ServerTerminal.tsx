/**
 * 在线终端组件（xterm.js 封装）。
 *
 * ## ⚠️⚠️ 安全提示**必须常驻**
 *
 * 这是 M10 里**唯一一个「用户可以直接敲任何命令」的界面**。
 * `07-ui-pages.md` §2.3.5 要求在页面上写明：
 * 「你正在以 `deploy` 用户的身份直接操作 prod-web-01，每一步都会被记录」。
 *
 * **为什么必须写**：让用户意识到**这不是沙箱** ——
 * 这里的命令直接作用在生产机上，而平台的危险命令策略
 * **拦不住有心人**（`01-module-design.md` D4：它拦的是「手滑」与「习惯性粘贴」）。
 *
 * ## ⚠️ 断线时**不清屏**
 *
 * 用户需要看到**断开前的输出**（「为什么断了」的报错就在最后几行）。
 * 清屏会让用户**丢掉唯一的线索**。
 *
 * ## ⚠️ 不自动重连
 *
 * 自动重连会在「服务器真的挂了」时变成**无限重试循环**，
 * 而每次重试都是一次 SSH 认证 —— **可能触发服务器的 `fail2ban`**。
 */
import { useEffect } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";

import { useTerminal } from "../hooks/use-terminal";

export interface ServerTerminalProps {
  /** 服务器标识。 */
  serverId: number;
  /** 服务器名（安全提示里用）。 */
  serverName: string;
  /** SSH 用户（安全提示里用）。 */
  sshUser: string;
  /** 环境（`PROD` 时提示更醒目）。 */
  environment: string;
  /** 是否允许连接（无 `server:terminal` 权限时传 `false`）。 */
  enabled?: boolean;
  /** 禁用原因（显示在按钮的 `title` 上）。 */
  disabledReason?: string;
}

/**
 * 在线终端。
 *
 * @param props 组件属性
 */
export function ServerTerminal({
  serverId,
  serverName,
  sshUser,
  environment,
  enabled = true,
  disabledReason,
}: ServerTerminalProps) {
  const {
    containerRef,
    status,
    serverName: connectedServerName,
    exitCode,
    errorMessage,
    idleWarning,
    connect,
    disconnect,
  } = useTerminal(serverId);

  /** 挂载后自动连接一次（用户点进终端页就是要用它）。 */
  useEffect(() => {
    if (enabled) {
      void connect();
    }
    return () => disconnect();
  }, [enabled, connect, disconnect]);

  return (
    <div className="flex flex-col gap-3">
      {/* ⚠️ 常驻安全提示 —— 见文件头 */}
      <Alert variant={environment === "PROD" ? "destructive" : "default"}>
        <AlertTitle>你正在直接操作一台真实服务器</AlertTitle>
        <AlertDescription>
          以 <code className="font-mono">{sshUser}</code> 用户的身份操作{" "}
          <code className="font-mono">{serverName}</code>
          {/* ⚠️ 这里是**字符串表达式**（不是 JSX 文本），因此 `**` 会原样渲染 ——
              必须改成 JSX 元素才生效 */}
          {environment === "PROD" ? <strong>（生产环境）</strong> : ""}。
          这里的每一步操作都会被记录， 且<strong>危险命令策略只拦得住手滑，拦不住有心人</strong>。
        </AlertDescription>
      </Alert>

      {idleWarning ? (
        <Alert>
          <AlertDescription>
            终端已长时间空闲，服务端将在 5 分钟内主动断开（空闲上限 30 分钟）。
          </AlertDescription>
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="text-sm text-muted-foreground">
          {status === "connecting" ? (
            <>正在连接 {serverName}…</>
          ) : status === "ready" ? (
            <>
              已连接 <span className="font-mono">{connectedServerName ?? serverName}</span>
              {idleWarning ? "（即将因空闲断开）" : ""}
            </>
          ) : status === "error" ? (
            <span className="text-destructive">{errorMessage ?? "连接失败"}</span>
          ) : (
            <>已断开{exitCode === null ? "" : `（退出码 ${exitCode}）`}</>
          )}
        </div>
        <div className="flex gap-2">
          {status === "ready" ? (
            <Button size="sm" variant="outline" onClick={disconnect}>
              断开
            </Button>
          ) : (
            <Button
              size="sm"
              disabled={!enabled}
              title={enabled ? undefined : disabledReason}
              onClick={() => void connect()}
            >
              {status === "idle" ? "连接" : "重新连接"}
            </Button>
          )}
        </div>
      </div>

      <div className="relative rounded-lg border bg-[#0b1120] p-2">
        <div ref={containerRef} className="h-[60vh] w-full" />
        {status !== "ready" ? (
          <div className="pointer-events-none absolute inset-x-2 bottom-2 rounded bg-black/60 px-3 py-1.5 text-xs text-slate-200">
            {status === "connecting"
              ? "正在建立连接…"
              : status === "error"
                ? (errorMessage ?? "连接失败")
                : `连接已断开${exitCode === null ? "" : `（退出码 ${exitCode}）`}，内容已保留`}
          </div>
        ) : null}
      </div>
    </div>
  );
}
