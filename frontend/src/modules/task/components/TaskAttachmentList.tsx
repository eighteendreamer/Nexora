import { Info, Paperclip, Trash2 } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import {
  useDeleteTaskAttachment,
  useRegisterTaskAttachment,
  useTaskAttachments,
} from "../hooks/use-task-attachments";
import {
  buildTaskStorageKey,
  describeTaskError,
  exceedsAttachmentSizeLimit,
  formatDateTime,
  formatFileSize,
} from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import {
  TASK_ATTACHMENT_NO_DOWNLOAD_NOTE,
  TASK_ATTACHMENT_STATUS_BADGE_CLASSES,
  TASK_ATTACHMENT_STATUS_LABELS,
  TASK_LIMITS,
  type TaskAttachment,
  type TaskAttachmentStatus,
} from "../types";

/**
 * 附件区块（**登记元数据，不提供下载**）。
 *
 * ## ★ 为什么没有下载按钮，而且必须写在界面上
 *
 * `TaskAttachmentResponse` 带 `downloadable` 字段，但 **M19（对象存储）未交付**：
 *
 * - `storageKey` 是对象存储的内部标识（库层 CHECK 禁止它是 URL）；
 * - **没有可用的下载链路**；
 * - 因此 `downloadable` 即使为真也**下载不了**。
 *
 * 决策 D85：**不做一个假的下载按钮**——那会让人以为功能坏了。
 * 取而代之的是常驻说明（{@link TASK_ATTACHMENT_NO_DOWNLOAD_NOTE}）。
 *
 * ## ★ 为什么选文件之后「上传」只是登记
 *
 * 契约里的附件是「登记元数据 + 状态流转」两段式，而 M08 **只交付了登记与删除**，
 * 没有「更新上传状态」的端点。因此：
 *
 * - `storageKey` 由前端生成（`buildTaskStorageKey`）；
 * - `uploadStatus` 提交 `PENDING`；
 * - **文件本体没有地方可传**——登记后的附件会一直是「上传中」。
 *
 * 本组件用一个**常驻的警示条**把这件事说清楚，而不是在提交后给一个
 * 「上传成功」的假提示。让用户以为文件已经存好，是「半交付」功能最容易造成的实际损失。
 *
 * ## 删除是**高危**动作
 *
 * 它是**物理删除**元数据（不是软删除），外部对象键随之失效，因此需要二次确认；
 * `confirmed: true` 由 `useDeleteTaskAttachment` 带上。
 */
export interface TaskAttachmentListProps {
  taskId: number;
  /** 是否发请求（只在「附件」标签激活时为真）。 */
  enabled: boolean;
}

