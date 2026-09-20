import { useState } from "react";
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { useCreateProject, useUpdateProject } from "../hooks/use-projects";
import {
  PROJECT_CODE_HINT,
  PROJECT_CODE_PATTERN,
  type CreateProjectPayload,
  type ProjectDetail,
} from "../types";

import { ProjectCodeInput } from "./ProjectCodeInput";

/**
 * 创建 / 编辑项目对话框。
 *
 * 三个刻意的取舍：
 *
 * 1. **编辑时编码只读展示**：编码创建后不可修改（后端收到非空 `code` 直接返回
 *    `PROJECT_CODE_INVALID`）。界面上把它显示为等宽只读文本并说明原因，
 *    比「输入框禁用」更清楚——禁用的输入框会让人以为「可能有权限就能改」；
 * 2. **编辑时没有「负责人」字段**：改 `leadEmployeeId` 等价于**转移负责人**，
 *    是独立的高危动作（需要独立审计动作名 + 二次确认，决策 D66）。
 *    把它混进「保存」里会让用户以为只是改了个字段，而实际发生了控制权转移。
 *    转移走设置页的专用对话框；
 * 3. **创建时没有自定义字段输入**：M04 尚未交付 `CustomFieldWriteFacade`，
 *    后端在「取值非空」时返回 503。让用户填完一屏字段才失败是最差的体验
 *    ——因此创建表单里不提供这些输入，并如实说明原因。
 *
 * 归属企业只能**手工填写企业标识**：M02 没有「当前用户可见的企业列表」接口
 * （`10-open-questions.md` Q9 已查证），做成下拉会必然落空。
 */
const projectFormSchema = z.object({
  organizationId: z.string().regex(/^\d+$/, "请填写企业标识（正整数）"),
  code: z.string().regex(PROJECT_CODE_PATTERN, PROJECT_CODE_HINT),
  name: z.string().min(1, "请填写项目名称").max(128, "项目名称不能超过 128 个字符"),
  description: z.string().max(2000, "项目描述不能超过 2000 个字符"),
  leadEmployeeId: z.string().regex(/^\d*$/, "员工标识必须是正整数"),
  startDate: z.string(),
  targetDate: z.string(),
});

type ProjectFormValues = z.infer<typeof projectFormSchema>;

export interface ProjectFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /**
   * 编辑时传入；不传表示创建。
   *
   * 类型刻意是 `ProjectDetail` 而不是 `ProjectListItem`：更新接口**必须**带
   * `version`（乐观锁），而 `version` 只有详情接口返回。若允许传列表项，
   * 就只能编造一个版本号——那会让乐观锁静默失效。
   */
  project?: ProjectDetail | null;
}

