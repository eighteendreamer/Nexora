/**
 * 功能开关 `/system/feature-flags`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.4 与 {@code 04-api-contract.md} §5。
 *
 * <p>本页的重点是**把「配置值」与「最终是否生效」分开显示**：
 * 平台硬关时即使租户配了 `enabled = true`，`effective` 也是 false。
 * 只显示配置值，管理员会反复改配置并怀疑系统有 bug；只显示 effective，
 * 又不知道是谁关的。因此：
 *
 * - 「最终生效」是独立一列，数据源是响应的 `effective`；
 * - 平台硬关时租户开关**禁用并提示**「平台已全局关闭，租户配置不生效」
 *   （后端决策 D41），而不是让他改完才发现没用。
 *
 * <p>说明：后端 `FeatureFlagResponse` 只有
 * `code / enabled / origin / platformEnabled / effective`，没有 `description`，
 * 因此设计稿里的「说明」列无法渲染（平台开关的权威定义在
 * `nexora.features.global` 配置文件里），这里以「来源」列代替。
 */
import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";

import { ConfigOriginBadge } from "../components/ConfigOriginBadge";
import { useFeatureFlagList, useSetFeatureFlag } from "../hooks/use-feature-flags";
import { SYSTEM_PERMISSIONS } from "../permissions";
import type { FeatureFlag } from "../types";

function enabledText(enabled: boolean): string {
  return enabled ? "开" : "关";
}

export function FeatureFlagPage() {
  const { data, isLoading, error, refetch } = useFeatureFlagList();
  const setFeatureFlag = useSetFeatureFlag();

  const flags = data ?? [];
  const apiError = setFeatureFlag.error instanceof ApiError ? setFeatureFlag.error : undefined;

  const columns: DataTableColumn<FeatureFlag>[] = [
    {
      key: "code",
      header: "编码",
      className: "font-mono text-xs",
      cell: (row) => row.code,
    },
    {
      key: "platformEnabled",
      header: "平台值",
      headClassName: "w-24",
      cell: (row) => (
        <Badge variant={row.platformEnabled ? "default" : "secondary"}>
          {enabledText(row.platformEnabled)}
        </Badge>
      ),
    },
    {
      key: "tenantEnabled",
      header: "租户值",
      headClassName: "w-32",
      cell: (row) =>
        row.enabled === null ? (
          <span className="text-xs text-muted-foreground">未配置（继承平台）</span>
        ) : (
          <span className="text-sm">{enabledText(row.enabled)}</span>
        ),
    },
    {
      key: "origin",
      header: "来源",
      headClassName: "w-28",
      cell: (row) => <ConfigOriginBadge origin={row.origin} />,
    },
    {
      key: "effective",
      header: "最终生效",
      headClassName: "w-40",
      cell: (row) => (
        <div className="space-y-0.5">
          <Badge variant={row.effective ? "default" : "destructive"}>
            {row.effective ? "生效" : "不生效"}
          </Badge>
          {row.platformEnabled ? null : (
            <p className="text-xs text-muted-foreground">平台已全局关闭</p>
          )}
        </div>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-64",
      cell: (row) => (
        <Can permission={SYSTEM_PERMISSIONS.CONFIG_MANAGE}>
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Switch
                aria-label={`租户开关 ${row.code}`}
                checked={row.enabled === true}
                disabled={
                  !row.platformEnabled ||
                  (setFeatureFlag.isPending && setFeatureFlag.variables?.code === row.code)
                }
                onCheckedChange={(checked) =>
                  setFeatureFlag.mutate({ code: row.code, payload: { enabled: checked } })
                }
              />
              <span className="text-xs text-muted-foreground">
                {row.enabled === null ? "设置租户覆盖" : "租户覆盖"}
              </span>
            </div>
            {row.platformEnabled ? null : (
              <p className="text-xs text-destructive">平台已全局关闭，租户配置不生效</p>
            )}
          </div>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-lg font-semibold">功能开关</h1>
        <p className="text-sm text-muted-foreground">
          平台硬关时租户配置不生效：这里把「租户配置值」与「最终是否生效」分开显示
        </p>
      </div>

      <DataTable
        columns={columns}
        rows={flags}
        rowKey={(row) => row.code}
        loading={isLoading}
        error={error}
        emptyText="还没有功能开关。"
        onRetry={() => void refetch()}
      />

      {apiError ? (
        <p className="text-sm text-destructive">
          {apiError.message}（{apiError.code}）
        </p>
      ) : null}
    </div>
  );
}
