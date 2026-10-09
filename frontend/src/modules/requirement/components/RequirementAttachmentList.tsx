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
  useDeleteRequirementAttachment,
  useRegisterRequirementAttachment,
  useRequirementAttachments,
  useUpdateAttachmentStatus,
} from "../hooks/use-requirement-attachments";
import {
  describeRequirementError,
  exceedsAttachmentSizeLimit,
  formatFileSize,
} from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import {
  ATTACHMENT_STATUS_BADGE_CLASSES,
  ATTACHMENT_STATUS_LABELS,
  ATTACHMENT_STATUS_TRANSITIONS,
  REQUIREMENT_LIMITS,
  type AttachmentStatus,
  type RequirementAttachment,
} from "../types";

/**
 * 附件列表 + 上传入口。
 *
 * ## ⚠️ 上传走 M19（对象存储），**登记只写元数据**
 *
 * M19 已交付，上传是**三步**（`Nexora_Storage/01-module-design` D10）：
 *
 * ```
 * ① FileDropzone → M19  POST /storage/uploads（服务端预分配 key）
 * ② FileDropzone → S3   PUT（直传，**不带平台令牌**）
 * ③ FileDropzone → M19  POST /storage/objects/{key}/verify（服务端核实）
 * ④ 本组件       → M07  POST /attachments（回传 key，登记元数据）
 * ```
 *
 * ⚠️ **`storageKey` 不再是前端生成的**（原先用 `buildStorageKey`）：
 * 客户端自选 key 意味着它可以填 `t{其它租户}/...` 的前缀，
 * 而登记**不校验**它 —— 那是**不报错**的越权。现在 key 由服务端签发，
 * 登记时后端还会调 `requireIssued` 复核。
 *
 * ⚠️ **`READY` 不再由客户端推进**：它由 M19 的核实结果驱动
 * （后端在登记时查快照，或收到核实事件后置位）。
 * 因此行内按钮**只剩「标记为失败」与「重试」** ——
 * 那两件事是「客户端知道得比服务端多」的情形（例如网络断了）。
 *
 * ## 状态按钮由后端的状态机决定
 *
 * 前端按 `ATTACHMENT_STATUS_TRANSITIONS` 只显示合法的目标状态 ——
 * 与「流转按钮由 `allowedActions` 驱动」是同一判据：状态机只有一份实现。
 *
 * ## 大小上限只做**提前提示**
 *
 * 前端兜底值是 `REQUIREMENT_LIMITS.ATTACHMENT_MAX_SIZE_BYTES`（20 MiB），
 * 但真正的上限在后端配置项里，前端读不到。因此超限时**仍然提交**，
 * 由后端的 `REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED` 兜底——前端硬拦会在
 * 「租户把上限调大了」时误拦。
 */
export interface RequirementAttachmentListProps {
  requirementId: number;
  /** 是否发请求（只在「附件」标签激活时为真）。 */
  enabled: boolean;
}

