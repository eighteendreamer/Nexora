import { Eraser, Search } from "lucide-react";

import { TimeRangePicker } from "@/components/time-range/time-range-picker";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { TIME_RANGE_PRESETS, validateTimeRange, type TimeRangePreset } from "../lib/audit-query";
import {
  ACTOR_TYPES,
  ACTOR_TYPE_LABELS,
  AUDIT_RESULTS,
  AUDIT_RESULT_LABELS,
  type AuditFilters,
  type AuditTimeRange,
} from "../types";

/** 下拉里的「全部」哨兵值。空字符串会被 `api-client` 丢弃，因此不能用空串。 */
const ALL = "ALL";

/**
 * 筛选栏变体。
 *
 * 三种变体不是「少放几个控件」，而是**与后端契约对齐**：
 *
 * | 变体 | 对应接口 | 后端接受的维度 |
 * |---|---|---|
 * | `full` | `GET /logs` | 全部维度 |
 * | `time-only` | `GET /login-logs` `/high-risk-logs` `/denied-logs` | **只有时间范围**（其余条件服务端固定） |
 * | `platform` | `GET /platform/logs` | 时间范围 + `action` + `result` |
 *
 * 把后端不接受的控件放出来，用户点了却没有任何效果——那比少一个控件更糟。
 */
export type AuditFilterVariant = "full" | "time-only" | "platform";

export interface AuditFilterBarProps {
  preset: TimeRangePreset;
  range: AuditTimeRange;
  onRangeChange: (next: { preset: TimeRangePreset; range: AuditTimeRange }) => void;
  /** 草稿条件（点「查询」才生效）。`time-only` 变体不需要。 */
  filters?: AuditFilters;
  onFiltersChange?: (next: AuditFilters) => void;
  /** 时间窗口上限（天）。 */
  maxDays: number;
  variant?: AuditFilterVariant;
  /**
   * 当前用户标识。提供后在 `full` 变体下显示「只看我的操作」快捷入口（决策 D96）：
   * 「看自己的操作记录」是用户主动选择的视图，因此做成查询参数而不是数据范围。
   */
  currentOperatorId?: string;
  onQuery: () => void;
  onReset: () => void;
}

