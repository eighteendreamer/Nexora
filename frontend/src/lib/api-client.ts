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
import { TENANT_HEADER } from "./tenant";

/**
 * Core 的降级记录（后端 `Result.java` 的 `degradations` 元素）。
 *
 * 它描述的是**一次成功的响应里缺失了哪部分数据、为什么缺失**，不是一个错误：
 * `code` 仍是 `SUCCESS`，只是某几列为 `null` 或某几项没渲染。定义放在这里
 * （而不是各业务模块）是因为它是**响应信封**的一部分，各模块只应转发、不应各写一份。
 */
export interface Degradation {
  /** 不可用的依赖模块标识（如 `organization`）。 */
  dependency: string;
  /** 降级影响的稳定标识（如 `ORGANIZATION_NAME_UNAVAILABLE`），供前端按它决定提示还是隐藏。 */
  impact: string;
  /** 面向用户的提示文案，可为 `null`。 */
  hint: string | null;
}

/**
 * 后端统一响应体（§45）。
 *
 * `degradations` 仅在确有降级时出现（后端 `@JsonInclude(NON_EMPTY)`），
 * 因此这里是可选的：无降级时字段缺席，由本层归一成空数组。
 */
export interface ApiResult<T> {
  code: string;
  message: string;
  data: T;
  traceId: string;
  degradations?: Degradation[] | null;
}

/** 分页响应体（§45）。 */
export interface PageResult<T> {
  records: T[];
  page: number;
  pageSize: number;
  total: number;
}

/**
 * 完整响应信封：业务数据 + 本次响应的降级记录 + 链路标识。
 *
 * 绝大多数调用方只关心 `data`（{@link api.get} 等直接返回它）；只有**页面级**的
 * 读请求需要 `degradations` 才能区分「真的没有数据」与「依赖挂了所以少了一部分数据」，
 * 用 {@link api.getEnvelope} 取完整信封。两者的请求实现完全共用。
 */
export interface ApiEnvelope<T> {
  data: T;
  /** 本次响应的降级记录；无降级时为空数组（不是 `undefined`）。 */
  degradations: Degradation[];
  /** 后端返回或响应头回传的链路标识。 */
  traceId: string;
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

  /**
   * 失败响应携带的业务数据。
   *
   * 绝大多数失败**没有它**（值为 `undefined`）。少数失败会把「当前状态」放进来，
   * 典型是乐观锁冲突（`TASK_VERSION_CONFLICT` 带回服务端最新版本号与状态），
   * 让调用方可以就地重试，而不是整页重载（后端 `Result.failure(code, msg, data)`，
   * 见 `docs/OPEN-DECISIONS.md` O-16）。
   *
   * **不能**据此判断成功与否——成功与否只看 `code`；这里只是「失败时附带的现场」。
   * 消费方必须先按 `code` 判定错误类型，再决定要不要读它。
   */
  readonly data: unknown;

  constructor(code: string, message: string, traceId: string, status: number, data?: unknown) {
    super(message);
    this.name = "ApiError";
    this.code = code;
    this.traceId = traceId;
    this.status = status;
    this.data = data;
  }
}

/**
 * 从错误对象里取业务码。
 *
 * ⚠️ 它是「**形状**」而不是某个模块的知识 —— M20 的通知展示与 M12 的监控展示
 * 都要从 `ApiError`（或任意形状相近的错误）里取 `code`。
 * 按「同一形状的家放在共享层」的纪律（`MEMORY.md` 1.8），
 * 它随 `ApiError` 一起留在本文件，**各模块不再各写一份**。
 *
 * ⚠️ 不校验 `instanceof ApiError`：跨模块传递的错误、以及测试里的桩对象
 * 都可能是形状相同但不是同一个类实例的对象。
 *
 * @param error 错误
 * @returns 业务码；取不到时返回 `null`
 */
export function errorCodeOf(error: unknown): string | null {
  if (typeof error !== "object" || error === null) {
    return null;
  }
  const candidate = (error as { code?: unknown }).code;
  return typeof candidate === "string" ? candidate : null;
}

