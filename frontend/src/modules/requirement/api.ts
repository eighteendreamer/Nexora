/**
 * Nexora_Requirement 接口调用。
 *
 * 与后端 10 个 Controller（`RequirementController` / `RequirementProjectController` /
 * `RequirementHierarchyController` / `RequirementTransitionController` /
 * `RequirementReviewController` / `RequirementTemplateController` /
 * `RequirementCommentController` / `RequirementAttachmentController` /
 * `RequirementCustomFieldController` / `RequirementChangeLogController`）及
 * `docs/modules/Nexora_Requirement/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * **租户一律取自服务端上下文**（契约 §1.2）：本文件所有调用都不传 `tenantId`，
 * 查询参数与请求体都不传。做成可传入的参数会让任何持有 `requirement:view` 的用户
 * 读到别的租户的需求，而这类越权不会报错，只会静默串数据。
 *
 * ## 契约与实现的已知差异（以**实现**为准）
 *
 * 8 处差异的完整清单在 `types.ts` 的文件头注释里，这里只列**影响本文件形状**的部分：
 *
 * | 项 | 本文件的处理 |
 * |---|---|
 * | 分页参数名是 `pageNumber`（不是 `page`） | 全部列表接口都发 `pageNumber` |
 * | 分页响应是 `PageResult`（`records`/`page`/`pageSize`/`total`），不是契约的 `PageSlice` | 返回 `PageResult<T>` |
 * | 树 / 模板列表不是分页（`{items, total}`） | 返回各自的结果类型，不发分页参数 |
 * | 变更记录**不支持** `changeType` 筛选（传了 400） | 不发该参数，界面也不提供 |
 * | 模板列表**不支持** `enabled=false`（传了 400） | 不发 `enabled`，界面也不提供 |
 * | 模板删除是 `DELETE` **带请求体**（`DeleteRequirementTemplateRequest`） | `api.delete` 传 `body` |
 * | `complete` 失败时错误响应没有 `data`（Core 缺口 O-16） | 「未完成的子需求」走独立接口 `GET /{id}/unfinished-children` |
 * | 需求详情的 `myRole` 是**字符串**（后端 `String`，不是枚举） | 按「可能不认识的值」处理 |
 */

import {
  AUTH_TOKEN_HEADER,
  ApiError,
  ERROR_CODE,
  api,
  getAuthToken,
  type PageResult,
} from "@/lib/api-client";

import type {
  AddCommentPayload,
  ApproveRequirementPayload,
  CancelRequirementPayload,
  CreateRequirementPayload,
  Degradation,
  MoveRequirementPayload,
  RegisterAttachmentPayload,
  RejectRequirementPayload,
  ReopenRequirementPayload,
  ReplaceCustomFieldValuesPayload,
  RequirementAttachment,
  RequirementCancelResult,
  RequirementChangeLog,
  RequirementChangeLogParams,
  RequirementComment,
  RequirementCommentParams,
  RequirementCreated,
  RequirementCustomFieldValues,
  RequirementDetail,
  RequirementListParams,
  RequirementMoveResult,
  RequirementSummary,
  RequirementTemplate,
  RequirementTemplateListParams,
  RequirementTemplateListResult,
  RequirementTreeParams,
  RequirementTreeResult,
  RequirementUnfinishedChild,
  SaveTemplatePayload,
  UpdateAttachmentStatusPayload,
  UpdateRequirementPayload,
} from "./types";

/** 需求接口基址（`api-client` 已带 `/api/v1` 前缀）。 */
const BASE = "/requirements";

/** 模板接口基址。 */
const TEMPLATE_BASE = "/requirement-templates";

/** 项目内需求接口基址（模板串，调用时拼上项目 id）。 */
const PROJECT_BASE = "/projects";

// ------------------------------------------------------------ 带降级的读

/**
 * 带 `degradations` 的读响应。
 *
 * 只有**页面级**的读请求会用它：列表 / 项目内列表 / 树 / 详情 / 模板列表。
 * 子资源（评论、附件、变更记录、自定义字段）的降级与父级同源，
 * 在同一页面里重复提示只会制造噪音——**同一页最多一条降级提示**。
 */
export interface WithDegradations<T> {
  data: T;
  degradations: Degradation[];
}

/** 后端统一响应信封（`ApiResult` 的超集：多了 `degradations`）。 */
interface Envelope<T> {
  code: string;
  message: string;
  data: T;
  degradations?: Degradation[] | null;
  traceId?: string;
}

