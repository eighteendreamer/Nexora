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
import { useErrorToast } from "@/lib/use-error-toast";

import { useUpdateRequirement } from "../hooks/use-requirement-mutations";
import { useRequirementPriorities } from "../hooks/use-requirement-priorities";
import { useCreateRequirement } from "../hooks/use-requirements";
import { useRequirementTemplates } from "../hooks/use-requirement-templates";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import { roleAtLeastOrGovernor } from "../permissions";
import {
  addDaysFromToday,
  buildUpdatePayload,
  describeRequirementError,
  displayProjectName,
  isConcurrentModification,
  toDateInput,
} from "../lib/requirement-format";
import {
  REQUIREMENT_TYPES,
  REQUIREMENT_TYPE_DEPTH,
  REQUIREMENT_TYPE_LABELS,
  type RequirementDetail,
  type RequirementTemplate,
} from "../types";

import { RequirementOwnerPicker } from "./RequirementOwnerPicker";
import { RequirementParentPicker } from "./RequirementParentPicker";

/**
 * 需求创建 / 编辑对话框（**Dialog 而不是页面**）。
 *
 * ## 为什么是 Dialog（`07-ui-pages.md` §4.6）
 *
 * | 理由 | 说明 |
 * |---|---|
 * | 创建是**高频动作** | Dialog 不离开当前列表上下文，创建完立刻能在列表里看到 |
 * | 编辑**需要看到原上下文** | 独立页面会让「编辑时看不到评论 / 附件」 |
 *
 * ## 三个不能省的规则
 *
 * ### ① 「不传」与「传 `null`」的区别（契约 §3.4）
 *
 * 编辑用 `clearXxx` 标志表达「设为空」。请求体由 `buildUpdatePayload` 组装，
 * 它保证**值与标志不同时出现**——后端在命令构造之前就拒绝矛盾输入（400），
 * 且错误信息与真正原因无关。表单里四个可空字段各配一个「清空」复选框。
 *
 * ### ② 并发冲突**保留用户输入**（决策 D106）
 *
 * 保存收到 409 `REQUIREMENT_CONCURRENT_MODIFICATION` 时：
 *
 * - **不关闭对话框**（关闭会让用户白填，而并发冲突不是用户的错）；
 * - 给出两个明确的选择：「刷新最新数据」（丢弃我的修改，关闭对话框）
 *   与「以我的修改覆盖」；
 * - 「覆盖」是**两步**：先拉取最新版本号，再点一次确认才重发
 *   （它是危险动作：会盖掉别人的修改）。**不静默重试**——后端不允许跳过版本检查。
 *
 * ⚠️ **这是一处对 M06 的有意偏离**：M06 的 `ProjectFormDialog` 对 409
 * **没有特殊处理**（任何 `ApiError` 都渲染成红字，409 与 400 呈现相同，
 * `07-ui-pages.md` §10 Q3 已查证）。本模块选择偏离，理由与 §6.2 一致
 * （「并发冲突不是用户的错」），并**如实记为不一致**，而不是「与 M06 一致」。
 *
 * ### ③ 「从模板创建」是前端预填 + 后端合并（决策 D110）
 *
 * 选中模板后用模板的默认值**预填**表单（用户可见、可改），提交时**同时带 `templateId`**：
 * 前端预填是**体验**，后端合并是**契约**（自定义字段的默认值必须经过后端校验，
 * 且绕过前端调用时也要生效）。**已填的字段不被覆盖**。
 *
 * ## 与文档的两处差异（如实记录）
 *
 * | 文档 | 本实现 | 理由 |
 * |---|---|---|
 * | 表单含「自定义字段」区块（§4.6） | **创建时**只展示「模板会预填 N 项自定义字段」；**编辑时**自定义字段在详情页的「详情」标签里编辑 | 编辑时自定义字段走独立接口（`PUT .../custom-fields`），而它的**响应不返回新的 `version`**。若与核心字段在同一次提交里改，第二次写入必然用过期版本（409）。拆开是唯一不需要额外往返的做法 |
 * | 「编辑时仅 `DRAFT` 可改项目」（D101） | 编辑时项目**只读**（任何状态） | 后端的 `UpdateRequirementRequest` **没有 `projectId` 字段**——换项目在当前接口下无法表达，它需要与 `move` 同级的高危动作 |
 *
 * ## 表单状态为什么放在内层组件
 *
 * 对话框是**复用同一个实例**的（`open` 切换），而 `useForm` 的 `defaultValues`
 * 只在挂载时生效。常见做法是用 `useEffect` 在 `open` 变化时 `reset`，
 * 但那需要 `eslint-disable react-hooks/exhaustive-deps`（`reset` 依赖
 * `defaultValues` 的引用，而它在每次渲染时都是新对象），且容易写成
 * 「重置循环」。这里改为**只在 `open` 时渲染表单主体**：主体每次打开都重新挂载，
 * 状态天然是干净的，不需要 effect，也不需要禁用 lint 规则。
 */