export function ProjectFormDialog({ open, onOpenChange, project = null }: ProjectFormDialogProps) {
  const isEdit = project !== null;
  const createProject = useCreateProject();
  const updateProject = useUpdateProject();
  const mutation = isEdit ? updateProject : createProject;

  const [duplicate, setDuplicate] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  return (
    <FormDialog<ProjectFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑项目" : "创建项目"}
      description={
        isEdit
          ? "编码创建后不可修改；负责人变更请使用「转移负责人」（它是独立的高危操作）。"
          : "创建后你与指定的负责人都会成为项目负责人（OWNER）。"
      }
      schema={projectFormSchema}
      defaultValues={{
        organizationId: project === null ? "" : String(project.organizationId),
        code: project?.code ?? "",
        name: project?.name ?? "",
        description: project?.description ?? "",
        leadEmployeeId:
          project?.leadEmployeeId === null ? "" : String(project?.leadEmployeeId ?? ""),
        startDate: project?.startDate ?? "",
        targetDate: project?.targetDate ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        setLocalError(null);

        const startDate = values.startDate.trim();
        const targetDate = values.targetDate.trim();
        if (startDate !== "" && targetDate !== "" && startDate > targetDate) {
          setLocalError("开始日期不能晚于目标日期。");
          return;
        }
        if (!isEdit && duplicate) {
          setLocalError("该编码在本租户内已被占用，请换一个。");
          return;
        }

        if (isEdit && project !== null) {
          updateProject.mutate(
            {
              projectId: project.id,
              payload: {
                name: values.name,
                description: values.description,
                startDate: startDate === "" ? undefined : startDate,
                targetDate: targetDate === "" ? undefined : targetDate,
                // 详情接口返回的 version：乐观锁必填，不匹配返回 409
                version: project.version,
              },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }

        const payload: CreateProjectPayload = {
          organizationId: Number(values.organizationId),
          code: values.code.trim().toUpperCase(),
          name: values.name,
          description: values.description.trim() === "" ? undefined : values.description,
          leadEmployeeId:
            values.leadEmployeeId.trim() === "" ? undefined : Number(values.leadEmployeeId),
          startDate: startDate === "" ? undefined : startDate,
          targetDate: targetDate === "" ? undefined : targetDate,
        };
        createProject.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => (
        <>
          {isEdit ? (
            <div className="space-y-2">
              <Label htmlFor="project-code-readonly">项目编码</Label>
              <p
                id="project-code-readonly"
                className="font-mono text-sm"
                title="编码创建后不可修改：它会被外部系统引用，改了会让所有引用失效"
              >
                {project?.code}
              </p>
            </div>
          ) : (
            <div className="space-y-2">
              <Label htmlFor="project-code">项目编码</Label>
              <ProjectCodeInput
                id="project-code"
                value={form.watch("code")}
                onChange={(value) => form.setValue("code", value, { shouldValidate: true })}
                onDuplicateChange={setDuplicate}
              />
            </div>
          )}

          <div className="space-y-2">
            <Label htmlFor="project-name">项目名称</Label>
            <Input id="project-name" placeholder="Nexora 平台建设" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>

          {isEdit ? null : (
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <Label htmlFor="project-organization">归属企业标识</Label>
                <Input
                  id="project-organization"
                  inputMode="numeric"
                  placeholder="7"
                  {...form.register("organizationId")}
                />
                {form.formState.errors.organizationId ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.organizationId.message}
                  </p>
                ) : null}
                <p className="text-xs text-muted-foreground">
                  目前没有「我可见的企业列表」接口，只能手工填写企业标识；填错会返回
                  「归属企业不存在」。
                </p>
              </div>
              <div className="space-y-2">
                <Label htmlFor="project-lead">负责人员工标识（可空）</Label>
                <Input
                  id="project-lead"
                  inputMode="numeric"
                  placeholder="88"
                  {...form.register("leadEmployeeId")}
                />
                {form.formState.errors.leadEmployeeId ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.leadEmployeeId.message}
                  </p>
                ) : null}
                <p className="text-xs text-muted-foreground">
                  指定后该员工自动成为项目负责人（OWNER）。
                </p>
              </div>
            </div>
          )}

          <div className="space-y-2">
            <Label htmlFor="project-description">项目描述</Label>
            <Input
              id="project-description"
              placeholder="可空，最多 2000 字"
              {...form.register("description")}
            />
            {form.formState.errors.description ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.description.message}
              </p>
            ) : null}
            <p className="text-xs text-muted-foreground">
              当前契约下「清空描述」无法表达：不传字段等于不修改。需要清空请先填一个占位内容。
            </p>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="project-start">开始日期</Label>
              <Input id="project-start" type="date" {...form.register("startDate")} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="project-target">目标日期</Label>
              <Input id="project-target" type="date" {...form.register("targetDate")} />
            </div>
          </div>

          {isEdit ? null : (
            <p className="text-xs text-muted-foreground">
              项目级自定义字段暂不能在创建时填写：写入口依赖 M04 尚未交付的
              `CustomFieldWriteFacade`，填了会返回「依赖服务暂时不可用」。创建后可在设置页尝试填写。
            </p>
          )}

          {localError ? <p className="text-sm text-destructive">{localError}</p> : null}
        </>
      )}
    </FormDialog>
  );
}
