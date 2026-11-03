/**
 * 模块管理 `/system/modules`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.2。模块启停是平台级运维动作：
 *
 * - 停用走 `requireReason` 确认框，并在确认文案里写明**影响**——
 *   停用后该模块的所有写操作会被拒绝（`MODULE_DISABLED`），影响所有租户；
 * - 核心模块（`core`）的停用按钮**禁用并提示原因**，而不是让管理员点了才被拒
 *   （`SYS_MODULE_CORE_IMMUTABLE`）；
 * - 启用是恢复性操作，不加二次确认：最坏结果是某个模块又可以访问了。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

import { useDisableModule, useEnableModule, useSystemModuleList } from "../hooks/use-modules";
import { SYSTEM_PERMISSIONS } from "../permissions";
import type { SystemModule } from "../types";

export function ModulePage() {
  const { data, isLoading, error, refetch } = useSystemModuleList();
  const enableModule = useEnableModule();
  const disableModule = useDisableModule();
  const [disabling, setDisabling] = useState<SystemModule | null>(null);

  const modules = data ?? [];

  const columns: DataTableColumn<SystemModule>[] = [
    {
      key: "moduleName",
      header: "模块名",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span className="font-mono text-xs">{row.moduleName}</span>
          {row.coreModule ? <Badge variant="secondary">核心</Badge> : null}
          {row.builtIn ? <Badge variant="outline">内置</Badge> : null}
        </span>
      ),
    },
    {
      key: "artifact",
      header: "对外名称",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => row.artifact,
    },
    { key: "displayName", header: "显示名", cell: (row) => row.displayName },
    {
      key: "enabled",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => (
        <Badge variant={row.enabled ? "default" : "secondary"}>
          {row.enabled ? "已启用" : "已停用"}
        </Badge>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-32 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={SYSTEM_PERMISSIONS.MODULE_MANAGE}>
          {row.enabled ? (
            <Button
              variant="outline"
              size="sm"
              disabled={
                row.coreModule ||
                (disableModule.isPending && disableModule.variables?.moduleName === row.moduleName)
              }
              title={
                row.coreModule
                  ? "核心模块不可停用：它是所有模块的基础，停掉等于整个系统不可用（SYS_MODULE_CORE_IMMUTABLE）"
                  : undefined
              }
              onClick={() => setDisabling(row)}
            >
              停用
            </Button>
          ) : (
            <Button
              variant="outline"
              size="sm"
              disabled={enableModule.isPending && enableModule.variables === row.moduleName}
              onClick={() => enableModule.mutate(row.moduleName)}
            >
              启用
            </Button>
          )}
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">模块管理</h1>
        <p className="text-sm text-muted-foreground">
          停用模块会让它的所有写操作被拒绝（MODULE_DISABLED），影响所有租户
        </p>
      </div>

      <DataTable
        columns={columns}
        rows={modules}
        rowKey={(row) => row.moduleName}
        loading={isLoading}
        error={error}
        emptyText="模块列表为空，请检查应用启动是否正常。"
        onRetry={() => void refetch()}
      />

      <ConfirmDialog
        open={disabling !== null}
        onOpenChange={(open) => {
          if (!open) {
            disableModule.reset();
            setDisabling(null);
          }
        }}
        title="停用模块"
        description={`停用「${disabling?.displayName ?? ""}」（${disabling?.moduleName ?? ""}）后，该模块的所有写操作将被拒绝（MODULE_DISABLED），且影响所有租户。`}
        destructive
        requireReason
        reasonLabel="停用原因"
        confirmText="确认停用"
        submitting={disableModule.isPending}
        error={disableModule.error}
        onConfirm={(reason) => {
          if (disabling) {
            disableModule.mutate(
              { moduleName: disabling.moduleName, payload: { reason, confirmed: true } },
              { onSuccess: () => setDisabling(null) },
            );
          }
        }}
      />
    </div>
  );
}
