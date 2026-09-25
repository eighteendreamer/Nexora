/**
 * Nexora_Audit 接口调用。
 *
 * 与后端 3 个 Controller（`AuditLogController` / `AuditExportController` /
 * `AuditArchiveController`）及 `docs/modules/Nexora_Audit/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * **租户一律取自服务端上下文**（契约 §1.2 决策 D51）：本文件所有调用都不传
 * `tenantId`。审计场景的后果比其它模块更严重——一旦能自由指定租户，
 * 就等于任何持有 `audit:log:view` 的租户管理员都能拿到**别的租户**的
 * 操作人姓名、客户端 IP、User-Agent、操作对象与操作时间，
 * 也就是一份完整的内部人员行为档案；而这类越权**不会报错**，只会静默串数据。
 *
 * **本文件不实现任何写审计记录的调用**：后端没有对应接口（契约 §9），
 * 这里也不能有——只在代码里「没实现」会被理解成「还没做」，
 * 于是将来有人「补上」它，而这类接口一旦存在，不可变性就结束了。
 *
 * 契约与实现的已知差异（以**实现**为准，因为前端必须与真实响应对齐）：
 *
 * | 契约文档 | 后端实现 |
 * |---|---|
 * | 登录 / 高危 / 权限拒绝三个视角接受 §2 的全部过滤参数 | 只接受 `from` / `to` / `page` / `pageSize`，其余条件服务端固定 |
 * | 平台级接口接受 `tenantId`（`null` / `0` / 指定租户） | **已按契约 §5 对齐**：接受可选 `tenantId`，`null` = 全部、`0` = 只看平台级 |
 * | 统计响应含 `denied` / `failed` / `byAction` / `byOperator` | 只有 `total` / `highRisk` / `byResult` / `topActions` / `topOperators`，项为 `{ key, count }` |
 */
import { api, ApiError, buildContextHeaders, type PageResult } from "@/lib/api-client";

import type {
  ArchiveBatch,
  AuditListParams,
  AuditLogRecord,
  AuditPageParams,
  AuditStatistics,
  CreateArchiveBatchPayload,
  ExportAuditPayload,
  PlatformAuditParams,
} from "./types";

const BASE = "/audit";

/**
 * 导出接口的绝对路径。
 *
 * 这里刻意不走 `api`：导出的响应体是 `text/csv` 流式直出，不是
 * `{ code, message, data, traceId }` 包装（契约 §7），
 * 走 JSON 路径会直接抛「响应体不是合法 JSON」。`/api/v1` 前缀与
 * `api-client` 内部一致，但它未对外导出，因此此处自带。
 */
const EXPORT_PATH = "/api/v1/audit/export";

/** 时间范围 + 分页的查询参数（视角页用）。 */
function pageQuery(params: AuditPageParams) {
  return {
    from: params.from,
    to: params.to,
    page: params.page,
    pageSize: params.pageSize,
  };
}

