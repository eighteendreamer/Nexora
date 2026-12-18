/**
 * Nexora_Task 接口调用。
 *
 * 与后端 10 个 Controller（`TaskController` / `TaskProjectController` /
 * `TaskTransitionController` / `TaskHierarchyController` / `TaskCommentController` /
 * `TaskAttachmentController` / `TaskLinkController` / `TaskWorkLogController` /
 * `TaskChangeLogController` / `TaskCustomFieldController`）及
 * `docs/modules/Nexora_Task/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * **租户一律取自服务端上下文**（契约 §1.2）：本文件所有调用都不传 `tenantId`，
 * 查询参数与请求体都不传。做成可传入的参数会让任何持有 `task:view` 的用户
 * 读到别的租户的任务，而这类越权不会报错，只会静默串数据。
 *
 * ## 契约与实现的已知差异（以**实现**为准）
 *
 * 9 处差异的完整清单在 `types.ts` 的文件头注释里，这里只列**影响本文件形状**的部分：
 *
 * | 项 | 本文件的处理 |
 * |---|---|
 * | 分页参数名是 `pageNumber`（不是 `page`） | 全部列表接口都发 `pageNumber` |
 * | 分页响应是 `PageResult`（`records`/`page`/`pageSize`/`total`），不是契约的 `PageSlice` | 返回 `PageResult<T>` |
 * | `status` / `taskType` 是**单值**（多值 400） | 只发单值，不发逗号分隔 |
 * | 状态流转返回 `TaskTransitionResponse`（**不是**完整详情） | 返回该类型，由 hook 合并进缓存 |
 * | 评论 / 附件 / 关联 / 标签 / 工时 / 自定义字段不是分页结构 | 返回各自的 `{items, total}` 或数组 |
 * | 变更记录**不支持** `changeType`（非空即 400） | 不发该参数，界面也不提供 |
 * | 附件响应**不含 `storageKey`** | 只在登记请求里传 `storageKey` |
 * | 自定义字段的键是 **`fieldCode`**（不是数字 id） | 请求体的 `values` 用 `fieldCode` 作键 |
 * | 详情响应**已内联** `labels` / `requirements` | 详情页不调这两个独立接口（只在编辑时调） |
 *
 * ## 哪几个读接口会带 `degradations`（逐字核对控制器）
 *
 * | 端点 | 带 `degradations` | 本文件用的方法 |
 * |---|---|---|
 * | `GET /tasks`（任务池） | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/{id}/tasks/tree` | ✅ `hierarchyQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/{id}/tasks/board` | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/{id}/tasks` / `/issues` | ❌（控制器未传） | `api.get` |
 * | `GET /tasks/{id}`（详情） | ✅ `detailQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /tasks/{id}/change-logs` | ✅ `queryService.degradations()` | `api.get`（见下） |
 *
 * ## ★ 这张表此前把详情写成「❌（控制器未传）」，是错的（2026-10-31 修正）
 *
 * `TaskController#detail` 在第 94 轮就补上了 `detailQueryService.degradations()`
 * （那轮修的是「详情从不带 degradations ⇒ 契约 §1.7 第 2/3 条只兑现前半」）。
 * 后端改了，本文件没改：注释仍写着「控制器未传」，于是详情**继续用 `api.get`**，
 * 把后端刚补上的 `degradations` 在客户端第一层就丢掉了。
 *
 * 后果不是「少一条提示」而是**页面上的断言变成了假话**：详情页的「我的角色：非成员」
 * 与空标签列表，在 M02/M06 读失败时与「确实没有」长得一模一样——
 * 而这正是 `04-api-contract.md` §1.7 要求带 `degradations` 的全部理由。
 *
 * 教训：注释里关于「后端有没有传」的断言必须能指向**后端源码的某一行**；
 * 不能指向的，就不要写进注释（它会在后端修好之后继续替缺陷站岗）。
 *
 * 变更记录虽然带 `degradations`，但它的降级与详情同源（M02 姓名解析、M06 项目名），
 * 且它是详情页的一个区块——**同一页最多一条降级提示**，因此仍用 `api.get`
 * 拿 `data` 即可，不重复提示。
 *
 * ## 为什么必须走共享客户端
 *
 * 本模块曾见过的同类缺陷是 O-24：为了读响应体里的 `degradations` 而自建一条
 * `fetch` 路径，绕过了 `api-client`，结果那条路径**没有带 `X-Tenant-Id`**，
 * 整个模块的读接口在前端 400。根因不是「少写一个头」，而是
 * **同一个规则有了两个实现**（AGENTS.md：同一规则只能有一个可信实现）。
 * 因此**本模块不得出现任何原生 `fetch`**。
 */

