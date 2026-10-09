/**
 * Nexora_Storage 前端模块的对外出口。
 *
 * ## ⚠️ 本模块**没有页面**，也没有 `routes.tsx`
 *
 * `07-ui-pages.md` §二：§34 的九个段落里**没有「存储」这一段** ——
 * 而这是**设计上的正确**：「上传附件」这个动作**从来不属于存储模块**，
 * 它属于**需求 / 任务 / 用例**。
 *
 * 若给本模块建一个「文件管理」页，会造成**两个上传入口**：
 * 一个在需求里（有用），一个在存储里（传了之后**不知道它属于谁**）。
 *
 * ## 消费方怎么用
 *
 * ```tsx
 * import { FileDropzone, STORAGE_PERMISSIONS } from "@/modules/storage";
 *
 * <FileDropzone
 *   onUploaded={(object, file) =>
 *     registerAttachment({ storageKey: object.key, fileName: file.name, ... })
 *   }
 * />
 * ```
 *
 * ⚠️ **`onUploaded` 拿到的是核实通过的快照 + 原始 `File`** ——
 * 调用方据此去调**自己模块**的「登记元数据」接口。
 * 让本模块去调别的模块的接口，会让「附件归属」出现第二个实现。
 *
 * ⚠️ **第二个参数（`File`）不能省**：登记附件**需要原始文件名**，
 * 而 `StorageObjectView` 里没有它 —— 键的形状 `t{租户}/{年}/{月}/{ULID}`
 * **不含文件名**。
 */

export { storageApi } from "./api";
export { FileDropzone } from "./components/FileDropzone";
export { UploadProgress } from "./components/UploadProgress";
export {
  usePresignedUpload,
  uploadFile,
  MULTIPART_THRESHOLD,
  MultipartNotAvailableError,
} from "./hooks/use-presigned-upload";
export { storageKeys } from "./lib/storage-keys";
export {
  STORAGE_PERMISSIONS,
  STORAGE_UPLOAD_PAIRING_HINT,
  type StoragePermission,
} from "./permissions";
export type {
  DownloadUrlView,
  PresignUploadResponse,
  StorageObjectView,
  StorageStatus,
  UploadProgress as UploadProgressValue,
} from "./types";
