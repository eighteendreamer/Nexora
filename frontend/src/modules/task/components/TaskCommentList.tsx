import { MessageSquare, Trash2 } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Separator } from "@/components/ui/separator";

import { useDeleteTaskComment, useTaskComments } from "../hooks/use-task-comments";
import { describeTaskError, displayEmployeeName, formatDateTime } from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import { TASK_COMMENT_PAGINATION_NOTE, TASK_SUB_PAGE_SIZE, type TaskComment } from "../types";

import { TaskCommentEditor } from "./TaskCommentEditor";

/**
 * 评论列表（顶层评论 + 一级回复）。
 *
 * ## ★ 分页语义必须写在界面上（契约与实现不一致的第 3 处）
 *
 * `TaskCommentListResponse` 是 `{items, total}`（**不是分页结构**），
 * 且 `total` 是**未删除评论总数（含回复）**，而回复是**内联**在顶层评论里的。
 * 后果是「共 N 条」与用户看到的条数可能不同，且同一条顶层评论的回复
 * 可能落在下一页。
 *
 * 前端不掩盖这一点：底部常驻说明（{@link TASK_COMMENT_PAGINATION_NOTE}），
 * 并且**不把回复单独分页**（回复是内联在后端返回的那条顶层评论里的，
 * 前端无从拆开）。
 *
 * ## 删除是破坏性的，必须二次确认
 *
 * 评论是**软删除**（`deletedAt` 非空），但用户看到的效果是「内容没了」。
 * 因此仍然要确认：软删除不等于可恢复的 UI——界面上没有「恢复评论」的入口。
 *
 * 谁能删：`task:comment:delete` 权限点。后端允许持有该权限的人删除**他人的**
 * 评论（这正是它与 `task:comment` 分开的理由），因此界面上**不对「是不是我写的」
 * 做限制**——那会与后端不一致（前端隐藏按钮、后端却允许）。
 *
 * ## 已删除的评论仍然占位显示
 *
 * `deletedAt` 非空的评论不显示正文，只显示「该评论已删除」。直接隐藏会让
 * 「回复树」出现悬空（回复指向一条不存在的父评论），而用户会以为界面坏了。
 *
 * ## 作者显示：M08 只有员工标识
 *
 * 与 M07 不同，`TaskCommentResponse` **不含 `authorName`**（只有
 * `authorEmployeeId` 与 `authorId`）。因此这里显示 `员工 #88`，
 * 员工标识也为空时退回 `用户 #<authorId>`。**不为此逐条请求 M02**：
 * 一页 20 条评论会产生 20 次请求，而作者名只是辅助信息。
 */
export interface TaskCommentListProps {
  taskId: number;
  /** 是否发请求（只在「评论」标签激活时为真）。 */
  enabled: boolean;
}

export function TaskCommentList({ taskId, enabled }: TaskCommentListProps) {
  const [page, setPage] = useState(1);
  const [replyTo, setReplyTo] = useState<number | null>(null);
  const [pendingDelete, setPendingDelete] = useState<TaskComment | null>(null);

  const { can } = usePermission();
  const query = useTaskComments(taskId, { page, pageSize: TASK_SUB_PAGE_SIZE }, enabled);
  const remove = useDeleteTaskComment(taskId);

  const records = query.data?.items ?? [];
  const total = query.data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / TASK_SUB_PAGE_SIZE));

  const canComment = can(TASK_PERMISSIONS.COMMENT);

  return (
    <div className="space-y-4">
      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={records.length === 0}
        emptyText="还没有评论。评论用于记录复现信息与处理结论，比聊天记录更可追溯。"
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
                  <TaskCommentEditor
                    taskId={taskId}
                    parentCommentId={comment.id}
                    autoFocus
                    placeholder={`回复 ${authorText(comment)}`}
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

      <p className="text-xs text-muted-foreground">{TASK_COMMENT_PAGINATION_NOTE}</p>

      <Separator />

      {canComment ? (
        <TaskCommentEditor taskId={taskId} parentCommentId={null} />
      ) : (
        <p className="text-sm text-muted-foreground">
          添加评论需要权限「添加评论」（{TASK_PERMISSIONS.COMMENT}），请联系管理员开通。
        </p>
      )}

      {remove.error !== null && remove.error !== undefined ? (
        <p className="text-sm text-destructive">{describeTaskError(remove.error)}</p>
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

/** 作者的可读文本（员工标识优先，缺失时退回 IAM 用户标识）。 */
function authorText(comment: TaskComment): string {
  if (comment.authorEmployeeId !== null) {
    return displayEmployeeName(comment.authorEmployeeId);
  }
  return `用户 #${comment.authorId}`;
}

/** 单条评论（顶层与回复共用）。 */
function CommentRow({
  comment,
  canReply,
  onReply,
  onDelete,
}: {
  comment: TaskComment;
  canReply: boolean;
  onReply: () => void;
  onDelete: () => void;
}) {
  const deleted = comment.deletedAt !== null;

  return (
    <article className="space-y-1">
      <header className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
        <span className="text-xs font-medium text-foreground">{authorText(comment)}</span>
        <span>{formatDateTime(comment.createdAt)}</span>
        {comment.parentCommentId !== null ? <span>回复</span> : null}
        {deleted ? <span>已删除（{formatDateTime(comment.deletedAt)}）</span> : null}

        <span className="ml-auto flex items-center gap-1">
          {canReply && comment.parentCommentId === null && !deleted ? (
            <Button variant="ghost" size="sm" onClick={onReply}>
              <MessageSquare />
              回复
            </Button>
          ) : null}
          {deleted ? null : (
            <Can permission={TASK_PERMISSIONS.COMMENT_DELETE}>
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

      {deleted ? (
        <p className="text-sm text-muted-foreground italic">该评论已删除</p>
      ) : (
        // `whitespace-pre-wrap` + 文本节点：React 默认转义，不存在 XSS 面（决策 D108）
        <p className="text-sm whitespace-pre-wrap">{comment.content}</p>
      )}
    </article>
  );
}
