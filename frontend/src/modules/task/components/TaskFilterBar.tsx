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
import type { ProjectListItem } from "@/modules/project/types";

import { taskStatusLabel, taskTypeLabel } from "../lib/task-format";
import { TASK_STATUSES, TASK_TYPES, type TaskFilterDraft } from "../types";

import { TaskAssigneeSelect } from "./TaskAssigneeSelect";
import { TaskCycleSelect } from "./TaskCycleSelect";

/**
 * 任务列表筛选栏（**纯展示组件**，无 `useState` / `useSearchParams`）。
 *
 * ## 为什么它没有状态
 *
 * 与 M06 的 `ProjectListPage`、M07 的 `RequirementFilters` 对齐：**URL 状态由页面
 * 持有**（页面用 `useSearchParams`），筛选组件只接收 `draft` 与回调。
 * 若这里自己读 URL，就会出现「页面持有、组件也持有」的第二套约定——
 * 而一致性优先于「更好」。
 *
 * ## ★ 状态与类型是**单值**（与 M07 的关键差异）
 *
 * M07 的筛选是「逗号分隔多值」，因为后端 `statuses` / `types` 接受多值。
 * M08 的后端 `TaskWebSupport.statusesOf` / `typesOf` **只接受一个值**，
 * 传逗号分隔的多值会 **400**。因此这里用**单选下拉**而不是复选下拉
 * ——复选会让用户勾两个然后收到 400，那是必然发生的失败。
 *
 * ## 刻意**不做**的筛选项
 *
 * | 不做 | 理由 |
 * |---|---|
 * | 变更分类 | 那是变更记录列表的维度，后端传 `changeType` 直接 400 |
 * | 排序 | 后端固定 `updated_at DESC`，没有排序参数（契约 §1.5） |
 * | 多选状态 / 类型 | 后端只接受单值（见上） |
 *
 * 「筛了但没筛干净」比「明确不支持」更难排查，因此宁可少放控件。
 *
 * ## 「我负责的 / 我提的」为什么可能被禁用
 *
 * 后端只有 `assigneeEmployeeId` / `reporterEmployeeId` 两个**员工标识**参数
 * （没有 `mine` 标志），而会话里只有 IAM 用户标识。解析路径见
 * `../hooks/use-current-employee.ts`：**项目上下文里可以解析，任务池里不能**。
 * 不可解析时按钮**禁用并说明原因**——渲染成可点但永远筛不出东西的按钮，
 * 会让用户以为「我名下确实没有任务」。
 */
export interface TaskFilterBarProps {
  draft: TaskFilterDraft;
  onChange: (draft: TaskFilterDraft) => void;
  /** 提交查询（重置页码）。 */
  onQuery: () => void;
  /** 重置全部条件。 */
  onReset: () => void;
  /** 结果总数。 */
  total: number;
  /** 是否显示「项目」筛选（任务池为真；项目内列表的项目由路径决定）。 */
  showProject?: boolean;
  /** 是否显示「迭代」筛选（项目内页面为真）。 */
  showCycle?: boolean;
  /** 是否显示「截止日期上界」（只有任务池的参数支持它）。 */
  showDueBefore?: boolean;
  /** 是否显示「我负责的 / 我提的」两个快捷筛选。 */
  showMine?: boolean;
  /** 可见项目（项目筛选器的候选集）。 */
  projects?: ProjectListItem[];
  /**
   * 负责人 / 迭代选择器需要的项目标识。
   *
   * 任务池由「选中的项目」决定（未选项目时传 `null`，两个选择器会禁用并说明原因）；
   * 项目内页面由路径决定。
   */
  scopeProjectId?: number | null;
  /** 「我负责的 / 我提的」是否可用（`useCurrentEmployeeId` 的 `resolvable`）。 */
  mineAvailable?: boolean;
  /** 「我负责的 / 我提的」不可用时的说明。 */
  mineUnavailableReason?: string;
  /** 类型下拉的取值集合（缺陷列表只列四类）。 */
  taskTypes?: readonly string[];
}