import { api, type ApiEnvelope, type PageResult } from "@/lib/api-client";

import type {
  AddTaskCommentPayload,
  AddTaskWorkLogPayload,
  AssignTaskPayload,
  CancelTaskPayload,
  ChangeTaskTypePayload,
  CreateTaskPayload,
  DeleteTaskAttachmentPayload,
  DeleteTaskWorkLogPayload,
  MoveTaskPayload,
  ProjectIssueListParams,
  ProjectTaskListParams,
  RegisterTaskAttachmentPayload,
  ReopenTaskPayload,
  ReplaceTaskCustomFieldValuesPayload,
  ReplaceTaskLabelsPayload,
  ReplaceTaskRequirementsPayload,
  RequestChangesPayload,
  TaskAttachment,
  TaskBoardParams,
  TaskBoardResult,
  TaskChangeLog,
  TaskChangeLogParams,
  TaskComment,
  TaskCommentListResult,
  TaskCustomFieldListResult,
  TaskDetail,
  TaskLabelListResult,
  TaskLinkReplaceResult,
  TaskListParams,
  TaskMoveResult,
  TaskPageParams,
  TaskProjectOverview,
  TaskRequirementListResult,
  TaskSummary,
  TaskTransitionResult,
  TaskTreeParams,
  TaskTreeResult,
  TaskWorkLog,
  TaskWorkLogListResult,
  TransitionPayload,
  UpdateTaskPayload,
  UpdateTaskWorkLogPayload,
} from "./types";

/** 任务接口基址（`api-client` 已带 `/api/v1` 前缀）。 */
const BASE = "/tasks";

/** 项目内任务接口基址（模板串，调用时拼上项目 id）。 */
const PROJECT_BASE = "/projects";

// ------------------------------------------------------------ 带降级的读

/**
 * 带 `degradations` 的读响应（= 共享客户端的 {@link ApiEnvelope}）。
 *
 * 只有**页面级**的读请求会用它：任务池 / 项目内任务树 / 看板。
 * 子资源（评论、附件、变更记录、工时、自定义字段）的降级与父级同源，
 * 在同一页面里重复提示只会制造噪音——**同一页最多一条降级提示**。
 */
export type WithDegradations<T> = ApiEnvelope<T>;

