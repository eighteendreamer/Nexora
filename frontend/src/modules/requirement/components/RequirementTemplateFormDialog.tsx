import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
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

import { useRequirementPriorities } from "../hooks/use-requirement-priorities";
import {
  useCreateRequirementTemplate,
  useUpdateRequirementTemplate,
} from "../hooks/use-requirement-templates";
import { useVisibleProjects } from "../hooks/use-visible-projects";
import { describeRequirementError, isConcurrentModification } from "../lib/requirement-format";
import {
  REQUIREMENT_TYPES,
  REQUIREMENT_TYPE_DEPTH,
  REQUIREMENT_TYPE_LABELS,
  type RequirementTemplate,
} from "../types";

import { RequirementOwnerPicker } from "./RequirementOwnerPicker";
import { RequirementTextarea } from "./RequirementTextarea";

/**
 * 模板创建 / 编辑对话框。
 *
 * ## 作用域必须能区分「租户级」与「没选」（`07-ui-pages.md` §4.3）
 *
 * `projectId = null` 是一个**有意义的取值**（租户级模板），不是「未填」。
 * 因此用一个可为空的 `Select` 表达它是错的——它无法区分两者。
 * 这里用两个**原生单选按钮**（`租户级` / `指定项目`）+ 条件渲染的项目选择器，
 * 并把它作为 `projectProvided = true` 的来源：创建时**恒定显式提供**
 * （后端在未提供该标志时按「漏填」处理并返回 400）。
 *
 * ## 编辑时归属项目**只读**（契约 §10.2 / 实现一致）
 *
 * 后端领域模型的 `update(...)` 不接受 `projectId`，传不同值返回 400
 * （而不是静默忽略——静默忽略会让用户以为改成功了）。因此编辑模式**不发**
 * `projectId` / `projectProvided`，界面上只读展示当前归属。
 *
 * ## ⚠️ 更新时必须**原样回传** `defaultCustomFields`，否则默认值会被清空
 *
 * 这是本表单最容易造成**静默数据丢失**的一点，必须写清：
 * 后端的 `normalizeCustomFields(null)` 返回 **空 Map**，而不是「保持不变」
 * （`RequirementTemplateCommandService:247`）。也就是说 `PATCH` 请求里
 * **不出现** `defaultCustomFields` 等价于「把所有默认值清空」。
 *
 * 因此编辑提交时把 `template.defaultCustomFields` **原样带回**。
 * 本表单不提供编辑这些默认值的控件（理由见下），但**必须保住它们**。
 *
 * ## 为什么表单里没有「自定义字段默认值」与「停用」两个控件
 *
 * | 缺失的控件 | 原因 |
 * |---|---|
 * | 自定义字段默认值 | 模板表单里拿不到字段定义：`GET /requirements/{id}/custom-fields` 需要一条具体需求，而模板不属于任何需求。硬编码字段 id 是不可能的（定义由 M04 维护、会变）。**后端保存时也不校验这些取值**（契约 §10.2 注明「创建需求时才校验」），所以「能填但填错」的界面只会制造无效数据 |
 * | 「停用」开关 | `enabled` 在接口上是可写的，但仓储的列表恒定过滤 `enabled = TRUE`，**没有任何接口能列出已停用的模板**（传 `enabled=false` 直接 400）。因此「停用」在界面上是**单向操作**：停用之后再也找不到它，也就无法重新启用。提供这个开关等于给用户一个不可逆的陷阱。这里不提供，并如实说明；后端能力仍在（需要时可由管理员直接调接口） |
 *
 * ## 并发冲突（决策 D106）
 *
 * 模板也是乐观锁（`version` 必填）。版本不匹配时后端返回 409
 * `REQUIREMENT_CONCURRENT_MODIFICATION`。与需求编辑同一取舍：
 * **不关闭对话框、不静默重试**，用户输入保留；提示冲突并说明「关闭后重新打开
 * 即可看到最新内容，你的输入不会被自动提交」。
 * 模板没有「以我的修改覆盖」这条路径——后端不允许跳过版本检查，
 * 而模板是**共享配置**，静默覆盖别人刚改的默认值影响面更大。
 */
export interface RequirementTemplateFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 编辑时传入模板；创建时传 `null` / 省略。 */
  template?: RequirementTemplate | null;
  /** 创建时的默认作用域（项目内页面可传入，让新模板默认挂在该项目下）。 */
  defaults?: {
    projectId?: number | null;
  };
}

