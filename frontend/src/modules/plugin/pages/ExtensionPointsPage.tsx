/**
 * 扩展点目录（`/plugins/extension-points`）—— `07` §四。
 *
 * ## ⚠️ 扩展点**不能**通过界面新增
 * 加一个扩展点 = 有模块**声明**了它 = 改代码 + 改文档（`02` §一）。
 * 一个「可以在界面上新增扩展点」的按钮，会让人以为「加扩展点不用改代码」——
 * 而那是不可能的：没有实现者的扩展点是一个空壳。
 */
import { Plug } from "lucide-react";

import { DataTable } from "@/components/data-table";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { useExtensionPoints } from "../hooks/use-plugin";
import { describeExtensionPointUsage } from "../lib/plugin-display";
import { describePluginError } from "../lib/plugin-error-messages";
import type { ExtensionPoint } from "../types";

export function ExtensionPointsPage() {
  const points = useExtensionPoints();

  return (
    <div className="space-y-6">
      <header className="space-y-1">
        <h1 className="text-xl font-semibold tracking-tight">扩展点</h1>
        <p className="text-sm text-muted-foreground">
          平台支持的 {points.data?.length ?? 7} 个扩展点（来自实施文档 §33 的 9 类 Provider， 其中
          SMS / Email 并入通知渠道）。
        </p>
      </header>

      <Alert>
        <Plug className="h-4 w-4" />
        <AlertDescription>
          扩展点是代码里的契约，不能通过界面新增 ——
          新增一个扩展点意味着有模块声明了它（需要改代码与文档）。
        </AlertDescription>
      </Alert>

      {points.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describePluginError(points.error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        rows={points.data ?? []}
        rowKey={(row) => row.code}
        loading={points.isLoading}
        error={points.error}
        emptyText="没有扩展点（迁移脚本可能没跑）。"
        columns={[
          {
            key: "name",
            header: "扩展点",
            cell: (row: ExtensionPoint) => (
              <div>
                <div className="font-medium">{row.name}</div>
                <div className="font-mono text-xs text-muted-foreground">{row.code}</div>
              </div>
            ),
          },
          {
            key: "description",
            header: "说明",
            cell: (row: ExtensionPoint) => (
              <span className="text-sm text-muted-foreground">{row.description}</span>
            ),
          },
          {
            key: "usage",
            header: "登记情况",
            // ⚠️ 0 个时不是「暂无数据」——那句话在这里没有信息量
            cell: (row: ExtensionPoint) => (
              <span className="text-sm">
                {describeExtensionPointUsage(row.pluginCount, row.enabledCount)}
              </span>
            ),
          },
          {
            key: "builtin",
            header: "来源",
            cell: (row: ExtensionPoint) =>
              row.builtin ? <Badge variant="secondary">内置</Badge> : <Badge>自定义</Badge>,
          },
        ]}
      />
    </div>
  );
}
