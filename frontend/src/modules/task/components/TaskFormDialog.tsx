import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { MarkdownEditor } from "@/components/markdown-editor/markdown-editor";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { ApiError } from "@/lib/api-client";

import { useTaskPriorities } from "../hooks/use-task-priorities";
import { useUpdateTask } from "../hooks/use-task-mutations";
import { useCreateTask } from "../hooks/use-tasks";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import {
  buildUpdatePayload,
  describeTaskError,
  isVersionConflict,
  toDateInput,
} from "../lib/task-format";
import { roleAtLeastOrGovernor } from "../permissions";
import {
  TASK_LIMITS,
  TASK_RESOLUTIONS,
  TASK_RESOLUTION_LABELS,
  TASK_SEVERITIES,
  TASK_SEVERITY_LABELS,
  TASK_TYPES,
  TASK_TYPE_LABELS,
  type CreateTaskPayload,
  type TaskDetail,
} from "../types";

import { TaskAssigneeSelect } from "./TaskAssigneeSelect";
import { TaskCycleSelect } from "./TaskCycleSelect";
import { TaskParentSelect } from "./TaskParentSelect";

/**
 * 任务创建 / 编辑对话框（**Dialog 而不是页面**）。
 *
 * ## 为什么是 Dialog（`07-ui-pages.md` §4.1 / §4.4）
 *
 * | 理由 | 说明 |
 * |---|---|
 * | 创建是**高频动作** | Dialog 不离开当前列表上下文，创建完立刻能在列表里看到 |
 * | 编辑**需要看到原上下文** | 独立页面会让「编辑时看不到评论 / 附件 / 子任务」 |
 *
 * ## ⚠️ 与 M07 的三处关键差异（逐条落地，不是遗漏）
 *
 * ### ① 没有「清空」复选框（后端没有 `clearXxx` 标志）
 *
 * M07 的 `UpdateRequirementRequest` 有 `clearXxx` 标志，用来表达「把字段设为空」。
 * M08 的 `UpdateTaskRequest.toCommand` 用 `field != null` 判断「这个字段被提供了」，
 * 因此**传 `null` 等于「不修改」**——「清空一个可空字段」在当前接口下
 * **无法表达**。`buildUpdatePayload` 据此只发非空值。
 *
 * 界面的处理：**不提供「清空」按钮**（提供它就是提供一个必然无效的按钮），
 * 只提供「改成别的值」。这是**如实记录的功能缺口**，不是前端偷懒。
 *
 * ### ② 编辑时**不显示类型与负责人**
 *
 * 两者都有**独立端点**（`POST /tasks/{id}/type`、`POST /tasks/{id}/assign`），
 * 各自有独立的权限点（`task:update` 与 `task:assign`）与独立的确认要求
 * （改类型是**高危**，需要 `confirmed`）。把它们塞进同一个表单会让
 * 「保存」按钮同时触发三个端点、用同一个 `version` 写三次——
 * 第二次必然拿到过期的版本号（409）。
 *
 * 因此编辑时这两项**只读展示**，并指向对应的独立入口。
 *
 * ### ③ 创建时**必须选项目**
 *
 * `CreateTaskRequest.projectId` 必填（任务必然属于一个项目，没有「无项目的草稿任务」）。
 * 与 M07 的「草稿可以留空」不同——因此这里**不提供「不关联项目」选项**。
 *
 * ## 表单状态为什么放在内层组件
 *
 * 对话框是**复用同一个实例**的（`open` 切换），而 `useForm` 的 `defaultValues`
 * 只在挂载时生效。这里改为**只在 `open` 时渲染表单主体**：主体每次打开都重新挂载，
 * 状态天然是干净的，不需要 `useEffect`，也不需要禁用 lint 规则。
 */
export interface TaskFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 编辑时传入任务详情；创建时传 `null` / 省略。 */
  task?: TaskDetail | null;
  /** 创建时的默认值（来自入口上下文：项目内页面、子任务区块、缺陷列表）。 */
  defaults?: {
    projectId?: number | null;
    parentId?: number | null;
    taskType?: string;
  };
  /** 创建按钮文案（缺陷列表传「新建缺陷」）。 */
  createLabel?: string;
}

