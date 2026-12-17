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
 * <p>列集合与设计稿一致（编码 / 说明 / 平台值 / 租户值 / 最终生效 / 操作）。
 * 曾经因为响应缺 `description` 而以「来源」列代替「说明」列——说明字段补齐后
 * 恢复设计稿的列，「来源」列随之移除：它的信息（是否继承平台）已经由
 * 「租户值」列的「未配置（继承平台）」与「最终生效」列表达，留着只是重复。
 */
import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { useFeatureFlagList, useSetFeatureFlag } from "../hooks/use-feature-flags";
import { SYSTEM_PERMISSIONS } from "../permissions";
import type { FeatureFlag } from "../types";

function enabledText(enabled: boolean): string {
  return enabled ? "开" : "关";
}

export function FeatureFlagPage() {
  const tenantId = useAuthStore((state) => state.tenantId) ?? 0;
  const isPlatform = tenantId === 0;
  const { data, isLoading, error, refetch } = useFeatureFlagList();
  const setFeatureFlag = useSetFeatureFlag();

  const flags = data ?? [];
  const apiError = setFeatureFlag.error instanceof ApiError ? setFeatureFlag.error : undefined;

  // 切换失败走全局提示，失败原因与错误码都不落在页面上。
  useErrorToast(
    setFeatureFlag.error,
    apiError ? `${apiError.message}（${apiError.code}）` : undefined,
  );

  const columns: DataTableColumn<FeatureFlag>[] = [
    {
      key: "code",
      header: "编码",
      className: "font-mono text-xs",
      cell: (row) => row.code,
    },
    {
      key: "description",
      header: "说明",
      cell: (row) =>
        row.description ? (
          <span className="text-sm">{row.description}</span>
        ) : (
          <span className="text-xs text-muted-foreground">未填写说明</span>
        ),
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
                aria-label={isPlatform ? `平台开关 ${row.code}` : `租户开关 ${row.code}`}
                checked={isPlatform ? row.platformEnabled : (row.enabled ?? row.platformEnabled)}
                disabled={
                  (!isPlatform && !row.platformEnabled) ||
                  (setFeatureFlag.isPending && setFeatureFlag.variables?.code === row.code)
                }
                onCheckedChange={(checked) =>
                  setFeatureFlag.mutate({ code: row.code, payload: { enabled: checked } })
                }
              />
              <span className="text-xs text-muted-foreground">
                {isPlatform
                  ? "平台全局开关"
                  : row.enabled === null
                    ? "继承平台（点击覆盖）"
                    : "租户覆盖"}
              </span>
            </div>
            {!isPlatform && !row.platformEnabled ? (
              <p className="text-xs text-destructive">平台已全局关闭，租户配置不生效</p>
            ) : null}
          </div>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold tracking-tight">功能开关</h1>

      <DataTable
        columns={columns}
        rows={flags}
        rowKey={(row) => row.code}
        loading={isLoading}
        error={error}
        emptyText="还没有功能开关。"
        onRetry={() => void refetch()}
      />
    </div>
  );
}