/** 拼接查询串，语义与 `api-client` 的 `buildUrl` 一致（丢弃 `undefined` / `null` / 空串）。 */
function buildUrl(
  path: string,
  query?: Record<string, string | number | boolean | undefined | null>,
): string {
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
 * 读一次带 `degradations` 的响应。
 *
 * ## 为什么要绕开 `api.get`
 *
 * `@/lib/api-client` 的 `request()` 只返回 `payload.data`，**把信封上的
 * `degradations` 丢掉了**。而 M07 的后端**确实**返回了它
 * （`Result.success(data, degradations)`），`07-ui-pages.md` §6.2 又把
 * 「可见范围被收窄」列为本模块**最重要的错误态**——拿不到它就只剩两种坏选择：
 *
 * | 选择 | 后果 |
 * |---|---|
 * | 按 M06 的做法「由字段为 `null` 反推」 | 推不出「可见范围被收窄」（它不是字段为空，而是**行数变少**），于是用户会以为「系统里只有我的需求」 |
 * | 本文件的做法：对 5 个页面级读请求单独读一次信封 | 多约 40 行，但降级提示**基于后端的事实**而不是猜测 |
 *
 * **这是对共享客户端的一处局部绕行，必须说清正确的长期做法**：
 * 给 `api-client` 增加一个「返回完整信封」的读取方法（例如 `api.getEnvelope`），
 * 让所有模块共享同一实现。本次交付的硬约束是「不改其它模块、不新增依赖」，
 * 因此把这处绕行**限制在本模块的 5 个只读端点上**，并在这里登记为跨模块待办。
 *
 * 复用 `api-client` 的认证头与错误类型（`AUTH_TOKEN_HEADER` / `getAuthToken` /
 * `ApiError` / `ERROR_CODE`），因此**认证与错误语义仍然只有一份实现**。
 *
 * @param path  相对路径（含 `/api/v1` 之前的部分由本函数补）
 * @param query 查询参数
 * @returns 数据与降级记录
 */
async function getWithDegradations<T>(
  path: string,
  query?: Record<string, string | number | boolean | undefined | null>,
): Promise<WithDegradations<T>> {
  const token = getAuthToken();
  const response = await fetch(buildUrl(`/api/v1${path}`, query), {
    method: "GET",
    headers: {
      Accept: "application/json",
      ...(token === null ? {} : { [AUTH_TOKEN_HEADER]: token }),
    },
  });

  const responseTraceId = response.headers.get("X-Trace-Id") ?? "";
  const text = await response.text();

  if (!text) {
    throw new ApiError(
      "INVALID_RESPONSE",
      `响应体为空（HTTP ${response.status}）`,
      responseTraceId,
      response.status,
    );
  }

  let envelope: Envelope<T>;
  try {
    envelope = JSON.parse(text) as Envelope<T>;
  } catch {
    throw new ApiError(
      "INVALID_RESPONSE",
      `响应体不是合法 JSON（HTTP ${response.status}）`,
      responseTraceId,
      response.status,
    );
  }

  if (!response.ok || envelope.code !== ERROR_CODE.SUCCESS) {
    throw new ApiError(
      envelope.code || "UNKNOWN",
      envelope.message || `请求失败（HTTP ${response.status}）`,
      envelope.traceId || responseTraceId,
      response.status,
    );
  }

  return { data: envelope.data, degradations: envelope.degradations ?? [] };
}

/** 把界面草稿里的多值筛选序列化成后端要的逗号分隔字符串。 */
function joinMulti(values: readonly string[] | undefined): string | undefined {
  return values === undefined || values.length === 0 ? undefined : values.join(",");
}

/** 把 `mine` 转成「只在为真时发送」——URL 里不出现 `mine=false` 这种噪音。 */
function onlyTrue(value: boolean | undefined): true | undefined {
  return value === true ? true : undefined;
}

export const requirementApi = {
  // ---------------------------------------------------------------- 需求池

  /**
   * 需求池列表（跨项目）。
   *
   * 可见范围由后端按数据范围计算，**前端不做任何过滤**。
   * 后端在 M06 不可用时**降级为空列表 + `degradations`**（不是 503）——
   * 「跨项目列表为空」是一个合法结果，因此这个接口的 `degradations`
   * 必须被展示，否则「依赖挂了」会伪装成「没有需求」。
   */
  list: (params: RequirementListParams) =>
    getWithDegradations<PageResult<RequirementSummary>>(BASE, {
      status: joinMulti(params.statuses),
      requirementType: joinMulti(params.types),
      priority: joinMulti(params.priorities),
      ownerEmployeeId: params.ownerEmployeeId,
      projectId: params.projectId,
      keyword: params.keyword,
      dueBefore: params.dueBefore,
      dueAfter: params.dueAfter,
      mine: onlyTrue(params.mine),
      pageNumber: params.page,
      pageSize: params.pageSize,
    }),

  /**
   * 创建需求（**201，响应体是创建结果的详情**）。
   *
   * 后端刻意返回一次详情读而不是只回标识：前端拿到标识后必然要再发一次详情请求，
   * 而两次请求之间需求可能已被他人改动。
   */
  create: (payload: CreateRequirementPayload) =>
    api.post<RequirementCreated>(BASE, { body: payload }),

  /** 需求详情。不可见时 404（**不区分「不存在」与「不可见」**，与 M06 的 D58 同构）。 */
  detail: (id: number) => getWithDegradations<RequirementDetail>(`${BASE}/${id}`),

  /**
   * 更新需求（`PATCH` 语义，局部更新）。
   *
   * `version` 必填（乐观锁），不匹配返回 409 `REQUIREMENT_CONCURRENT_MODIFICATION`。
   * 「不传」与「传 `null`」的区别由 `clearXxx` 标志表达——请求体由
   * `buildUpdatePayload` 组装，保证两者不同时出现（同时出现后端 400）。
   */
  update: (id: number, payload: UpdateRequirementPayload) =>
    api.patch<void>(`${BASE}/${id}`, { body: payload }),

  // ---------------------------------------------------------------- 项目内

  /**
   * 项目内需求列表。
   *
   * **与需求池不是同一个接口**（`07-ui-pages.md` §3.2 的对照表）：本接口走
   * 「项目 → 需求」的可见性判定，因此**永不返回 `VISIBLE_SCOPE_TRUNCATED`**
   * （项目由路径决定，没有跨项目收窄的问题）。
   */
  projectRequirements: (projectId: number, params: Omit<RequirementListParams, "projectId">) =>
    getWithDegradations<PageResult<RequirementSummary>>(
      `${PROJECT_BASE}/${projectId}/requirements`,
      {
        status: joinMulti(params.statuses),
        requirementType: joinMulti(params.types),
        priority: joinMulti(params.priorities),
        ownerEmployeeId: params.ownerEmployeeId,
        keyword: params.keyword,
        dueBefore: params.dueBefore,
        dueAfter: params.dueAfter,
        mine: onlyTrue(params.mine),
        pageNumber: params.page,
        pageSize: params.pageSize,
      },
    ),

  /**
   * 需求树。
   *
   * **不能分页**（契约 §5.1）：分页会切断父子关系。响应形状是 `{items, total}`，
   * `total` 是**已加载到的节点总数**（不受 `maxDepth` 影响，前端据此判断
   * 「树里还有没展开的东西」）。节点数超过配置阈值时后端降级为只返回顶层
   * 并追加一条 `VISIBLE_SCOPE_TRUNCATED`。
   */
  projectTree: (projectId: number, params: RequirementTreeParams = {}) =>
    getWithDegradations<RequirementTreeResult>(`${PROJECT_BASE}/${projectId}/requirements/tree`, {
      rootId: params.rootId,
      maxDepth: params.maxDepth,
    }),

  // ---------------------------------------------------------------- 层级

  /**
   * 移动需求（改父，**高危**：会批量改后代的物化路径）。
   *
   * `parentProvided` 必填且为 `true`——`null` 的 `newParentId` 表示**提升为根**，
   * 而后端在未提供该标志时返回 400 而不是「猜成提升为根」：猜错会把一棵子树
   * 挪到根下，而用户以为自己只是改了个名字。
   */
  move: (id: number, payload: MoveRequirementPayload) =>
    api.post<RequirementMoveResult>(`${BASE}/${id}/move`, { body: payload }),

  /**
   * 未终态的直接子需求。
   *
   * **独立接口而不是「从 `complete` 的失败响应里读 `data`」**：Core 的
   * `Result.failure` 把 `data` 硬编码为 `null`（缺口 O-16），错误响应没有 `data`。
   * 后端因此提供了一次独立的读，前端照它实现——`complete` 失败时用它列出
   * 「哪几个子需求没完成」，而不是只给用户一句「不行」。
   */
  unfinishedChildren: (id: number) =>
    api.get<RequirementUnfinishedChild[]>(`${BASE}/${id}/unfinished-children`),

  // ---------------------------------------------------------------- 状态流转

  /**
   * 提交（`DRAFT → SUBMITTED`）。
   *
   * 返回**详情**而不是空响应：流转会改变 `status` / `allowedActions` /
   * `submittedAt`，前端据此原地更新，不必再发一次详情请求。
   */
  submit: (id: number, version: number) =>
    api.post<RequirementDetail>(`${BASE}/${id}/submit`, { body: { version } }),

  /** 开始评审（`SUBMITTED → REVIEWING`）。 */
  startReview: (id: number, version: number) =>
    api.post<RequirementDetail>(`${BASE}/${id}/start-review`, { body: { version } }),

  /** 重新提交（`REJECTED → SUBMITTED`）。 */
  resubmit: (id: number, version: number) =>
    api.post<RequirementDetail>(`${BASE}/${id}/resubmit`, { body: { version } }),

  /** 开始开发（`APPROVED → IN_PROGRESS`）。 */
  start: (id: number, version: number) =>
    api.post<RequirementDetail>(`${BASE}/${id}/start`, { body: { version } }),

  /**
   * 完成（`IN_PROGRESS → DONE`）。
   *
   * 有未完成或未取消的子需求时返回 409 `REQUIREMENT_CHILDREN_NOT_DONE`；
   * 失败响应里**没有** `data`，因此要另调 {@link requirementApi.unfinishedChildren}。
   */
  complete: (id: number, version: number) =>
    api.post<RequirementDetail>(`${BASE}/${id}/complete`, { body: { version } }),

  /** 重开（`DONE → IN_PROGRESS`，**高危**，需二次确认）。 */
  reopen: (id: number, payload: ReopenRequirementPayload) =>
    api.post<RequirementDetail>(`${BASE}/${id}/reopen`, { body: payload }),

  /**
   * 取消（**高危**，需理由 + 二次确认；可级联取消未完成的子需求）。
   *
   * 返回 `cascadedCount`（实际级联取消的子需求数）——界面据此如实反馈
   * 「连带取消了 N 个子需求」，而不是只说一句「已取消」。
   */
  cancel: (id: number, payload: CancelRequirementPayload) =>
    api.post<RequirementCancelResult>(`${BASE}/${id}/cancel`, { body: payload }),

  /**
   * 批准（**高危**：会消耗研发资源）。
   *
   * `asGovernor` 决定审计动作名（`approve-as-governor`），因此**必须如实传**
   * 当前的治理者状态，不能恒定传 `false`——那会让审计记录丢失「以管理员身份操作」这个事实。
   */
  approve: (id: number, payload: ApproveRequirementPayload) =>
    api.post<RequirementDetail>(`${BASE}/${id}/approve`, { body: payload }),

  /** 驳回（必填理由）。 */
  reject: (id: number, payload: RejectRequirementPayload) =>
    api.post<RequirementDetail>(`${BASE}/${id}/reject`, { body: payload }),

  // ---------------------------------------------------------------- 评论

  /**
   * 评论列表（顶层 + 内联一级回复）。
   *
   * ⚠️ 分页单位是**全部未删除评论**（不是契约写的「顶层评论」），
   * `total` 也是未删除评论总数。后果：同一条顶层评论的回复**可能跨页**。
   * 界面必须写出这一点（{@link REQUIREMENT_COMMENT_PAGINATION_NOTE}）。
   */
  comments: (id: number, params: RequirementCommentParams) =>
    api.get<PageResult<RequirementComment>>(`${BASE}/${id}/comments`, {
      query: { pageNumber: params.page, pageSize: params.pageSize },
    }),

  /** 添加评论（201，响应是单条评论，`replies: []`）——前端把它插入列表即可，不必重拉。 */
  addComment: (id: number, payload: AddCommentPayload) =>
    api.post<RequirementComment>(`${BASE}/${id}/comments`, { body: payload }),

  /**
   * 删除评论（204，软删除）。
   *
   * 软删除意味着**行还在**，列表里会以「该评论已删除」占位——因此删除后
   * 不需要乐观地把它从列表里抹掉，重新拉一次会得到一致的结果。
   */
  deleteComment: (id: number, commentId: number) =>
    api.delete<void>(`${BASE}/${id}/comments/${commentId}`),

  // ---------------------------------------------------------------- 附件

  /** 附件列表（**返回数组而不是分页**）。 */
  attachments: (id: number) => api.get<RequirementAttachment[]>(`${BASE}/${id}/attachments`),

  /** 登记附件元数据（201）。**只登记元数据**——M19 未交付，文件本体无处可传。 */
  registerAttachment: (id: number, payload: RegisterAttachmentPayload) =>
    api.post<RequirementAttachment>(`${BASE}/${id}/attachments`, { body: payload }),

  /**
   * 更新附件上传状态。
   *
   * 只允许三条边（`PENDING → READY` / `PENDING → FAILED` / `FAILED → PENDING`），
   * 非法组合返回 409 `REQUIREMENT_ATTACHMENT_STATUS_INVALID`。
   * 界面按 {@link ATTACHMENT_STATUS_TRANSITIONS} 只显示合法的目标状态按钮。
   */
  updateAttachmentStatus: (
    id: number,
    attachmentId: number,
    payload: UpdateAttachmentStatusPayload,
  ) =>
    api.patch<RequirementAttachment>(`${BASE}/${id}/attachments/${attachmentId}`, {
      body: payload,
    }),

  /** 删除附件（204）。 */
  deleteAttachment: (id: number, attachmentId: number) =>
    api.delete<void>(`${BASE}/${id}/attachments/${attachmentId}`),

  // ---------------------------------------------------------------- 自定义字段

  /**
   * 读取需求的自定义字段（定义 + 取值）。
   *
   * M04 不可用时**两者都为空**（不是报错），因此界面在 `definitions` 为空时
   * 整块不渲染——空表格比不渲染更容易被误解成「这条需求没有自定义字段」。
   */
  customFields: (id: number) =>
    api.get<RequirementCustomFieldValues>(`${BASE}/${id}/custom-fields`),

  /**
   * 整体替换自定义字段取值（**不是增量**：未出现的字段被清空）。
   *
   * 键是**字段标识的字符串形式**（后端 `RequirementWebSupport.fieldValues` 解析成 `Long`），
   * 不是字段 code——传 code 会得到 400「自定义字段标识不能为空」之外更费解的错误。
   */
  replaceCustomFieldValues: (id: number, payload: ReplaceCustomFieldValuesPayload) =>
    api.put<void>(`${BASE}/${id}/custom-fields`, { body: payload }),

  // ---------------------------------------------------------------- 变更记录

  /**
   * 变更记录（时间倒序）。
   *
   * **不发 `changeType`**：后端传该参数直接 400（仓储没有该维度，
   * 而在内存里过滤一页会让 `total` 与条目数不一致）。分类分组由前端做，
   * 且必须写清「分组只针对本页」。
   */
  changeLogs: (id: number, params: RequirementChangeLogParams) =>
    api.get<PageResult<RequirementChangeLog>>(`${BASE}/${id}/change-logs`, {
      query: { pageNumber: params.page, pageSize: params.pageSize },
    }),

  // ---------------------------------------------------------------- 模板

  /**
   * 模板列表（**不是分页**，响应形状 `{items, total}`）。
   *
   * `projectId` 的语义容易搞错：**不传只返回租户级模板**，传了返回
   * 「该项目级模板 + 租户级模板」。后端没有「列出所有项目级模板」的能力，
   * 因此界面的作用域筛选是「租户级」/「某个项目」二选一。
   *
   * **不发 `enabled`**：传 `false` 直接 400（仓储 `listAvailable` 恒定过滤
   * `enabled = TRUE`），界面也不提供「包含已停用」开关。
   */
  templates: (params: RequirementTemplateListParams = {}) =>
    getWithDegradations<RequirementTemplateListResult>(TEMPLATE_BASE, {
      projectId: params.projectId,
    }),

  /** 模板详情。不可见或不存在一律 404（项目级模板只对能看见该项目的人可见）。 */
  template: (id: number) => api.get<RequirementTemplate>(`${TEMPLATE_BASE}/${id}`),

  /** 创建模板（201）。`projectId = null` + `projectProvided = true` 表示租户级模板。 */
  createTemplate: (payload: SaveTemplatePayload) =>
    api.post<RequirementTemplate>(TEMPLATE_BASE, { body: payload }),

  /**
   * 更新模板（返回更新后的完整模板）。
   *
   * **归属项目不可变更**：后端领域模型不接受 `projectId`，传不同值返回 400
   * （而不是静默忽略——静默忽略会让用户以为改成功了）。因此 `projectProvided`
   * 在更新时恒为 `false`，界面里项目归属只读。
   */
  updateTemplate: (id: number, payload: SaveTemplatePayload) =>
    api.patch<RequirementTemplate>(`${TEMPLATE_BASE}/${id}`, { body: payload }),

  /**
   * 删除模板（**204，需二次确认**）。
   *
   * 注意是 `DELETE` **带请求体**（后端用 `@RequestBody DeleteRequirementTemplateRequest`）：
   * 这与 M06 的 `removeMember`（`confirmed` 走查询参数）不同，前端必须跟住各自的写法。
   */
  deleteTemplate: (id: number, confirmed: boolean) =>
    api.delete<void>(`${TEMPLATE_BASE}/${id}`, { body: { confirmed } }),
};