const formSchema = z.object({
  title: z
    .string()
    .min(1, "请填写标题")
    .max(TASK_LIMITS.TITLE_MAX_LENGTH, `标题不能超过 ${TASK_LIMITS.TITLE_MAX_LENGTH} 个字符`),
  description: z
    .string()
    .max(
      TASK_LIMITS.DESCRIPTION_MAX_LENGTH,
      `描述不能超过 ${TASK_LIMITS.DESCRIPTION_MAX_LENGTH} 个字符`,
    ),
  priority: z.string(),
  dueDate: z.string(),
  estimatedHours: z.string(),
  severity: z.string(),
  resolution: z.string(),
  environment: z.string().max(128, "复现环境不能超过 128 个字符"),
  reproductionSteps: z.string().max(10000, "复现步骤不能超过 10000 个字符"),
  storyPoints: z.string(),
  clearPriority: z.boolean(),
  clearDueDate: z.boolean(),
  clearEstimatedHours: z.boolean(),
  clearCycle: z.boolean(),
  clearSeverity: z.boolean(),
  clearResolution: z.boolean(),
  clearStoryPoints: z.boolean(),
});

type FormValues = z.infer<typeof formSchema>;

/** 「未设置」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const UNSET = "__unset__";

const EMPTY_VALUES: FormValues = {
  title: "",
  description: "",
  priority: UNSET,
  dueDate: "",
  estimatedHours: "",
  severity: UNSET,
  resolution: UNSET,
  environment: "",
  reproductionSteps: "",
  storyPoints: "",
  clearPriority: false,
  clearDueDate: false,
  clearEstimatedHours: false,
  clearCycle: false,
  clearSeverity: false,
  clearResolution: false,
  clearStoryPoints: false,
};

/** 由任务详情构造表单默认值（编辑模式）。 */
function toFormValues(task: TaskDetail): FormValues {
  return {
    title: task.title,
    description: task.description ?? "",
    priority: task.priority ?? UNSET,
    dueDate: toDateInput(task.dueDate),
    estimatedHours: task.estimatedHours === null ? "" : String(task.estimatedHours),
    severity: task.severity ?? UNSET,
    resolution: task.resolution ?? UNSET,
    environment: task.environment ?? "",
    reproductionSteps: task.reproductionSteps ?? "",
    storyPoints: task.storyPoints == null ? "" : String(task.storyPoints),
    clearPriority: false,
    clearDueDate: false,
    clearEstimatedHours: false,
    clearCycle: false,
    clearSeverity: false,
    clearResolution: false,
    clearStoryPoints: false,
  };
}

