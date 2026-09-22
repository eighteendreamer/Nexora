import { useState } from "react";

import { Button } from "@/components/ui/button";

import { useAddRequirementComment } from "../hooks/use-requirement-comments";
import { describeRequirementError } from "../lib/requirement-format";

import { RequirementTextarea } from "./RequirementTextarea";

/** 评论正文的长度上限（与后端 `AddRequirementCommentRequest.content` 的 `@Size` 一致）。 */
const CONTENT_MAX_LENGTH = 4000;

/**
 * 评论输入框（顶层评论与一级回复共用）。
 *
 * ## 提交后**不乐观插入**列表
 *
 * 后端返回单条评论（`replies: []`）并注明「前端把它插入列表顶部即可」，
 * 但 M07 **不做本地插入**，理由是分页语义：后端按**全部未删除评论**分页，
 * `total` 也是未删除评论总数。本地插入会让「当前页条数」与后端分页错位，
 * 翻页后出现重复或遗漏。因此提交成功后失效评论缓存并重新拉当前页
 * ——多一次请求，换来「翻页结果永远与后端一致」。
 *
 * ## 只支持一级回复
 *
 * `parentCommentId` 指向一条**顶层评论**。后端没有「回复的回复」的深度限制字段，
 * 但界面按一级回复渲染（`RequirementCommentList` 只内联一层），
 * 因此回复输入框只在顶层评论上提供——避免出现「回复了某条回复，但界面上看不出来
 * 它属于谁」的情况。
 *
 * ## Markdown 只做纯文本
 *
 * 与正文一致（决策 D108 + 无渲染库）：输入的内容按**纯文本**保存与展示，
 * `whitespace-pre-wrap` 保留换行。这里给出提示，避免用户以为写了 `**加粗**`
 * 会显示成加粗。
 */
export interface RequirementCommentEditorProps {
  requirementId: number;
  /** 回复的目标评论；`null` 表示顶层评论。 */
  parentCommentId: number | null;
  placeholder?: string;
  /** 提交成功后的回调（用于收起「回复」输入框）。 */
  onSubmitted?: () => void;
  /** 是否自动聚焦（回复框展开时用）。 */
  autoFocus?: boolean;
}

export function RequirementCommentEditor({
  requirementId,
  parentCommentId,
  placeholder = "写下你的评论（纯文本，换行会被保留）",
  onSubmitted,
  autoFocus = false,
}: RequirementCommentEditorProps) {
  const [content, setContent] = useState("");
  const addComment = useAddRequirementComment(requirementId);

  const trimmed = content.trim();
  const tooLong = content.length > CONTENT_MAX_LENGTH;
  const canSubmit = trimmed !== "" && !tooLong && !addComment.isPending;

  const submit = () => {
    if (!canSubmit) {
      return;
    }
    addComment.mutate(
      { content: trimmed, parentCommentId },
      {
        onSuccess: () => {
          setContent("");
          onSubmitted?.();
        },
      },
    );
  };

  return (
    <div className="space-y-2">
      <RequirementTextarea
        value={content}
        autoFocus={autoFocus}
        maxLength={CONTENT_MAX_LENGTH}
        placeholder={placeholder}
        aria-invalid={tooLong}
        onChange={(event) => setContent(event.target.value)}
        onKeyDown={(event) => {
          // Ctrl/Cmd + Enter 提交：多行输入框里 Enter 必须是换行
          if ((event.ctrlKey || event.metaKey) && event.key === "Enter") {
            event.preventDefault();
            submit();
          }
        }}
      />

      <div className="flex items-center gap-2">
        <Button size="sm" disabled={!canSubmit} onClick={submit}>
          {addComment.isPending ? "提交中…" : parentCommentId === null ? "发表评论" : "回复"}
        </Button>

        {parentCommentId !== null ? (
          <Button size="sm" variant="ghost" onClick={() => onSubmitted?.()}>
            取消回复
          </Button>
        ) : null}

        <span className="ml-auto text-xs text-muted-foreground">
          {content.length} / {CONTENT_MAX_LENGTH} · Ctrl + Enter 提交
        </span>
      </div>

      {addComment.error !== null && addComment.error !== undefined ? (
        <p className="text-sm text-destructive">{describeRequirementError(addComment.error)}</p>
      ) : null}

      <p className="text-xs text-muted-foreground">
        内容按纯文本保存与展示（当前没有 Markdown 渲染库，因此 <code>**加粗**</code>{" "}
        会原样显示）。单条最多 {CONTENT_MAX_LENGTH} 个字符。
      </p>
    </div>
  );
}