export function TaskAttachmentList({ taskId, enabled }: TaskAttachmentListProps) {
  const [fileName, setFileName] = useState("");
  const [fileSize, setFileSize] = useState("");
  const [contentType, setContentType] = useState("");
  const [pendingDelete, setPendingDelete] = useState<TaskAttachment | null>(null);

  const query = useTaskAttachments(taskId, enabled);
  const register = useRegisterTaskAttachment(taskId);
  const remove = useDeleteTaskAttachment(taskId);

  const records = query.data ?? [];
  const overLimit = records.length >= TASK_LIMITS.ATTACHMENT_MAX_COUNT;

  const parsedSize = Number(fileSize);
  const sizeValid = fileSize.trim() !== "" && Number.isFinite(parsedSize) && parsedSize >= 0;
  const sizeTooLarge = sizeValid && exceedsAttachmentSizeLimit(parsedSize);
  const canSubmit =
    fileName.trim() !== "" && sizeValid && !sizeTooLarge && !register.isPending && !overLimit;

  const submit = () => {
    if (!canSubmit) {
      return;
    }
    const trimmedName = fileName.trim();
    const trimmedType = contentType.trim();

    register.mutate(
      {
        fileName: trimmedName,
        fileSize: parsedSize,
        contentType: trimmedType === "" ? undefined : trimmedType,
        storageKey: buildTaskStorageKey(taskId, trimmedName),
        uploadStatus: "PENDING",
      },
      {
        onSuccess: () => {
          setFileName("");
          setFileSize("");
          setContentType("");
        },
      },
    );
  };

  return (
    <div className="space-y-4">
      <Alert>
        <Info />
        <AlertTitle>附件仅登记元数据，不提供下载</AlertTitle>
        <AlertDescription className="space-y-1">
          <p>{TASK_ATTACHMENT_NO_DOWNLOAD_NOTE}</p>
          <p className="text-xs">
            当前「添加附件」只是把文件名与大小登记到任务上（状态为「上传中」）：
            接口没有接收文件本体的字段，也没有「更新上传状态」的端点，因此附件
            <strong>不会变成可用</strong>。 在 M19
            交付之前，请把文件放在团队既有的存储里，只在这里记录它的存在。
          </p>
        </AlertDescription>
      </Alert>

      <Can permission={TASK_PERMISSIONS.ATTACHMENT}>
        <div className="space-y-3 rounded-lg border p-3">
          <p className="text-sm font-medium">登记附件</p>

          <div className="grid gap-3 sm:grid-cols-3">
            <div className="space-y-2">
              <Label htmlFor="task-attachment-name">
                文件名 <span className="text-destructive">*</span>
              </Label>
              <Input
                id="task-attachment-name"
                value={fileName}
                placeholder="如 report.pdf"
                onChange={(event) => setFileName(event.target.value)}
              />
            </div>

            <div className="space-y-2">
              <Label htmlFor="task-attachment-size">
                文件大小（字节） <span className="text-destructive">*</span>
              </Label>
              <Input
                id="task-attachment-size"
                inputMode="numeric"
                value={fileSize}
                aria-invalid={sizeTooLarge}
                placeholder="如 1048576"
                onChange={(event) => setFileSize(event.target.value)}
              />
            </div>

            <div className="space-y-2">
              <Label htmlFor="task-attachment-type">内容类型</Label>
              <Input
                id="task-attachment-type"
                value={contentType}
                placeholder="如 application/pdf"
                onChange={(event) => setContentType(event.target.value)}
              />
            </div>
          </div>

          {sizeTooLarge ? (
            <p className="text-xs text-destructive">
              超过前端记录的大小上限 {formatFileSize(TASK_LIMITS.ATTACHMENT_MAX_SIZE_BYTES)}
              （实际以服务端配置为准），后端会拒绝。
            </p>
          ) : null}

          {overLimit ? (
            <p className="text-xs text-destructive">
              附件数已达前端记录的上限 {TASK_LIMITS.ATTACHMENT_MAX_COUNT} 个
              （实际以服务端配置为准）。请先删除不再需要的记录。
            </p>
          ) : null}

          <div className="flex items-center gap-2">
            <Button size="sm" disabled={!canSubmit} onClick={submit}>
              <Paperclip />
              {register.isPending ? "登记中…" : "登记附件"}
            </Button>
            <span className="text-xs text-muted-foreground">
              共 {records.length} / {TASK_LIMITS.ATTACHMENT_MAX_COUNT} 个（上限为前端兜底值）
            </span>
          </div>

          {register.error !== null && register.error !== undefined ? (
            <p className="text-sm text-destructive">{describeTaskError(register.error)}</p>
          ) : null}
        </div>
      </Can>

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={records.length === 0}
        emptyText="还没有附件记录。附件只能登记元数据（见上方说明），不能上传文件本体。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
        <ul className="space-y-2">
          {records.map((attachment) => (
            <li
              key={attachment.id}
              className="flex flex-wrap items-center gap-3 rounded-lg border p-2 text-sm"
            >
              <Paperclip className="size-4 text-muted-foreground" />
              <span className="max-w-[20rem] truncate" title={attachment.fileName}>
                {attachment.fileName}
              </span>
              <span className="text-xs text-muted-foreground">
                {formatFileSize(attachment.fileSize)}
              </span>
              {attachment.contentType === null ? null : (
                <span className="font-mono text-xs text-muted-foreground">
                  {attachment.contentType}
                </span>
              )}

              <Badge
                variant="outline"
                className={attachmentBadgeClass(attachment.uploadStatus)}
                title={
                  attachment.downloadable
                    ? "后端标记为可下载，但当前没有下载链路（M19 未交付），因此界面不提供下载按钮"
                    : "文件本体未上传，也没有更新状态的端点，因此会一直停留在这个状态"
                }
              >
                {attachmentStatusLabel(attachment.uploadStatus)}
              </Badge>

              <span className="text-xs text-muted-foreground">
                {formatDateTime(attachment.createdAt)}
              </span>

              <Can permission={TASK_PERMISSIONS.ATTACHMENT_DELETE}>
                <Button
                  variant="ghost"
                  size="sm"
                  className="ml-auto text-destructive"
                  title="删除附件元数据（高危：物理删除，需二次确认）"
                  onClick={() => setPendingDelete(attachment)}
                >
                  <Trash2 />
                  删除
                </Button>
              </Can>
            </li>
          ))}
        </ul>
      </DataState>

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
        title="删除附件"
        description={`这是物理删除：附件记录会被永久移除，外部对象键随之失效。${
          pendingDelete === null ? "" : `（${pendingDelete.fileName}）`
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

/** 上传状态的展示文案（不认识的取值原样展示）。 */
function attachmentStatusLabel(status: string): string {
  return TASK_ATTACHMENT_STATUS_LABELS[status as TaskAttachmentStatus] ?? status;
}

/** 上传状态的徽标配色（不认识的取值用中性色）。 */
function attachmentBadgeClass(status: string): string {
  return (
    TASK_ATTACHMENT_STATUS_BADGE_CLASSES[status as TaskAttachmentStatus] ??
    "border-border bg-muted text-muted-foreground"
  );
}
