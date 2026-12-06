/**
 * Nexora_Server 的接口类型。
 *
 * 与 `docs/modules/Nexora_Server/04-api-contract.md` 及后端
 * `adapter/input/web/dto/` 对应。**以实现为准**，差异在下面逐条记录。
 *
 * ## 契约与实现的已知差异（本文件已按**实现**对齐）
 *
 * | 项 | 契约 | 实现 | 本文件的处理 |
 * |---|---|---|---|
 * | 分页参数名 | `page` | **`pageNumber`** | 全部列表接口发 `pageNumber` |
 * | 分页响应 | `PageSlice` | **`PageResult`**（`records`/`page`/`pageSize`/`total`） | 用 `PageResult<T>` |
 * | 428 的 `code` | `SERVER_CONFIRMATION_REQUIRED`（**契约原写错**） | **`CONFIRMATION_REQUIRED`** | 见 `api.ts` 的说明 |
 * | `hostKey.changed` | 有 | **没有**（不持久化该状态） | 不读该字段；变更由连接测试的 `hostKeyChanged` 给出 |
 * | `environment` / `onlineStatus` | 可多值 | **单值**（多值 400） | 只发单值 |
 *
 * ## ⚠️ 三处「不能想当然」的地方
 *
 * 1. **`ServerDetail` 的 `latestMetrics` 字段全部可 `null`** ——
 *    「采集不到」与「CPU 0%」是两件事。界面必须渲染成「—」，**不能渲染成 `0%`**。
 * 2. **`ServerCredential` 没有任何密钥字段** —— 这不是「忘了加」，
 *    后端那个 record **根本没有承载密钥的字段**，因此「某条路径忘了脱敏」
 *    在**类型层面不可能**。前端也不得添加 `secret` 之类的字段去「等」它。
 * 3. **`ServerCommandLog` 没有命令全文** —— 只有 `commandSha256`（可比对）
 *    与 `commandDigest`（可读）。界面显示 `commandDigest`。
 */

/** 环境（三值）。 */
export type ServerEnvironment = "DEV" | "STAGING" | "PROD";

/**
 * 在线状态（三值）。
 *
 * ⚠️ `UNKNOWN` **不是** `OFFLINE`：
 * `OFFLINE` 是「我连了，连不上」（观测结论），
 * `UNKNOWN` 是「我还没连过」。显示成 `OFFLINE` 会让用户以为「服务器挂了」。
 */
export type OnlineStatus = "ONLINE" | "OFFLINE" | "UNKNOWN";

/** 凭据类型。 */
export type CredentialType = "SSH_KEY" | "PASSWORD";

/** 凭据状态。 */
export type CredentialStatus = "ACTIVE" | "RETIRED";

/** 连接测试的失败分类（**分类而不是原始报错**）。 */
export type ConnectionFailureReason =
  "CONNECTION_REFUSED" | "TIMEOUT" | "DNS_FAILURE" | "AUTH_FAILED" | "HOST_KEY_REJECTED" | "OTHER";

/** 服务器列表项（`GET /servers` 的 `records` 元素）。 */
export interface ServerSummary {
  id: number;
  name: string;
  host: string;
  port: number;
  sshUser: string;
  environment: ServerEnvironment;
  onlineStatus: OnlineStatus;
  lastSeenAt: string | null;
  groupId: number | null;
  groupName: string | null;
  credentialId: number | null;
  credentialName: string | null;
  tagIds: number[];
  /** 用户可读形式的指纹（`SHA256:...`），未连接过时为 `null`。 */
  hostKeyFingerprint: string | null;
  version: number;
  updatedAt: string;
  privateIp?: string | null;
  cloudProvider?: string | null;
  region?: string | null;
  ownerName?: string | null;
}

/** 主机密钥详情。 */
export interface ServerHostKey {
  algorithm: string;
  /** 纯 Base64（**不含** `SHA256:` 前缀）。 */
  sha256: string;
  firstSeenAt: string;
}

/** 监听端口。 */
export interface ServerPort {
  port: number;
  protocol: string;
  bindAddress: string | null;
  processName: string | null;
}

/**
 * 一次指标采样。
 *
 * ⚠️ **所有数值字段都可为 `null`** —— 采集失败时是 `null` 而不是 `0`。
 * 界面必须渲染成「—」。
 */
export interface ServerMetricSample {
  sampledAt: string;
  cpuUsagePct: number | null;
  load1: number | null;
  load5: number | null;
  load15: number | null;
  memTotalKb: number | null;
  memAvailableKb: number | null;
  swapTotalKb: number | null;
  swapFreeKb: number | null;
  /** 磁盘用量的 jsonb 字符串（原样下发）。 */
  diskJson: string | null;
  /** 网卡累计计数的 jsonb 字符串（原样下发）。 */
  netJson: string | null;
  uptimeSeconds: number | null;
}

/** 服务器详情（`GET /servers/{id}`）。 */
export interface ServerDetail extends ServerSummary {
  description: string | null;
  /** OS 信息的 jsonb 字符串，可为 `null`（尚未采集）。 */
  osInfo: string | null;
  /** 主机密钥，可为 `null`（**尚未连接过**）。 */
  hostKey: ServerHostKey | null;
  ports: ServerPort[];
  /** 最近一次指标，可为 `null`（**采集失败时是 null，不是 0**）。 */
  latestMetrics: ServerMetricSample | null;
}

