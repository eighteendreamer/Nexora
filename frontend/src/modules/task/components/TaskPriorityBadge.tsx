import { Badge } from "@/components/ui/badge";

/**
 * 优先级徽标（取值来自 M04 的 `PRIORITY` 字典）。
 *
 * ## 为什么它不能自己决定文案
 *
 * 优先级的合法值由**租户的字典**决定（`types.ts` 的 `TASK_PRIORITY_DICTIONARY`），
 * 前端**不能**硬编码「低 / 中 / 高」——那会在租户改了字典后显示错误的中文。
 * 因此翻译结果由调用方传入（`label` 来自 `useTaskPriorities().labelOf`）。
 *
 * ## 为什么 `label` 是可选的
 *
 * 字典不可用（M04 挂了、或 `PRIORITY` 字典类型缺失）时，`labelOf` 会返回原始 code。
 * 本组件据此区分两种显示：
 *
 * | 情况 | 显示 | `title` |
 * |---|---|---|
 * | 拿到字典 | 字典项的 `label` | 「优先级：高（取值来自租户的 PRIORITY 字典）」 |
 * | 拿不到字典 | **原始 code（等宽字体）** | 「字典服务不可用，显示的是原始编码」 |
 *
 * **不显示成空白或「未知」**：原始 code 是诚实的，而空白会让用户以为
 * 「这条任务没有优先级」，那是另一个意思。
 *
 * ## 为什么调用方传 `label` 而不是本组件自己调 hook
 *
 * 列表里可能有 100 行。每行各调一次 `useTaskPriorities` 会产生 100 组查询观察者
 * （网络请求会被 TanStack Query 去重，但订阅与重渲染不会）。由表格解析一次、
 * 逐行传值，是唯一不放大开销的做法。
 */
export interface TaskPriorityBadgeProps {
  /** 优先级 code（M04 字典项）；`null` / 空串表示未设置。 */
  code: string | null;
  /** 字典给出的展示名；不传时显示原始 code。 */
  label?: string;
  /** 字典是否不可用（用于 `title` 说明）。 */
  dictionaryUnavailable?: boolean;
}

export function TaskPriorityBadge({
  code,
  label,
  dictionaryUnavailable = false,
}: TaskPriorityBadgeProps) {
  if (code === null || code === "") {
    return (
      <span className="text-xs text-muted-foreground" title="未设置优先级">
        —
      </span>
    );
  }

  const translated = label !== undefined && label !== "" && label !== code;

  return (
    <Badge
      variant="outline"
      className="border-border bg-muted text-muted-foreground"
      title={
        translated
          ? `优先级：${label}（取值来自租户的 PRIORITY 字典）`
          : dictionaryUnavailable
            ? "字典服务（M04）暂时不可用，显示的是原始编码；恢复后会显示中文名。"
            : "优先级取值来自租户的 PRIORITY 字典，前端不硬编码选项。"
      }
    >
      {translated ? label : <span className="font-mono">{code}</span>}
    </Badge>
  );
}