/** 把 `YYYY-MM-DD` 的空串归一成 `undefined`（`api-client` 会丢弃 `undefined`）。 */
function optionalDate(value: string | undefined): string | undefined {
  if (value === undefined) {
    return undefined;
  }
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

/** 把空串归一成 `undefined`（单值筛选：空串代表「不筛选」）。 */
function optionalToken(value: string | undefined): string | undefined {
  if (value === undefined) {
    return undefined;
  }
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

export const taskApi = {
  // ---------------------------------------------------------------- 任务池

  /**
   * 任务池列表（跨项目）。
   *
   * 可见范围由后端按**可见项目集合**计算（M06 的 `ProjectVisibilityFacade`），
   * **前端不做任何过滤**。后端在 M06 不可用时**降级为空列表 + `degradations`**
   * （不是 503）——「跨项目列表为空」是一个合法结果，因此这个接口的
   * `degradations` 必须被展示，否则「依赖挂了」会伪装成「没有任务」。
   */
  requirementSummary: (requirementId: number) =>
    api.get<{ total: number; completed: number }>(`${BASE}/requirement-summary`, {
      query: { requirementId },
    }),

  list: (params: TaskListParams) =>
    api.getEnvelope<PageResult<TaskSummary>>(BASE, {
      query: {
        projectId: params.projectId,
        requirementId: params.requirementId,
        status: optionalToken(params.status),
        taskType: optionalToken(params.taskType),
        assigneeEmployeeId: params.assigneeEmployeeId,
        reporterEmployeeId: params.reporterEmployeeId,
        keyword: optionalToken(params.keyword),
        dueBefore: optionalDate(params.dueBefore),
        pageNumber: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 创建任务 / 缺陷（**201，响应体是创建结果的完整详情**）。
   *
   * 后端刻意返回一次详情读而不是只回标识（决策 D47）：前端创建成功后通常
   * 原地跳转到详情页，若创建响应不含 `allowedActions`，前端就要多发一次详情
   * 请求——而这一次请求的结果可能与创建响应不一致（并发）。
   */
  create: (payload: CreateTaskPayload) => api.post<TaskDetail>(BASE, { body: payload }),

  /**
   * 任务详情。
   *
   * 不可见时 404（**不区分「不存在」与「不可见」**，与 M06 的 D58 同构）。
   *
   * **带 `degradations`**（`TaskController#detail` 第 94 轮已补
   * `detailQueryService.degradations()`）。这不是可选的装饰：
   * 详情的 `myRole`、`assigneeActive`、`labels`、`requirements` 都可能在
   * M02 / M06 读失败时**退化成「看起来正常但其实是空」**的值，
   * 不读 `degradations` 就无法把它们与「确实没有」区分开。
   */
  detail: (taskId: number) => api.getEnvelope<TaskDetail>(`${BASE}/${taskId}`),

  /**
   * 更新任务基本信息（`PATCH` 语义，局部更新）。
   *
   * `version` 必填（乐观锁），不匹配返回 409 `TASK_VERSION_CONFLICT`。
   * ⚠️ 后端把「非 `null` 即视为要改」，**没有 `clearXxx` 标志**——
   * 因此「清空一个可空字段」在当前接口下无法表达（见 `types.ts` 的说明）。
   */
  update: (taskId: number, payload: UpdateTaskPayload) =>
    api.patch<TaskDetail>(`${BASE}/${taskId}`, { body: payload }),

  // ---------------------------------------------------------------- 项目内

  /**
   * 项目内任务列表。
   *
   * **与任务池不是同一个接口**：本接口走「项目 → 任务」的可见性判定，
   * 因此**永不返回 `VISIBLE_SCOPE_TRUNCATED`**（项目由路径决定，
   * 没有跨项目收窄的问题）。控制器也**没有**传 `degradations`。
   */
  projectOverview: (projectId: number) =>
    api.get<TaskProjectOverview>(`${PROJECT_BASE}/${projectId}/tasks/overview`),

  projectTasks: (projectId: number, params: ProjectTaskListParams) =>
    api.get<PageResult<TaskSummary>>(`${PROJECT_BASE}/${projectId}/tasks`, {
      query: {
        status: optionalToken(params.status),
        taskType: optionalToken(params.taskType),
        assigneeEmployeeId: params.assigneeEmployeeId,
        cycleId: params.cycleId,
        keyword: optionalToken(params.keyword),
        pageNumber: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 缺陷列表。
   *
   * **响应形状与项目内任务列表逐字相同**（契约 §5.2）：它不是新资源，
   * 只是后端强制加上了四类 `taskType` 的 `IN` 条件。因此前端**复用
   * `TaskTable` 组件**，只是数据源不同、默认 `taskType` 不同——**不写两套表格**。
   *
   * `taskType` 可选，用于在这四类里再筛一类。
   */
  projectIssues: (projectId: number, params: ProjectIssueListParams) =>
    api.get<PageResult<TaskSummary>>(`${PROJECT_BASE}/${projectId}/issues`, {
      query: {
        taskType: optionalToken(params.taskType),
        status: optionalToken(params.status),
        assigneeEmployeeId: params.assigneeEmployeeId,
        keyword: optionalToken(params.keyword),
        pageNumber: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 任务树（子任务层级）。
   *
   * **不能分页**（决策 D53）：分页会切断父子关系。响应形状是 `{items, total}`，
   * 节点数超过阈值时后端**降级为只返回顶层**并追加一条 `degradations`
   * ——因此这里必须用 `getEnvelope`。
   *
   * `maxDepth` 不传时用配置值。
   */
  projectTree: (projectId: number, params: TaskTreeParams = {}) =>
    api.getEnvelope<TaskTreeResult>(`${PROJECT_BASE}/${projectId}/tasks/tree`, {
      query: {
        rootTaskId: params.rootTaskId,
        taskType: optionalToken(params.taskType),
        maxDepth: params.maxDepth,
      },
    }),

  /**
   * 看板视图（**扁平列表 + 迭代信息**）。
   *
   * 后端**不做「列」**（决策 D52）：列由前端按 `status` 分组（`TASK_BOARD_COLUMNS`）。
   * `cycle` 来自 M06，M06 不可用时为 `null` 并带 `degradations`。
   *
   * `pageSize` 默认 100（看板一次看全）；超过 100 时界面提示
   * 「仅显示前 100 条」（决策 D93）。
   */
  board: (projectId: number, params: TaskBoardParams = {}) =>
    api.getEnvelope<TaskBoardResult>(`${PROJECT_BASE}/${projectId}/tasks/board`, {
      query: {
        cycleId: params.cycleId,
        assigneeEmployeeId: params.assigneeEmployeeId,
        pageNumber: params.page,
        pageSize: params.pageSize,
      },
    }),

  // ---------------------------------------------------------------- 类型 / 负责人 / 移动

  /**
   * 变更任务类型（**高危，需二次确认**）。
   *
   * `confirmed` 漏传 → 428 `CONFIRMATION_REQUIRED`（Core 的
   * `CommandSupport.requireConfirmed` 统一实现，各模块不得自建）。
   * 类型变更会改变**可达状态集合**，因此它是六个高危动作之一。
   */
  changeType: (taskId: number, payload: ChangeTaskTypePayload) =>
    api.post<TaskDetail>(`${BASE}/${taskId}/type`, { body: payload }),

  /**
   * 分配 / 变更 / 取消负责人。
   *
   * `assigneeEmployeeId = null` 表示**取消负责人**（后端接受可空值）。
   * 负责人必须是项目成员，否则 409 `TASK_ASSIGNEE_NOT_PROJECT_MEMBER`。
   */
  assign: (taskId: number, payload: AssignTaskPayload) =>
    api.put<TaskDetail>(`${BASE}/${taskId}/assignee`, { body: payload }),

  /**
   * 移动任务（改父，**高危，需二次确认**）。
   *
   * `parentId = null` 表示**提升为顶层**（与 M07 的「必须显式提供 `parentProvided`
   * 标志」不同——M08 的 `MoveTaskRequest.parentId` 本身就是可空字段，
   * `null` 与「不传」在后端都由同一个 `Long` 接收，语义都是「顶层」）。
   *
   * 它是唯一会「一次改动影响多行」的操作：会**批量改后代的物化路径**，
   * 响应里的 `affectedCount` 就是被连带改动的后代数。
   */
  move: (taskId: number, payload: MoveTaskPayload) =>
    api.put<TaskMoveResult>(`${BASE}/${taskId}/parent`, { body: payload }),

  // ---------------------------------------------------------------- 状态流转

  /**
   * 开始（`TODO` / `REOPENED` → `IN_PROGRESS`）。
   *
   * 返回 **`TaskTransitionResult`（不是完整详情）**——前端把它**合并**进
   * 缓存的详情（`status` / `version` / 时间戳 / `allowedActions`），
   * 而不是整体替换，否则会把 `title` / `description` / `labels` 抹掉。
   */
  start: (taskId: number, payload: TransitionPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/start`, { body: payload }),

  /** 提交复核（`IN_PROGRESS` → `REVIEW`）。 */
  submitReview: (taskId: number, payload: TransitionPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/submit-review`, { body: payload }),

  /**
   * 完成（`REVIEW` → `DONE`）。
   *
   * 失败时（`TASK_STATUS_TRANSITION_INVALID`）错误响应**仍不带
   * 「哪几个子任务没完成」的明细**：该明细走独立读接口
   * （契约 §14 D46 规定的做法——多一个接口就是多一条读路径，
   * 因此 M08 在错误响应里回填该明细是一次**契约变更**，应由契约先行）。
   * 界面只显示后端的 `message` 并引导用户去「子任务」区块自查。
   */
  complete: (taskId: number, payload: TransitionPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/complete`, { body: payload }),

  /** 打回（`REVIEW` → `IN_PROGRESS`，理由必填；**不是**高危动作）。 */
  requestChanges: (taskId: number, payload: RequestChangesPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/request-changes`, { body: payload }),

  /**
   * 取消（**高危，需二次确认 + 理由必填**）。
   *
   * 取消是**终态且不可逆**——这是它需要二次确认的根本原因。
   */
  cancel: (taskId: number, payload: CancelTaskPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/cancel`, { body: payload }),

  /**
   * 重新打开（**仅 Bug**，理由必填）。
   *
   * 它**不是**高危动作（不需要 `confirmed`），但它会**清空 `completedAt`**，
   * 因此界面仍给它一次二次确认（`07-ui-pages.md` §4.2.2）。
   */
  reopen: (taskId: number, payload: ReopenTaskPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/reopen`, { body: payload }),

  /**
   * 确认修复（**仅 Bug**，**四眼原则**）。
   *
   * 四眼原则：`verifiedBy ≠ assignee`，违反时 409
   * `TASK_VERIFY_SAME_AS_ASSIGNEE`。**治理者不豁免**。
   *
   * ⚠️ **详情响应里没有「我是否可以确认修复」的字段**，因此界面**无法在点击前
   * 禁用**这个按钮。处理方式是「按钮照常可点 + 收到 409 时给出专门解释」
   * （不假装能做到）。
   */
  verify: (taskId: number, payload: TransitionPayload) =>
    api.post<TaskTransitionResult>(`${BASE}/${taskId}/verify`, { body: payload }),

  // ---------------------------------------------------------------- 评论

  /**
   * 评论列表（顶层 + 内联一级回复）。
   *
   * ⚠️ 响应是 **`{items, total}`**（不是 `PageResult`），且 `total` 是
   * **未删除评论总数**。后端在分页**之后**才把回复内联进顶层评论，
   * 因此同一条顶层评论的回复**可能落在下一页**。界面必须写出这一点
   * （{@link TASK_COMMENT_PAGINATION_NOTE}）。
   */
  comments: (taskId: number, params: TaskPageParams) =>
    api.get<TaskCommentListResult>(`${BASE}/${taskId}/comments`, {
      query: { pageNumber: params.page, pageSize: params.pageSize },
    }),

  /** 添加评论（201，响应是单条评论，`replies: []`）——前端把它插入列表即可，不必重拉。 */
  addComment: (taskId: number, payload: AddTaskCommentPayload) =>
    api.post<TaskComment>(`${BASE}/${taskId}/comments`, { body: payload }),

  /**
   * 删除评论（204，**软删除**）。
   *
   * 软删除意味着**行还在**（`deletedAt` 非空），列表里会以「该评论已删除」占位
   * ——因此删除后不需要乐观地把它从列表里抹掉，重新拉一次会得到一致的结果。
   *
   * 它**不是**高危动作（`05-permission-matrix.md` §9.1 的第 4 条）：
   * 软删除可追溯，因此不要求二次确认。
   */
  deleteComment: (taskId: number, commentId: number) =>
    api.delete<void>(`${BASE}/${taskId}/comments/${commentId}`),

  // ---------------------------------------------------------------- 附件

  /** 附件列表（**返回数组而不是分页**）。 */
  attachments: (taskId: number) => api.get<TaskAttachment[]>(`${BASE}/${taskId}/attachments`),

  /**
   * 登记附件元数据（201）。
   *
   * ⚠️ `storageKey` 必须是 **M19 为本租户签发过的键**（登记时后端会复核），
   * 且**不传 `uploadStatus = READY`**（是否可用由 M19 的核实结果驱动）。
   */
  registerAttachment: (taskId: number, payload: RegisterTaskAttachmentPayload) =>
    api.post<TaskAttachment>(`${BASE}/${taskId}/attachments`, { body: payload }),

  /**
   * 删除附件（204，**高危：`confirmed` 走请求体**）。
   *
   * 它是**物理删除**（元数据被删掉，外部对象键随之失效），因此需要二次确认。
   * 注意 `confirmed` 在**请求体**里（`DeleteTaskAttachmentRequest`），
   * 与 M06 的 `removeMember`（走查询参数）不同——前端必须跟住各自的写法。
   */
  deleteAttachment: (taskId: number, attachmentId: number, payload: DeleteTaskAttachmentPayload) =>
    api.delete<void>(`${BASE}/${taskId}/attachments/${attachmentId}`, { body: payload }),

  // ---------------------------------------------------------------- 关联需求 / 标签

  /** 关联需求列表。详情响应已内联，本接口只在编辑时用来拿「当前选中的集合」。 */
  requirements: (taskId: number) =>
    api.get<TaskRequirementListResult>(`${BASE}/${taskId}/requirements`),

  /**
   * 整体替换关联需求（**不是增量**：未出现的需求被解除关联）。
   *
   * 响应里的 `added` / `removed` 让界面能如实提示「已关联 1 条、已解除 1 条」。
   */
  replaceRequirements: (taskId: number, payload: ReplaceTaskRequirementsPayload) =>
    api.put<TaskLinkReplaceResult>(`${BASE}/${taskId}/requirements`, { body: payload }),

  /** 标签列表（含 `deleted: true` 的已删除标签定义——**不丢弃**）。 */
  labels: (taskId: number) => api.get<TaskLabelListResult>(`${BASE}/${taskId}/labels`),

  /** 整体替换标签（**不是增量**：未出现的标签被摘掉）。 */
  replaceLabels: (taskId: number, payload: ReplaceTaskLabelsPayload) =>
    api.put<TaskLinkReplaceResult>(`${BASE}/${taskId}/labels`, { body: payload }),

  // ---------------------------------------------------------------- 工时

  /**
   * 工时列表。
   *
   * `totalHours` 由后端算，**前端不自己求和**（`07-ui-pages.md` §8 对齐点 7）
   * ——自己求和会在分页时算出一个「本页合计」而用户以为是「总计」。
   */
  workLogs: (taskId: number, params: TaskPageParams) =>
    api.get<TaskWorkLogListResult>(`${BASE}/${taskId}/work-logs`, {
      query: { pageNumber: params.page, pageSize: params.pageSize },
    }),

  /** 登记工时（201）。日期不能是未来，否则 400 `TASK_WORK_LOG_DATE_IN_FUTURE`。 */
  addWorkLog: (taskId: number, payload: AddTaskWorkLogPayload) =>
    api.post<TaskWorkLog>(`${BASE}/${taskId}/work-logs`, { body: payload }),

  /** 修改工时（`version` 必填，乐观锁）。 */
  updateWorkLog: (taskId: number, workLogId: number, payload: UpdateTaskWorkLogPayload) =>
    api.patch<TaskWorkLog>(`${BASE}/${taskId}/work-logs/${workLogId}`, { body: payload }),

  /**
   * 删除工时（204，**高危：`confirmed` 走请求体**）。
   *
   * 工时是 M13 报表的输入，删掉**不可追溯**，因此需要二次确认。
   */
  deleteWorkLog: (taskId: number, workLogId: number, payload: DeleteTaskWorkLogPayload) =>
    api.delete<void>(`${BASE}/${taskId}/work-logs/${workLogId}`, { body: payload }),

  // ---------------------------------------------------------------- 变更记录

  /**
   * 变更记录（时间倒序）。
   *
   * **不发 `changeType`**：后端参数存在但**非空即 400**（契约与实现不一致的
   * 第 6 处）。分类分组由前端做，且必须写清「分组只针对本页」。
   */
  changeLogs: (taskId: number, params: TaskChangeLogParams) =>
    api.get<PageResult<TaskChangeLog>>(`${BASE}/${taskId}/change-logs`, {
      query: { pageNumber: params.page, pageSize: params.pageSize },
    }),

  // ---------------------------------------------------------------- 自定义字段

  /**
   * 读取任务的自定义字段（定义 + 取值 + 可选项）。
   *
   * M04 不可用时**列表为空**（不是报错），因此界面在 `items` 为空时
   * 整块不渲染——空表格比不渲染更容易被误解成「这条任务没有自定义字段」。
   */
  customFields: (taskId: number) =>
    api.get<TaskCustomFieldListResult>(`${BASE}/${taskId}/custom-fields`),

  /**
   * 整体替换自定义字段取值（**不是增量**：未出现的字段被清空）。
   *
   * 键是 **`fieldCode`（字符串标识）**，与 `TaskCustomFieldResponse.fieldCode` 一致
   * ——与 M07 的「字段标识的数字形式」不同（契约与实现不一致的第 8 处）。
   * 响应是替换后的字段列表（含新的取值），**不返回新的 `version`**：
   * 因此若与核心字段在同一次提交里改，第二次写入必然用过期版本（409）。
   */
  replaceCustomFieldValues: (taskId: number, payload: ReplaceTaskCustomFieldValuesPayload) =>
    api.put<TaskCustomFieldListResult>(`${BASE}/${taskId}/custom-fields`, { body: payload }),
};
