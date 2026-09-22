import { MessageSquare, Trash2 } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Separator } from "@/components/ui/separator";

import {
  useDeleteRequirementComment,
  useRequirementComments,
} from "../hooks/use-requirement-comments";
import { describeRequirementError, formatDateTime } from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import {
  REQUIREMENT_COMMENT_PAGINATION_NOTE,
  REQUIREMENT_SUB_PAGE_SIZE,
  type RequirementComment,
} from "../types";

import { RequirementCommentEditor } from "./RequirementCommentEditor";
import { RequirementOwner } from "./RequirementOwner";

/**
 * 评论列表（顶层评论 + 一级回复）。
 *
 * ## 分页语义必须写在界面上
 *
 * 后端按**全部未删除评论**分页，`total` 也是未删除评论总数（契约 §6.1 与实现不一致，
 * 已在 `types.ts` 的差异表第 7 行记录）。后果是**同一条顶层评论的回复可能落在下一页**
 * ——用户会看到一条「没有回复的」评论，翻页后才发现回复在下一页。
 *
 * 前端不掩盖这一点：底部常驻说明
 * （{@link REQUIREMENT_COMMENT_PAGINATION_NOTE}），并且**不把回复单独分页**
 * （回复是内联在后端返回的那条顶层评论里的，前端无从拆开）。
 *
 * ## 删除是破坏性的，必须二次确认
 *
 * 评论是**软删除**（`deleted = true`），但用户看到的效果是「内容没了」。
 * 因此仍然要确认：软删除不等于可恢复的 UI——界面上没有「恢复评论」的入口。
 *
 * 谁能删：`requirement:comment:delete` 权限点。后端允许持有该权限的人删除**他人的**
 * 评论（这正是它与 `requirement:comment` 分开的理由），因此界面上**不对「是不是我写的」
 * 做限制**——那会与后端不一致（前端隐藏按钮、后端却允许）。
 *
 * ## 已删除的评论仍然占位显示
 *
 * `deleted = true` 的评论不显示正文，只显示「该评论已删除」。直接隐藏会让
 * 「回复树」出现悬空（回复指向一条不存在的父评论），而用户会以为界面坏了。
 */
export interface RequirementCommentListProps {
  requirementId: number;
  /** 是否发请求（只在「评论」标签激活时为真）。 */
  enabled: boolean;
}

