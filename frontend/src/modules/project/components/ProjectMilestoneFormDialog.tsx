import { useState } from "react";
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { useCreateMilestone, useUpdateMilestone } from "../hooks/use-project-milestones";
import type { ProjectMilestone } from "../types";

/**
 * 里程碑表单对话框（创建 / 修改）。
 *
 * **表单里没有「进度」字段**（`02-domain-model.md` §5）：进度在 M08 由任务推导，
 * M06 不存也不猜。请求里带 `progress` 会被 Jackson 静默忽略，
 * 而「界面有输入框但存不进去」是最难排查的一类问题——因此这里不提供输入框。
 *
 * 完成与重开都是**可逆的低风险操作**，不需要二次确认（决策 D110 的同一思路）；
 * 删除需要（破坏性）。
 */
const milestoneFormSchema = z.object({
  name: z.string().min(1, "请填写里程碑名称").max(128, "里程碑名称不能超过 128 个字符"),
  description: z.string().max(2000, "里程碑描述不能超过 2000 个字符"),
  targetDate: z.string(),
  sortOrder: z.string().regex(/^\d*$/, "排序号必须是非负整数"),
});

type MilestoneFormValues = z.infer<typeof milestoneFormSchema>;

export interface ProjectMilestoneFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  /** 编辑时传入；不传表示新建。 */
  milestone?: ProjectMilestone | null;
}

export function ProjectMilestoneFormDialog({
  open,
  onOpenChange,
  projectId,
  milestone = null,
}: ProjectMilestoneFormDialogProps) {
  const isEdit = milestone !== null;
  const createMilestone = useCreateMilestone(projectId);
  const updateMilestone = useUpdateMilestone(projectId);
  const mutation = isEdit ? updateMilestone : createMilestone;
  const [localError, setLocalError] = useState<string | null>(null);

  return (
    <FormDialog<MilestoneFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑里程碑" : "新建里程碑"}
      description="里程碑的进度由任务模块根据任务推导，因此这里没有进度字段。"
      schema={milestoneFormSchema}
      defaultValues={{
        name: milestone?.name ?? "",
        description: milestone?.description ?? "",
        targetDate: milestone?.targetDate ?? "",
        sortOrder: String(milestone?.sortOrder ?? 10),
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        setLocalError(null);
        const payload = {
          name: values.name,
          description: values.description.trim() === "" ? undefined : values.description,
          targetDate: values.targetDate.trim() === "" ? undefined : values.targetDate.trim(),
          sortOrder: values.sortOrder.trim() === "" ? undefined : Number(values.sortOrder),
        };

        if (isEdit && milestone !== null) {
          updateMilestone.mutate(
            { milestoneId: milestone.id, payload },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createMilestone.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="milestone-name">里程碑名称</Label>
            <Input id="milestone-name" placeholder="v1.0 发布" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="milestone-description">描述</Label>
            <Input
              id="milestone-description"
              placeholder="可空"
              {...form.register("description")}
            />
            {form.formState.errors.description ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.description.message}
              </p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="milestone-target">目标日期</Label>
              <Input id="milestone-target" type="date" {...form.register("targetDate")} />
              <p className="text-xs text-muted-foreground">
                不填日期的里程碑会单独归入「未设日期」一组。
              </p>
            </div>
            <div className="space-y-2">
              <Label htmlFor="milestone-sort">排序值</Label>
              <Input
                id="milestone-sort"
                inputMode="numeric"
                placeholder="越小越靠前"
                {...form.register("sortOrder")}
              />
              {form.formState.errors.sortOrder ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.sortOrder.message}
                </p>
              ) : null}
            </div>
          </div>

          {localError ? <p className="text-sm text-destructive">{localError}</p> : null}
        </>
      )}
    </FormDialog>
  );
}
