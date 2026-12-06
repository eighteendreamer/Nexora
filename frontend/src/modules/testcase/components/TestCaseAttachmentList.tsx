/**
 * 用例附件列表（登记 / 删除）。
 *
 * ## ⚠️ 本阶段**只登记元数据，不做文件上传**（M19 Storage 未交付）
 *
 * 登记后附件的 `uploadStatus` 是 `PENDING`、`storageKey` 为空。
 * 因此界面上必须**如实显示**「待上传」而不是假装它已经可用——
 * 假装可用会让用户点开一个不存在的文件，而那个失败发生在
 * 文件存储那一层，排查方向完全错。
 *
 * 本组件在列表上方常驻一条说明，把这件事**告诉用户**而不是藏起来。
 *
 * ## ⚠️ 下载：按 `storageKey` 向 M19 换短时效地址（O-47）
 *
 * 2026-10-31 起响应**含 `storageKey`**（三模块统一口径）。
 * 下载 = `storageApi.downloadUrlByKey(key, fileName)` → `window.open(url)`。
 *
 * ⚠️ **只有 `READY` 且 `storageKey` 非空时才给按钮** ——
 * 本组件的登记流程**不上传字节**，所以刚登记的附件必然没有下载入口；
 * 做一个假按钮会让人以为功能坏了（失败发生在存储层，排查方向完全错）。
 *
 * ## ⚠️ 删除是**高危 + 二次确认**
 *
 * 附件是「资料」，删了就无法从数据库恢复。因此本组件用确认对话框，
 * 且把 `confirmed: true` **真的传给后端**——前端确认框不是安全边界。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { FileDropzone, storageApi, type StorageObjectView } from "@/modules/storage";

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import {
  useConfirmTestCaseAttachment,
  useDeleteTestCaseAttachment,
  useRegisterTestCaseAttachment,
} from "../hooks/use-test-case-mutations";
import { formatDateTime, formatFileSize } from "../lib/testcase-format";
import { TESTCASE_PERMISSIONS } from "../permissions";
import type { TestCaseAttachment, UploadStatus } from "../types";

/** 上传状态 → 显示文案。 */
const STATUS_LABELS: Record<UploadStatus, string> = {
  PENDING: "待上传",
  READY: "可用",
  FAILED: "上传失败",
};

/**
 * 附件列表。
 *
 * @param props.testCaseId 用例标识
 * @param props.attachments 现有附件
 * @param props.disabled    是否只读
 */
export function TestCaseAttachmentList({
  testCaseId,
  attachments,
  disabled = false,
}: {
  testCaseId: number;
  attachments: TestCaseAttachment[];
  disabled?: boolean;
}) {
  const [error, setError] = useState<string | null>(null);
  const [deleting, setDeleting] = useState<TestCaseAttachment | null>(null);
  const [downloadError, setDownloadError] = useState<string | null>(null);

  const register = useRegisterTestCaseAttachment(testCaseId);
  const confirm = useConfirmTestCaseAttachment(testCaseId);
  const remove = useDeleteTestCaseAttachment(testCaseId);

  const uploading = register.isPending || confirm.isPending;

  const handleUploaded = async (object: StorageObjectView, file: File) => {
    setError(null);
    try {
      const attachmentId = await register.mutateAsync({
        fileName: file.name.slice(0, 256),
        fileSize: file.size,
        contentType: file.type === "" ? null : file.type.slice(0, 255),
      });
      await confirm.mutateAsync({ attachmentId, storageKey: object.key });
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "上传附件失败");
    }
  };

  /**
   * 下载：向 M19 换一个短时效的预签名地址，然后让浏览器去取。
   *
   * ⚠️ 按 `storageKey` 换（本模块只存了 key，没有 M19 的对象 id）。
   *
   * @param attachment 附件
   */
  const handleDownload = async (attachment: TestCaseAttachment) => {
    if (attachment.storageKey === null) {
      setDownloadError("这条附件没有对象键（文件尚未上传），无法下载。");
      return;
    }
    setDownloadError(null);
    try {
      const signed = await storageApi.downloadUrlByKey(attachment.storageKey, attachment.fileName);
      window.open(signed.url, "_blank", "noopener,noreferrer");
    } catch (cause) {
      setDownloadError(cause instanceof Error ? cause.message : "下载失败");
    }
  };

  const confirmDelete = async () => {
    if (!deleting) {
      return;
    }
    setError(null);
    try {
      // ⚠️ confirmed 必须真的传上去
      await remove.mutateAsync({ attachmentId: deleting.id, confirmed: true });
      setDeleting(null);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "删除失败");
    }
  };

  return (
    <div className="flex flex-col gap-2">
      {attachments.length === 0 ? (
        <p className="text-sm text-muted-foreground">暂无附件</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>文件名</TableHead>
              <TableHead className="w-28">大小</TableHead>
              <TableHead className="w-28">状态</TableHead>
              <TableHead className="w-40">登记时间</TableHead>
              <TableHead className="w-16" />
              {!disabled && <TableHead className="w-16" />}
            </TableRow>
          </TableHeader>
          <TableBody>
            {attachments.map((attachment) => (
              <TableRow key={attachment.id}>
                <TableCell className="truncate">{attachment.fileName}</TableCell>
                <TableCell className="text-xs text-muted-foreground">
                  {formatFileSize(attachment.fileSize)}
                </TableCell>
                <TableCell className="text-xs">
                  {STATUS_LABELS[attachment.uploadStatus] ?? attachment.uploadStatus}
                </TableCell>
                <TableCell className="text-xs text-muted-foreground">
                  {formatDateTime(attachment.createdAt)}
                </TableCell>
                <TableCell>
                  {/* ⚠️ 只有「已核实 + 有对象键」才给下载入口 */}
                  {attachment.uploadStatus === "READY" && attachment.storageKey !== null ? (
                    <Button
                      variant="ghost"
                      size="sm"
                      title="向对象存储换一个短时效的下载地址"
                      onClick={() => void handleDownload(attachment)}
                    >
                      下载
                    </Button>
                  ) : null}
                </TableCell>
                {!disabled && (
                  <TableCell>
                    <Can permission={TESTCASE_PERMISSIONS.ATTACHMENT_DELETE}>
                      <Button variant="ghost" size="sm" onClick={() => setDeleting(attachment)}>
                        删除
                      </Button>
                    </Can>
                  </TableCell>
                )}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      {downloadError !== null && (
        <p className="text-sm text-destructive" role="alert">
          下载失败：{downloadError}
        </p>
      )}

      {error && (
        <p className="text-sm text-destructive" role="alert">
          {error}
        </p>
      )}

      {!disabled && (
        <Can permission={TESTCASE_PERMISSIONS.ATTACHMENT_ADD}>
          <FileDropzone
            onUploaded={(object, file) => void handleUploaded(object, file)}
            disabled={uploading}
          />
        </Can>
      )}

      <AlertDialog open={deleting !== null} onOpenChange={(open) => !open && setDeleting(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>确认删除附件「{deleting?.fileName}」？</AlertDialogTitle>
            <AlertDialogDescription>附件一旦删除就无法从数据库恢复。</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction onClick={() => void confirmDelete()}>确认删除</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}