export function AuditFilterBar({
  preset,
  range,
  onRangeChange,
  filters = {},
  onFiltersChange,
  maxDays,
  variant = "full",
  currentOperatorId,
  onQuery,
  onReset,
}: AuditFilterBarProps) {
  const patch = (next: Partial<AuditFilters>) => onFiltersChange?.({ ...filters, ...next });
  // 时间范围非法时**禁用查询按钮**，而不是让用户点下去收一个错误码（决策 D86）
  const rangeInvalid = validateTimeRange(range, maxDays) !== null;

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <TimeRangePicker
        preset={preset}
        range={range}
        presets={TIME_RANGE_PRESETS}
        maxDays={maxDays}
        label="时间范围（必选）"
        // ⚠️ id 保持 `audit-range-preset` 不变（既有 e2e / 手测引用它）
        id="audit-range-preset"
        // ⚠️ 共享组件的键是 `string`（它对「键的取值集合」一无所知——那是各模块的事）；
        //    audit 的键是**自己的联合类型**。这里的收窄是**安全的**：
        //    下拉选项只来自 `TIME_RANGE_PRESETS`，传回来的值只可能是那几个键。
        onChange={(next) =>
          onRangeChange({ preset: next.preset as TimeRangePreset, range: next.range })
        }
      />

      {variant === "full" ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-operator">
              操作人
            </Label>
            <Input
              id="audit-filter-operator"
              placeholder="用户标识或登录名"
              value={filters.operatorId ?? ""}
              onChange={(event) => patch({ operatorId: event.target.value })}
            />
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-action">
              动作
            </Label>
            <Input
              id="audit-filter-action"
              className="font-mono text-xs"
              placeholder="iam.auth.login"
              value={filters.action ?? filters.actionPrefix ?? ""}
              onChange={(event) => patch({ action: event.target.value, actionPrefix: undefined })}
            />
            <p className="text-xs text-muted-foreground">
              精确匹配；以 <span className="font-mono">.</span> 结尾按前缀匹配（如{" "}
              <span className="font-mono">iam.auth.</span>）
            </p>
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-result">
              结果
            </Label>
            <Select
              value={filters.result ?? ALL}
              onValueChange={(value) =>
                patch({ result: value === ALL ? undefined : (value as AuditFilters["result"]) })
              }
            >
              <SelectTrigger id="audit-filter-result" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>全部</SelectItem>
                {AUDIT_RESULTS.map((result) => (
                  <SelectItem key={result} value={result}>
                    {AUDIT_RESULT_LABELS[result]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-actor">
              主体
            </Label>
            <Select
              value={filters.actorType ?? ALL}
              onValueChange={(value) =>
                patch({
                  actorType: value === ALL ? undefined : (value as AuditFilters["actorType"]),
                })
              }
            >
              <SelectTrigger id="audit-filter-actor" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>全部</SelectItem>
                {ACTOR_TYPES.map((actorType) => (
                  <SelectItem key={actorType} value={actorType}>
                    {ACTOR_TYPE_LABELS[actorType]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-resource-type">
              资源类型
            </Label>
            <Input
              id="audit-filter-resource-type"
              placeholder="如 iam"
              value={filters.resourceType ?? ""}
              onChange={(event) => patch({ resourceType: event.target.value })}
            />
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-resource-id">
              资源标识
            </Label>
            <Input
              id="audit-filter-resource-id"
              placeholder="如 88"
              value={filters.resourceId ?? ""}
              onChange={(event) => patch({ resourceId: event.target.value })}
            />
          </div>

          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-trace">
              TraceId
            </Label>
            <Input
              id="audit-filter-trace"
              className="font-mono text-xs"
              placeholder="排障时用"
              value={filters.traceId ?? ""}
              onChange={(event) => patch({ traceId: event.target.value })}
            />
          </div>

          <div className="flex items-end gap-4 pb-1">
            <span className="flex items-center gap-2">
              <input
                id="audit-filter-high-risk"
                type="checkbox"
                className="size-4 rounded border-input"
                checked={filters.highRisk === true}
                onChange={(event) => patch({ highRisk: event.target.checked ? true : undefined })}
              />
              <Label className="text-xs text-muted-foreground" htmlFor="audit-filter-high-risk">
                只看高危
              </Label>
            </span>
            {currentOperatorId ? (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => patch({ operatorId: currentOperatorId })}
              >
                只看我的操作
              </Button>
            ) : null}
          </div>
        </div>
      ) : null}

      {variant === "platform" ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-platform-action">
              动作
            </Label>
            <Input
              id="audit-platform-action"
              className="font-mono text-xs"
              placeholder="精确匹配，如 audit.platform.query"
              value={filters.action ?? ""}
              onChange={(event) => patch({ action: event.target.value })}
            />
          </div>
          <div className="space-y-1">
            <Label className="text-xs text-muted-foreground" htmlFor="audit-platform-result">
              结果
            </Label>
            <Select
              value={filters.result ?? ALL}
              onValueChange={(value) =>
                patch({ result: value === ALL ? undefined : (value as AuditFilters["result"]) })
              }
            >
              <SelectTrigger id="audit-platform-result" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>全部</SelectItem>
                {AUDIT_RESULTS.map((result) => (
                  <SelectItem key={result} value={result}>
                    {AUDIT_RESULT_LABELS[result]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <p className="text-xs text-muted-foreground sm:col-span-2 sm:self-end">
            平台级接口只接受时间范围、动作与结果三个维度；其余条件不在该接口上。
          </p>
        </div>
      ) : null}

      <div className="flex items-center gap-2">
        <Button
          type="button"
          size="sm"
          disabled={rangeInvalid}
          title={rangeInvalid ? "时间范围不合法，请先修正后再查询" : undefined}
          onClick={onQuery}
        >
          <Search />
          查询
        </Button>
        <Button type="button" variant="ghost" size="sm" onClick={onReset}>
          <Eraser />
          重置
        </Button>
      </div>
    </div>
  );
}