/** 请求选项。 */
export interface RequestOptions {
  /** 请求体，会被序列化为 JSON。 */
  body?: unknown;
  /** 查询参数，值为 undefined / null 的项会被忽略。 */
  query?: Record<string, string | number | boolean | undefined | null>;
  /** 额外请求头。 */
  headers?: Record<string, string>;
  /**
   * 显式租户标识。
   *
   * <p>只有登录这类「会话尚未建立、但后端必须先知道租户」的请求需要传它。
   * 其余请求一律留空，由后端从会话推导（O-1）。
   */
  tenantId?: string;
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

/**
 * 组装「上下文请求头」：认证令牌 + 租户（可选覆盖）。
 *
 * <p>O-1 之后，<strong>租户不再由本层全局注入</strong>：后端在登录成功时把租户写进会话，
 * 之后每个请求由后端的租户拦截器从会话推导。前端只有在<strong>一个场景</strong>下
 * 需要显式带租户 —— <strong>登录请求本身</strong>（此时还没有会话，而后端必须知道
 * 在哪个租户里校验凭据，因为登录名在租户内唯一）。该场景由调用方通过
 * {@code tenantId} 参数显式声明，不再依赖本地存储里的残留值。
 *
 * <p>这样收窄的原因：租户若由前端「记住并注入」，就存在两份状态
 * （本地存储 + 后端会话），二者不一致时表现为「有的接口好用、有的不好用」，
 * 而且客户端可以改这个头 —— 服务端无从校验归属。收窄到登录一处后，
 * 租户的权威来源只有一个（后端会话）。
 *
 * @param tenantId 显式租户标识；仅在登录这类「尚无会话」的请求上需要
 */
export function buildContextHeaders(tenantId?: string): Record<string, string> {
  return {
    ...(authToken === null ? {} : { [AUTH_TOKEN_HEADER]: authToken }),
    ...(tenantId === undefined || tenantId === "" ? {} : { [TENANT_HEADER]: tenantId }),
  };
}

/**
 * 请求体：要么是**待序列化的对象**，要么是**已编码的 `BodyInit`**（`FormData`）。
 *
 * 分成两支而不是「一律 `JSON.stringify`」：`FormData` 必须原样交给浏览器，
 * 由它自己带 `boundary`；手动 `JSON.stringify` 会得到一个空对象。
 */
type RequestBody = { json: unknown } | { raw: BodyInit };

/**
 * 全前端**唯一**的出网实现。
 *
 * 租户头 / 令牌头 / 错误语义只有这一份。任何模块若为了拿响应上的某个字段
 * 而自建 `fetch`，就会绕过这里注入的 `X-Tenant-Id`——
 * 需求模块曾因此整块 400（docs/OPEN-DECISIONS.md 的 O-24）。
 * 需要额外字段时应扩展本层（如 `api.getEnvelope` / `api.upload`），
 * **不要另起一条路径**。
 *
 * @param method   HTTP 方法
 * @param path     完整路径（已含 `BASE`）
 * @param options  请求选项（不含 `body`）
 * @param body     已归一化的请求体，可为 `undefined`
 * @param <T>      响应数据类型
 * @returns 完整信封
 */
async function send<T>(
  method: string,
  path: string,
  options: Omit<RequestOptions, "body">,
  body: RequestBody | undefined,
): Promise<ApiEnvelope<T>> {
  const isJson = body !== undefined && "json" in body;
  const response = await fetch(buildUrl(path, options.query), {
    method,
    headers: {
      Accept: "application/json",
      // ⚠️ multipart **不设** Content-Type —— 必须让浏览器自己带 boundary，
      //    手动设置会得到一个缺 boundary 的头，服务端解析失败
      ...(isJson ? { "Content-Type": "application/json" } : {}),
      // 上下文头：令牌恒带；租户仅在调用方显式声明时带（登录请求）。
      // 常规请求不带租户头 —— 后端从会话推导（O-1）。
      ...buildContextHeaders(options.tenantId),
      // 调用方的显式值放在最后，保留覆盖能力
      ...options.headers,
    },
    body: body === undefined ? undefined : "json" in body ? JSON.stringify(body.json) : body.raw,
    signal: options.signal,
  });

  const responseTraceId = response.headers.get("X-Trace-Id") ?? "";

  // 204 或空响应体：后端部分写接口不返回数据
  if (response.status === 204) {
    return { data: undefined as T, degradations: [], traceId: responseTraceId };
  }

  const text = await response.text();
  if (!text) {
    return { data: undefined as T, degradations: [], traceId: responseTraceId };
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
      // 失败响应的 data 一般是 undefined（后端 `NON_NULL` 直接不序列化该字段）；
      // 少数错误会带回现场快照（如版本冲突时的最新版本号），原样交给调用方
      payload.data,
    );
  }

  return {
    data: payload.data,
    // 无降级时后端不序列化该字段，这里把「缺席」与「空数组」归一成同一种「没有降级」。
    degradations: payload.degradations ?? [],
    traceId: payload.traceId || responseTraceId,
  };
}

