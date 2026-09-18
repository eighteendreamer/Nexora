import { CalendarClock } from "lucide-react";

import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import {
  TIME_RANGE_PRESETS,
  fromLocalInputValue,
  rangeSpanDays,
  toLocalInputValue,
  validateTimeRange,
  type TimeRangePreset,
} from "../lib/audit-query";
import type { AuditTimeRange } from "../types";

/**
 * 时间范围选择（带窗口上限提示，决策 D86）。
 *
 * **时间范围是必填的**：后端强制要求 `from` / `to`，缺任一端返回
 * `AUDIT_QUERY_TIME_RANGE_REQUIRED`。这是分区表纪律——不带范围的查询会扫全部分区，
 * 随着分区数增长必然打满 IO。
 *
 * 前端在**提交前**就拦住超限：让用户填完一堆条件后才收到 400 是糟糕的体验，
 * 且会让人误以为系统坏了。提示里给出**当前跨度**与**上限**，用户才知道要缩到多小。
 * 后端仍会兜底——两层都要有。
 */
export function AuditTimeRangePicker({
  preset,
  range,
  maxDays,
  onChange,
  disabled = false,
}: {
  preset: TimeRangePreset;
  range: AuditTimeRange;
  /** 窗口上限（天）：列表 90 天、统计 31 天。 */
  maxDays: number;
  onChange: (next: { preset: TimeRangePreset; range: AuditTimeRange }) => void;
  disabled?: boolean;
}) {
  const error = validateTimeRange(range, maxDays);
  const span = rangeSpanDays(range);

  return (
    <div className="space-y-1">
      <Label className="text-xs text-muted-foreground" htmlFor="audit-range-preset">
        时间范围（必选）
      </Label>
      <div className="flex flex-wrap items-center gap-2">
        <Select
          value={preset}
          disabled={disabled}
          onValueChange={(value) => {
            const next = value as TimeRangePreset;
            if (next === "custom") {
              // 切到自定义时保留当前起止时间作为起点，避免输入框突然清空
              onChange({ preset: next, range });
              return;
            }
            const presetItem = TIME_RANGE_PRESETS.find((item) => item.value === next);
            const hours = presetItem?.hours ?? 24 * 7;
            const now = new Date();
            onChange({
              preset: next,
              range: {
                from: new Date(now.getTime() - hours * 60 * 60 * 1000).toISOString(),
                to: now.toISOString(),
              },
            });
          }}
        >
          <SelectTrigger id="audit-range-preset" className="w-40">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {TIME_RANGE_PRESETS.map((item) => (
              <SelectItem key={item.value} value={item.value}>
                {item.label}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        {preset === "custom" ? (
          <span className="flex items-center gap-2">
            <Input
              type="datetime-local"
              aria-label="起始时间"
              className="w-52"
              disabled={disabled}
              value={toLocalInputValue(range.from)}
              onChange={(event) =>
                onChange({
                  preset,
                  range: { ...range, from: fromLocalInputValue(event.target.value) },
                })
              }
            />
            <span className="text-xs text-muted-foreground">至</span>
            <Input
              type="datetime-local"
              aria-label="结束时间"
              className="w-52"
              disabled={disabled}
              value={toLocalInputValue(range.to)}
              onChange={(event) =>
                onChange({
                  preset,
                  range: { ...range, to: fromLocalInputValue(event.target.value) },
                })
              }
            />
          </span>
        ) : (
          <span className="flex items-center gap-1 text-xs text-muted-foreground">
            <CalendarClock className="size-3.5" />
            {toLocalInputValue(range.from).replace("T", " ")} ~{" "}
            {toLocalInputValue(range.to).replace("T", " ")}
          </span>
        )}
      </div>

      {error ? (
        <p className="text-xs text-destructive">{error}</p>
      ) : (
        <p className="text-xs text-muted-foreground">
          当前跨度约 {span < 1 ? "1 天以内" : `${Math.ceil(span)} 天`}，上限 {maxDays} 天
        </p>
      )}
    </div>
  );
}
