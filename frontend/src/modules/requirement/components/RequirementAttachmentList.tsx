import { Download, Info, Paperclip, Trash2, Upload } from "lucide-react";
import { useRef, useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";

import {
  useDeleteRequirementAttachment,
  useRegisterRequirementAttachment,
  useRequirementAttachments,
  useUpdateAttachmentStatus,
} from "../hooks/use-requirement-attachments";
import {
  buildStorageKey,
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
 * ## ⚠️ M19（对象存储）未交付，因此**不能真正上传**
 *
 * 契约里的附件是两段式：`POST` 登记元数据得到 `PENDING`，对象存储传完后
 * `PATCH` 置为 `READY`。当前**没有对象存储**，`storageKey` 只能由前端生成
 * （`buildStorageKey`），文件内容**无处可传**。
 *
 * 本组件的处理是**如实呈现**，而不是假装上传成功：
 *
 * 1. 顶部常驻一条提示，写明「文件本体尚未接入对象存储」；
 * 2. 选择文件后只**登记元数据**，附件停在「上传中」；
 * 3. 提供「标记为可用 / 标记为失败 / 重试」——它们是**人工推进状态**的入口，
 *    在没有对象存储时这是唯一能走完 `PENDING → READY` 的方式；
 * 4. 「下载」按钮**只在 `READY` 时渲染**，且点击时明确说明「没有可下载的地址」
 *    （后端没有下载接口，`storageKey` 也不是 URL）。**不渲染一个点了报错的按钮**。
 *
 * ## 状态按钮由后端的状态机决定
 *
 * 只允许三条边（`PENDING → READY` / `PENDING → FAILED` / `FAILED → PENDING`），
 * 前端按 `ATTACHMENT_STATUS_TRANSITIONS` 只显示合法的目标状态——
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
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [pendingDelete, setPendingDelete] = useState<RequirementAttachment | null>(null);

  const query = useRequirementAttachments(requirementId, enabled);
  const register = useRegisterRequirementAttachment(requirementId);
  const updateStatus = useUpdateAttachmentStatus(requirementId);
  const remove = useDeleteRequirementAttachment(requirementId);

  const rows = query.data ?? [];
  const atLimit = rows.length >= REQUIREMENT_LIMITS.ATTACHMENT_MAX_COUNT;

  const handleFiles = (files: FileList | null) => {
    if (files === null || files.length === 0) {
      return;
    }
    // 一次只登记一个：登记接口是单条语义，批量提交会在中途失败时留下半成品
    const file = files[0];
    register.mutate(
      {
        fileName: file.name.slice(0, 256),
        fileSize: file.size,
        contentType: file.type === "" ? null : file.type.slice(0, 255),
        storageKey: buildStorageKey(requirementId, file.name),
      },
      {
        onSettled: () => {
          if (fileInputRef.current !== null) {
            fileInputRef.current.value = "";
          }
        },
      },
    );
  };

  return (
    <div className="space-y-4">
      <Alert>
        <Info />
        <AlertTitle>附件目前只能登记元数据</AlertTitle>
        <AlertDescription>
          对象存储（M19）尚未交付，因此<strong>文件本体不会被上传</strong>
          ：这里记录文件名、大小与类型，并把对象存储键登记为{" "}
          <code className="font-mono text-xs">
            requirement/&lt;id&gt;/&lt;时间戳&gt;-&lt;文件名&gt;
          </code>
          （由前端生成）。登记后附件处于「上传中」，可用行内按钮人工推进到「可用」。
          请勿在此上传含敏感信息的文件。
        </AlertDescription>
      </Alert>

      <div className="flex flex-wrap items-center gap-2">
        <Can permission={REQUIREMENT_PERMISSIONS.ATTACHMENT}>
          <input
            ref={fileInputRef}
            type="file"
            className="hidden"
            onChange={(event) => handleFiles(event.target.files)}
          />
          <Button
            size="sm"
            disabled={register.isPending || atLimit}
            title={
              atLimit
                ? `附件数已达前端兜底上限 ${REQUIREMENT_LIMITS.ATTACHMENT_MAX_COUNT} 个（真实上限由后端配置决定），请先删除不再需要的附件`
                : "选择文件后只登记元数据（文件本体不会上传）"
            }
            onClick={() => fileInputRef.current?.click()}
          >
            <Upload />
            {register.isPending ? "登记中…" : "登记附件"}
          </Button>
        </Can>

        <span className="text-xs text-muted-foreground">
          已 {rows.length} / {REQUIREMENT_LIMITS.ATTACHMENT_MAX_COUNT}（前端兜底上限）
        </span>
      </div>

      {register.error !== null && register.error !== undefined ? (
        <p className="text-sm text-destructive">{describeRequirementError(register.error)}</p>
      ) : null}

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
                {/* 下载只在 READY 时出现，且明确说明没有真实地址 */}
                {attachment.uploadStatus === "READY" ? (
                  <Button
                    variant="ghost"
                    size="sm"
                    title="对象存储尚未交付，后端也没有下载接口，因此这里无法真正下载"
                    onClick={() =>
                      window.alert(
                        "对象存储（M19）尚未交付，附件没有可下载的地址。\n这里登记的是对象存储键，不是可访问的 URL。",
                      )
                    }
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
                        {target === "READY"
                          ? "标记为可用"
                          : target === "FAILED"
                            ? "标记为失败"
                            : "重试"}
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
