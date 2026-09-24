import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useCycleList } from "@/modules/project/hooks/use-project-cycles";

/**
 * 迭代选择器（**数据源是 M06 的 `GET /projects/{id}/cycles`**）。
 *
 * ## 为什么是 M06 的接口
 *
 * 「迭代（Cycle）」是 M06 的概念，M08 只在任务上存一个 `cycleId` 引用。
 * M08 **不提供**迭代接口（`07-ui-pages.md` §5.3 已写明）。因此这里复用
 * M06 的查询封装，**共享同一份缓存**：用户先访问过项目迭代页时，这里不再发请求。
 *
 * ## 跨项目校验由后端做
 *
 * 后端在写入时校验「迭代属于本项目」，否则 409 `TASK_CYCLE_NOT_IN_PROJECT`。
 * 前端**无法**提前判定（`TaskDetail` 只带 `cycleId`，不带迭代的 `projectId`），
 * 因此不假装能做——候选集已经是「本项目的迭代」，正常路径不会踩到它。
 *
 * ## 状态显示
 *
 * 迭代有 `PLANNED` / `ACTIVE` / `COMPLETED`。**已关闭的迭代仍然可选**：
 * 后端不禁止把任务归入已关闭的迭代（那是「补录历史」的合法场景）。
 * 因此这里只显示状态，不做过滤——过滤会让用户无法修正一条挂错迭代的老任务。
 */
export interface TaskCycleSelectProps {
  /** 项目标识；`null` 时选择器禁用。 */
  projectId: number | null;
  /** 当前迭代标识。 */
  value: number | null;
  onChange: (cycleId: number | null) => void;
  /** 额外的禁用条件（如项目已归档）。 */
  disabled?: boolean;
  /** 触发器的 id（供 `Label` 关联）。 */
  id?: string;
  /** 「不设置」选项的文案；传 `undefined` 时不提供该选项。 */
  emptyOptionLabel?: string;
}

/** 「不设置」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const NO_CYCLE = "__none__";

export function TaskCycleSelect({
  projectId,
  value,
  onChange,
  disabled = false,
  id,
  emptyOptionLabel,
}: TaskCycleSelectProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;
  const cycles = useCycleList(projectId ?? 0);

  if (!enabled) {
    return (
      <div className="space-y-2">
        <Input
          id={id}
          disabled
          placeholder="请先选择项目"
          title="迭代属于某个项目，因此需要先确定项目"
        />
        <p className="text-xs text-muted-foreground">
          先确定「项目」，才能列出该项目的迭代——迭代是 M06 的概念，任务只引用它。
        </p>
      </div>
    );
  }

  const rows = cycles.data ?? [];
  const valueInList = value !== null && rows.some((cycle) => cycle.id === value);

  return (
    <div className="space-y-2">
      <Select
        value={value === null ? NO_CYCLE : String(value)}
        disabled={disabled || cycles.isLoading}
        onValueChange={(next) => onChange(next === NO_CYCLE ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择迭代" />
        </SelectTrigger>
        <SelectContent className="max-h-72">
          {emptyOptionLabel !== undefined ? (
            <SelectItem value={NO_CYCLE}>{emptyOptionLabel}</SelectItem>
          ) : null}

          {/* 当前值不在候选集里（如迭代刚被删除）：保留它，避免「一打开就被改掉」 */}
          {value !== null && !valueInList ? (
            <SelectItem value={String(value)}>
              <span className="font-mono text-xs">迭代 #{value}</span>
              <span className="ml-2 text-xs text-muted-foreground">（不在当前列表里）</span>
            </SelectItem>
          ) : null}

          {rows.map((cycle) => (
            <SelectItem key={cycle.id} value={String(cycle.id)}>
              {cycle.name}
              <span className="ml-2 text-xs text-muted-foreground">{cycle.status}</span>
            </SelectItem>
          ))}

          {rows.length === 0 && !cycles.isLoading ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">
              这个项目还没有迭代（可在项目的「迭代」页创建）
            </div>
          ) : null}
        </SelectContent>
      </Select>

      {cycles.isError ? (
        <p className="text-xs text-muted-foreground">
          迭代列表加载失败（M06 可能不可用）。任务仍可保存，只是暂时不能改迭代。
        </p>
      ) : null}
    </div>
  );
}