export const auditApi = {
  // ---------------------------------------------------------------- 查询

  /**
   * 审计列表（主接口）。
   *
   * `from` / `to` 必填：审计表按时间分区，不带范围会扫全部分区。
   * 值为空串 / undefined 的过滤项会被 `api-client` 自动丢弃。
   */
  logs: (params: AuditListParams) =>
    api.get<PageResult<AuditLogRecord>>(`${BASE}/logs`, {
      query: {
        from: params.from,
        to: params.to,
        operatorId: params.operatorId,
        action: params.action,
        actionPrefix: params.actionPrefix,
        resourceType: params.resourceType,
        resourceId: params.resourceId,
        result: params.result,
        highRisk: params.highRisk,
        actorType: params.actorType,
        traceId: params.traceId,
        page: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 审计详情。
   *
   * `occurredAt` 是必填查询参数（决策 D52）：分区表的主键是 `(id, occurred_at)`，
   * 只给 `id` 会扫描全部分区。这是「物理约束驱动 API 形状」的一个例子。
   */
  logDetail: (id: number, occurredAt: string) =>
    api.get<AuditLogRecord>(`${BASE}/logs/${id}`, { query: { occurredAt } }),

  /** 登录日志视角：服务端固定动作前缀，前端只给时间范围与分页。 */
  loginLogs: (params: AuditPageParams) =>
    api.get<PageResult<AuditLogRecord>>(`${BASE}/login-logs`, { query: pageQuery(params) }),

  /** 高危操作视角：服务端固定 `highRisk = true`。 */
  highRiskLogs: (params: AuditPageParams) =>
    api.get<PageResult<AuditLogRecord>>(`${BASE}/high-risk-logs`, { query: pageQuery(params) }),

  /** 权限拒绝视角：服务端固定 `result = DENIED`。 */
  deniedLogs: (params: AuditPageParams) =>
    api.get<PageResult<AuditLogRecord>>(`${BASE}/denied-logs`, { query: pageQuery(params) }),

  /**
   * 平台级审计（跨租户，独立接口）。
   *
   * 与普通列表分开成独立路径与独立权限点（决策 D55）：跨租户读取是特权操作，
   * 混在一个接口里靠参数区分，迟早会有人传错。
   */
  platformLogs: (params: PlatformAuditParams) =>
    api.get<PageResult<AuditLogRecord>>(`${BASE}/platform/logs`, {
      query: {
        ...pageQuery(params),
        tenantId: params.tenantId,
        action: params.action,
        result: params.result,
      },
    }),

  /**
   * 审计统计。
   *
   * 窗口上限更严（默认 31 天，决策 D54）：聚合查询比列表扫描贵得多。
   * `topActions` / `topOperators` 各返回 Top N（后端默认 10，上限 50）。
   */
  statistics: (from: string, to: string) =>
    api.get<AuditStatistics>(`${BASE}/statistics`, { query: { from, to } }),

  // ---------------------------------------------------------------- 归档

  /** 归档批次分页列表。 */
  archiveBatches: (page: number, pageSize: number) =>
    api.get<PageResult<ArchiveBatch>>(`${BASE}/archive-batches`, { query: { page, pageSize } }),

  /** 归档批次详情。 */
  archiveBatch: (batchId: number) => api.get<ArchiveBatch>(`${BASE}/archive-batches/${batchId}`),

  /** 创建归档批次（高危，`confirmed` 必填）；后端会立即导出。 */
  createArchiveBatch: (payload: CreateArchiveBatchPayload) =>
    api.post<ArchiveBatch>(`${BASE}/archive-batches`, { body: payload }),

  /** 校验归档文件（重新计算校验和并比对）。只允许 `EXPORTED` 状态。 */
  verifyArchiveBatch: (batchId: number) =>
    api.post<ArchiveBatch>(`${BASE}/archive-batches/${batchId}/verify`),

  /** 分离归档分区。只允许 `VERIFIED` 状态——**不允许跳步**。 */
  detachArchiveBatch: (batchId: number) =>
    api.post<ArchiveBatch>(`${BASE}/archive-batches/${batchId}/detach`),

  /**
   * 清除归档分区（`DROP TABLE`，终态且不可逆）。
   *
   * **这是本模块唯一能真正删除审计数据的入口**，因此需要二次确认。
   * `confirmed` 走后端约定的**查询参数**（不是请求体）。
   */
  purgeArchiveBatch: (batchId: number, confirmed: boolean) =>
    api.post<ArchiveBatch>(`${BASE}/archive-batches/${batchId}/purge`, { query: { confirmed } }),
};

// ------------------------------------------------------------ 导出（CSV 流式）

/**
 * 导出审计数据为 CSV。
 *
 * 与其它接口的三个关键差异：
 *
 * 1. **响应体是 `text/csv`，不是 JSON 包装**（契约 §7）——因此不能用 `api.post`；
 * 2. **必须带 `confirmed: true`**，否则后端返回 `AUDIT_EXPORT_NOT_CONFIRMED`；
 * 3. 校验（时间窗口、二次确认、行数上限）发生在**写响应流之前**，
 *    所以失败时仍是一个结构化的 JSON 错误体，可以照常解析出 `code` 与 `traceId`。
 *
 * ## 为什么这里可以自建 `fetch`，但仍然不能自建请求头
 *
 * `api-client` 的 `request` 会把响应体按 JSON 信封解析，而本接口要的是二进制流，
 * 因此**响应解析**确实必须绕开共享客户端——这是「流式下载」这一类的合理例外。
 *
 * 但**上下文头不能绕开**：认证令牌一律取自
 * `api-client` 的 `buildContextHeaders()`，本文件不自己拼这个头。
 * 理由即 O-24：曾有一条绕过 `api-client` 的路径漏掉上下文头，导致整块接口 400
 * ——同一个规则（上下文头来源）只能有一个可信实现。
 *
 * 这里<strong>不再传租户</strong>：O-1 之后租户由后端从会话推导，
 * 请求方无需（也不应）自报。`buildContextHeaders()` 不传参即只带令牌头。
 *
 * 成功时直接把 blob 交给浏览器下载——**不落地到任何中间存储**：
 * 返回下载链接的方案里，链接本身就是一条数据外带通道，一旦泄露，
 * 任何人可下载且下载动作不再受权限校验。
 *
 * @param payload 过滤条件 + `confirmed`
 */
export async function exportAuditCsv(payload: ExportAuditPayload): Promise<void> {
  const response = await fetch(EXPORT_PATH, {
    method: "POST",
    headers: {
      Accept: "text/csv",
      "Content-Type": "application/json",
      ...buildContextHeaders(),
    },
    body: JSON.stringify(payload),
  });

  if (!response.ok) {
    throw await toExportError(response);
  }

  triggerDownload(await response.blob(), exportFilename(response));
}

/** 把导出失败响应还原成带 `code` / `traceId` 的 {@link ApiError}。 */
async function toExportError(response: Response): Promise<ApiError> {
  const responseTraceId = response.headers.get("X-Trace-Id") ?? "";
  const text = await response.text();
  try {
    const payload = JSON.parse(text) as { code?: string; message?: string; traceId?: string };
    return new ApiError(
      payload.code ?? "UNKNOWN",
      payload.message ?? `导出失败（HTTP ${response.status}）`,
      payload.traceId || responseTraceId,
      response.status,
    );
  } catch {
    return new ApiError(
      "INVALID_RESPONSE",
      `导出失败（HTTP ${response.status}）：响应体不是 JSON 错误结构`,
      responseTraceId,
      response.status,
    );
  }
}

/** 从 `Content-Disposition` 取文件名，取不到时用后端约定的默认名。 */
function exportFilename(response: Response): string {
  const disposition = response.headers.get("Content-Disposition") ?? "";
  const matched = /filename="?([^";]+)"?/i.exec(disposition);
  return matched?.[1] ?? "audit-export.csv";
}

/** 触发浏览器下载。 */
function triggerDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}
