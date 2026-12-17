import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useRef, type ReactNode } from "react";
import { useForm, type DefaultValues, type FieldValues, type UseFormReturn } from "react-hook-form";
import type { ZodType } from "zod";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

/**
 * 统一表单对话框。
 *
 * 内部持有 `useForm` + `zodResolver`，调用方只需给出 schema、默认值与字段渲染函数。
 *
 * 保持不变的关键语义（与迁移前一致）：
 * - 错误按 `{message}（{code}）` 展示；
 * - 关闭时重置表单（仅在「打开 → 关闭」跃迁时重置，避免重置循环）；
 * - 提交成功后由调用方在 onSuccess 里关闭对话框。
 */

export interface FormDialogProps<TValues extends FieldValues> {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: ReactNode;
  /** zod 校验 schema，输入与输出类型一致。 */
  schema: ZodType<TValues, TValues>;
  defaultValues: DefaultValues<TValues>;
  /** 校验通过后的提交回调。 */
  onSubmit: (values: TValues) => void | Promise<void>;
  submitText?: string;
  /** 提交进行中（通常接 mutation.isPending）。 */
  submitting?: boolean;
  /** 提交失败的 mutation 错误。 */
  error?: unknown;
  /** 渲染表单字段，参数为 useForm 实例。 */
  children: (form: UseFormReturn<TValues>) => ReactNode;
}

export function FormDialog<TValues extends FieldValues>({
  open,
  onOpenChange,
  title,
  description,
  schema,
  defaultValues,
  onSubmit,
  submitText = "提交",
  submitting = false,
  error,
  children,
}: FormDialogProps<TValues>) {
  const form = useForm<TValues>({
    resolver: zodResolver(schema),
    defaultValues,
  });

  // 在「关闭 → 打开」与「打开 → 关闭」跃迁时同步重置，确保复用同一弹窗编辑不同记录时表单不空白、不串值。
  const previousOpen = useRef(open);
  useEffect(() => {
    if (previousOpen.current !== open) {
      form.reset(defaultValues);
    }
    previousOpen.current = open;
  }, [open, form, defaultValues]);

  const errorText =
    error instanceof ApiError
      ? `${error.message}（${error.code}）`
      : error instanceof Error
        ? error.message
        : typeof error === "string" && error.trim() !== ""
          ? error
          : undefined;

  useErrorToast(error, errorText);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          {description ? <DialogDescription>{description}</DialogDescription> : null}
        </DialogHeader>

        <form className="space-y-4" onSubmit={form.handleSubmit(onSubmit)}>
          {children(form)}

          {/* 失败提示统一走 toast（不再在表单底部内联一块红字） */}

          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              取消
            </Button>
            <Button type="submit" disabled={submitting}>
              {submitting ? "提交中…" : submitText}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
