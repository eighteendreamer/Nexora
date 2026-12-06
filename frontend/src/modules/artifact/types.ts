/**
 * Nexora_Artifact 的类型（与 `04-api-contract.md` 逐字段对应）。
 *
 * ## ⚠️ 两个「派生值」字段
 *
 * `expired` / `expiresAt` 由后端按仓库保留期**现算**（`02` §3.2）——
 * 前端**不得**自己用 `createdAt + retentionDays` 重算：那会让「保留期改了口径」
 * 需要同时改两处，而两处迟早不一致（`MEMORY.md` 1.8①）。
 */

/** 制品类型。 */
export type ArtifactKind = "FILE" | "OCI";

/** 文件类型（`kind=FILE` 时必有）。 */
export type ArtifactFileType = "JAR" | "ZIP" | "TAR" | "BINARY" | "APK" | "DEB" | "RPM";

/**
 * 制品状态（⚠️ **只有两态**）。
 *
 * 过期**不是**状态 —— 它是 `expired` 布尔位（`02` §3.2）。
 */
export type ArtifactStatus = "AVAILABLE" | "DELETED";

/** 制品仓库（`04` §2.1 端点 1–3）。 */
export interface ArtifactRepository {
  id: number;
  name: string;
  kind: ArtifactKind;
  /** 保留天数；`0` = 永久。 */
  retentionDays: number;
  description: string | null;
  enabled: boolean;
  /** 在用制品数。 */
  artifactCount: number;
  /** 已过期（待清理）数。 */
  expiredCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
  projectId?: number | null;
}

/** 制品（`04` §2.2 端点 4–7）。 */
export interface Artifact {
  id: number;
  repositoryId: number;
  /** 仓库名（后端补齐 —— 前端不自己 join）。 */
  repositoryName: string | null;
  version: string;
  kind: ArtifactKind;
  fileType: ArtifactFileType | null;
  /** 存储键（`OCI` 为 `null`）；⚠️ 它是下载凭据，取字节还要过 M19 的权限。 */
  storageKey: string | null;
  sha256: string;
  sizeBytes: number;
  ociRegistry: string | null;
  ociProject: string | null;
  ociRepository: string | null;
  ociTag: string | null;
  sourceRunId: number | null;
  description: string | null;
  status: ArtifactStatus;
  /** ⚠️ 派生值（后端算）。 */
  expired: boolean;
  /** ⚠️ 派生值；永久保留为 `null`。 */
  expiresAt: string | null;
  /** 规范引用（`file:<id>` / `oci:<registry>/<project>/<repo>:<tag>`）。 */
  artifactRef: string;
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
}

/** 下载跳转（`04` §3.4）。 */
export interface ArtifactDownload {
  kind: ArtifactKind;
  storageKey: string | null;
  /** ⚠️ 恒为 `null`（见后端 `DownloadView` 的类注释）。 */
  downloadUrl: string | null;
  /** `docker pull` 的地址（`FILE` 为 `null`）。 */
  pullReference: string | null;
  hint: string;
}

/** 引用（`04` §3.5）。 */
export interface ArtifactReference {
  artifactId: number;
  artifactRef: string;
  hint: string;
}

/** 核对结果（`04` §3.6）。 */
export interface ArtifactVerify {
  id: number;
  storageKey: string | null;
  objectStatus: string | null;
  /** ⚠️ `null` = 核不了（OCI），与「核过了、结果 false」是两件事。 */
  ready: boolean | null;
  checkedAt: string;
  hint: string;
}

/** 限额（`04` §2.4）。 */
export interface ArtifactLimits {
  maxFileSizeBytes: number;
  maxRetentionDays: number;
  pageMaxSize: number;
}

/** 批量清理结果（`04` §2.3）。 */
export interface ArtifactPurgeResult {
  purged: number;
  failed: number;
  /** ⚠️ 恒 `true` —— 本模块不删字节。 */
  bytesRetained: boolean;
  hint: string;
}

/** 新建仓库请求。 */
export interface SaveRepositoryPayload {
  name: string;
  kind: ArtifactKind;
  retentionDays: number;
  description?: string | null;
  confirmed: boolean;
  projectId?: number | null;
}

/** 修改仓库请求（⚠️ `null` = 不改；**没有** `kind`）。 */
export interface UpdateRepositoryPayload {
  name?: string;
  retentionDays?: number;
  description?: string | null;
  enabled?: boolean;
  version: number;
  confirmed: boolean;
  projectId?: number | null;
  clearProject?: boolean;
}

/** 登记制品请求（两类制品共用，字段互斥）。 */
export interface RegisterArtifactPayload {
  repositoryId: number;
  version: string;
  kind: ArtifactKind;
  fileType?: ArtifactFileType | null;
  storageKey?: string | null;
  sha256: string;
  sizeBytes?: number;
  ociRegistry?: string | null;
  ociProject?: string | null;
  ociRepository?: string | null;
  ociTag?: string | null;
  sourceRunId?: number | null;
  description?: string | null;
  confirmed: boolean;
}

/** 制品列表的筛选（⚠️ 全是服务端参数）。 */
export interface ArtifactFilters {
  repositoryId?: number | null;
  kind?: ArtifactKind | null;
  status?: ArtifactStatus | null;
  /** ⚠️ 过期是**查询条件**，不是状态。 */
  expired?: boolean | null;
  sourceRunId?: number | null;
  q?: string | null;
}