/**
 * 执行一次 JSON 请求并返回**完整信封**（`data` + `degradations` + `traceId`）。
 *
 * @param method  HTTP 方法
 * @param path    完整路径
 * @param options 请求选项
 * @param <T>     响应数据类型
 * @returns 完整信封
 */
async function requestEnvelope<T>(
  method: string,
  path: string,
  options: RequestOptions = {},
): Promise<ApiEnvelope<T>> {
  return send<T>(
    method,
    path,
    options,
    options.body === undefined ? undefined : { json: options.body },
  );
}

/**
 * 执行一次 **multipart** 请求（文件上传）。
 *
 * ⚠️ **它必须存在**：`FormData` 不能被 `JSON.stringify`，因此无法用 `api.post`。
 * 而「自建一条 `fetch` 路径」正是 O-24 的成因。
 * 这里让它与 JSON 请求**共用 {@link send}** ——
 * 令牌头、租户头、错误语义仍然只有一处实现，差别只在 body 的编码方式。
 *
 * @param path    完整路径
 * @param form    表单
 * @param options 请求选项（不含 `body`）
 * @param <T>     响应数据类型
 * @returns 响应数据
 */
async function requestMultipart<T>(
  path: string,
  form: FormData,
  options: Omit<RequestOptions, "body"> = {},
): Promise<T> {
  return (await send<T>("POST", path, options, { raw: form })).data;
}

/**
 * 执行一次请求并只返回 `data`——绝大多数调用方要的形状。
 *
 * <p>⚠️⚠️ <strong>`data` 可能缺席，此时这里是 `undefined`，而类型声明看不见它</strong>：
 * 后端 {@code Result} 对 {@code data} 用了 `@JsonInclude(NON_NULL)`，
 * 「正常但没有内容」（例如新租户还没有订阅）会返回 200 且**整个字段不出现**。
 *
 * <p>因此「可能没有内容」的**单对象**查询，在各自的 `api.ts` 里必须把缺席值归一成 `null`
 * （`(await api.get<T | null>(...)) ?? null`），否则查询层会拿到 `undefined`：
 * TanStack Query 直接抛 `[...] data is undefined`，页面顶部多一条莫名报错。
 * 已经踩过三次（M02 `myEmployee`、M12 `latest`、M21 `currentSubscription`），
 * 三处都在调用点写了同样的归一 + 注释。
 *
 * <p>列表查询不受影响：后端返回的是空数组，不会是整个 `data` 缺席。
 */
async function request<T>(method: string, path: string, options: RequestOptions = {}): Promise<T> {
  return (await requestEnvelope<T>(method, path, options)).data;
}

/** 后端 API 基址。开发期由 Vite proxy 转发到后端，见 vite.config.ts。 */
const BASE = "/api/v1";

export const api = {
  get: <T>(path: string, options?: RequestOptions) => request<T>("GET", `${BASE}${path}`, options),
  /**
   * 读**完整信封**（`data` + `degradations` + `traceId`）。
   *
   * 与 {@link api.get} 走完全相同的请求路径（同一份租户头 / 令牌头 / 错误语义），
   * 只是把 `degradations` 一并交回调用方。页面级读请求需要它来区分
   * 「真的没有数据」与「依赖挂了所以少了一部分数据」。
   */
  getEnvelope: <T>(path: string, options?: RequestOptions) =>
    requestEnvelope<T>("GET", `${BASE}${path}`, options),
  post: <T>(path: string, options?: RequestOptions) =>
    request<T>("POST", `${BASE}${path}`, options),
  put: <T>(path: string, options?: RequestOptions) => request<T>("PUT", `${BASE}${path}`, options),
  patch: <T>(path: string, options?: RequestOptions) =>
    request<T>("PATCH", `${BASE}${path}`, options),
  delete: <T>(path: string, options?: RequestOptions) =>
    request<T>("DELETE", `${BASE}${path}`, options),
  /**
   * 上传 **multipart**（文件上传）。
   *
   * ⚠️ 走与 JSON 请求**同一条** {@link send} 路径 ——
   * 令牌头、租户头与错误语义因此只有一处实现。
   * 不要为了上传而在模块里自建 `fetch`（M08 的 O-24 就是这么来的）。
   *
   * @param path    完整路径（不含 `BASE`）
   * @param form    表单
   * @param options 请求选项（**不要传 `body`**，`FormData` 就是 body）
   * @returns 响应数据
   */
  upload: <T>(path: string, form: FormData, options?: Omit<RequestOptions, "body">) =>
    requestMultipart<T>(`${BASE}${path}`, form, options),
};
