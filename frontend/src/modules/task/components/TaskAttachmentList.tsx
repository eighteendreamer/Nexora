import { Download, Info, Paperclip, Trash2 } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { FileDropzone, storageApi, type StorageObjectView } from "@/modules/storage";

import {
  useDeleteTaskAttachment,
  useRegisterTaskAttachment,
  useTaskAttachments,
} from "../hooks/use-task-attachments";
import { describeTaskError, formatDateTime, formatFileSize } from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import {
  TASK_ATTACHMENT_STATUS_BADGE_CLASSES,
  TASK_ATTACHMENT_STATUS_LABELS,
  TASK_ATTACHMENT_UPLOAD_NOTE,
  TASK_LIMITS,
  type TaskAttachment,
  type TaskAttachmentStatus,
} from "../types";

/**
 * 附件区块（**上传走 M19，登记只写元数据**）。
 *
 * ## ★ 下载：按 `storageKey` 向 M19 换一个短时效地址（O-47）
 *
 * 响应带 `storageKey` 与 `downloadable`（2026-10-31 起三模块统一口径）。
 * 下载 = `storageApi.downloadUrlByKey(key, fileName)` → `window.open(url)`。
 *
 * ⚠️ **按钮只在 `downloadable === true` 且 `storageKey` 非空时出现** ——
 * 决策 D85 仍然成立：**不做一个假的下载按钮**（未核实/无字节时点它必然失败，
 * 而那个失败发生在存储层，排查方向完全错）。
 * ⚠️ **不自己 `fetch` 字节**：预签名 URL 指向对象存储的域名，
 * 让浏览器直接下载才能用上它写死的 `Content-Disposition: attachment`。
 *
 * ## ★ 上传是三步，`storageKey` 由服务端预分配
 *
 * M19 已交付（`Nexora_Storage/01-module-design` D10）：
 *
 * ```
 * ① FileDropzone → M19  POST /storage/uploads（服务端预分配 key）
 * ② FileDropzone → S3   PUT（直传，**不带平台令牌**）
 * ③ FileDropzone → M19  POST /storage/objects/{key}/verify（服务端核实）
 * ④ 本组件       → M08  POST /attachments（回传 key，登记元数据）
 * ```
 *
 * ⚠️ **`storageKey` 不再是前端生成的**（原先用 `buildTaskStorageKey`）：
 * 客户端自选 key 意味着它可以填 `t{其它租户}/...` 的前缀，
 * 而登记**不校验**它 —— 那是**不报错**的越权。现在键由服务端签发，
 * 登记时后端还会调 `requireIssued` 复核。
 *
 * ⚠️ **`uploadStatus` 不再由客户端指定**：是否可用由 M19 的核实结果驱动。
 * 客户端报 `READY` 会被后端拒绝（400）。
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
  const [pendingDelete, setPendingDelete] = useState<TaskAttachment | null>(null);
  const [downloadError, setDownloadError] = useState<string | null>(null);

  const query = useTaskAttachments(taskId, enabled);
  const register = useRegisterTaskAttachment(taskId);
  const remove = useDeleteTaskAttachment(taskId);

  const records = query.data ?? [];
  const overLimit = records.length >= TASK_LIMITS.ATTACHMENT_MAX_COUNT;

  /**
   * 上传并核实成功后登记元数据。
   *
   * ⚠️ **只用 M19 返回的 `object.key`** —— **不再自己拼键**（原先用
   * `buildTaskStorageKey`，而客户端自选的键可以带别的租户前缀，且**不报错**）。
   * ⚠️ **不传 `uploadStatus`**：就绪与否由 M19 的核实结果决定（后端查快照）。
   *
   * @param object M19 核实通过的对象快照
   * @param file   原始文件（`StorageObjectView` 里没有文件名，键里也不含它）
   */
  const handleUploaded = (object: StorageObjectView, file: File) => {
    register.mutate({
      fileName: file.name.slice(0, 256),
      fileSize: file.size,
      contentType: file.type === "" ? undefined : file.type.slice(0, 255),
      storageKey: object.key,
    });
  };

  /**
   * 下载：向 M19 换一个**短时效**的预签名地址，然后让浏览器去取。
   *
   * ⚠️ 按 `storageKey` 换（不是按对象 id）—— 本模块只存了 key。
   *
   * @param attachment 附件
   */
  const handleDownload = async (attachment: TaskAttachment) => {
    if (attachment.storageKey === null) {
      setDownloadError("这条附件没有对象键（文件尚未上传），无法下载。");
      return;
    }
    setDownloadError(null);
    try {
      const signed = await storageApi.downloadUrlByKey(attachment.storageKey, attachment.fileName);
      // ⚠️ noopener：不让对象存储那个页面拿到本页的 window 引用
      window.open(signed.url, "_blank", "noopener,noreferrer");
    } catch (err) {
      setDownloadError(describeTaskError(err));
    }
  };

  return (
    <div className="space-y-4">
      <Alert>
        <Info />
        <AlertTitle>附件上传后需要「核实」才会变成可用</AlertTitle>
        <AlertDescription className="space-y-1">
          <p>{TASK_ATTACHMENT_UPLOAD_NOTE}</p>
          <p className="text-xs">
            上传走对象存储（M19）：服务端预分配键 → 浏览器直传 → <strong>服务端核实</strong>。 ⚠️
            「是否可用」由服务端的核实结果决定（客户端说了不算）， 因此上传完成后
            <strong>可能需要稍候刷新</strong>才会显示「可用」。 ⚠️ 分片上传尚未接通，
            <strong>超过 8 MiB 的文件暂时传不了</strong>。
          </p>
        </AlertDescription>
      </Alert>

      <Can permission={TASK_PERMISSIONS.ATTACHMENT}>
        <div className="space-y-3 rounded-lg border p-3">
          <p className="text-sm font-medium">上传附件</p>

          {/* ⚠️ 上传由 M19 的 FileDropzone 负责（服务端预分配键 → 直传 → 服务端核实）；
              本组件只在核实成功后登记元数据。 */}
          <FileDropzone onUploaded={handleUploaded} disabled={overLimit || register.isPending} />

          {overLimit ? (
            <p className="text-xs text-destructive">
              附件数已达前端记录的上限 {TASK_LIMITS.ATTACHMENT_MAX_COUNT} 个
              （实际以服务端配置为准）。请先删除不再需要的记录。
            </p>
          ) : null}

          <span className="text-xs text-muted-foreground">
            共 {records.length} / {TASK_LIMITS.ATTACHMENT_MAX_COUNT} 个（上限为前端兜底值）
          </span>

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
                    ? "文件已核实，可以下载"
                    : "文件本体未核实（或未上传），存储里还没有字节，因此不提供下载"
                }
              >
                {attachmentStatusLabel(attachment.uploadStatus)}
              </Badge>

              <span className="text-xs text-muted-foreground">
                {formatDateTime(attachment.createdAt)}
              </span>

              {/* ⚠️ 只有「已核实 + 有对象键」才给下载入口 —— 假按钮比没有按钮更糟 */}
              {attachment.downloadable && attachment.storageKey !== null ? (
                <Button
                  variant="ghost"
                  size="sm"
                  className="ml-auto"
                  title="向对象存储换一个短时效的下载地址"
                  onClick={() => void handleDownload(attachment)}
                >
                  <Download />
                  下载
                </Button>
              ) : null}

              <Can permission={TASK_PERMISSIONS.ATTACHMENT_DELETE}>
                <Button
                  variant="ghost"
                  size="sm"
                  className={
                    attachment.downloadable && attachment.storageKey !== null
                      ? "text-destructive"
                      : "ml-auto text-destructive"
                  }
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

      {downloadError !== null ? (
        <p className="text-sm text-destructive">下载失败：{downloadError}</p>
      ) : null}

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
