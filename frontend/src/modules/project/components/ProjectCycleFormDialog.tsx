import { useState } from "react";
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { useCreateCycle, useUpdateCycle } from "../hooks/use-project-cycles";
import type { ProjectCycle } from "../types";

/**
 * 迭代表单对话框（创建 / 修改）。
 *
 * 日期校验的两条规则（`07-ui-pages.md` §4.3）：
 *
 * 1. **前端校验 `start <= end`**：后端也会返回 `PROJECT_CYCLE_DATE_INVALID`，
 *    但让用户填完整个表单才被拒是糟糕的体验；
 * 2. **与其它迭代重叠只提示、不阻止**：重叠是**允许**的——
 *    `uk_project_cycle_active` 只约束「同一时间只能有一个 `ACTIVE` 迭代」，
 *    不约束时间盒本身重叠（现实中确实存在并行的时间盒）。
 *    因此这里给出提示让人知道，而不是把它变成一条假的规则。
 *
 * 另一个不能省的点：**`COMPLETED` 迭代不可修改**（已关闭的时间盒是历史事实）。
 * 调用方不应为已完成迭代提供编辑入口；即使提供了，后端也会拒绝
 * （`PROJECT_CYCLE_STATE_INVALID`）。
 */
const cycleFormSchema = z.object({
  name: z.string().min(1, "请填写迭代名称").max(64, "迭代名称不能超过 64 个字符"),
  goal: z.string().max(2000, "迭代目标不能超过 2000 个字符"),
  startDate: z.string(),
  endDate: z.string(),
});

type CycleFormValues = z.infer<typeof cycleFormSchema>;

/** 两个日期区间是否重叠（闭区间；任一端缺失视为不重叠，因为无法判断）。 */
function overlaps(
  leftStart: string,
  leftEnd: string,
  rightStart: string | null,
  rightEnd: string | null,
): boolean {
  if (rightStart === null || rightEnd === null || leftStart === "" || leftEnd === "") {
    return false;
  }
  return leftStart <= rightEnd && rightStart <= leftEnd;
}

export interface ProjectCycleFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  /** 编辑时传入；不传表示新建。 */
  cycle?: ProjectCycle | null;
  /** 项目已有的迭代，用于重叠提示。 */
  existingCycles: ProjectCycle[];
}

export function ProjectCycleFormDialog({
  open,
  onOpenChange,
  projectId,
  cycle = null,
  existingCycles,
}: ProjectCycleFormDialogProps) {
  const isEdit = cycle !== null;
  const createCycle = useCreateCycle(projectId);
  const updateCycle = useUpdateCycle(projectId);
  const mutation = isEdit ? updateCycle : createCycle;
  const [localError, setLocalError] = useState<string | null>(null);

  return (
    <FormDialog<CycleFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑迭代" : "新建迭代"}
      description="新建的迭代状态为「计划中」，需要显式激活；同一时间只能有一个进行中的迭代。"
      schema={cycleFormSchema}
      defaultValues={{
        name: cycle?.name ?? "",
        goal: cycle?.goal ?? "",
        startDate: cycle?.startDate ?? "",
        endDate: cycle?.endDate ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        setLocalError(null);
        const start = values.startDate.trim();
        const end = values.endDate.trim();
        if (start !== "" && end !== "" && start > end) {
          setLocalError("结束日期不能早于开始日期。");
          return;
        }

        const payload = {
          name: values.name,
          goal: values.goal.trim() === "" ? undefined : values.goal,
          startDate: start === "" ? undefined : start,
          endDate: end === "" ? undefined : end,
        };

        if (isEdit && cycle !== null) {
          updateCycle.mutate(
            { cycleId: cycle.id, payload },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createCycle.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => {
        const draftStart = form.watch("startDate").trim();
        const draftEnd = form.watch("endDate").trim();
        const draftOverlapping = existingCycles.filter(
          (item) =>
            item.id !== cycle?.id && overlaps(draftStart, draftEnd, item.startDate, item.endDate),
        );

        return (
          <>
            <div className="space-y-2">
              <Label htmlFor="cycle-name">迭代名称</Label>
              <Input id="cycle-name" placeholder="2026-S3" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="cycle-goal">迭代目标</Label>
              <Input id="cycle-goal" placeholder="可空" {...form.register("goal")} />
              {form.formState.errors.goal ? (
                <p className="text-xs text-destructive">{form.formState.errors.goal.message}</p>
              ) : null}
            </div>

            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <Label htmlFor="cycle-start">开始日期</Label>
                <Input id="cycle-start" type="date" {...form.register("startDate")} />
              </div>
              <div className="space-y-2">
                <Label htmlFor="cycle-end">结束日期</Label>
                <Input id="cycle-end" type="date" {...form.register("endDate")} />
              </div>
            </div>

            {draftOverlapping.length > 0 ? (
              <p className="text-xs text-muted-foreground">
                提示：与 {draftOverlapping.map((item) => item.name).join("、")} 的日期重叠。
                重叠是允许的——限制只在于「同一时间只能有一个进行中的迭代」。
              </p>
            ) : null}

            {localError ? <p className="text-sm text-destructive">{localError}</p> : null}
          </>
        );
      }}
    </FormDialog>
  );
}
