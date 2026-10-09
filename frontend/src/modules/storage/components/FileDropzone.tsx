/**
 * 文件投放区（`07-ui-pages.md` §三）。
 *
 * ## ⚠️⚠️ 它是「**无路由模块**」的对外入口
 *
 * 本模块**没有页面**（§34 没有「存储」段），因此上传的落点在
 * **消费方的页面**上 —— 需求 / 任务 / 用例的附件区各放一个本组件。
 *
 * ## ⚠️ 上传成功后**不自己登记附件**
 *
 * 「这个文件属于哪个需求」**不在本模块**（`00-scope` D3）。
 * 本组件只把**核实通过的快照**交给调用方（`onUploaded`），
 * 由调用方去调**自己模块**的「登记元数据」接口。
 *
 * ⚠️ 这个分工是刻意的：让本组件去调别的模块的接口，会让
 * 「附件归属」这件事出现**第二个实现**。
 *
 * ## ⚠️ 两种失败要分开说
 *
 * - **分片失败**（>8 MiB）→ 可重试，
 *   重试**不会成功**，不该显示「重试」按钮；
 * - **其他失败** → 「网络 / 存储的问题」，可以重试。
 *
 * ⚠️ 把它们合成一句「上传失败」会让用户对着一个**做不到的事**反复重试。
 */
import { useRef, useState } from "react";

import { Button } from "@/components/ui/button";

import { usePresignedUpload } from "../hooks/use-presigned-upload";
import type { StorageObjectView, UploadProgress as UploadProgressValue } from "../types";
import { UploadProgress } from "./UploadProgress";

/** 允许的文件类型（**与后端不做白名单一致** —— 见下）。 */
export interface FileDropzoneProps {
  /**
   * 上传并核实成功后的回调（调用方据此登记附件元数据）。
   *
   * ⚠️⚠️ <strong>第二个参数是必须的</strong>：调用方登记附件时**需要原始文件名**，
   * 而 `StorageObjectView` 里没有它 —— 键的形状是 `t{租户}/{年}/{月}/{ULID}`，
   * **不含文件名**。只给对象视图的话，调用方**无法凑出**登记请求的 `fileName`。
   */
  onUploaded?: (object: StorageObjectView, file: File) => void;
  /** 是否禁用（例如无 `storage:upload` 权限，或页面只读）。 */
  disabled?: boolean;
  /** 接受的文件类型（透传给 `<input type="file">`）。 */
  accept?: string;
}

/**
 * 文件投放区。
 *
 * ⚠️ **不做 MIME 白名单校验** —— 后端也不做（`02-domain-model` §4.2）：
 * 白名单会**误拒合法类型**，而真正要紧的「下载时不执行它」
 * 由 `Content-Disposition: attachment` 保证。
 * `accept` 只是**文件选择器的筛选提示**，不是安全边界。
 *
 * @param props 组件属性
 */
export function FileDropzone({ onUploaded, disabled, accept }: FileDropzoneProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [progress, setProgress] = useState<UploadProgressValue | null>(null);
  const [error, setError] = useState<{ message: string; retryable: boolean } | null>(null);
  const [fileName, setFileName] = useState<string>("");
  const [dragging, setDragging] = useState(false);

  const upload = usePresignedUpload();

  /** 处理一个选中的文件。 */
  const handleFile = (file: File) => {
    setError(null);
    setFileName(file.name);
    setProgress({
      uploadedBytes: 0,
      totalBytes: file.size,
      completedParts: 0,
      totalParts: 1,
    });

    upload.mutate(
      { file, onProgress: setProgress },
      {
        onSuccess: (object) => {
          setProgress(null);
          // ⚠️ 把 file 一起交出去：调用方要用 file.name 填登记请求的 fileName
          onUploaded?.(object, file);
        },
        onError: (err: unknown) => {
          setProgress(null);
          // ⚠️ 区分「功能还没做」与「这次失败了」—— 前者重试不会成功
          setError({
            message: err instanceof Error ? err.message : "上传失败",
            // ⚠️ 分片上传已接通（2026-10-09），失败一律可重试 ——
            //    此前这里靠 MultipartNotAvailableError 区分「功能还没做」。
            retryable: true,
          });
        },
      },
    );
  };

  const busy = upload.isPending;

  return (
    <div className="space-y-3">
      <div
        className={[
          "rounded-lg border-2 border-dashed p-6 text-center transition-colors",
          dragging ? "border-primary bg-accent" : "border-muted-foreground/25",
          disabled ? "cursor-not-allowed opacity-50" : "cursor-pointer",
        ].join(" ")}
        onDragOver={(event) => {
          if (disabled) {
            return;
          }
          event.preventDefault();
          setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={(event) => {
          if (disabled) {
            return;
          }
          event.preventDefault();
          setDragging(false);
          const file = event.dataTransfer.files.item(0);
          if (file) {
            handleFile(file);
          }
        }}
        onClick={() => {
          if (!disabled && !busy) {
            inputRef.current?.click();
          }
        }}
        role="button"
        tabIndex={disabled ? -1 : 0}
        onKeyDown={(event) => {
          if (!disabled && !busy && (event.key === "Enter" || event.key === " ")) {
            inputRef.current?.click();
          }
        }}
      >
        <p className="text-sm">把文件拖到这里，或点击选择</p>
        <p className="text-muted-foreground mt-1 text-xs">超过 8 MiB 会自动走分片上传</p>
        <input
          ref={inputRef}
          type="file"
          className="hidden"
          accept={accept}
          disabled={disabled || busy}
          onChange={(event) => {
            const file = event.target.files?.item(0);
            if (file) {
              handleFile(file);
            }
            // ⚠️ 清空 value，否则连续选同一个文件不会触发 change
            event.target.value = "";
          }}
        />
      </div>

      {progress ? <UploadProgress progress={progress} fileName={fileName} /> : null}

      {error ? (
        <div className="border-destructive/50 bg-destructive/5 rounded-md border p-3 text-sm">
          <p className="text-destructive">{error.message}</p>
          {error.retryable ? (
            <p className="text-muted-foreground mt-1 text-xs">
              可以重试；若持续失败请联系管理员检查对象存储
            </p>
          ) : (
            // ⚠️ 不显示「重试」—— 重试不会成功，那会让用户反复试一件做不到的事
            <p className="text-muted-foreground mt-1 text-xs">
              这是功能尚未接通，不是本次失败，重试不会成功
            </p>
          )}
          <Button variant="ghost" size="sm" className="mt-2" onClick={() => setError(null)}>
            知道了
          </Button>
        </div>
      ) : null}
    </div>
  );
}
