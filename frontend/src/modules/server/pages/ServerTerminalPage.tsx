/**
 * 在线终端页（`/servers/:serverId/terminal`）。
 *
 * ## ⚠️ 本页不做任何权限判断的**重复实现**
 *
 * 守卫在路由层（`routes.tsx` 的 `RequirePermission`），
 * 而**真正的拦截在后端**（WebSocket 握手时的票据校验 + 票据签发端点的权限点）。
 *
 * ## ⚠️ Redis 不可用时终端按钮置灰
 *
 * `07-ui-pages.md` §3.2：票据存在 Redis 里，Redis 挂掉时
 * 「终端与命令不可用，其余正常」。
 * 这里表现为**签发票据失败**（401/500），组件会显示错误并提供「重新连接」。
 */
import { Link, useParams } from "react-router-dom";

import { DataState } from "@/components/data-state";
import { Button } from "@/components/ui/button";

import { ServerTerminal } from "../components/ServerTerminal";
import { useServerDetail } from "../hooks/use-servers";
import { SERVER_PATHS } from "../lib/server-paths";

/**
 * 在线终端页。
 */
export function ServerTerminalPage() {
  const params = useParams();
  const serverId = Number(params.serverId);
  const { data, isPending, isError, error, refetch } = useServerDetail(serverId);

  if (isPending || isError || !data) {
    return (
      <div className="p-6">
        <DataState
          loading={isPending}
          error={isError ? error : null}
          empty={false}
          emptyText=""
          onRetry={() => void refetch()}
        >
          <span />
        </DataState>
      </div>
    );
  }

  const hasCredential = data.credentialId !== null;

  return (
    <div className="flex flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold">在线终端 · {data.name}</h1>
          <p className="text-sm text-muted-foreground">
            单条会话一个 shell，空闲 30 分钟由服务端主动断开
          </p>
        </div>
        <Button variant="outline" asChild>
          <Link to={SERVER_PATHS.detail(serverId)}>返回详情</Link>
        </Button>
      </header>

      <ServerTerminal
        serverId={serverId}
        serverName={data.name}
        sshUser={data.sshUser}
        environment={data.environment}
        enabled={hasCredential}
        disabledReason={
          hasCredential
            ? undefined
            : "该服务器尚未配置凭据，无法连接。请先在详情页绑定一个凭据。"
        }
      />
    </div>
  );
}