export interface RequirementFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 编辑时传入需求详情；创建时传 `null` / 省略。 */
  requirement?: RequirementDetail | null;
  /** 创建时的默认值（来自入口上下文：项目内页面、树节点的「添加子需求」）。 */
  defaults?: {
    projectId?: number | null;
    parentId?: number | null;
  };
  /**
   * 当前项目的负责人候选企业（创建且未选项目时由调用方兜底提供）。
   *
   * 编辑模式与「已选定项目」时不需要它——那时从可见项目列表里解析。
   */
  fallbackOrganizationId?: number | null;
  /**
   * 拉取最新的需求版本号（并发冲突时「以我的修改覆盖」用）。
   *
   * 返回 `null` 表示拿不到（例如详情已被删除）。不传时「覆盖」按钮不可用。
   */
  fetchLatestVersion?: () => Promise<number | null>;
}

const formSchema = z.object({
  title: z.string().min(1, "请填写标题").max(256, "标题不能超过 256 个字符"),
  description: z.string().max(20000, "正文不能超过 20000 个字符"),
  clearDescription: z.boolean(),
  priority: z.string(),
  clearPriority: z.boolean(),
  /** 员工标识的字符串形式；空串表示未设置。 */
  ownerEmployeeId: z.string(),
  clearOwner: z.boolean(),
  dueDate: z.string(),
  clearDueDate: z.boolean(),
  requirementType: z.string().min(1, "请选择类型"),
  acceptanceCriteria: z.string().max(10000, "验收标准不能超过 10000 个字符"),
  clearAcceptanceCriteria: z.boolean(),
  storyPoints: z.string(),
  clearStoryPoints: z.boolean(),
});

type FormValues = z.infer<typeof formSchema>;

/** 「未设置」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const UNSET = "__unset__";

const EMPTY_VALUES: FormValues = {
  title: "",
  description: "",
  clearDescription: false,
  priority: UNSET,
  clearPriority: false,
  ownerEmployeeId: "",
  clearOwner: false,
  dueDate: "",
  clearDueDate: false,
  requirementType: "STORY",
  acceptanceCriteria: "",
  clearAcceptanceCriteria: false,
  storyPoints: "",
  clearStoryPoints: false,
};

/** 由需求详情构造表单默认值（编辑模式）。 */
function toFormValues(requirement: RequirementDetail): FormValues {
  return {
    title: requirement.title,
    description: requirement.description ?? "",
    clearDescription: false,
    priority: requirement.priority ?? UNSET,
    clearPriority: false,
    ownerEmployeeId:
      requirement.ownerEmployeeId === null ? "" : String(requirement.ownerEmployeeId),
    clearOwner: false,
    dueDate: toDateInput(requirement.dueDate),
    clearDueDate: false,
    requirementType: requirement.requirementType,
    acceptanceCriteria: requirement.acceptanceCriteria ?? "",
    clearAcceptanceCriteria: false,
    storyPoints: requirement.storyPoints == null ? "" : String(requirement.storyPoints),
    clearStoryPoints: false,
  };
}

