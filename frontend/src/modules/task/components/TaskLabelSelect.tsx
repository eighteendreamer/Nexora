import { AlertCircle } from "lucide-react";

import { Badge } from "@/components/ui/badge";
import { useLabelList } from "@/modules/project/hooks/use-project-labels";

import type { TaskLabel } from "../types";
import { TASK_LIMITS } from "../types";

/**
 * 标签多选（**数据源是 M06 的 `GET /projects/{id}/labels`**）。
 *
 * ## 为什么用成员式的复选列表而不是标签云
 *
 * 标签是「整体替换」语义（`PUT /tasks/{taskId}/labels` 带上**全部**要保留的标识），
 * 因此界面必须让用户看清「现在有哪些被选中」。标签云只能表达「有哪些标签」，
 * 表达不了「哪些被选中」。用复选框列表把两件事合并到一个控件里。
 *
 * ## ⚠️ 已删除的标签必须保留并可摘除
 *
 * M06 删标签时**不检查 M08 的引用**（依赖方向禁止 M06 读 M08 的数据），
 * 因此任务上可能挂着 `deleted: true` 的标签。详情响应**已经内联**了它们
 * （`TaskDetail.labels`），调用方通过 `extraLabels` 传进来。
 *
 * 处理方式：
 *
 * | 做法 | 后果 |
 * |---|---|
 * | 丢弃 | 用户看到「2 个标签」，但下拉里只有 1 个可勾——无从理解 |
 * | **保留 + 标注「已删除」**（本实现） | 用户能摘掉它，也能理解为什么它显示成这样 |
 *
 * ## 上限只提示不拦截
 *
 * `TASK_LIMITS.LABEL_MAX_COUNT` 是**前端兜底值**（后端配置可能不同），
 * 因此超出时给出提示，但**不禁用**——真正的判定在后端
 * （`types.ts` 已记录这是降级）。禁用会让「后端其实允许」的情况变成前端拦死。
 */
export interface TaskLabelSelectProps {
  /** 项目标识；`null` 时禁用。 */
  projectId: number | null;
  /** 当前选中的标签标识。 */
  selectedIds: number[];
  onChange: (labelIds: number[]) => void;
  /** 额外的标签（详情已内联的、可能已被删除的标签）。 */
  extraLabels?: readonly TaskLabel[];
  disabled?: boolean;
  id?: string;
}

export function TaskLabelSelect({
  projectId,
  selectedIds,
  onChange,
  extraLabels = [],
  disabled = false,
  id,
}: TaskLabelSelectProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;
  const labels = useLabelList(projectId ?? 0);

  if (!enabled) {
    return (
      <p className="text-xs text-muted-foreground">
        标签属于某个项目，因此需要先确定项目才能挂标签。
      </p>
    );
  }

  const available = labels.data ?? [];
  const availableIds = new Set(available.map((label) => label.id));

  // 已内联但不在候选集里的标签（典型情况：标签定义已被删除）
  const orphaned = extraLabels.filter((label) => !availableIds.has(label.id));

  const selected = new Set(selectedIds);
  const overLimit = selectedIds.length > TASK_LIMITS.LABEL_MAX_COUNT;

  const toggle = (labelId: number, checked: boolean) => {
    onChange(checked ? [...selectedIds, labelId] : selectedIds.filter((id) => id !== labelId));
  };

  return (
    <div className="space-y-2" id={id}>
      <div className="max-h-56 space-y-1 overflow-y-auto rounded-lg border p-2">
        {available.map((label) => (
          <label key={label.id} className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              disabled={disabled}
              checked={selected.has(label.id)}
              onChange={(event) => toggle(label.id, event.target.checked)}
            />
            <Badge variant="outline" className="border-border bg-muted text-muted-foreground">
              {label.name}
            </Badge>
            <span className="font-mono text-xs text-muted-foreground">{label.code}</span>
          </label>
        ))}

        {orphaned.map((label) => (
          <label key={label.id} className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              disabled={disabled}
              checked={selected.has(label.id)}
              onChange={(event) => toggle(label.id, event.target.checked)}
            />
            <Badge
              variant="outline"
              className="border-destructive/20 bg-destructive/10 text-destructive"
            >
              {label.name}
            </Badge>
            <span className="text-xs text-muted-foreground">
              标签已删除（仍然挂着；取消勾选即可摘除）
            </span>
          </label>
        ))}

        {available.length === 0 && orphaned.length === 0 && !labels.isLoading ? (
          <p className="px-1 py-2 text-xs text-muted-foreground">
            这个项目还没有标签（可在项目的「标签」页创建）
          </p>
        ) : null}

        {labels.isLoading ? (
          <p className="px-1 py-2 text-xs text-muted-foreground">正在加载标签…</p>
        ) : null}
      </div>

      <p className="text-xs text-muted-foreground">
        保存时按<strong>整体替换</strong>提交：未勾选的标签会被摘掉。上限{" "}
        {TASK_LIMITS.LABEL_MAX_COUNT} 个（前端兜底值，实际以服务端配置为准）。
      </p>

      {overLimit ? (
        <p className="flex items-center gap-1 text-xs text-destructive">
          <AlertCircle className="size-3" />
          已选 {selectedIds.length} 个，超过前端记录的上限 {TASK_LIMITS.LABEL_MAX_COUNT}
          ——仍可提交，由后端给出最终判定。
        </p>
      ) : null}

      {labels.isError ? (
        <p className="text-xs text-muted-foreground">
          标签列表加载失败（M06 可能不可用）。已挂上的标签仍会原样保留，除非你修改选择。
        </p>
      ) : null}
    </div>
  );
}
