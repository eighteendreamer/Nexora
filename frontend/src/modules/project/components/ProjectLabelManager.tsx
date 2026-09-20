import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { useCreateLabel, useDeleteLabel, useUpdateLabel } from "../hooks/use-project-labels";
import { PROJECT_PERMISSIONS } from "../permissions";
import {
  LABEL_CODE_PATTERN,
  LABEL_COLOR_PATTERN,
  LABEL_COLOR_PRESETS,
  type ProjectLabel,
} from "../types";

/**
 * 标签管理（项目设置页的一个区块）。
 *
 * 三条规则（`07-ui-pages.md` §4.7）：
 *
 * 1. **编码创建后不可修改**：它会被 M08 引用。因此编辑对话框里编码是只读文本，
 *    请求体里也不带 `code`（后端的修改请求类型里根本没有这个字段）；
 * 2. **颜色用预设 + hex**：预设 8 色覆盖常见需求，hex 输入框保证「自定义」不被堵死，
 *    且格式必然合法（后端仍会校验 `PROJECT_LABEL_COLOR_INVALID`）；
 * 3. **删除的确认文案不承诺「没有任务在用」**：M06 **不检查** M08 的引用
 *    （依赖方向禁止），所以那是一个我们不知道的事实。说「标签定义会被删除」
 *    是准确的；说「没有任务使用它」是编造。
 */
const labelFormSchema = z.object({
  code: z.string().regex(LABEL_CODE_PATTERN, "小写字母开头，由小写字母、数字、下划线或连字符组成"),
  name: z.string().min(1, "请填写标签名称").max(64, "标签名称不能超过 64 个字符"),
  color: z
    .string()
    .refine((value) => value === "" || LABEL_COLOR_PATTERN.test(value), "颜色须为 #RRGGBB 格式"),
  sortOrder: z.string().regex(/^\d*$/, "排序号必须是非负整数"),
});

type LabelFormValues = z.infer<typeof labelFormSchema>;