/** 外层：只负责对话框外壳与「打开时挂载表单主体」。 */
export function RequirementFormDialog({
  open,
  onOpenChange,
  requirement = null,
  defaults,
  fallbackOrganizationId = null,
  fetchLatestVersion,
}: RequirementFormDialogProps) {
  const editing = requirement !== null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "编辑需求" : "新建需求"}</DialogTitle>
        </DialogHeader>

        {/* 只在打开时挂载：关闭即卸载，下次打开时表单状态天然是干净的 */}
        {open ? (
          <RequirementFormBody
            requirement={requirement}
            defaults={defaults}
            fallbackOrganizationId={fallbackOrganizationId}
            fetchLatestVersion={fetchLatestVersion}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

interface RequirementFormBodyProps {
  requirement: RequirementDetail | null;
  defaults?: { projectId?: number | null; parentId?: number | null };
  fallbackOrganizationId: number | null;
  fetchLatestVersion?: () => Promise<number | null>;
  onClose: () => void;
}

function RequirementFormBody({
  requirement,
  defaults,
  fallbackOrganizationId,
  fetchLatestVersion,
  onClose,
}: RequirementFormBodyProps) {
  const editing = requirement !== null;

  const create = useCreateRequirement();
  const update = useUpdateRequirement(requirement?.id ?? 0);
  const priorities = useRequirementPriorities();
  const visibleProjects = useVisibleProjects();
  const templates = useRequirementTemplates(
    { projectId: editing ? undefined : (defaults?.projectId ?? undefined) },
    !editing,
  );

  const [projectId, setProjectId] = useState<number | null>(
    requirement?.projectId ?? defaults?.projectId ?? null,
  );
  const [parentId, setParentId] = useState<number | null>(
    requirement?.parentId ?? defaults?.parentId ?? null,
  );
  const [templateId, setTemplateId] = useState<number | null>(null);
  /** 「以我的修改覆盖」拿到的版本号；`null` 表示仍用详情里的版本。 */
  const [overrideVersion, setOverrideVersion] = useState<number | null>(null);
  const [overrideArmed, setOverrideArmed] = useState(false);
  const [fetchingVersion, setFetchingVersion] = useState(false);

  const form = useForm<FormValues>({
    resolver: zodResolver(formSchema),
    defaultValues: requirement === null ? EMPTY_VALUES : toFormValues(requirement),
  });

  // 负责人候选企业：允许未关联项目的草稿在编辑时绑定项目，因此统一按当前选择的 projectId 解析
  const canBindDraftProject =
    editing &&
    requirement !== null &&
    requirement.status === "DRAFT" &&
    requirement.projectId === null;
  const effectiveProjectId =
    editing && !canBindDraftProject ? (requirement?.projectId ?? null) : projectId;
  const selectedProject = visibleProjects.projects.find(
    (project) => project.id === effectiveProjectId,
  );
  const organizationId = selectedProject?.organizationId ?? fallbackOrganizationId;

  /**
   * 选中的项目里「我的角色」是否不足以创建需求。
   *
   * 创建需求要求**项目成员及以上**（后端 `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`）。
   * `ProjectListItem.myRole` 是「我的真实成员角色」，不是成员时为 `null`；
   * 但数据范围为 `ALL` 的**治理者**（决策 D78）在后端等同 `OWNER`，
   * 因此必须用 `roleAtLeastOrGovernor(..., governor)` 判定——否则对治理者会**误报**
   * 「后端会拒绝创建」，而实际上后端会放行（O-25 遗留，2026-09-26 修复）。
   *
   * 列表项自本次起带 `governor`（与详情响应同源，均取自 `ProjectAccessGuard.governor()`），
   * 因此这里不必再去调一次详情接口。
   *
   * 它仍**只提示、不拦**（不禁用提交按钮）：真正的判定在后端，
   * 前端提前提示的理由是这个错误**必然发生**，让用户填完一整张表单再被拒是最差的顺序。
   */
  const selectedProjectRoleInsufficient =
    selectedProject !== undefined &&
    !roleAtLeastOrGovernor(selectedProject.myRole, "MEMBER", selectedProject.governor);

  const mutationError = create.error ?? update.error;
  const submitting = create.isPending || update.isPending;
  const concurrent = isConcurrentModification(mutationError);

  // 保存失败走全局提示：对话框里不再内联红字（2026-12-17 口径）。
  // 并发冲突的处理入口仍留在原处（它是一组按钮，不是一句提示）。
  useErrorToast(
    mutationError,
    mutationError !== null && mutationError !== undefined
      ? describeRequirementError(mutationError)
      : undefined,
    {
      id: "requirement-form:save",
      description:
        mutationError instanceof ApiError
          ? `错误码 ${mutationError.code}${mutationError.traceId ? ` · 追踪号 ${mutationError.traceId}` : ""}`
          : undefined,
    },
  );

  const applyTemplate = (template: RequirementTemplate) => {
    setTemplateId(template.id);
    // **已填的字段不覆盖**（决策 D110 的「用户输入优先」）
    if (form.getValues("requirementType") === "STORY" && template.defaultType !== null) {
      form.setValue("requirementType", template.defaultType);
    }
    if (form.getValues("priority") === UNSET && template.defaultPriority !== null) {
      form.setValue("priority", template.defaultPriority);
    }
    if (form.getValues("ownerEmployeeId") === "" && template.defaultOwnerEmployeeId !== null) {
      form.setValue("ownerEmployeeId", String(template.defaultOwnerEmployeeId));
    }
    if (form.getValues("dueDate") === "" && template.defaultDueOffsetDays !== null) {
      form.setValue("dueDate", addDaysFromToday(template.defaultDueOffsetDays));
    }
  };

  const submit = form.handleSubmit(async (values) => {
    try {
      if (editing && requirement !== null) {
        await update.mutateAsync(
          buildUpdatePayload(
            {
              title: values.title,
              description: values.description,
              clearDescription: values.clearDescription,
              priority: values.priority === UNSET ? "" : values.priority,
              clearPriority: values.clearPriority,
              ownerEmployeeId:
                values.ownerEmployeeId === "" ? null : Number(values.ownerEmployeeId),
              clearOwner: values.clearOwner,
              dueDate: values.dueDate,
              clearDueDate: values.clearDueDate,
              requirementType: values.requirementType,
              projectId: canBindDraftProject ? projectId : undefined,
              acceptanceCriteria: values.acceptanceCriteria,
              clearAcceptanceCriteria: values.clearAcceptanceCriteria,
              storyPoints: values.storyPoints,
              clearStoryPoints: values.clearStoryPoints,
            },
            requirement,
            overrideVersion ?? requirement.version,
          ),
        );
        onClose();
        return;
      }

      const spRaw = values.storyPoints.trim();
      const spValue =
        spRaw !== "" &&
        Number.isInteger(Number(spRaw)) &&
        Number(spRaw) >= 0 &&
        Number(spRaw) <= 1000
          ? Number(spRaw)
          : null;

      await create.mutateAsync({
        projectId,
        title: values.title.trim(),
        description: values.description.trim() === "" ? null : values.description.trim(),
        requirementType: values.requirementType,
        priority: values.priority === UNSET ? null : values.priority,
        parentId,
        ownerEmployeeId: values.ownerEmployeeId === "" ? null : Number(values.ownerEmployeeId),
        dueDate: values.dueDate.trim() === "" ? null : values.dueDate,
        templateId,
        acceptanceCriteria:
          values.acceptanceCriteria.trim() === "" ? null : values.acceptanceCriteria.trim(),
        storyPoints: spValue,
      });
      onClose();
    } catch {
      // 错误已写入 mutation.error，由全局提示统一展示
    }
  });

  const errors = form.formState.errors;
  const templateItems = templates.data?.data.items ?? [];
  const selectedTemplate = templateItems.find((item) => item.id === templateId);

  return (
    <form className="space-y-4" onSubmit={submit}>
      <div className="space-y-2">
        <Label htmlFor="requirement-title">
          标题 <span className="text-destructive">*</span>
        </Label>
        <Input
          id="requirement-title"
          {...form.register("title")}
          aria-invalid={errors.title !== undefined}
          placeholder="一句话说清要做什么"
        />
        {errors.title ? <p className="text-xs text-destructive">{errors.title.message}</p> : null}
      </div>

      <div className="space-y-2">
        <Label htmlFor="requirement-description">正文</Label>
        <MarkdownEditor
          id="requirement-description"
          value={form.watch("description")}
          onChange={(next) => form.setValue("description", next, { shouldValidate: true })}
          minHeightClass="min-h-32"
          placeholder="背景、目标、验收标准……（支持 Markdown 与预览）"
        />
        {errors.description ? (
          <p className="text-xs text-destructive">{errors.description.message}</p>
        ) : null}
        {editing ? (
          <label className="flex items-center gap-2 text-xs text-muted-foreground">
            <input type="checkbox" {...form.register("clearDescription")} />
            清空正文
          </label>
        ) : null}
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="requirement-type">
            类型 <span className="text-destructive">*</span>
          </Label>
          <Select
            value={form.watch("requirementType")}
            onValueChange={(value) => form.setValue("requirementType", value)}
          >
            <SelectTrigger id="requirement-type" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {REQUIREMENT_TYPES.map((type) => (
                <SelectItem key={type} value={type}>
                  {REQUIREMENT_TYPE_LABELS[type]}（通常在第 {REQUIREMENT_TYPE_DEPTH[type] + 1} 层）
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="space-y-2">
          <Label htmlFor="requirement-priority">优先级</Label>
          <Select
            value={form.watch("priority")}
            disabled={priorities.unavailable}
            onValueChange={(value) => form.setValue("priority", value)}
          >
            <SelectTrigger id="requirement-priority" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>未设置</SelectItem>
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

      <div className="space-y-2">
        <Label htmlFor="requirement-project">项目</Label>
        {editing && !canBindDraftProject ? (
          <Input
            id="requirement-project"
            readOnly
            disabled
            value={displayProjectName(
              requirement?.projectId ?? null,
              requirement?.projectName ?? null,
            )}
            title="已关联项目的需求不可通过基本信息编辑更换所属项目"
          />
        ) : (
          <Select
            value={projectId === null ? UNSET : String(projectId)}
            onValueChange={(value) => setProjectId(value === UNSET ? null : Number(value))}
          >
            <SelectTrigger id="requirement-project" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>不关联项目（草稿可以留空）</SelectItem>
              {visibleProjects.projects.map((project) => (
                <SelectItem key={project.id} value={String(project.id)}>
                  {project.code} · {project.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
        {(!editing || canBindDraftProject) && visibleProjects.possiblyTruncated ? (
          <p className="text-xs text-muted-foreground">
            仅显示最近更新的前 {visibleProjects.projects.length} 个项目
          </p>
        ) : null}
        {(!editing || canBindDraftProject) && selectedProjectRoleInsufficient ? (
          <p className="text-xs text-destructive">
            你在「{selectedProject?.name}」里不是成员（或只有查看权限），
            {editing
              ? "后端会拒绝绑定该项目（需要项目成员及以上）。"
              : "后端会拒绝创建（需求创建要求项目成员及以上）。"}
            请换一个项目，或先让项目负责人把你加为成员。
          </p>
        ) : null}
      </div>

      {!editing ? (
        <div className="space-y-2">
          <Label htmlFor="requirement-parent">父需求</Label>
          <RequirementParentPicker
            id="requirement-parent"
            projectId={projectId}
            currentRequirementId={null}
            value={parentId}
            allowRoot
            rootLabel="无父需求（顶层）"
            onChange={setParentId}
          />
        </div>
      ) : null}

      <div className="space-y-2">
        <Label htmlFor="requirement-owner">负责人</Label>
        <RequirementOwnerPicker
          id="requirement-owner"
          organizationId={organizationId}
          value={
            form.watch("ownerEmployeeId") === "" ? null : Number(form.watch("ownerEmployeeId"))
          }
          onChange={(employeeId) =>
            form.setValue("ownerEmployeeId", employeeId === null ? "" : String(employeeId))
          }
          emptyOptionLabel="未设置负责人"
        />
        {editing ? (
          <label className="flex items-center gap-2 text-xs text-muted-foreground">
            <input type="checkbox" {...form.register("clearOwner")} />
            清空负责人
          </label>
        ) : null}
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="requirement-due-date">截止日期</Label>
          <Input
            id="requirement-due-date"
            type="date"
            {...form.register("dueDate")}
            className="w-full"
          />
          {editing ? (
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearDueDate")} />
              清空截止日期
            </label>
          ) : null}
        </div>

        <div className="space-y-2">
          <Label htmlFor="requirement-story-points">故事点</Label>
          <Input
            id="requirement-story-points"
            inputMode="numeric"
            {...form.register("storyPoints")}
            placeholder="如 8"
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
        <Label htmlFor="requirement-acceptance-criteria">验收标准</Label>
        <MarkdownEditor
          id="requirement-acceptance-criteria"
          value={form.watch("acceptanceCriteria")}
          onChange={(next) => form.setValue("acceptanceCriteria", next, { shouldValidate: true })}
          minHeightClass="min-h-24"
          placeholder="Given / When / Then 或条目化验收条件（支持 Markdown 清单）"
        />
        {editing ? (
          <label className="flex items-center gap-2 text-xs text-muted-foreground">
            <input type="checkbox" {...form.register("clearAcceptanceCriteria")} />
            清空验收标准
          </label>
        ) : null}
      </div>

      {!editing ? (
        <div className="space-y-2 rounded-lg border p-3">
          <Label htmlFor="requirement-template">从模板创建</Label>
          <Select
            value={templateId === null ? UNSET : String(templateId)}
            disabled={templates.isLoading}
            onValueChange={(value) => {
              if (value === UNSET) {
                setTemplateId(null);
                return;
              }
              const template = templateItems.find((item) => item.id === Number(value));
              if (template !== undefined) {
                applyTemplate(template);
              }
            }}
          >
            <SelectTrigger id="requirement-template" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>不使用模板</SelectItem>
              {templateItems.map((template) => (
                <SelectItem key={template.id} value={String(template.id)}>
                  {template.name}
                  {template.projectId === null ? "（租户级）" : "（项目级）"}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {selectedTemplate !== undefined &&
          Object.keys(selectedTemplate.defaultCustomFields).length > 0 ? (
            <p className="text-xs text-muted-foreground">
              包含 {Object.keys(selectedTemplate.defaultCustomFields).length} 项自定义字段默认值
            </p>
          ) : null}
        </div>
      ) : null}

      {/* 保存失败的提示在全局 toast 里（见组件顶部的 useErrorToast）；
          并发冲突这一组「怎么处理」的按钮仍留在原处 —— 它是操作入口，不是一句提示。 */}
      {concurrent ? (
        <div className="space-y-2 rounded-lg border p-3">
          <div className="space-y-2">
            <p className="text-xs text-muted-foreground">
              你的输入<strong>仍在表单里</strong>，没有丢失。请选择如何处理：
            </p>
            <div className="flex flex-wrap gap-2">
              <Button type="button" variant="outline" size="sm" onClick={onClose}>
                刷新最新数据（放弃我的修改）
              </Button>

              {overrideArmed ? (
                <Button
                  type="button"
                  variant="destructive"
                  size="sm"
                  disabled={submitting}
                  onClick={() => void submit()}
                >
                  确认覆盖并重新提交
                </Button>
              ) : (
                <Button
                  type="button"
                  variant="destructive"
                  size="sm"
                  disabled={fetchingVersion || fetchLatestVersion === undefined}
                  title={
                    fetchLatestVersion === undefined
                      ? "当前上下文无法获取最新版本号，请关闭后刷新页面再试"
                      : "会先读取最新版本号，然后需要你再确认一次"
                  }
                  onClick={() => {
                    if (fetchLatestVersion === undefined) {
                      return;
                    }
                    setFetchingVersion(true);
                    void fetchLatestVersion()
                      .then((latest) => {
                        if (latest === null) {
                          return;
                        }
                        setOverrideVersion(latest);
                        setOverrideArmed(true);
                      })
                      .finally(() => setFetchingVersion(false));
                  }}
                >
                  {fetchingVersion ? "读取最新版本…" : "以我的修改覆盖"}
                </Button>
              )}
            </div>
          </div>
        </div>
      ) : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button type="submit" disabled={submitting}>
          {submitting ? "保存中…" : editing ? "保存修改" : "创建需求"}
        </Button>
      </DialogFooter>
    </form>
  );
}
