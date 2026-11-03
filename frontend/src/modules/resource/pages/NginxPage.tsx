/**
 * Nginx 页（`/resources/nginx`）。
 *
 * ## ⚠️⚠️ 必须先选服务器
 *
 * Nginx 站点是**某台机器上**的配置（`07-ui-pages` §2.3）。
 *
 * ## ⚠️⚠️ `server_name` 为 `_` 时显示「（默认站点）」
 *
 * `_` 是 Nginx 的 **catch-all 惯用写法**（「任何没匹配上的 Host 都给我」）。
 * 直接显示 `_` 会让用户困惑 —— 它不是域名，是一个占位符。
 *
 * ## ⚠️⚠️ 没有「编辑配置」按钮
 *
 * 改 Nginx 配置**绕过命令审计**（`00-scope` §五 的同一判据）：
 * 审计只记「在宿主机上执行了某条命令」，而配置内容改了什么**没有记录**。
 * → 要改请在**终端**里改。
 *
 * ## ⚠️ 自然键是 `siteKey`（sha256），**不可读**
 *
 * 因此界面用 `serverNames` 展示，`siteKey` 只作为 React 的 key 与排障线索。
 */
import { useState } from "react";

import { DataState } from "@/components/data-state";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { ResourceServerSelect, ServerRequiredHint } from "../components/ResourceServerSelect";
import { useServerResources } from "../hooks/use-resources";
import { shortId } from "../lib/resource-format";
import type { DiscoveredNginxSite } from "../types";

/**
 * 渲染 `server_name` 列表。
 *
 * ⚠️ `_` 是 catch-all 占位符，不是域名。
 *
 * @param names server_name 列表
 * @returns 展示串
 */
function formatServerNames(names: string[]): string {
  if (names.length === 0) {
    return "（未配置 server_name）";
  }
  return names.map((name) => (name === "_" ? "（默认站点）" : name)).join("，");
}

/**
 * Nginx 页。
 */
export function NginxPage() {
  const [serverId, setServerId] = useState<number | null>(null);
  const { data, isPending, isError, error, refetch } = useServerResources(serverId ?? 0);
  const sites: DiscoveredNginxSite[] = data?.nginxSites ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">Nginx</h1>
          <p className="text-sm text-muted-foreground">
            这台服务器上的站点配置（来自 <code className="font-mono">nginx -T</code> 的解析结果）。
            ⚠️ <strong>只读</strong> —— 要改配置请在终端里改（改配置会绕过命令审计）。
          </p>
        </div>
        <ResourceServerSelect value={serverId} onChange={setServerId} />
      </header>

      {serverId === null ? (
        <ServerRequiredHint />
      ) : (
        <DataState
          loading={isPending}
          error={isError ? error : undefined}
          empty={sites.length === 0}
          emptyText="这台服务器上没有解析到 Nginx 站点 —— 可能是没装 Nginx，或发现时 nginx -T 失败了（去「Docker」页看逐条命令结果）。"
          onRetry={() => void refetch()}
        >
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>server_name</TableHead>
                <TableHead>监听</TableHead>
                <TableHead>根目录 / 上游</TableHead>
                <TableHead>配置文件</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {sites.map((site) => (
                <TableRow key={site.siteKey}>
                  <TableCell className="font-medium">
                    {formatServerNames(site.serverNames)}
                  </TableCell>
                  <TableCell className="font-mono text-xs">
                    {site.listenPorts.join("，") || "—"}
                  </TableCell>
                  <TableCell className="font-mono text-xs">
                    {site.proxyPasses.length > 0
                      ? site.proxyPasses.join("，")
                      : (site.rootPath ?? "—")}
                  </TableCell>
                  <TableCell className="font-mono text-xs" title={site.siteKey}>
                    {site.configFile ?? `（未识别，键 ${shortId(site.siteKey)}）`}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </DataState>
      )}
    </div>
  );
}
