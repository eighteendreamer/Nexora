import { AlertCircle } from "lucide-react";

import { Badge } from "@/components/ui/badge";
import { useProjectRequirementList } from "@/modules/requirement/hooks/use-requirements";
import { isReadOnlyRequirementStatus } from "@/modules/requirement/types";

import type { TaskRequirement } from "../types";
import { TASK_LIMITS } from "../types";

/**
 * 关联需求多选（**数据源是 M07 的 `GET /projects/{id}/requirements`**）。
 *
 * ## 候选集必须排除两类需求（否则是「必然失败的选项」）
 *
 * 后端 `TaskLinkPolicy.requireLinkable` 有两条硬校验：
 *
 * | 校验 | 排除什么 | 错误码 |
 * |---|---|---|
 * | `ref.projectId() == null` 或 ≠ 任务的项目 | **草稿**（未关联项目的需求）与跨项目需求 | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
 * | `!ref.writable()` | **已结束**（`DONE` / `CANCELLED`）的需求 | `TASK_REQUIREMENT_READ_ONLY` |
 *
 * 因此这里在候选集上就过滤掉它们：
 * 跨项目由「只查本项目的需求列表」解决，草稿与已结束由状态过滤解决。
 * 让用户选中一个必然失败的值，是最没必要的一次往返——而且他会以为后端有 bug。
 *
 * ## 上限只提示不拦截
 *
 * `TASK_LIMITS.REQUIREMENT_MAX_COUNT` 是**前端兜底值**（后端配置可能不同），
 * 因此超出时给出提示，但**不禁用**——真正的判定在后端。
 *
 * ## 已关联但已不可选的需求要保留
 *
 * 一条需求可能在关联之后变成 `DONE`（或项目归档）。此时它不在候选集里，
 * 但**仍然挂在任务上**。调用方通过 `extraRequirements` 把详情内联的关联需求传进来，
 * 本组件把它们单独列出并标注——**丢弃它们会让「解除关联」无从下手**。
 */
export interface TaskRequirementSelectProps {
  /** 项目标识；`null` 时禁用。 */
  projectId: number | null;
  /** 当前已关联的需求标识。 */
  selectedIds: number[];
  onChange: (requirementIds: number[]) => void;
  /** 详情已内联的关联需求（可能已不可选）。 */
  extraRequirements?: readonly TaskRequirement[];
  disabled?: boolean;
  id?: string;
}

/** 候选集上限（后端 `pageSize` 上限 100）。 */
const REQUIREMENT_LIMIT = 100;

/** 可选的状态集合（排除草稿与已结束）。 */
const SELECTABLE_STATUSES = ["SUBMITTED", "REVIEWING", "REJECTED", "APPROVED", "IN_PROGRESS"];

export function TaskRequirementSelect({
  projectId,
  selectedIds,
  onChange,
  extraRequirements = [],
  disabled = false,
  id,
}: TaskRequirementSelectProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;

  const requirements = useProjectRequirementList(
    projectId ?? 0,
    { statuses: SELECTABLE_STATUSES, page: 1, pageSize: REQUIREMENT_LIMIT },
    enabled,
  );

  if (!enabled) {
    return (
      <p className="text-xs text-muted-foreground">
        需求必须与任务属于同一个项目，因此需要先确定项目才能关联需求。
      </p>
    );
  }

  // M07 的项目内需求列表走 `api.getEnvelope`（它的读路径会带 `degradations`），
  // 因此分页数据在 `data.data` 里而不是 `data`。
  const rows = (requirements.data?.data.records ?? []).filter(
    (item) => item.projectId !== null && !isReadOnlyRequirementStatus(item.status),
  );
  const availableIds = new Set(rows.map((item) => item.id));

  // 已关联但不在候选集里（已结束 / 跨项目 / 超出第一页）
  const orphaned = extraRequirements.filter((item) => !availableIds.has(item.id));

  const selected = new Set(selectedIds);
  const overLimit = selectedIds.length > TASK_LIMITS.REQUIREMENT_MAX_COUNT;

  const toggle = (requirementId: number, checked: boolean) => {
    onChange(
      checked ? [...selectedIds, requirementId] : selectedIds.filter((id) => id !== requirementId),
    );
  };

  return (
    <div className="space-y-2" id={id}>
      <div className="max-h-56 space-y-1 overflow-y-auto rounded-lg border p-2">
        {rows.map((item) => (
          <label key={item.id} className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              disabled={disabled}
              checked={selected.has(item.id)}
              onChange={(event) => toggle(item.id, event.target.checked)}
            />
            <span className="font-mono text-xs">{item.code}</span>
            <span className="truncate" title={item.title}>
              {item.title}
            </span>
            <Badge variant="outline" className="border-border bg-muted text-muted-foreground">
              {item.status}
            </Badge>
          </label>
        ))}

        {orphaned.map((item) => (
          <label key={item.id} className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              disabled={disabled}
              checked={selected.has(item.id)}
              onChange={(event) => toggle(item.id, event.target.checked)}
            />
            <span className="font-mono text-xs">{item.code}</span>
            <span className="truncate" title={item.title}>
              {item.title}
            </span>
            <Badge
              variant="outline"
              className="border-destructive/20 bg-destructive/10 text-destructive"
            >
              {item.status}
            </Badge>
            <span className="text-xs text-muted-foreground">
              已不可新增关联（仍挂着；取消勾选即可解除）
            </span>
          </label>
        ))}

        {rows.length === 0 && orphaned.length === 0 && !requirements.isLoading ? (
          <p className="px-1 py-2 text-xs text-muted-foreground">
            这个项目里没有可关联的需求（草稿与已结束的需求不能关联）
          </p>
        ) : null}

        {requirements.isLoading ? (
          <p className="px-1 py-2 text-xs text-muted-foreground">正在加载需求…</p>
        ) : null}
      </div>

      <p className="text-xs text-muted-foreground">
        保存时按<strong>整体替换</strong>提交：未勾选的需求会被解除关联。上限{" "}
        {TASK_LIMITS.REQUIREMENT_MAX_COUNT} 条（前端兜底值，实际以服务端配置为准）。
        只列出本项目、未结束且非草稿的需求——草稿与已结束的需求后端会拒绝关联。
      </p>

      {overLimit ? (
        <p className="flex items-center gap-1 text-xs text-destructive">
          <AlertCircle className="size-3" />
          已选 {selectedIds.length} 条，超过前端记录的上限 {TASK_LIMITS.REQUIREMENT_MAX_COUNT}
          ——仍可提交，由后端给出最终判定。
        </p>
      ) : null}

      {requirements.isError ? (
        <p className="text-xs text-muted-foreground">
          需求列表加载失败（M07 或 M06 可能不可用）。已关联的需求仍会原样保留， 除非你修改选择。
        </p>
      ) : null}
    </div>
  );
}