/** 「不预设」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const UNSET = "__unset__";

/** 作用域的界面取值（不是后端的字段，只用于表单内部）。 */
const SCOPE_TENANT = "TENANT";
const SCOPE_PROJECT = "PROJECT";

const formSchema = z
  .object({
    name: z.string().min(1, "请填写模板名").max(128, "模板名不能超过 128 个字符"),
    description: z.string().max(2000, "模板说明不能超过 2000 个字符"),
    scope: z.string(),
    projectId: z.string(),
    defaultType: z.string(),
    defaultPriority: z.string(),
    defaultOwnerEmployeeId: z.string(),
    defaultDueOffsetDays: z.string(),
  })
  .refine((values) => values.scope !== SCOPE_PROJECT || values.projectId !== UNSET, {
    path: ["projectId"],
    message: "请选择归属项目",
  })
  .refine(
    (values) => {
      const raw = values.defaultDueOffsetDays.trim();
      if (raw === "") {
        return true;
      }
      const days = Number(raw);
      return Number.isInteger(days) && days >= 0 && days <= 365;
    },
    { path: ["defaultDueOffsetDays"], message: "请填 0–365 之间的整数天数" },
  );

type FormValues = z.infer<typeof formSchema>;

export function RequirementTemplateFormDialog({
  open,
  onOpenChange,
  template = null,
  defaults,
}: RequirementTemplateFormDialogProps) {
  const editing = template !== null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "编辑需求模板" : "新建需求模板"}</DialogTitle>
          <DialogDescription>
            模板为新建需求预填默认值（类型 / 优先级 / 负责人 / 截止日 / 自定义字段）。
            {editing ? "已用该模板创建的需求不受影响。" : "创建需求时可选，也可以不用模板。"}
          </DialogDescription>
        </DialogHeader>

        {/* 只在打开时挂载：关闭即卸载，表单状态天然是干净的（同 RequirementFormDialog） */}
        {open ? (
          <RequirementTemplateFormBody
            template={template}
            defaults={defaults}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

/** 表单主体：持有全部状态与 mutation。 */
function RequirementTemplateFormBody({
  template,
  defaults,
  onClose,
}: {
  template: RequirementTemplate | null;
  defaults?: { projectId?: number | null };
  onClose: () => void;
}) {
  const editing = template !== null;
  const create = useCreateRequirementTemplate();
  const update = useUpdateRequirementTemplate();
  const priorities = useRequirementPriorities();
  const visibleProjects = useVisibleProjects();

  const initialProjectId = template?.projectId ?? defaults?.projectId ?? null;

  const form = useForm<FormValues>({
    resolver: zodResolver(formSchema),
    defaultValues: {
      name: template?.name ?? "",
      description: template?.description ?? "",
      scope: initialProjectId === null ? SCOPE_TENANT : SCOPE_PROJECT,
      projectId: initialProjectId === null ? UNSET : String(initialProjectId),
      defaultType: template?.defaultType ?? UNSET,
      defaultPriority: template?.defaultPriority ?? UNSET,
      defaultOwnerEmployeeId:
        template?.defaultOwnerEmployeeId === null || template?.defaultOwnerEmployeeId === undefined
          ? ""
          : String(template.defaultOwnerEmployeeId),
      defaultDueOffsetDays:
        template?.defaultDueOffsetDays === null || template?.defaultDueOffsetDays === undefined
          ? ""
          : String(template.defaultDueOffsetDays),
    },
  });

  const [submitting, setSubmitting] = useState(false);
  const scope = form.watch("scope");
  const projectIdValue = form.watch("projectId");
  const errors = form.formState.errors;

  const mutationError = create.error ?? update.error;
  const concurrent = isConcurrentModification(mutationError);

  /**
   * 默认负责人的候选企业。
   *
   * 模板的响应里**没有** `organizationId`，而员工列表接口需要它。
   * 唯一可用的来源是可见项目（`ProjectListItem.organizationId`）：
   * 指定项目时用该项目的企业，租户级时用第一个可见项目的企业。
   * 一个都拿不到时传 `null`，选择器会自行禁用并说明原因——
   * 不去猜一个企业标识（猜错会列出别家企业的员工）。
   */
  const selectedProject = visibleProjects.projects.find(
    (item) => String(item.id) === projectIdValue,
  );
  const fallbackOrganizationId = visibleProjects.projects[0]?.organizationId ?? null;
  const organizationId = selectedProject?.organizationId ?? fallbackOrganizationId;

  const submit = form.handleSubmit(async (values) => {
    setSubmitting(true);
    try {
      const offsetRaw = values.defaultDueOffsetDays.trim();
      const payload = {
        name: values.name.trim(),
        description: values.description.trim() === "" ? null : values.description.trim(),
        defaultType: values.defaultType === UNSET ? null : values.defaultType,
        defaultPriority: values.defaultPriority === UNSET ? null : values.defaultPriority,
        defaultOwnerEmployeeId:
          values.defaultOwnerEmployeeId === "" ? null : Number(values.defaultOwnerEmployeeId),
        defaultDueOffsetDays: offsetRaw === "" ? null : Number(offsetRaw),
      };

      if (editing && template !== null) {
        await update.mutateAsync({
          templateId: template.id,
          payload: {
            ...payload,
            // ⚠️ 原样回传：不传等于「清空所有默认值」（后端 normalizeCustomFields(null) → 空 Map）。
            defaultCustomFields: template.defaultCustomFields,
            // 归属项目不可变更：不发 projectId / projectProvided。
            version: template.version,
          },
        });
      } else {
        await create.mutateAsync({
          ...payload,
          projectId: values.scope === SCOPE_PROJECT ? Number(values.projectId) : null,
          // 恒定显式提供：后端未提供该标志时按「漏填项目」处理并返回 400。
          projectProvided: true,
          // 新模板没有默认自定义字段；这里显式给空 Map，语义比省略更清楚。
          defaultCustomFields: {},
        });
      }
      onClose();
    } catch {
      // 错误由 mutation 的 error 渲染，这里只需要不关闭对话框（保留用户输入）。
    } finally {
      setSubmitting(false);
    }
  });

  return (
    <form className="space-y-4" onSubmit={submit}>
      <div className="space-y-2">
        <Label htmlFor="template-name">
          模板名 <span className="text-destructive">*</span>
        </Label>
        <Input
          id="template-name"
          {...form.register("name")}
          aria-invalid={errors.name !== undefined}
          placeholder="例如：标准需求模板"
        />
        {errors.name ? <p className="text-xs text-destructive">{errors.name.message}</p> : null}
      </div>

      <div className="space-y-2">
        <Label htmlFor="template-description">模板说明</Label>
        <RequirementTextarea
          id="template-description"
          {...form.register("description")}
          placeholder="说明这个模板适合什么场景（纯文本）"
        />
        {errors.description ? (
          <p className="text-xs text-destructive">{errors.description.message}</p>
        ) : null}
      </div>

      <fieldset className="space-y-2 rounded-lg border p-3">
        <legend className="px-1 text-sm font-medium">作用域</legend>

        {editing ? (
          <div className="space-y-1">
            <p className="text-sm">
              {template?.projectId === null
                ? "租户级（所有项目可用）"
                : `项目：${selectedProject?.name ?? `#${template?.projectId}`}`}
            </p>
            <p className="text-xs text-muted-foreground">
              归属项目<strong>不可变更</strong>
              ：后端不接受该字段的修改（传不同值会返回 400，而不是静默忽略）。
              需要另一个作用域时请新建一个模板。
            </p>
          </div>
        ) : (
          <div className="space-y-3">
            <div className="space-y-2">
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="radio"
                  name="template-scope"
                  value={SCOPE_TENANT}
                  checked={scope === SCOPE_TENANT}
                  onChange={() => {
                    form.setValue("scope", SCOPE_TENANT);
                    form.setValue("projectId", UNSET);
                  }}
                />
                租户级（所有项目可用）
              </label>
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="radio"
                  name="template-scope"
                  value={SCOPE_PROJECT}
                  checked={scope === SCOPE_PROJECT}
                  onChange={() => form.setValue("scope", SCOPE_PROJECT)}
                />
                指定项目
              </label>
            </div>

            {scope === SCOPE_PROJECT ? (
              <div className="space-y-2">
                <Label htmlFor="template-project">归属项目</Label>
                <Select
                  value={projectIdValue}
                  disabled={visibleProjects.isLoading}
                  onValueChange={(value) =>
                    form.setValue("projectId", value, { shouldValidate: true })
                  }
                >
                  <SelectTrigger id="template-project" className="w-full">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={UNSET}>请选择项目</SelectItem>
                    {visibleProjects.projects.map((project) => (
                      <SelectItem key={project.id} value={String(project.id)}>
                        {project.code} · {project.name}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                {errors.projectId ? (
                  <p className="text-xs text-destructive">{errors.projectId.message}</p>
                ) : null}
                <p className="text-xs text-muted-foreground">
                  只列出可见的、未归档的项目。项目级模板对该项目的成员可见（与租户级模板一起出现在可选列表里）。
                </p>
              </div>
            ) : (
              <p className="text-xs text-muted-foreground">
                「租户级」不是「没选项目」——它是一个明确的取值（
                <code className="font-mono">projectId = null</code>）， 表示所有项目都能用这个模板。
              </p>
            )}
          </div>
        )}
      </fieldset>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="template-type">默认类型</Label>
          <Select
            value={form.watch("defaultType")}
            onValueChange={(value) => form.setValue("defaultType", value)}
          >
            <SelectTrigger id="template-type" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>不预设</SelectItem>
              {REQUIREMENT_TYPES.map((type) => (
                <SelectItem key={type} value={type}>
                  {REQUIREMENT_TYPE_LABELS[type]}（通常在第 {REQUIREMENT_TYPE_DEPTH[type] + 1} 层）
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="space-y-2">
          <Label htmlFor="template-priority">默认优先级</Label>
          <Select
            value={form.watch("defaultPriority")}
            disabled={priorities.unavailable}
            onValueChange={(value) => form.setValue("defaultPriority", value)}
          >
            <SelectTrigger id="template-priority" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={UNSET}>不预设</SelectItem>
              {priorities.options.map((option) => (
                <SelectItem key={option.code} value={option.code}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {priorities.unavailable ? (
            <p className="text-xs text-muted-foreground">
              字典服务（M04）不可用，暂时不能设置默认优先级——选项来自租户的 PRIORITY 字典，
              前端不能硬编码。
            </p>
          ) : null}
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor="template-owner">默认负责人</Label>
        <RequirementOwnerPicker
          id="template-owner"
          organizationId={organizationId}
          value={
            form.watch("defaultOwnerEmployeeId") === ""
              ? null
              : Number(form.watch("defaultOwnerEmployeeId"))
          }
          onChange={(employeeId) =>
            form.setValue("defaultOwnerEmployeeId", employeeId === null ? "" : String(employeeId))
          }
          emptyOptionLabel="不预设"
        />
        <p className="text-xs text-muted-foreground">
          员工列表需要企业范围，而模板响应里没有企业标识，因此这里用可见项目所属的企业推断
          （指定项目时用该项目所属企业）。推断不出来时选择器会禁用。
        </p>
      </div>

      <div className="space-y-2">
        <Label htmlFor="template-due-offset">默认截止日</Label>
        <div className="flex items-center gap-2">
          <span className="text-sm text-muted-foreground">创建后</span>
          <Input
            id="template-due-offset"
            type="number"
            min={0}
            max={365}
            {...form.register("defaultDueOffsetDays")}
            className="w-24"
            aria-invalid={errors.defaultDueOffsetDays !== undefined}
          />
          <span className="text-sm text-muted-foreground">天</span>
        </div>
        {errors.defaultDueOffsetDays ? (
          <p className="text-xs text-destructive">{errors.defaultDueOffsetDays.message}</p>
        ) : null}
        <p className="text-xs text-muted-foreground">
          留空表示不预设截止日。这是相对天数（不是具体日期），由后端在创建需求时换算。
        </p>
      </div>

      {editing && template !== null ? (
        <div className="space-y-1 rounded-lg border p-3">
          <p className="text-xs text-muted-foreground">
            这个模板已有{" "}
            <span className="font-medium text-foreground">
              {Object.keys(template.defaultCustomFields).length}
            </span>{" "}
            项自定义字段默认值。本表单不修改它们，但保存时会<strong>原样保留</strong>
            （后端把「不传该字段」理解为「清空」，因此这里必须回传）。
          </p>
          <p className="text-xs text-muted-foreground">
            界面也不提供「停用」：模板列表只返回启用中的模板，停用之后在界面上再也找不到它，
            也就无法重新启用。
          </p>
        </div>
      ) : null}

      {mutationError !== null && mutationError !== undefined ? (
        <div className="space-y-1 rounded-lg border border-destructive/40 bg-destructive/5 p-3">
          <p className={concurrent ? "text-sm" : "text-sm text-destructive"}>
            {concurrent
              ? "这个模板已被他人修改，你的修改尚未保存。输入仍在表单里——关闭后重新打开可以看到最新内容，你的修改不会被自动提交。"
              : describeRequirementError(mutationError)}
          </p>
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
        <Button type="submit" disabled={submitting}>
          {submitting ? "保存中…" : editing ? "保存修改" : "创建模板"}
        </Button>
      </DialogFooter>
    </form>
  );
}
