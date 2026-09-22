import { displayPriority } from "../lib/requirement-format";

/**
 * 优先级显示（M04 字典的中文标签，或降级时的原始 code）。
 *
 * **刻意不用徽标**（与状态 / 类型不同）：优先级的取值集合由租户字典决定，
 * 前端无法为「未知的 code」分配一个合理的颜色——给未知值一个默认颜色，
 * 会让「紧急」和「随便一个拼错的 code」看起来同样重要。
 * 用纯文本 + 降级时的等宽字体，是唯一不会误导的呈现。
 *
 * 降级时（`priorityLabel` 为 `null`）用等宽字体显示原始 code：
 * 等宽本身就是一个视觉信号，配合提示条说明「字典服务不可用，未翻译」。
 */
export function RequirementPriorityBadge({
  priority,
  priorityLabel,
}: {
  priority: string | null;
  priorityLabel: string | null;
}) {
  if (priority === null && priorityLabel === null) {
    return <span className="text-sm text-muted-foreground">—</span>;
  }

  const degraded = priorityLabel === null || priorityLabel === "";

  if (degraded) {
    return (
      <span
        className="font-mono text-xs text-muted-foreground"
        title="字典服务不可用，这里显示的是原始编码（未翻译成中文）"
      >
        {displayPriority(priority, priorityLabel)}
      </span>
    );
  }

  return (
    <span className="text-sm" title={priority === null ? undefined : `编码：${priority}`}>
      {displayPriority(priority, priorityLabel)}
    </span>
  );
}