/** 凭据（**没有任何密钥字段**）。 */
export interface ServerCredential {
  id: number;
  name: string;
  type: CredentialType;
  /** 公钥指纹（仅 `SSH_KEY`）。 */
  fingerprint: string | null;
  rotationNo: number;
  status: CredentialStatus;
  /** 主密钥版本（**版本号不是密钥材料**，可以给前端）。 */
  keyVersion: string;
  /** 被多少台服务器引用（**用于提前禁用退役按钮**）。 */
  referencedByCount: number;
  version: number;
  updatedAt: string;
}

/** 分组。 */
export interface ServerGroup {
  id: number;
  name: string;
  description: string | null;
  sortOrder: number;
  serverCount: number;
  version: number;
  updatedAt: string;
}

/** 标签。 */
export interface ServerTag {
  id: number;
  name: string;
  color: string | null;
  sortOrder: number;
  serverCount: number;
  createdAt: string;
}

/** 命令历史项（**没有命令全文**）。 */
export interface ServerCommandLog {
  id: number;
  commandSha256: string;
  commandDigest: string;
  exitCode: number | null;
  durationMs: number | null;
  outputBytes: number | null;
  truncated: boolean;
  denied: boolean;
  deniedRule: string | null;
  executedBy: string;
  executedAt: string;
}

/** 连接测试结果。 */
export interface ConnectionTestResult {
  success: boolean;
  reason: ConnectionFailureReason | null;
  observedHostKey: string | null;
  hostKeyAlgorithm: string | null;
  elapsedMs: number;
  /** 是否是**首次**记录指纹（TOFU 的「首次接受」）。 */
  firstSeen: boolean;
  /** 是否因**指纹变更**被拒（**安全事件**，与「连不上」是两件事）。 */
  hostKeyChanged: boolean;
  version: number;
}

/** 命令执行结果。 */
export interface CommandExecutionResult {
  commandLogId: number | null;
  exitCode: number | null;
  /** 标准输出（**原样，不脱敏** —— 用户刚输入的）。 */
  stdout: string;
  stderr: string;
  durationMs: number;
  outputBytes: number;
  truncated: boolean;
  denied: boolean;
}

/** 终端票据。 */
export interface TerminalTicket {
  ticket: string;
  expiresAt: string;
}

/** 目录条目。 */
export interface ServerFileEntry {
  name: string;
  directory: boolean;
  sizeBytes: number;
  modifiedAt: string;
  permissions: string;
}

/** 文件预览。 */
export interface ServerFileContent {
  path: string;
  sizeBytes: number;
  /** 文本内容（`binary = true` 时为空串）。 */
  content: string;
  binary: boolean;
  truncated: boolean;
}

/** 上传结果。 */
export interface FileUploadResult {
  path: string;
  sizeBytes: number;
}

/** 服务器列表查询参数。 */
export interface ServerListQuery {
  pageNumber?: number;
  pageSize?: number;
  keyword?: string;
  groupId?: number;
  /** ⚠️ **单值** —— 多值会被后端判非法并返回 400。 */
  environment?: ServerEnvironment;
  /** ⚠️ **单值**。 */
  onlineStatus?: OnlineStatus;
  /** ⚠️ 多值 —— 后端接收**逗号分隔**的字符串。 */
  tagIds?: number[];
}

/** 创建服务器的请求体。 */
export interface CreateServerPayload {
  name: string;
  host: string;
  port?: number;
  sshUser: string;
  credentialId?: number | null;
  groupId?: number | null;
  environment?: ServerEnvironment;
  description?: string | null;
  tagIds?: number[];
  privateIp?: string | null;
  cloudProvider?: string | null;
  region?: string | null;
  ownerName?: string | null;
}

/**
 * 更新服务器的请求体（`PATCH` 语义）。
 *
 * ⚠️ 字段**缺失 = 不改**；要**清空**必须用 `clearXxx` 标志 ——
 * record 无法区分「缺失」与 `null`，因此后端用了显式标志
 * （与 M09 同形）。
 */
export interface UpdateServerPayload {
  version: number;
  name?: string;
  host?: string;
  port?: number;
  sshUser?: string;
  credentialId?: number;
  clearCredential?: boolean;
  groupId?: number;
  clearGroup?: boolean;
  environment?: ServerEnvironment;
  description?: string;
  clearDescription?: boolean;
  privateIp?: string;
  clearPrivateIp?: boolean;
  cloudProvider?: string;
  clearCloudProvider?: boolean;
  region?: string;
  clearRegion?: boolean;
  ownerName?: string;
  clearOwnerName?: boolean;
}

/** 创建凭据的请求体（`plaintext` **只进不出**）。 */
export interface CreateServerCredentialPayload {
  name: string;
  type: CredentialType;
  plaintext: string;
  publicKey?: string | null;
}

/** 轮换凭据的请求体。 */
export interface RotateServerCredentialPayload {
  version: number;
  plaintext: string;
  publicKey?: string | null;
}
