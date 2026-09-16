/**
 * 统一 API 客户端。
 *
 * 对应实施文档 §44 / §45：
 * - 响应体固定为 `{ code, message, data, traceId }`
 * - 失败时 HTTP 状态码与 `code` 同时表达语义
 * - 响应头回传 `X-Trace-Id`
 *
 * 这一层的职责是**把后端的契约差异吸收干净**，让页面代码只面对
 * 「成功拿到 data」或「抛出带 code / traceId 的错误」两种结果。
 */

/** 后端统一响应体（§45）。 */
export interface ApiResult<T> {
  code: string;
  message: string;
  data: T;
  traceId: string;
}

/** 分页响应体（§45）。 */
export interface PageResult<T> {
  records: T[];
  page: number;
  pageSize: number;
  total: number;
}

/** 业务错误码常量，与后端各模块的错误码枚举保持一致。 */
export const ERROR_CODE = {
  SUCCESS: "SUCCESS",
  VALIDATION_ERROR: "VALIDATION_ERROR",
  UNAUTHORIZED: "UNAUTHORIZED",
  FORBIDDEN: "FORBIDDEN",
  NOT_FOUND: "NOT_FOUND",
  CONFLICT: "CONFLICT",
  MODULE_DISABLED: "MODULE_DISABLED",
  TENANT_REQUIRED: "TENANT_REQUIRED",
  TENANT_NOT_FOUND: "TENANT_NOT_FOUND",
  TENANT_CODE_DUPLICATED: "TENANT_CODE_DUPLICATED",
  TENANT_CODE_INVALID: "TENANT_CODE_INVALID",
  TENANT_ARCHIVED: "TENANT_ARCHIVED",
  TENANT_EXPIRED: "TENANT_EXPIRED",
  TENANT_NOT_ACCESSIBLE: "TENANT_NOT_ACCESSIBLE",
  TENANT_LAST_OWNER: "TENANT_LAST_OWNER",
  TENANT_MEMBER_DUPLICATED: "TENANT_MEMBER_DUPLICATED",
  CONFIRMATION_REQUIRED: "CONFIRMATION_REQUIRED",
} as const;

/**
 * API 错误。
 *
 * 携带后端返回的 `code` 与 `traceId`——`traceId` 是排障时把前端现象
 * 与后端日志对上的唯一线索，不能丢。
 */
export class ApiError extends Error {
  readonly code: string;
  readonly traceId: string;
  readonly status: number;

  constructor(code: string, message: string, traceId: string, status: number) {
    super(message);
    this.name = "ApiError";
    this.code = code;
    this.traceId = traceId;
    this.status = status;
  }
}

/** 请求选项。 */
export interface RequestOptions {
  /** 请求体，会被序列化为 JSON。 */
  body?: unknown;
  /** 查询参数，值为 undefined / null 的项会被忽略。 */
  query?: Record<string, string | number | boolean | undefined | null>;
  /** 额外请求头。 */
  headers?: Record<string, string>;
  /** 中止信号。 */
  signal?: AbortSignal;
}

function buildUrl(path: string, query?: RequestOptions["query"]): string {
  if (!query) {
    return path;
  }
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== "") {
      params.append(key, String(value));
    }
  }
  const qs = params.toString();
  return qs ? `${path}?${qs}` : path;
}

/**
 * 认证令牌持有者。
 *
 * <p>刻意用模块级变量 + setter，而不是让 api-client 直接 import 会话 store：
 * store 会调用 api（登录、/me），api 再 import store 就形成循环依赖，
 * 在 Vite 的 ESM 下会表现为「store 尚未初始化」的运行时错误。
 * 由会话层单向注入令牌，依赖方向清晰。
 */
let authToken: string | null = null;

/** 后端 Sa-Token 的令牌请求头名，与 application.yml 的 `sa-token.token-name` 一致。 */
export const AUTH_TOKEN_HEADER = "nexora-token";

/**
 * 设置认证令牌。传 {@code null} 表示清除（登出或会话失效）。
 *
 * @param token 令牌
 */
export function setAuthToken(token: string | null): void {
  authToken = token;
}

/** 读取当前令牌，供会话层判断是否已登录。 */
export function getAuthToken(): string | null {
  return authToken;
}

async function request<T>(method: string, path: string, options: RequestOptions = {}): Promise<T> {
  const response = await fetch(buildUrl(path, options.query), {
    method,
    headers: {
      Accept: "application/json",
      ...(options.body === undefined ? {} : { "Content-Type": "application/json" }),
      ...(authToken === null ? {} : { [AUTH_TOKEN_HEADER]: authToken }),
      ...options.headers,
    },
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    signal: options.signal,
  });

  const responseTraceId = response.headers.get("X-Trace-Id") ?? "";

  // 204 或空响应体：后端部分写接口不返回数据
  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  if (!text) {
    return undefined as T;
  }

  let payload: ApiResult<T>;
  try {
    payload = JSON.parse(text) as ApiResult<T>;
  } catch {
    throw new ApiError(
      "INVALID_RESPONSE",
      `响应体不是合法 JSON（HTTP ${response.status}）`,
      responseTraceId,
      response.status,
    );
  }

  if (!response.ok || payload.code !== ERROR_CODE.SUCCESS) {
    throw new ApiError(
      payload.code || "UNKNOWN",
      payload.message || `请求失败（HTTP ${response.status}）`,
      payload.traceId || responseTraceId,
      response.status,
    );
  }

  return payload.data;
}

/** 后端 API 基址。开发期由 Vite proxy 转发到后端，见 vite.config.ts。 */
const BASE = "/api/v1";

export const api = {
  get: <T>(path: string, options?: RequestOptions) => request<T>("GET", `${BASE}${path}`, options),
  post: <T>(path: string, options?: RequestOptions) =>
    request<T>("POST", `${BASE}${path}`, options),
  put: <T>(path: string, options?: RequestOptions) => request<T>("PUT", `${BASE}${path}`, options),
  patch: <T>(path: string, options?: RequestOptions) =>
    request<T>("PATCH", `${BASE}${path}`, options),
  delete: <T>(path: string, options?: RequestOptions) =>
    request<T>("DELETE", `${BASE}${path}`, options),
};
