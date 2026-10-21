/**
 * 「AI 起草」按钮（`07` §五）—— **M18 新建数据集对话框**上的一个入口。
 *
 * <h2>⚠️ 为什么这个组件在 AI 模块里，而挂载点在 M18</h2>
 * <p>「怎么问模型、怎么解析草稿、失败怎么提示」都是 AI 模块的知识；
 * M18 只需要「拿到草稿 → 填进表单」。→ 组件放这里，M18 只 import 一个 `<AiReportDraftButton onDraft={...} />`。
 * ⚠️ 这样 M18 **不 import** `aiApi`（前端模块间 import 目前无守卫，`ROADMAP` TD-11），
 * 只 import 一个组件 —— 依赖面更窄。
 *
 * <h2>⚠️⚠️ 草稿不落库</h2>
 * <p>后端只回一个 `ReportDraft`（`01` D2211）。保存与校验仍然走 M18 自己的端点 ——
 * AI 生成的东西**必然未校验**，直接落库会批量产出「点了就 400」的脏数据。
 */
import { Sparkles } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { z } from "zod";

import { useDraftReport } from "../hooks/use-ai";
import { describeAiError } from "../lib/ai-error-messages";
import { AI_PERMISSIONS } from "../permissions";
import type { ReportDraft } from "../types";

const schema = z.object({
  naturalLanguage: z.string().min(1, "说说你要什么报表").max(2000, "最多 2000 字符"),
  schemaText: z.string().max(20000, "表结构最多 20000 字符"),
});

/**
 * 起草按钮 + 对话框。
 *
 * @param onDraft 拿到草稿后的回调（由 M18 填进表单）
 * @param connectionId 当前表单里的连接 id（可空 —— 草稿本身不需要它，但送给模型更有用）
 */
export function AiReportDraftButton({
  onDraft,
  connectionId,
}: {
  onDraft: (draft: ReportDraft) => void;
  connectionId?: number | null;
}) {
  const [open, setOpen] = useState(false);
  const draft = useDraftReport();

  return (
    <>
      <Can permission={AI_PERMISSIONS.INVOKE}>
        <Button type="button" variant="outline" size="sm" onClick={() => setOpen(true)}>
          <Sparkles className="mr-1 h-3 w-3" />
          AI 起草
        </Button>
      </Can>

      <FormDialog
        open={open}
        onOpenChange={(next) => {
          if (!next) {
            draft.reset();
          }
          setOpen(next);
        }}
        title="AI 起草数据集"
        description="⚠️ 会消耗一次 AI 调用额度，并把下面的内容发给模型服务商。生成的只是草稿，保存前请自己看一遍。"
        submitText="生成草稿（消耗一次调用）"
        schema={schema}
        defaultValues={{ naturalLanguage: "", schemaText: "" }}
        submitting={draft.isPending}
        error={draft.error}
        onSubmit={(values) => {
          draft.mutate(
            {
              connectionId: connectionId ?? null,
              naturalLanguage: values.naturalLanguage,
              schemaText: values.schemaText,
              confirmed: true,
            },
            {
              onSuccess: (response) => {
                onDraft(response.draft);
                setOpen(false);
              },
            },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="ai-draft-nl">你要什么报表</Label>
              <textarea
                id="ai-draft-nl"
                className="border-input bg-background h-20 w-full rounded-md border p-2 text-sm"
                placeholder="按地区看本月销售额，用柱状图"
                {...form.register("naturalLanguage")}
              />
              {form.formState.errors.naturalLanguage ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.naturalLanguage.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="ai-draft-schema">表结构（可空，但填了更准）</Label>
              <textarea
                id="ai-draft-schema"
                className="border-input bg-background h-24 w-full rounded-md border p-2 font-mono text-xs"
                placeholder="orders(id, region, amount, created_at)"
                {...form.register("schemaText")}
              />
              {form.formState.errors.schemaText ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.schemaText.message}
                </p>
              ) : null}
            </div>
            {draft.isError ? (
              <Alert variant="destructive">
                <AlertDescription>{describeAiError(draft.error)}</AlertDescription>
              </Alert>
            ) : null}
          </>
        )}
      </FormDialog>
    </>
  );
}
