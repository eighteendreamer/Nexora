import { Check, CircleAlert } from "lucide-react";

import { cn } from "@/lib/utils";

import { ARCHIVE_STATE_FLOW, ARCHIVE_STATUS_LABELS, type ArchiveBatchStatus } from "../types";

/**
 * 归档批次状态机可视化（决策 D93）。
 *
 * 状态机有 6 个状态（`PENDING → EXPORTED → VERIFIED → DETACHED → PURGED`，
 * 任一步可落到 `FAILED`），只用文字徽标表达不了「进度到哪了、还差几步」。
 * 时间轴让「已完成的打勾、当前的高亮、未到的变灰」一眼可见。
 *
 * `FAILED` 是终态，单独表达而不是画在流程里——它不是流程的一步，
 * 而是流程的终止，混进时间轴会让人误以为还能继续推进。
 */
export function ArchiveBatchTimeline({ status }: { status: ArchiveBatchStatus }) {
  if (status === "FAILED") {
    return (
      <span className="flex items-center gap-1 text-xs text-muted-foreground">
        <CircleAlert className="size-3.5" />
        批次失败（流程已终止，需重新创建批次）
      </span>
    );
  }

  const currentIndex = ARCHIVE_STATE_FLOW.indexOf(status);

  return (
    <ol className="flex flex-wrap items-center gap-x-1 gap-y-0.5 text-xs">
      {ARCHIVE_STATE_FLOW.map((step, index) => {
        const done = index < currentIndex;
        const current = index === currentIndex;
        return (
          <li key={step} className="flex items-center gap-1">
            {index > 0 ? <span className="h-px w-3 bg-border" aria-hidden /> : null}
            <span
              className={cn(
                "flex items-center gap-1 whitespace-nowrap",
                current
                  ? "font-medium text-foreground"
                  : done
                    ? "text-muted-foreground"
                    : "text-muted-foreground/50",
              )}
              aria-current={current ? "step" : undefined}
            >
              {done ? <Check className="size-3" /> : null}
              {ARCHIVE_STATUS_LABELS[step]}
            </span>
          </li>
        );
      })}
    </ol>
  );
}
