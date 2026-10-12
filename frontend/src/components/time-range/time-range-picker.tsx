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
  CUSTOM_PRESET_VALUE,
  fromLocalInputValue,
  rangeSpanDays,
  toLocalInputValue,
  validateTimeRange,
  type TimeRange,
  type TimeRangePreset,
} from "./time-range";

/**
 * 时间范围选择（**查询窗口型**）—— 「形状的家」（`ROADMAP` TD-14）。
 *
 * ## ⚠️⚠️ 为什么它是共享组件（上提的历史）
 * 它最早是 `Nexora_Audit` 的 `AuditTimeRangePicker`（M05）；M13（日志）需要同形的一份 →
 * 按纪律**上提**而非写第二份（详情见 `time-range.ts` 的文件头注释）。
 * ⚠️ 而 M12（监控）的「展示档位型」**刻意不合并**：形状相同 ≠ 概念相同
 * （它的档位连着 `maxPoints` 与聚合粒度）。
 *
 * ## ⚠️ 各模块**自己**传入预设集与文案
 * - `presets`：该模块的档位表（**必填** —— 见 `time-range.ts` 的「共享形状不共享取值」）；
 * - `label`：audit 用「时间范围（必选）」，日志用「时间范围」——由调用方给；
 * - `id`：SelectTrigger 的 dom id（默认 `time-range-preset`；audit 传 `audit-range-preset`
 *   以保持既有 id 不变）。
 *
 * ## ⚠️ 时间范围在两端都是<u>必填</u>的
 * audit：后端强制要求 `from` / `to`，缺任一端返回 `AUDIT_QUERY_TIME_RANGE_REQUIRED`；
 * 日志（M13）：同样是必填（契约 §3.1）。**前端在提交前就拦住超限**——
 * 让用户填完一堆条件后才收到 400 是糟糕的体验，且会让人误以为系统坏了。
 * 提示里给出**当前跨度**与**上限**，用户才知道要缩到多小。后端仍会兜底——两层都要有。
 */
export function TimeRangePicker({
  preset,
  range,
  presets,
  maxDays,
  label = "时间范围",
  id = "time-range-preset",
  disabled = false,
  onChange,
}: {
  preset: string;
  range: TimeRange;
  /** 该模块的预设集（**必填**，见文件头注释）。 */
  presets: TimeRangePreset[];
  /** 窗口上限（天）—— audit 列表 90 / 统计 31；日志按服务端配置。 */
  maxDays: number;
  label?: string;
  id?: string;
  disabled?: boolean;
  onChange: (next: { preset: string; range: TimeRange }) => void;
}) {
  const error = validateTimeRange(range, maxDays);
  const span = rangeSpanDays(range);

  return (
    <div className="space-y-1">
      <Label className="text-xs text-muted-foreground" htmlFor={id}>
        {label}
      </Label>
      <div className="flex flex-wrap items-center gap-2">
        <Select
          value={preset}
          disabled={disabled}
          onValueChange={(value) => {
            const next = value as string;
            if (next === CUSTOM_PRESET_VALUE) {
              // 切到自定义时保留当前起止时间作为起点，避免输入框突然清空
              onChange({ preset: next, range });
              return;
            }
            const presetItem = presets.find((item) => item.value === next);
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
          <SelectTrigger id={id} className="w-40">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {presets.map((item) => (
              <SelectItem key={item.value} value={item.value}>
                {item.label}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        {preset === CUSTOM_PRESET_VALUE ? (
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