/** 外层：只负责对话框外壳与「打开时挂载表单主体」。 */
export function TaskFormDialog({
  open,
  onOpenChange,
  task = null,
  defaults,
  createLabel = "创建任务",
}: TaskFormDialogProps) {
  const editing = task !== null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "编辑任务" : "新建任务"}</DialogTitle>
        </DialogHeader>

        {/* 只在打开时挂载：关闭即卸载，下次打开时表单状态天然是干净的 */}
        {open ? (
          <TaskFormBody
            task={task}
            defaults={defaults}
            createLabel={createLabel}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

interface TaskFormBodyProps {
  task: TaskDetail | null;
  defaults?: { projectId?: number | null; parentId?: number | null; taskType?: string };
  createLabel: string;
  onClose: () => void;
}

function TaskFormBody({ task, defaults, createLabel, onClose }: TaskFormBodyProps) {
  const editing = task !== null;

  const create = useCreateTask();
  const update = useUpdateTask(task?.id ?? 0);
  const priorities = useTaskPriorities();
  const visibleProjects = useVisibleProjects();

  const [projectId, setProjectId] = useState<number | null>(
    task?.projectId ?? defaults?.projectId ?? null,
  );
  const [parentId, setParentId] = useState<number | null>(
    task?.parentId ?? defaults?.parentId ?? null,
  );
  const [taskType, setTaskType] = useState<string>(defaults?.taskType ?? "TASK");
  const [assigneeEmployeeId, setAssigneeEmployeeId] = useState<number | null>(
    task?.assigneeEmployeeId ?? null,
  );
  const [cycleId, setCycleId] = useState<number | null>(task?.cycleId ?? null);

  const form = useForm<FormValues>({
    resolver: zodResolver(formSchema),
    defaultValues: task === null ? EMPTY_VALUES : toFormValues(task),
  });

  const selectedProject = visibleProjects.projects.find((project) => project.id === projectId);

  /**
   * 选中的项目里「我的角色」是否不足以创建任务。
   *
   * 创建任务要求**项目成员及以上**（后端 `TASK_PERMISSION_DENIED`）。
   * `ProjectListItem.myRole` 是「我的真实成员角色」，不是成员时为 `null`
   * （治理者在这里也是 `null`，因此 `null` 只能**提示**、不能拦——真正的判定在后端）。
   * 提前提示的理由很实际：这个错误是**必然发生**的，让用户填完一整张表单再被拒
   * 是最差的顺序。
   */
  const selectedProjectRoleInsufficient =
    selectedProject !== undefined &&
    !roleAtLeastOrGovernor(selectedProject.myRole, "MEMBER", selectedProject.governor);

  const mutationError = create.error ?? update.error;
  const submitting = create.isPending || update.isPending;
  const conflict = isVersionConflict(mutationError);

  const submit = form.handleSubmit(async (values) => {
    try {
      if (editing && task !== null) {
        await update.mutateAsync(
          buildUpdatePayload(
            {
              title: values.title,
              description: values.description,
              priority: values.priority === UNSET ? "" : values.priority,
              dueDate: values.dueDate,
              estimatedHours: values.estimatedHours,
              cycleId: cycleId === null ? "" : String(cycleId),
              severity: values.severity === UNSET ? "" : values.severity,
              resolution: values.resolution === UNSET ? "" : values.resolution,
              environment: values.environment,
              reproductionSteps: values.reproductionSteps,
              storyPoints: values.storyPoints,
              clearPriority: values.clearPriority,
              clearDueDate: values.clearDueDate,
              clearEstimatedHours: values.clearEstimatedHours,
              clearCycle: values.clearCycle,
              clearSeverity: values.clearSeverity,
              clearResolution: values.clearResolution,
              clearStoryPoints: values.clearStoryPoints,
            },
            task.version,
          ),
        );
        onClose();
        return;
      }

      if (projectId === null) {
        return;
      }

      const payload: CreateTaskPayload = {
        projectId,
        title: values.title.trim(),
        taskType,
        parentId,
        assigneeEmployeeId,
        cycleId,
      };

      const description = values.description.trim();
      if (description !== "") {
        payload.description = description;
      }
      if (values.priority !== UNSET) {
        payload.priority = values.priority;
      }
      if (values.dueDate !== "") {
        payload.dueDate = values.dueDate;
      }
      const estimated = values.estimatedHours.trim();
      if (estimated !== "") {
        const hours = Number(estimated);
        if (Number.isFinite(hours) && hours >= 0) {
          payload.estimatedHours = hours;
        }
      }
      if (values.severity !== UNSET) {
        payload.severity = values.severity;
      }
      if (values.resolution !== UNSET) {
        payload.resolution = values.resolution;
      }
      const environment = values.environment.trim();
      if (environment !== "") {
        payload.environment = environment;
      }
      const reproductionSteps = values.reproductionSteps.trim();
      if (reproductionSteps !== "") {
        payload.reproductionSteps = reproductionSteps;
      }
      const storyPoints = values.storyPoints.trim();
      if (storyPoints !== "") {
        const parsed = Number(storyPoints);
        if (Number.isInteger(parsed) && parsed >= 0 && parsed <= 1000) {
          payload.storyPoints = parsed;
        }
      }

      await create.mutateAsync(payload);
      onClose();
    } catch {
      // 错误已写入 mutation.error，由下方统一展示
    }
  });

  const errors = form.formState.errors;
  const canSubmitCreate = projectId !== null;

  return (
    <form className="space-y-4" onSubmit={submit}>
      <div className="space-y-2">
        <Label htmlFor="task-title">
          标题 <span className="text-destructive">*</span>
        </Label>
        <Input
          id="task-title"
          {...form.register("title")}
          aria-invalid={errors.title !== undefined}
          placeholder="一句话说清要做什么"
        />
        {errors.title ? <p className="text-xs text-destructive">{errors.title.message}</p> : null}
      </div>

      <div className="space-y-2">
        <Label htmlFor="task-description">描述</Label>
        <MarkdownEditor
          id="task-description"
          value={form.watch("description")}
          onChange={(next) => form.setValue("description", next, { shouldValidate: true })}
          minHeightClass="min-h-32"
          placeholder="背景、复现步骤、验收标准……（支持 Markdown 与预览）"
        />
        {errors.description ? (
          <p className="text-xs text-destructive">{errors.description.message}</p>
        ) : null}
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="task-type">
            类型 {editing ? null : <span className="text-destructive">*</span>}
          </Label>
          {editing ? (
            <Input
              id="task-type"
              readOnly
              disabled
              value={
                TASK_TYPE_LABELS[task.taskType as keyof typeof TASK_TYPE_LABELS] ?? task.taskType
              }
              title="类型变更走独立端点（高危，需要二次确认）"
            />
          ) : (
            <Select value={taskType} onValueChange={setTaskType}>
              <SelectTrigger id="task-type" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {TASK_TYPES.map((type) => (
                  <SelectItem key={type} value={type}>
                    {TASK_TYPE_LABELS[type]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </div>

        <div className="space-y-2">
          <Label htmlFor="task-priority">优先级</Label>
          <Select
            value={form.watch("priority")}
            disabled={priorities.unavailable}
            onValueChange={(value) => form.setValue("priority", value)}
          >
            <SelectTrigger id="task-priority" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>不修改 / 未设置</SelectItem>
              {priorities.options.map((option) => (
                <SelectItem key={option.code} value={option.code}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {priorities.unavailable ? (
            <p className="text-xs text-muted-foreground">优先级选项加载失败</p>
          ) : null}
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearPriority")} />
              清空优先级
            </label>
          ) : null}
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="task-severity">严重程度</Label>
          <Select
            value={form.watch("severity")}
            onValueChange={(value) => form.setValue("severity", value)}
          >
            <SelectTrigger id="task-severity" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>未设置</SelectItem>
              {TASK_SEVERITIES.map((sev) => (
                <SelectItem key={sev} value={sev}>
                  {TASK_SEVERITY_LABELS[sev]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearSeverity")} />
              清空严重程度
            </label>
          ) : null}
        </div>

        <div className="space-y-2">
          <Label htmlFor="task-resolution">解决结论</Label>
          <Select
            value={form.watch("resolution")}
            onValueChange={(value) => form.setValue("resolution", value)}
          >
            <SelectTrigger id="task-resolution" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>未设置</SelectItem>
              {TASK_RESOLUTIONS.map((res) => (
                <SelectItem key={res} value={res}>
                  {TASK_RESOLUTION_LABELS[res]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearResolution")} />
              清空解决结论
            </label>
          ) : null}
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor="task-project">
          项目 {editing ? null : <span className="text-destructive">*</span>}
        </Label>
        {editing ? (
          <Input
            id="task-project"
            readOnly
            disabled
            value={`项目 #${task.projectId}`}
            title="更新接口不接受 projectId：换项目会改变任务的可见性归属"
          />
        ) : (
          <Select
            value={projectId === null ? UNSET : String(projectId)}
            onValueChange={(value) => setProjectId(value === UNSET ? null : Number(value))}
          >
            <SelectTrigger id="task-project" className="w-full">
              <SelectValue placeholder="请选择项目" />
            </SelectTrigger>
            <SelectContent>
              {visibleProjects.projects.map((project) => (
                <SelectItem key={project.id} value={String(project.id)}>
                  {project.code} · {project.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
        {!editing && visibleProjects.possiblyTruncated ? (
          <p className="text-xs text-muted-foreground">
            仅显示最近更新的前 {visibleProjects.projects.length} 个项目
          </p>
        ) : null}
        {!editing && selectedProjectRoleInsufficient ? (
          <p className="text-xs text-destructive">
            你在「{selectedProject?.name}」里不是成员（或只有查看权限），后端会拒绝创建
            （任务创建要求项目成员及以上）。请换一个项目，或先让项目负责人把你加为成员。
          </p>
        ) : null}
      </div>

      {!editing ? (
        <div className="space-y-2">
          <Label htmlFor="task-parent">父任务</Label>
          <TaskParentSelect
            id="task-parent"
            projectId={projectId}
            currentTaskId={null}
            value={parentId}
            allowRoot
            rootLabel="无父任务（顶层）"
            onChange={setParentId}
          />
        </div>
      ) : null}

      <div className="space-y-2">
        <Label htmlFor="task-assignee">
          负责人 {editing ? null : <span className="text-muted-foreground">（可选）</span>}
        </Label>
        {editing ? (
          <>
            <Input
              id="task-assignee"
              readOnly
              disabled
              value={
                task.assigneeEmployeeId === null
                  ? "未设置负责人"
                  : `员工 #${task.assigneeEmployeeId}`
              }
              title="分配负责人走独立端点与独立权限点（task:assign）"
            />
            {!task.assigneeActive ? (
              <p className="text-xs text-destructive">
                当前负责人已不在项目内，建议改派给在职成员。
              </p>
            ) : null}
          </>
        ) : (
          <TaskAssigneeSelect
            id="task-assignee"
            projectId={projectId}
            value={assigneeEmployeeId}
            onChange={setAssigneeEmployeeId}
            emptyOptionLabel="暂不指定负责人"
          />
        )}
      </div>

      <div className="space-y-2">
        <Label htmlFor="task-cycle">迭代</Label>
        <TaskCycleSelect
          id="task-cycle"
          projectId={editing ? task.projectId : projectId}
          value={cycleId}
          onChange={setCycleId}
          emptyOptionLabel={editing ? "不修改迭代" : "不加入迭代"}
        />
        {editing ? (
          <label className="flex items-center gap-2 text-xs text-muted-foreground">
            <input type="checkbox" {...form.register("clearCycle")} />
            移出当前迭代
          </label>
        ) : null}
      </div>

      <div className="grid gap-4 sm:grid-cols-3">
        <div className="space-y-2">
          <Label htmlFor="task-due-date">截止日期</Label>
          <Input id="task-due-date" type="date" {...form.register("dueDate")} className="w-full" />
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearDueDate")} />
              清空截止日期
            </label>
          ) : null}
        </div>

        <div className="space-y-2">
          <Label htmlFor="task-estimated-hours">预估工时</Label>
          <Input
            id="task-estimated-hours"
            inputMode="decimal"
            {...form.register("estimatedHours")}
            placeholder="如 8.5"
            className="w-full"
          />
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearEstimatedHours")} />
              清空预估工时
            </label>
          ) : null}
        </div>

        <div className="space-y-2">
          <Label htmlFor="task-story-points">故事点</Label>
          <Input
            id="task-story-points"
            inputMode="numeric"
            {...form.register("storyPoints")}
            placeholder="如 5"
            className="w-full"
          />
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearStoryPoints")} />
              清空故事点
            </label>
          ) : null}
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor="task-environment">复现环境</Label>
        <Input
          id="task-environment"
          {...form.register("environment")}
          placeholder="如 Production / Chrome 130 / JDK 21"
        />
      </div>

      <div className="space-y-2">
        <Label htmlFor="task-reproduction-steps">复现步骤</Label>
        <MarkdownEditor
          id="task-reproduction-steps"
          value={form.watch("reproductionSteps")}
          onChange={(next) => form.setValue("reproductionSteps", next, { shouldValidate: true })}
          minHeightClass="min-h-24"
          placeholder="1. 前置条件&#10;2. 操作步骤&#10;3. 预期与实际结果"
        />
      </div>

      {mutationError !== null && mutationError !== undefined ? (
        <div className="space-y-2 rounded-lg border border-destructive/40 bg-destructive/5 p-3">
          <p className="text-sm text-destructive">{describeTaskError(mutationError)}</p>

          {conflict ? (
            <p className="text-xs text-muted-foreground">请关闭对话框、刷新页面后再试。</p>
          ) : null}

          {mutationError instanceof ApiError ? (
            <p className="text-xs text-muted-foreground">
              错误码 {mutationError.code}
              {mutationError.traceId ? ` · 追踪号 ${mutationError.traceId}` : ""}
            </p>
          ) : null}
        </div>
      ) : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button type="submit" disabled={submitting || (!editing && !canSubmitCreate)}>
          {submitting ? "保存中…" : editing ? "保存修改" : createLabel}
        </Button>
      </DialogFooter>
    </form>
  );
}