export function RequirementCommentList({ requirementId, enabled }: RequirementCommentListProps) {
  const [page, setPage] = useState(1);
  const [replyTo, setReplyTo] = useState<number | null>(null);
  const [pendingDelete, setPendingDelete] = useState<RequirementComment | null>(null);

  const { can } = usePermission();
  const query = useRequirementComments(
    requirementId,
    { page, pageSize: REQUIREMENT_SUB_PAGE_SIZE },
    enabled,
  );
  const remove = useDeleteRequirementComment(requirementId);

  const records = query.data?.records ?? [];
  const total = query.data?.total ?? 0;
  const pageSize = query.data?.pageSize ?? REQUIREMENT_SUB_PAGE_SIZE;
  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const canComment = can(REQUIREMENT_PERMISSIONS.COMMENT);

  return (
    <div className="space-y-4">
      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={records.length === 0}
        emptyText="还没有评论。评论用于记录评审意见与决策依据，比聊天记录更可追溯。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
        <ul className="space-y-4">
          {records.map((comment) => (
            <li key={comment.id} className="space-y-2">
              <CommentRow
                comment={comment}
                canReply={canComment}
                onReply={() => setReplyTo(replyTo === comment.id ? null : comment.id)}
                onDelete={() => setPendingDelete(comment)}
              />

              {comment.replies.length > 0 ? (
                <ul className="ml-6 space-y-3 border-l pl-4">
                  {comment.replies.map((reply) => (
                    <li key={reply.id}>
                      <CommentRow
                        comment={reply}
                        canReply={false}
                        onReply={() => undefined}
                        onDelete={() => setPendingDelete(reply)}
                      />
                    </li>
                  ))}
                </ul>
              ) : null}

              {replyTo === comment.id ? (
                <div className="ml-6 border-l pl-4">
                  <RequirementCommentEditor
                    requirementId={requirementId}
                    parentCommentId={comment.id}
                    autoFocus
                    placeholder={`回复 ${comment.authorName ?? `用户 #${comment.authorId}`}`}
                    onSubmitted={() => setReplyTo(null)}
                  />
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      </DataState>

      {totalPages > 1 ? (
        <div className="flex items-center justify-between">
          <span className="text-sm text-muted-foreground">
            共 {total} 条 · 第 {page} / {totalPages} 页
          </span>
          <div className="flex gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={page <= 1}
              onClick={() => setPage(page - 1)}
            >
              上一页
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={page >= totalPages}
              onClick={() => setPage(page + 1)}
            >
              下一页
            </Button>
          </div>
        </div>
      ) : null}

      <p className="text-xs text-muted-foreground">{REQUIREMENT_COMMENT_PAGINATION_NOTE}</p>

      <Separator />

      {canComment ? (
        <RequirementCommentEditor requirementId={requirementId} parentCommentId={null} />
      ) : (
        <p className="text-sm text-muted-foreground">
          添加评论需要权限「添加评论」（requirement:comment），请联系管理员开通。
        </p>
      )}

      {remove.error !== null && remove.error !== undefined ? (
        <p className="text-sm text-destructive">{describeRequirementError(remove.error)}</p>
      ) : null}

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
          }
        }}
        title="删除评论"
        description={`删除后评论内容不再显示（后端做软删除，但界面没有恢复入口）。${
          pendingDelete !== null && pendingDelete.replies.length > 0
            ? `这条评论有 ${pendingDelete.replies.length} 条回复，它们会保留。`
            : ""
        }`}
        destructive
        confirmText="确认删除"
        submitting={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (pendingDelete !== null) {
            remove.mutate(pendingDelete.id, { onSuccess: () => setPendingDelete(null) });
          }
        }}
      />
    </div>
  );
}

/** 单条评论（顶层与回复共用）。 */
function CommentRow({
  comment,
  canReply,
  onReply,
  onDelete,
}: {
  comment: RequirementComment;
  canReply: boolean;
  onReply: () => void;
  onDelete: () => void;
}) {
  return (
    <article className="space-y-1">
      <header className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
        <RequirementOwner
          employeeId={null}
          name={comment.authorName}
          className="text-xs font-medium text-foreground"
        />
        {comment.authorName === null ? (
          <span className="font-mono" title="组织模块不可用，无法解析姓名">
            用户 #{comment.authorId}
          </span>
        ) : null}
        <span>{formatDateTime(comment.createdAt)}</span>
        {comment.parentCommentId !== null ? <span>回复</span> : null}

        <span className="ml-auto flex items-center gap-1">
          {canReply && comment.parentCommentId === null && !comment.deleted ? (
            <Button variant="ghost" size="sm" onClick={onReply}>
              <MessageSquare />
              回复
            </Button>
          ) : null}
          {comment.deleted ? null : (
            <Can permission={REQUIREMENT_PERMISSIONS.COMMENT_DELETE}>
              <Button
                variant="ghost"
                size="sm"
                className="text-destructive"
                onClick={onDelete}
                title="删除评论（需二次确认）"
              >
                <Trash2 />
                删除
              </Button>
            </Can>
          )}
        </span>
      </header>

      {comment.deleted ? (
        <p className="text-sm text-muted-foreground italic">该评论已删除</p>
      ) : (
        // `whitespace-pre-wrap` + 文本节点：React 默认转义，不存在 XSS 面（决策 D108）
        <p className="text-sm whitespace-pre-wrap">{comment.content}</p>
      )}
    </article>
  );
}