/** 「全部」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const ALL = "__all__";

export function TaskFilterBar({
  draft,
  onChange,
  onQuery,
  onReset,
  total,
  showProject = false,
  showCycle = false,
  showDueBefore = false,
  showMine = false,
  projects = [],
  scopeProjectId = null,
  mineAvailable = false,
  mineUnavailableReason,
  taskTypes = TASK_TYPES,
}: TaskFilterBarProps) {
  return (
    <div className="space-y-3 rounded-lg border p-3">
      <div className="flex flex-wrap items-end gap-3">
        {showProject ? (
          <div className="space-y-2">
            <Label htmlFor="task-filter-project">项目</Label>
            <Select
              value={draft.projectId === undefined ? ALL : String(draft.projectId)}
              onValueChange={(next) =>
                onChange({ ...draft, projectId: next === ALL ? undefined : Number(next) })
              }
            >
              <SelectTrigger id="task-filter-project" className="w-44">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>全部可见项目</SelectItem>
                {projects.map((project) => (
                  <SelectItem key={project.id} value={String(project.id)}>
                    {project.code} · {project.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        ) : null}

        <div className="space-y-2">
          <Label htmlFor="task-filter-status">状态</Label>
          <Select
            value={draft.status === "" ? ALL : draft.status}
            onValueChange={(next) => onChange({ ...draft, status: next === ALL ? "" : next })}
          >
            <SelectTrigger id="task-filter-status" className="w-36">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL}>全部状态</SelectItem>
              {TASK_STATUSES.map((status) => (
                <SelectItem key={status} value={status}>
                  {taskStatusLabel(status)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">只能选一个状态（后端只接受单值）</p>
        </div>

        <div className="space-y-2">
          <Label htmlFor="task-filter-type">类型</Label>
          <Select
            value={draft.taskType === "" ? ALL : draft.taskType}
            onValueChange={(next) => onChange({ ...draft, taskType: next === ALL ? "" : next })}
          >
            <SelectTrigger id="task-filter-type" className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL}>全部类型</SelectItem>
              {taskTypes.map((taskType) => (
                <SelectItem key={taskType} value={taskType}>
                  {taskTypeLabel(taskType)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">只能选一个类型（后端只接受单值）</p>
        </div>

        {showCycle ? (
          <div className="w-48 space-y-2">
            <Label htmlFor="task-filter-cycle">迭代</Label>
            <TaskCycleSelect
              id="task-filter-cycle"
              projectId={scopeProjectId}
              value={draft.cycleId ?? null}
              onChange={(cycleId) => onChange({ ...draft, cycleId: cycleId ?? undefined })}
              emptyOptionLabel="全部迭代"
            />
          </div>
        ) : null}

        {showDueBefore ? (
          <div className="space-y-2">
            <Label htmlFor="task-filter-due-before">截止日期不晚于</Label>
            <Input
              id="task-filter-due-before"
              type="date"
              value={draft.dueBefore}
              className="w-40"
              onChange={(event) => onChange({ ...draft, dueBefore: event.target.value })}
            />
          </div>
        ) : null}

        <div className="flex gap-2">
          <Button onClick={onQuery}>查询</Button>
          <Button variant="outline" onClick={onReset}>
            重置
          </Button>
        </div>

        <span className="ml-auto text-sm text-muted-foreground">
          共 {total.toLocaleString("zh-CN")} 条任务
        </span>
      </div>

      {/*
        负责人与快捷筛选单独一行：负责人选择器本身就是「下拉 + 说明」两块，
        塞进上面那一行会把整行撑高并让其它筛选器的基线错位。
      */}
      <div className="flex flex-wrap items-end gap-3 border-t pt-3">
        <div className="w-64 space-y-2">
          <Label htmlFor="task-filter-assignee">负责人</Label>
          <TaskAssigneeSelect
            id="task-filter-assignee"
            projectId={scopeProjectId}
            value={draft.assigneeEmployeeId ?? null}
            onChange={(employeeId) =>
              onChange({ ...draft, assigneeEmployeeId: employeeId ?? undefined })
            }
            emptyOptionLabel="全部负责人"
          />
        </div>

        {showMine ? (
          <div className="space-y-2">
            <Label>快捷筛选</Label>
            <div className="flex items-center gap-2">
              <Button
                variant={draft.mineAssignee ? "default" : "outline"}
                size="sm"
                disabled={!mineAvailable}
                title={mineAvailable ? "只看我负责的任务" : mineUnavailableReason}
                onClick={() => onChange({ ...draft, mineAssignee: !draft.mineAssignee })}
              >
                我负责的
              </Button>
              <Button
                variant={draft.mineReporter ? "default" : "outline"}
                size="sm"
                disabled={!mineAvailable}
                title={mineAvailable ? "只看我提的任务" : mineUnavailableReason}
                onClick={() => onChange({ ...draft, mineReporter: !draft.mineReporter })}
              >
                我提的
              </Button>
            </div>
          </div>
        ) : null}
      </div>

      {showMine && !mineAvailable && mineUnavailableReason !== undefined ? (
        <p className="text-xs text-muted-foreground">{mineUnavailableReason}</p>
      ) : null}

      {scopeProjectId === null && (showCycle || draft.assigneeEmployeeId !== undefined) ? (
        <p className="text-xs text-muted-foreground">
          按「负责人」或「迭代」筛选需要先选定项目：两者都属于某个项目，而任务只带项目标识。
        </p>
      ) : null}
    </div>
  );
}