function LabelFormDialog({
  open,
  onOpenChange,
  projectId,
  label,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  label?: ProjectLabel | null;
}) {
  const isEdit = label !== null && label !== undefined;
  const createLabel = useCreateLabel(projectId);
  const updateLabel = useUpdateLabel(projectId);
  const mutation = isEdit ? updateLabel : createLabel;

  return (
    <FormDialog<LabelFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑标签" : "新建标签"}
      description={
        isEdit
          ? "编码创建后不可修改：它会被任务模块引用，改了会让已有引用失效。"
          : "编码在项目内唯一，创建后不可修改。"
      }
      schema={labelFormSchema}
      defaultValues={{
        code: label?.code ?? "",
        name: label?.name ?? "",
        color: label?.color ?? LABEL_COLOR_PRESETS[0],
        sortOrder: String(label?.sortOrder ?? 10),
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const color = values.color.trim();
        const sortOrder = values.sortOrder.trim() === "" ? undefined : Number(values.sortOrder);

        if (isEdit && label !== null && label !== undefined) {
          updateLabel.mutate(
            { labelId: label.id, payload: { name: values.name, color, sortOrder } },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createLabel.mutate(
          { code: values.code, name: values.name, color, sortOrder },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="label-code">标签编码</Label>
              {isEdit ? (
                <p className="font-mono text-sm" title="编码创建后不可修改">
                  {label?.code}
                </p>
              ) : (
                <>
                  <Input
                    id="label-code"
                    placeholder="frontend"
                    className="font-mono text-xs"
                    {...form.register("code")}
                  />
                  {form.formState.errors.code ? (
                    <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
                  ) : null}
                </>
              )}
            </div>
            <div className="space-y-2">
              <Label htmlFor="label-name">标签名称</Label>
              <Input id="label-name" placeholder="前端" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="label-color">颜色</Label>
            <div className="flex flex-wrap items-center gap-2">
              {LABEL_COLOR_PRESETS.map((preset) => (
                <button
                  key={preset}
                  type="button"
                  aria-label={`使用颜色 ${preset}`}
                  className={
                    form.watch("color") === preset
                      ? "size-6 rounded border-2 border-foreground"
                      : "size-6 rounded border"
                  }
                  style={{ backgroundColor: preset }}
                  onClick={() => form.setValue("color", preset)}
                />
              ))}
              <Input
                id="label-color"
                value={form.watch("color")}
                placeholder="#RRGGBB"
                className="w-32 font-mono text-xs"
                onChange={(event) => form.setValue("color", event.target.value)}
              />
            </div>
            {form.formState.errors.color ? (
              <p className="text-xs text-destructive">{form.formState.errors.color.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="label-sort">排序值</Label>
            <Input
              id="label-sort"
              inputMode="numeric"
              placeholder="越小越靠前"
              className="w-40"
              {...form.register("sortOrder")}
            />
            {form.formState.errors.sortOrder ? (
              <p className="text-xs text-destructive">{form.formState.errors.sortOrder.message}</p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

type DialogState =
  | { kind: "create" }
  | { kind: "edit"; label: ProjectLabel }
  | { kind: "delete"; label: ProjectLabel }
  | null;

export interface ProjectLabelManagerProps {
  projectId: number;
  labels: ProjectLabel[];
  /** 是否允许写（归档项目应为 false——归档后写操作一律被拒）。 */
  writable: boolean;
}

export function ProjectLabelManager({ projectId, labels, writable }: ProjectLabelManagerProps) {
  const deleteLabel = useDeleteLabel(projectId);
  const [dialog, setDialog] = useState<DialogState>(null);

  return (
    <div className="space-y-3 rounded-lg border p-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-sm font-medium">标签管理</h2>
          <p className="text-xs text-muted-foreground">
            标签是项目内私有的：项目 A 的「高优」与项目 B 的「高优」是两个不同的标签。
          </p>
        </div>
        <Can permission={PROJECT_PERMISSIONS.LABEL_MANAGE}>
          <Button
            variant="outline"
            size="sm"
            disabled={!writable}
            title={writable ? undefined : "项目已归档，内容为只读"}
            onClick={() => setDialog({ kind: "create" })}
          >
            添加标签
          </Button>
        </Can>
      </div>

      {labels.length === 0 ? (
        <p className="text-sm text-muted-foreground">还没有标签。</p>
      ) : (
        <div className="flex flex-wrap gap-2">
          {labels.map((label) => (
            <span
              key={label.id}
              className="flex items-center gap-2 rounded-full border px-2 py-1 text-sm"
            >
              <span
                className="size-2.5 shrink-0 rounded-full border"
                style={{ backgroundColor: label.color ?? "transparent" }}
                aria-hidden
              />
              <span>{label.name}</span>
              <span className="font-mono text-xs text-muted-foreground">{label.code}</span>
              <Can permission={PROJECT_PERMISSIONS.LABEL_MANAGE}>
                <span className="flex items-center gap-1">
                  <button
                    type="button"
                    className="text-xs text-muted-foreground hover:underline disabled:opacity-50"
                    disabled={!writable}
                    onClick={() => setDialog({ kind: "edit", label })}
                  >
                    编辑
                  </button>
                  <button
                    type="button"
                    className="text-xs text-destructive hover:underline disabled:opacity-50"
                    disabled={!writable}
                    onClick={() => setDialog({ kind: "delete", label })}
                  >
                    删除
                  </button>
                </span>
              </Can>
            </span>
          ))}
        </div>
      )}

      {dialog?.kind === "create" ? (
        <LabelFormDialog
          key="label-create"
          open
          projectId={projectId}
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
        />
      ) : null}

      {dialog?.kind === "edit" ? (
        <LabelFormDialog
          key={`label-edit-${dialog.label.id}`}
          open
          projectId={projectId}
          label={dialog.label}
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
        />
      ) : null}

      <ConfirmDialog
        open={dialog?.kind === "delete"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        title="删除标签"
        description={
          dialog?.kind === "delete"
            ? `标签「${dialog.label.name}」的定义将被删除。M06 不检查任务模块是否仍在引用它——若仍被引用，需要由任务模块自行告警。`
            : ""
        }
        destructive
        confirmText="确认删除"
        submitting={deleteLabel.isPending}
        error={deleteLabel.error}
        onConfirm={() => {
          if (dialog?.kind === "delete") {
            deleteLabel.mutate(dialog.label.id, { onSuccess: () => setDialog(null) });
          }
        }}
      />
    </div>
  );
}