export function RequirementAttachmentList({
  requirementId,
  enabled,
}: RequirementAttachmentListProps) {
  const [pendingDelete, setPendingDelete] = useState<RequirementAttachment | null>(null);
  const [downloadError, setDownloadError] = useState<string | null>(null);

  const query = useRequirementAttachments(requirementId, enabled);
  const register = useRegisterRequirementAttachment(requirementId);
  const updateStatus = useUpdateAttachmentStatus(requirementId);
  const remove = useDeleteRequirementAttachment(requirementId);

  const rows = query.data ?? [];
  const atLimit = rows.length >= REQUIREMENT_LIMITS.ATTACHMENT_MAX_COUNT;

  /**
   * 上传并核实成功后登记元数据。
   *
   * ⚠️ **只用 M19 返回的 `object.key`** —— **不再自己拼键**。
   * ⚠️ **不传 `uploadStatus`**：就绪与否由 M19 的核实结果决定（后端查快照）。
   *
   * @param object M19 核实通过的对象快照
   * @param file   原始文件（`StorageObjectView` 里没有文件名，键里也不含它）
   */
  /**
   * 下载：向 M19 换一个**短时效**的预签名地址，然后让浏览器去取。
   *
   * ⚠️ **按 `storageKey` 换地址**（不是按对象 id）—— 本模块只存了 key
   * （`Nexora_Storage/04-api-contract` §1.2.1）。
   * ⚠️ **不自己 `fetch` 字节**：URL 指向对象存储的域名，
   * 让浏览器直接下载才能用上它写死的 `Content-Disposition: attachment`。
   */
  const handleDownload = async (attachment: RequirementAttachment) => {
    setDownloadError(null);
    try {
      const signed = await storageApi.downloadUrlByKey(attachment.storageKey, attachment.fileName);
      // ⚠️ noopener：不让对象存储那个页面拿到本页的 window 引用
      window.open(signed.url, "_blank", "noopener,noreferrer");
    } catch (err) {
      setDownloadError(describeRequirementError(err));
    }
  };

  const handleUploaded = (object: StorageObjectView, file: File) => {
    register.mutate({
      fileName: file.name.slice(0, 256),
      fileSize: file.size,
      contentType: file.type === "" ? null : file.type.slice(0, 255),
      storageKey: object.key,
    });
  };

  return (
    <div className="space-y-4">
      <Alert>
        <Info />
        <AlertTitle>附件上传后需要「核实」才会变成可用</AlertTitle>
        <AlertDescription>
          上传走对象存储（M19）：服务端预分配键 → 浏览器直传 → <strong>服务端核实</strong>。 ⚠️
          「是否可用」由服务端的核实结果决定（客户端说了不算）， 因此上传完成后
          <strong>可能需要稍候刷新</strong>才会显示「可用」。 ⚠️ 分片上传尚未接通，
          <strong>超过 8 MiB 的文件暂时传不了</strong>。
        </AlertDescription>
      </Alert>

      <div className="flex flex-wrap items-center gap-2">
        <Can permission={REQUIREMENT_PERMISSIONS.ATTACHMENT}>
          {/* ⚠️ 上传由 M19 的 FileDropzone 负责（三步：预分配 → 直传 → 核实）；
              本组件只在核实成功后登记元数据。 */}
          <FileDropzone onUploaded={handleUploaded} disabled={atLimit || register.isPending} />
        </Can>

        <span className="text-xs text-muted-foreground">
          已 {rows.length} / {REQUIREMENT_LIMITS.ATTACHMENT_MAX_COUNT}（前端兜底上限）
        </span>
      </div>

      {register.error !== null && register.error !== undefined ? (
        <p className="text-sm text-destructive">{describeRequirementError(register.error)}</p>
      ) : null}

      {downloadError === null ? null : (
        <p className="text-sm text-destructive">下载失败：{downloadError}</p>
      )}

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={rows.length === 0}
        emptyText="还没有附件。附件用于存放原型、截图、外部文档链接等。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
        <ul className="space-y-2">
          {rows.map((attachment) => (
            <li
              key={attachment.id}
              className="flex flex-wrap items-center gap-2 rounded-lg border p-2 text-sm"
            >
              <Paperclip className="size-3.5 shrink-0 text-muted-foreground" />
              <span className="max-w-[18rem] truncate" title={attachment.fileName}>
                {attachment.fileName}
              </span>
              <span className="text-xs text-muted-foreground">
                {formatFileSize(attachment.fileSize)}
                {attachment.contentType === null ? "" : ` · ${attachment.contentType}`}
              </span>

              <AttachmentStatusBadge status={attachment.uploadStatus} />

              {exceedsAttachmentSizeLimit(attachment.fileSize) ? (
                <span
                  className="text-xs text-destructive"
                  title="超过前端兜底上限；真实上限由后端配置决定，保存时以后端判定为准"
                >
                  超过前端兜底上限
                </span>
              ) : null}

              <span
                className="font-mono text-xs text-muted-foreground"
                title={attachment.storageKey}
              >
                {attachment.storageKey.length > 28
                  ? `${attachment.storageKey.slice(0, 28)}…`
                  : attachment.storageKey}
              </span>

              <span className="ml-auto flex items-center gap-1">
                {/* 下载只在 READY 时出现 —— 未就绪时存储里还没有字节 */}
                {attachment.uploadStatus === "READY" ? (
                  <Button
                    variant="ghost"
                    size="sm"
                    title="向对象存储换一个短时效的下载地址"
                    onClick={() => void handleDownload(attachment)}
                  >
                    <Download />
                    下载
                  </Button>
                ) : null}

                <Can permission={REQUIREMENT_PERMISSIONS.ATTACHMENT}>
                  {ATTACHMENT_STATUS_TRANSITIONS[attachment.uploadStatus as AttachmentStatus]?.map(
                    (target) => (
                      <Button
                        key={target}
                        variant="ghost"
                        size="sm"
                        disabled={updateStatus.isPending}
                        title={`把上传状态改为「${ATTACHMENT_STATUS_LABELS[target]}」`}
                        onClick={() =>
                          updateStatus.mutate({
                            attachmentId: attachment.id,
                            payload: { uploadStatus: target },
                          })
                        }
                      >
                        {target === "FAILED" ? "标记为失败" : "重试"}
                      </Button>
                    ),
                  )}
                </Can>

                <Can permission={REQUIREMENT_PERMISSIONS.ATTACHMENT_DELETE}>
                  <Button
                    variant="ghost"
                    size="sm"
                    className="text-destructive"
                    onClick={() => setPendingDelete(attachment)}
                    title="删除附件（需二次确认）"
                  >
                    <Trash2 />
                    删除
                  </Button>
                </Can>
              </span>
            </li>
          ))}
        </ul>
      </DataState>

      <p className="text-xs text-muted-foreground">
        上传状态只允许「上传中 → 可用 / 失败」与「失败 → 上传中」（与后端一致），
        因此每行只会出现合法的目标状态按钮。
      </p>

      {updateStatus.error !== null && updateStatus.error !== undefined ? (
        <p className="text-sm text-destructive">{describeRequirementError(updateStatus.error)}</p>
      ) : null}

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
        title="删除附件"
        description={`将删除附件记录「${pendingDelete?.fileName ?? ""}」。删除不可恢复；对象存储尚未交付，因此没有文件本体需要一并清理。`}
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

/** 上传状态徽标（不认识的值原样展示）。 */
function AttachmentStatusBadge({ status }: { status: string }) {
  const known = status in ATTACHMENT_STATUS_BADGE_CLASSES;
  const className = known
    ? ATTACHMENT_STATUS_BADGE_CLASSES[status as AttachmentStatus]
    : "border-border bg-muted text-muted-foreground";
  const label = known ? ATTACHMENT_STATUS_LABELS[status as AttachmentStatus] : status;
  return (
    <Badge variant="outline" className={className}>
      {label}
    </Badge>
  );
}
