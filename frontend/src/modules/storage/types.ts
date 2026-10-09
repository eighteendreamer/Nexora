/**
 * Nexora_Storage 的前端类型。
 *
 * 与后端 `docs/modules/Nexora_Storage/04-api-contract.md` 的响应形状一一对应。
 *
 * ## ⚠️ 路径参数是 `id`，不是 `key`
 *
 * `key` 的形状是 `t{tenantId}/{yyyy}/{MM}/{ULID}` —— **它含 3 个 `/`**，
 * 因此**不能**做路径变量（Spring 会按 `/` 切段；URL 编码 `%2F` 会被 Tomcat 拒绝并返回 400）。
 * 本模块所有按对象的调用都传 `id`，而 `key` 只出现在**响应**里。
 */

/** 对象状态（与后端 `StorageStatus` 一致）。 */
export type StorageStatus = "PENDING" | "READY" | "FAILED" | "DELETED";

/** 单次上传的信息。 */
export interface PresignedUploadInfo {
  url: string;
  method: string;
  /**
   * ⚠️ **必须原样带上的请求头**（含 `Content-Type`）。
   *
   * 它们是**签名的一部分** —— 漏带或改动会得到 `SignatureDoesNotMatch`。
   */
  headers: Record<string, string>;
}

/** 一个分片的上传地址。 */
export interface PresignedPartInfo {
  /** ⚠️ 从 **1** 开始（S3 的规定）。 */
  partNumber: number;
  url: string;
  expiresAt: string;
}

/**
 * 一个**已上传**的分片（`GET …/parts` 的响应元素，断点续传用）。
 *
 * ⚠️ 它来自**对象存储那一侧**的事实，不是本地记录 —— 据此只重签缺的那些分片。
 * ⚠️ **不含 URL**：已上传的分片不需要重签。
 */
export interface UploadedPartView {
  /** ⚠️ 从 **1** 开始。 */
  partNumber: number;
  size: number;
  /**
   * ⚠️ 该分片的 ETag（**含引号**）—— 完成分片时**原样回传**，缺一个就 `InvalidPart`。
   */
  etag: string;
}

/** 完成分片时提交的一个分片。 */
export interface CompletedPartInput {
  partNumber: number;
  etag: string;
  size: number;
}

/** 预分配响应（`04-api-contract` §3.1）。 */
export interface PresignUploadResponse {
  /** 本模块后续端点用的标识。 */
  id: number;
  /** 消费方要存进自己 `*_attachment.storage_key` 的值。 */
  key: string;
  status: StorageStatus;
  multipart: boolean;
  /** 单次上传信息；分片时为 `null`。 */
  upload: PresignedUploadInfo | null;
  /** 分片会话 id；非分片时为 `null`。 */
  uploadId: string | null;
  /** 分片大小；非分片时为 `null`。 */
  partSize: number | null;
  /** 分片地址；非分片时为空数组。 */
  parts: PresignedPartInfo[];
  expiresAt: string;
}

/** 对象视图（`04-api-contract` §3.3）。 */
export interface StorageObjectView {
  id: number;
  key: string;
  status: StorageStatus;
  /**
   * ⚠️ 未核实时为 `null`，**不是 0** —— 「还不知道」与「知道是 0」必须能区分。
   */
  size: number | null;
  etag: string | null;
  contentType: string | null;
  createdAt: string;
  verifiedAt: string | null;
  expiresAt: string | null;
  version: number;
}

/** 下载地址（`04-api-contract` §3.5）。 */
export interface DownloadUrlView {
  url: string;
  expiresAt: string;
  /**
   * ⚠️ 只是**建议**文件名。
   *
   * 真正的 `Content-Disposition: attachment` 由**签名时**写死，客户端改不了 ——
   * 不带 `attachment` 时浏览器会**内联渲染**（HTML / SVG 会执行脚本）→ 存储型 XSS。
   */
  fileName: string | null;
}

/** 一次上传的可观察进度。 */
export interface UploadProgress {
  /** 已成功的字节数。 */
  uploadedBytes: number;
  /** 总字节数（申报值）。 */
  totalBytes: number;
  /** 已成功的分片数（单次上传时恒为 0 或 1）。 */
  completedParts: number;
  /** 总分片数（单次上传时为 1）。 */
  totalParts: number;
}
