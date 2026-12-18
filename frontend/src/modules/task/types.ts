/**
 * Nexora_Task 前端类型与显示元数据。
 *
 * **字段名严格以后端 DTO 为准**（`backend/modules/Nexora_Task/.../adapter/input/web/dto`），
 * 不以契约文档为准。本次逐个核对了 48 个 DTO 与 10 个 Controller，发现
 * **9 处契约与实现不一致**，全部在下面注明——前端必须与**真实响应**对齐
 * （与 M06/M07 的 `types.ts` 同一处理原则）：
 *
 * | # | 契约文档 | 后端实现 | 本文件取值 |
 * |---|---|---|---|
 * | 1 | 分页用 Core 的 `PageSlice`（`items`/`pageNumber`） | 控制器用 `PageResult.of(...)` 转换，**响应是 `records`/`page`/`pageSize`/`total`** | {@link TaskSummary} 走 `PageResult<T>`（与 `@/lib/client` 一致） |
 * | 2 | 状态流转响应是「完整详情」（§4.2） | `TaskTransitionController` 返回 **`TaskTransitionResponse`**（只有 `id`/`status`/`version`/四个时间戳/`allowedActions`） | 动作成功后**合并**进缓存详情，不是整体替换，见 {@link TaskTransitionResult} |
 * | 3 | 评论是分页结构（§6.1） | `TaskCommentListResponse` 是 **`{items, total}`**（不是 `PageResult`） | 返回 `TaskCommentListResult`，见 {@link TaskCommentListResult} |
 * | 4 | 附件是分页（§7.1） | `GET .../attachments` 返回 **`List<TaskAttachmentResponse>`**（数组） | 返回数组，见 {@link TaskAttachment} |
 * | 5 | 附件有 `storageKey` / `downloadable` 之外的上传流程 | 2026-10-31（O-47）起响应**含 `storageKey`** 与 `downloadable` | 界面按 key 换临时地址下载，见 {@link TaskAttachment.storageKey} |
 * | 6 | 变更记录支持 `changeType` 筛选 | 参数存在但**非空即 400**（`queryService.changeLogs` 显式拒绝） | 不发该参数，界面也不提供，见 {@link TaskChangeLogParams} |
 * | 7 | 自定义字段 PUT 返回「取值」 | 返回 **`TaskCustomFieldListResponse`**（`{items, total}`，含定义与取值） | 返回 `TaskCustomFieldListResult` |
 * | 8 | 详情不含标签 / 关联需求（需各自请求） | `TaskDetailResponse` **已含 `labels` 与 `requirements`** | 详情页默认不调这两个独立接口，只在编辑时用，见 {@link TaskDetail} |
 * | 9 | `complete` 失败时错误响应带「未完成的子任务」明细 | 该明细**仍走独立读接口**（`me` 侧尚未改为在错误响应里返回它） | 前端**拿不到明细**，只显示后端的 `message`，见 {@link TASK_ERROR_CODES.STATUS_TRANSITION_INVALID} |
 *
 * 显示元数据（状态 / 类型文案、看板列、上限、降级项文案、错误码文案）也放在本文件：
 * 它们被组件与页面共用，放在组件文件里会引入非组件的导出而触发
 * `react-refresh/only-export-components` 警告。本文件的定位就是「模块内共享的类型与定义」。
 */

// ------------------------------------------------------------ 任务状态

/**
 * 任务状态全集（7 个）。
 *
 * 类型本身由它推导，避免「联合类型」与「下拉选项」两处各写一份而漂移。
 * 顺序与后端 `TaskStatus` 枚举一致（`02-domain-model.md` §2.3）：
 *
 * ```text
 * TODO ─▶ IN_PROGRESS ─▶ REVIEW ─▶ DONE ─▶ VERIFIED（终态，仅 Bug）
 *                                     └──reopen──▶ REOPENED ──start──▶ IN_PROGRESS
 *  任意非终态 ──cancel──▶ CANCELLED（终态）
 * ```
 */
export const TASK_STATUSES = [
  "TODO",
  "IN_PROGRESS",
  "REVIEW",
  "DONE",
  "CANCELLED",
  "REOPENED",
  "VERIFIED",
] as const;

/** 任务状态。 */
export type TaskStatus = (typeof TASK_STATUSES)[number];

/** 任务状态文案。 */
export const TASK_STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: "待办",
  IN_PROGRESS: "进行中",
  REVIEW: "复核中",
  DONE: "已完成",
  CANCELLED: "已取消",
  REOPENED: "重新打开",
  VERIFIED: "已验证",
};

/**
 * 状态徽标的颜色语义（`07-ui-pages.md` §1.2 要求「状态徽标必须有颜色语义」）。
 *
 * **颜色映射只有一处实现**（本表）：列表、看板卡片、树行、详情头部四处都从它取，
 * 各写一份必然漂移。
 *
 * 用的是 Tailwind 内置色板而不是主题令牌：`src/index.css` 只定义了
 * `primary` / `secondary` / `destructive` / `muted` 等语义色，**没有 `success` /
 * `warning` / `info`**。为一个模块的徽标新增全局主题令牌会影响其它模块的观感，
 * 超出本次改动范围；用内置色板并在组件里带 `dark:` 变体是代价最小的做法。
 */
export const TASK_STATUS_BADGE_CLASSES: Record<TaskStatus, string> = {
  TODO: "border-border bg-muted text-muted-foreground",
  IN_PROGRESS: "border-amber-600/20 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  REVIEW: "border-indigo-600/20 bg-indigo-500/10 text-indigo-700 dark:text-indigo-400",
  DONE: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
  CANCELLED: "border-border bg-muted text-muted-foreground line-through",
  REOPENED: "border-destructive/20 bg-destructive/10 text-destructive",
  VERIFIED: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
};

/**
 * 状态的一句话解释（用于徽标的原生 `title`）。
 *
 * 存在的理由：`DONE` / `VERIFIED` / `REOPENED` 三者容易被混淆——
 * 「已完成」对非 Bug 是终点，对 Bug 还要「确认修复」；而「重新打开」是
 * 被验证退回的状态。不解释的话用户会以为「已完成」等于「结束了」。
 */
export const TASK_STATUS_DESCRIPTIONS: Record<TaskStatus, string> = {
  TODO: "待办：尚未开始，可以取消（取消是终态）",
  IN_PROGRESS: "进行中：可提交复核，或打回后继续",
  REVIEW: "复核中：等待完成；不通过时可打回「进行中」",
  DONE: "已完成：非缺陷的终点；缺陷还可「确认修复」或「重新打开」",
  CANCELLED: "已取消：终态，不可再流转",
  REOPENED: "重新打开：缺陷被退回，可再次开始",
  VERIFIED: "已验证：缺陷的终态，不可再流转",
};

/** 判断任意字符串是不是合法的任务状态（后端将来新增状态时按「不认识」处理）。 */
export function isTaskStatus(value: string | null | undefined): value is TaskStatus {
  return (
    value !== null && value !== undefined && (TASK_STATUSES as readonly string[]).includes(value)
  );
}

/**
 * 是否终态。
 *
 * 与后端 `TaskStatus.isTerminal()` 同义：`DONE` / `CANCELLED` / `VERIFIED`。
 *
 * ⚠️ **`DONE` 是终态，但仅对非缺陷**——缺陷的 `DONE` 还能 `verify` / `reopen`。
 * 因此本函数**不用于判断「还能不能操作」**（那是 `allowedActions` 的职责），
 * 只用于「这个状态看起来是不是已经结束」这类展示判断。
 */
export function isTerminalTaskStatus(status: string): boolean {
  return status === "DONE" || status === "CANCELLED" || status === "VERIFIED";
}

/**
 * 是否只读（`CANCELLED` / `VERIFIED`）。
 *
 * 与后端 `TaskStatus.readOnly()` 同义。它**不是**「不能流转」的意思
 * （`DONE` 能 verify/reopen，能流转但不能改基本信息），
 * 而是「不能再改标题 / 描述 / 优先级 / 截止 / 迭代 / 自定义字段」。
 */
export function isReadOnlyTaskStatus(status: string): boolean {
  return status === "CANCELLED" || status === "VERIFIED";
}

// ------------------------------------------------------------ 任务类型

/**
 * 任务类型全集（5 个）。
 *
 * **`TASK` 之外的四类就是「缺陷（Issue）」**（`01-module-design.md` §4.1）：
 * Issue 不是一个独立资源，而是 `task_type` 的派生概念。因此前端**没有**
 * `issueModule` / `issue:*` 权限点 / 独立的缺陷详情页。
 */
export const TASK_TYPES = ["TASK", "BUG", "INCIDENT", "IMPROVEMENT", "TECHNICAL_DEBT"] as const;

/** 任务类型。 */
export type TaskType = (typeof TASK_TYPES)[number];

/** 任务类型文案。 */
export const TASK_TYPE_LABELS: Record<TaskType, string> = {
  TASK: "任务",
  BUG: "缺陷",
  INCIDENT: "事故",
  IMPROVEMENT: "改进",
  TECHNICAL_DEBT: "技术债",
};

/**
 * 「缺陷」的四种类型（`TASK` 之外的全部）。
 *
 * 缺陷列表（`/projects/:id/issues`）用它们做类型筛选；「新建缺陷」默认 `BUG`。
 * 由 {@link TASK_TYPES} 推导而不是再写一遍字面量——两处各写一份必然漂移。
 */
export const TASK_ISSUE_TYPES = ["BUG", "INCIDENT", "IMPROVEMENT", "TECHNICAL_DEBT"] as const;

/** 缺陷类型。 */
export type TaskIssueType = (typeof TASK_ISSUE_TYPES)[number];

/**
 * 类型徽标配色。
 *
 * `BUG` 用红色系（`07-ui-pages.md` §5.1 的硬要求），其余用中性 / 冷色：
 * 缺陷是唯一「表示出了问题」的类型，让它在列表里一眼可辨是刻意的。
 */
export const TASK_TYPE_BADGE_CLASSES: Record<TaskType, string> = {
  TASK: "border-border bg-muted text-muted-foreground",
  BUG: "border-destructive/20 bg-destructive/10 text-destructive",
  INCIDENT: "border-orange-600/20 bg-orange-500/10 text-orange-700 dark:text-orange-400",
  IMPROVEMENT: "border-sky-600/20 bg-sky-500/10 text-sky-700 dark:text-sky-400",
  TECHNICAL_DEBT: "border-violet-600/20 bg-violet-500/10 text-violet-700 dark:text-violet-400",
};

/** 判断任意字符串是不是合法的任务类型。 */
export function isTaskType(value: string | null | undefined): value is TaskType {
  return value !== null && value !== undefined && (TASK_TYPES as readonly string[]).includes(value);
}

/** 判断任意字符串是不是「缺陷类型」（`TASK` 之外的四类）。 */
export function isTaskIssueType(value: string | null | undefined): value is TaskIssueType {
  return (
    value !== null && value !== undefined && (TASK_ISSUE_TYPES as readonly string[]).includes(value)
  );
}

/**
 * 是否缺陷。
 *
 * 与后端 `TaskType.isIssue()` 同义（`this != TASK`）。
 * 用途有二：① 缺陷列表的候选类型；② 解释「为什么这条任务没有『确认修复』」。
 */
export function isIssueType(taskType: string): boolean {
  return taskType !== "TASK";
}

/**
 * 是否只有 Bug 才有的两个动作（`verify` / `reopen`）。
 *
 * 与后端 `TaskType.supportsVerification()` 同义（`this == BUG`）。
 * 界面用它做两件事：① 「确认修复」按钮的常驻说明；② 非 Bug 任务的
 * 「没有验证环节」提示。**不用它做按钮显隐**——显隐由 `allowedActions` 决定。
 */
export function supportsVerification(taskType: string): boolean {
  return taskType === "BUG";
}

// ------------------------------------------------------------ 优先级

/** 缺陷严重程度全集（5 个）。 */
export const TASK_SEVERITIES = ["BLOCKER", "CRITICAL", "MAJOR", "MINOR", "TRIVIAL"] as const;

export type TaskSeverity = (typeof TASK_SEVERITIES)[number];

export const TASK_SEVERITY_LABELS: Record<TaskSeverity, string> = {
  BLOCKER: "阻塞",
  CRITICAL: "严重",
  MAJOR: "主要",
  MINOR: "次要",
  TRIVIAL: "轻微",
};

/** 解决结论全集（6 个）。 */
export const TASK_RESOLUTIONS = [
  "FIXED",
  "WONT_FIX",
  "DUPLICATE",
  "CANNOT_REPRODUCE",
  "BY_DESIGN",
  "DONE",
] as const;

export type TaskResolution = (typeof TASK_RESOLUTIONS)[number];

export const TASK_RESOLUTION_LABELS: Record<TaskResolution, string> = {
  FIXED: "已修复",
  WONT_FIX: "不予修复",
  DUPLICATE: "重复缺陷",
  CANNOT_REPRODUCE: "无法复现",
  BY_DESIGN: "设计如此",
  DONE: "已完成",
};

/**
 * 优先级所在的字典类型编码（M04 的内置字典，M08 不新增）。
 *
 * **优先级是自由 code，不是前端枚举**：它的合法值由租户的 M04 字典决定，
 * 因此前端不能硬编码「低/中/高」——那会在租户改了字典后显示错误的中文。
 */
export const TASK_PRIORITY_DICTIONARY = "PRIORITY";

// ------------------------------------------------------------ 看板

/**
 * 看板的 4 列（**前端常量**，决策 D19 / D84）。
 *
 * ## 为什么列是前端常量而不是后端返回
 *
 * 「后端算列」意味着引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
 * 而 `00-scope` §18 没有它。**前端常量是 4 行代码；看板配置是一张表 +
 * 一套权限点 + 一个页面。**
 *
 * ## 为什么只有 4 列
 *
 * `CANCELLED` / `REOPENED` / `VERIFIED` **不显示为列**：看板只看「活的任务」。
 * 已取消 / 已验证的任务在**列表视图**里看（决策 D84）。
 *
 * ## 为什么不做拖拽
 *
 * 拖拽需要「拖到某列 = 调用对应的流转端点」，而 `TODO → DONE` 是**非法跳步**。
 * 拖拽会让用户**物理上能做出非法操作**，然后收到 409。正确做法是
 * 「点卡片 → 打开详情 → 用 `allowedActions` 驱动的按钮」（决策 D83）。
 */
export const TASK_BOARD_COLUMNS = ["TODO", "IN_PROGRESS", "REVIEW", "DONE"] as const;

/** 看板列的状态。 */
export type TaskBoardColumn = (typeof TASK_BOARD_COLUMNS)[number];

/** 看板一次取全的条数上限（后端 `pageSize` 上限 100，决策 D93）。 */
export const TASK_BOARD_PAGE_SIZE = 100;

// ------------------------------------------------------------ 变更分类

/** 变更分类全集（与后端 `TaskChangeType` 一致）。 */
export const TASK_CHANGE_TYPES = ["FIELD", "STATUS", "HIERARCHY", "LINK", "CUSTOM_FIELD"] as const;

/** 变更分类。 */
export type TaskChangeType = (typeof TASK_CHANGE_TYPES)[number];

/** 变更分类文案。 */
export const TASK_CHANGE_TYPE_LABELS: Record<string, string> = {
  FIELD: "字段变更",
  STATUS: "状态流转",
  HIERARCHY: "层级调整",
  LINK: "关联变更",
  CUSTOM_FIELD: "自定义字段",
};

/**
 * 字段名 → 中文名。
 *
 * **后端刻意返回字段名而不是中文名**：中文名由前端映射。后端返回中文会让
 * 「字段名 ↔ 展示名」的映射有两处实现，字段改名后必然分叉。
 */
export const TASK_CHANGE_FIELD_LABELS: Record<string, string> = {
  title: "标题",
  description: "描述",
  taskType: "类型",
  status: "状态",
  priority: "优先级",
  parentId: "父任务",
  assigneeEmployeeId: "负责人",
  reporterEmployeeId: "报告人",
  cycleId: "迭代",
  dueDate: "截止日期",
  estimatedHours: "预估工时",
  actualHours: "实际工时",
  severity: "严重程度",
  resolution: "解决结论",
  environment: "复现环境",
  reproductionSteps: "复现步骤",
  storyPoints: "故事点",
  labels: "标签",
  requirements: "关联需求",
  customFields: "自定义字段",
};

// ------------------------------------------------------------ 附件上传状态

/** 附件上传状态全集。 */
export const TASK_ATTACHMENT_STATUSES = ["PENDING", "READY", "FAILED"] as const;

/** 附件上传状态。 */
export type TaskAttachmentStatus = (typeof TASK_ATTACHMENT_STATUSES)[number];

/** 附件上传状态文案。 */
export const TASK_ATTACHMENT_STATUS_LABELS: Record<TaskAttachmentStatus, string> = {
  PENDING: "上传中",
  READY: "可用",
  FAILED: "上传失败",
};

/** 附件上传状态徽标配色。 */
export const TASK_ATTACHMENT_STATUS_BADGE_CLASSES: Record<TaskAttachmentStatus, string> = {
  PENDING: "border-sky-600/20 bg-sky-500/10 text-sky-700 dark:text-sky-400",
  READY: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
  FAILED: "border-destructive/20 bg-destructive/10 text-destructive",
};

/**
 * 附件状态允许的流转（与后端 `UploadStatus.requireTransitionTo` 一致）。
 *
 * **后端只允许三条边**：`PENDING → READY`、`PENDING → FAILED`、`FAILED → PENDING`。
 * 前端据此显示「标记为可用 / 标记为失败 / 重试」按钮——**不让用户点了才收到 409**。
 * 这与「流转按钮由 `allowedActions` 驱动」是同一判据：状态机只有一份实现（在后端），
 * 前端只做「把后端已表达的状态机翻译成按钮」。
 *
 * ⚠️ **当前没有 `PATCH .../attachments/{id}` 端点**（M08 只交付了登记 / 删除），
 * 因此本表只用于**显示状态**，不生成按钮。登记时的 `uploadStatus` 由前端传，
 * 后端接受任意值（见 {@link RegisterTaskAttachmentPayload}）。
 */
export const TASK_ATTACHMENT_STATUS_TRANSITIONS: Record<
  TaskAttachmentStatus,
  TaskAttachmentStatus[]
> = {
  PENDING: ["READY", "FAILED"],
  READY: [],
  FAILED: ["PENDING"],
};

// ------------------------------------------------------------ 流转动作

/**
 * 状态流转动作全集（7 个）。
 *
 * **与后端 `TaskStatusPolicy` 的 `Transition.action` 逐字对应**。前端**不判断状态**，
 * 只用它作为 `allowedActions` 的映射键——自己维护一份流转表会与后端漂移
 * （`01-module-design.md` §4.4.5）。
 */
export const TASK_ACTIONS = [
  "start",
  "submit-review",
  "complete",
  "request-changes",
  "cancel",
  "reopen",
  "verify",
] as const;

/** 状态流转动作。 */
export type TaskAction = (typeof TASK_ACTIONS)[number];

/** 判断任意字符串是不是已知的流转动作。 */
export function isTaskAction(value: string): value is TaskAction {
  return (TASK_ACTIONS as readonly string[]).includes(value);
}

// ------------------------------------------------------------ 降级

/**
 * Core 的降级记录（`Result.success(data, degradations)` 的第二个参数）。
 *
 * **定义已下沉到共享的 `@/lib/api-client`**——它是**响应信封**的一部分，
 * 不属于某个业务模块，各模块只应转发而不应各写一份（AGENTS.md：同一规则
 * 只能有一个可信实现）。这里保留转发以维持既有的导入路径 `../types` 不变。
 */
export type { Degradation } from "@/lib/api-client";

/** 依赖模块标识常量（与后端适配器的 `DEPENDENCY` 常量一致）。 */
export const DEGRADATION_DEPENDENCIES = {
  PROJECT: "project",
  ORGANIZATION: "organization",
  SYSTEM: "system",
  REQUIREMENT: "requirement",
} as const;

/**
 * 降级影响标识常量（**稳定契约**，`04-api-contract.md` §1.7）。
 *
 * 后端把这两个值定义为适配器里的 `private static final String`，
 * 前端**必须按字面量比较**——它们是对外契约，不是内部实现细节。
 *
 * ## ⚠️ 2026-10-31 补齐：原来只有 2 个，后端实际发 11 个
 *
 * 第 95–98 轮给适配器补「运行期读库失败」时新增了一批 `*_READ_FAILED` /
 * `*_UNRESOLVED` 标识，而前端这张表**没跟着改** —— 后果不是报错，而是
 * 把原始标识直接给用户看：「依赖「organization」发生了降级
 * （影响标识 EMPLOYEE_READ_FAILED），含义请咨询管理员。」
 *
 * **判据：这张表必须与后端 `grep 'IMPACT_[A-Z_]* = "'` 的结果一一对应**，
 * 少一个就等于「那一类降级用户看不懂」。
 */
export const DEGRADATION_IMPACTS = {
  /** 可见项目过多，本次列表已按「与我相关」收窄（M08 的任务池会出现）。 */
  VISIBLE_SCOPE_TRUNCATED: "VISIBLE_SCOPE_TRUNCATED",
  /** 依赖模块**整体**不可用（Bean 缺失，装配期）。读路径降级为「看得少」，写路径 fail-closed 拒绝。 */
  DEPENDENCY_UNAVAILABLE: "DEPENDENCY_UNAVAILABLE",
  /** 可见项目集合**读失败**（M06 存在但调用抛异常）—— 列表可能整批缺失，比「收窄」严重。 */
  VISIBLE_SCOPE_UNAVAILABLE: "VISIBLE_SCOPE_UNAVAILABLE",
  /** M02 读员工失败：负责人 / 报告人姓名退回标识。 */
  EMPLOYEE_READ_FAILED: "EMPLOYEE_READ_FAILED",
  /** M06 读项目失败：项目名退回标识。 */
  PROJECT_READ_FAILED: "PROJECT_READ_FAILED",
  /** M06 读项目成员失败：成员选择器可能不完整。 */
  PROJECT_MEMBER_READ_FAILED: "PROJECT_MEMBER_READ_FAILED",
  /** M06 读项目角色失败：可操作范围可能偏保守（`allowedActions` 仍由后端算出）。 */
  PROJECT_ROLE_READ_FAILED: "PROJECT_ROLE_READ_FAILED",
  /** M06 读标签失败：`labelId` 无法解析成名称。 */
  LINK_METADATA_UNRESOLVED: "LINK_METADATA_UNRESOLVED",
  /** M07 读需求失败：关联需求标题退回标识。 */
  REQUIREMENT_READ_FAILED: "REQUIREMENT_READ_FAILED",
  /** M04 读优先级标签失败：优先级显示原始编码（`P1`）。 */
  PRIORITY_LABEL_READ_FAILED: "PRIORITY_LABEL_READ_FAILED",
  /** M04 读自定义字段失败：自定义字段区域不渲染。 */
  CUSTOM_FIELD_READ_FAILED: "CUSTOM_FIELD_READ_FAILED",
} as const;

// ------------------------------------------------------------ 错误码

/**
 * 本模块的错误码常量（与后端 `TaskErrorCode` 一一对应）。
 *
 * 只列**前端需要按码分支处理**的那些：其余错误码交给
 * {@link TASK_ERROR_MESSAGES} 的文案映射即可。
 */
export const TASK_ERROR_CODES = {
  /** 任务不存在**或不可见**（刻意不区分，与 M06 的 D58 同构）。 */
  NOT_FOUND: "TASK_NOT_FOUND",
  /** 状态不允许该操作（409）。**错误响应里没有「未完成的子任务」明细**（该明细走独立读接口，见 `api.ts`）。 */
  STATUS_TRANSITION_INVALID: "TASK_STATUS_TRANSITION_INVALID",
  /** 非缺陷任务上尝试「确认修复」（409）。 */
  VERIFY_ONLY_FOR_BUG: "TASK_VERIFY_ONLY_FOR_BUG",
  /** 非缺陷任务上尝试「重新打开」（409）。 */
  REOPEN_ONLY_FOR_BUG: "TASK_REOPEN_ONLY_FOR_BUG",
  /** 四眼原则：确认修复者不能是负责人本人（409）。 */
  VERIFY_SAME_AS_ASSIGNEE: "TASK_VERIFY_SAME_AS_ASSIGNEE",
  /** 乐观锁冲突（409）。错误响应**带回最新版本号与状态**（`{ version, status }`），见 `conflictSnapshot`。 */
  VERSION_CONFLICT: "TASK_VERSION_CONFLICT",
  /** 写请求缺版本号（400）。 */
  VERSION_MISSING: "TASK_VERSION_MISSING",
  /** 项目已归档，不能写任务（409）。 */
  PROJECT_ARCHIVED: "TASK_PROJECT_ARCHIVED",
  /** 项目不存在或不可见（404）。 */
  PROJECT_NOT_FOUND: "TASK_PROJECT_NOT_FOUND",
  /** 类型变更不被允许（409，如 `BUG → TASK` 会让已 `VERIFIED` 的实例失去合法状态）。 */
  TYPE_CHANGE_NOT_ALLOWED: "TASK_TYPE_CHANGE_NOT_ALLOWED",
  /** 移动的父任务跨项目（409）。 */
  PARENT_CROSS_PROJECT: "TASK_PARENT_CROSS_PROJECT",
  /** 不能把任务挂到自己下面（400）。 */
  PARENT_SELF: "TASK_PARENT_SELF",
  /** 移动会形成环（409）。 */
  PARENT_CYCLE: "TASK_PARENT_CYCLE",
  /** 层级超过上限（400）。 */
  DEPTH_EXCEEDED: "TASK_DEPTH_EXCEEDED",
  /** 负责人不是项目成员（409）。 */
  ASSIGNEE_NOT_PROJECT_MEMBER: "TASK_ASSIGNEE_NOT_PROJECT_MEMBER",
  /** 迭代不属于本项目（409）。 */
  CYCLE_NOT_IN_PROJECT: "TASK_CYCLE_NOT_IN_PROJECT",
  /** 关联需求不存在或不可见（404）。 */
  REQUIREMENT_NOT_FOUND: "TASK_REQUIREMENT_NOT_FOUND",
  /** 关联需求与任务不同项目（409）。 */
  REQUIREMENT_PROJECT_MISMATCH: "TASK_REQUIREMENT_PROJECT_MISMATCH",
  /** 关联的需求处于只读状态（409）。 */
  REQUIREMENT_READ_ONLY: "TASK_REQUIREMENT_READ_ONLY",
  /** 标签不属于本项目（409）。 */
  LABEL_NOT_IN_PROJECT: "TASK_LABEL_NOT_IN_PROJECT",
  /** 评论不存在（404）。 */
  COMMENT_NOT_FOUND: "TASK_COMMENT_NOT_FOUND",
  /** 回复超过一级（400）。 */
  COMMENT_REPLY_DEPTH: "TASK_COMMENT_REPLY_DEPTH",
  /** 附件不存在（404）。 */
  ATTACHMENT_NOT_FOUND: "TASK_ATTACHMENT_NOT_FOUND",
  /** 附件超过大小上限（400）。 */
  ATTACHMENT_TOO_LARGE: "TASK_ATTACHMENT_TOO_LARGE",
  /** 附件上传状态不允许该操作（409）。 */
  ATTACHMENT_STATUS_INVALID: "TASK_ATTACHMENT_STATUS_INVALID",
  /** 工时记录不存在（404）。 */
  WORK_LOG_NOT_FOUND: "TASK_WORK_LOG_NOT_FOUND",
  /** 工时数值非法（400）。 */
  WORK_LOG_HOURS_INVALID: "TASK_WORK_LOG_HOURS_INVALID",
  /** 工时日期不能是未来（400）。 */
  WORK_LOG_DATE_IN_FUTURE: "TASK_WORK_LOG_DATE_IN_FUTURE",
  /** 自定义字段取值非法（400）。 */
  CUSTOM_FIELD_INVALID: "TASK_CUSTOM_FIELD_INVALID",
  /** 项目角色不足（403）。 */
  PERMISSION_DENIED: "TASK_PERMISSION_DENIED",
  /** 平台级：权限点不足。 */
  FORBIDDEN: "FORBIDDEN",
  /** 平台级：高危操作缺二次确认（428）。 */
  CONFIRMATION_REQUIRED: "CONFIRMATION_REQUIRED",
  /** 平台级：模块被停用。 */
  MODULE_DISABLED: "MODULE_DISABLED",
} as const;

/**
 * 错误码 → 用户可读文案。
 *
 * 只覆盖「后端 message 不够可操作」的那些：后端 message 已经是可读中文
 * （`TaskErrorCode` 的注释明确「domain 的错误码是给用户看的」），
 * 因此这里补的是**「然后我该做什么」**——例如 `DEPTH_EXCEEDED` 后端只说
 * 「任务层级超过上限」，用户需要知道「上限是 3 层、请换个父任务」。
 */
export const TASK_ERROR_MESSAGES: Record<string, string> = {
  [TASK_ERROR_CODES.NOT_FOUND]:
    "任务不存在或你没有访问权限。出于安全考虑，两种情况返回同一个提示——请确认链接是否正确，或联系管理员确认你的数据范围。",
  [TASK_ERROR_CODES.STATUS_TRANSITION_INVALID]:
    "该操作在当前状态下不可用——通常是别人先操作了。已为你刷新最新状态，请确认后重试。",
  [TASK_ERROR_CODES.VERIFY_ONLY_FOR_BUG]:
    "只有缺陷（Bug）任务有「确认修复」环节。当前任务不是缺陷，因此没有这一步。",
  [TASK_ERROR_CODES.REOPEN_ONLY_FOR_BUG]:
    "只有缺陷（Bug）任务可以「重新打开」。当前任务不是缺陷，如需继续推进请走正常流转。",
  [TASK_ERROR_CODES.VERIFY_SAME_AS_ASSIGNEE]:
    "确认修复需由修复者之外的人执行（四眼原则）。请让其他有「确认修复」权限的同事处理。",
  [TASK_ERROR_CODES.VERSION_CONFLICT]:
    "这条任务已被他人修改，你的操作尚未生效。请刷新后重试——当前接口不返回最新版本号，因此无法自动合并。",
  [TASK_ERROR_CODES.VERSION_MISSING]: "写请求必须携带版本号。这通常是前端缺陷，请刷新页面后重试。",
  [TASK_ERROR_CODES.PROJECT_ARCHIVED]:
    "项目已归档，任务只读。如需继续推进，请先让项目负责人恢复归档。",
  [TASK_ERROR_CODES.PROJECT_NOT_FOUND]:
    "项目不存在或你没有访问权限。请确认任务归属的项目，或联系管理员确认你的数据范围。",
  [TASK_ERROR_CODES.TYPE_CHANGE_NOT_ALLOWED]:
    "该任务当前的类型 / 状态组合不允许变更类型（例如把已验证的缺陷改成普通任务会留下一个非法状态）。",
  [TASK_ERROR_CODES.PARENT_CROSS_PROJECT]: "父任务必须与任务属于同一个项目，不支持跨项目移动。",
  [TASK_ERROR_CODES.PARENT_SELF]: "不能把任务挂到自己下面。",
  [TASK_ERROR_CODES.PARENT_CYCLE]:
    "不能把任务移到自己的子任务下面——那会形成环，子任务会变成自己的祖先。",
  [TASK_ERROR_CODES.DEPTH_EXCEEDED]: "任务层级超过上限（最多 3 层）。请换一个层级更浅的父任务。",
  [TASK_ERROR_CODES.ASSIGNEE_NOT_PROJECT_MEMBER]:
    "负责人必须是项目成员。请先把该员工加进项目，或换一位成员。",
  [TASK_ERROR_CODES.CYCLE_NOT_IN_PROJECT]: "迭代不属于这个项目。请重新选择迭代。",
  [TASK_ERROR_CODES.REQUIREMENT_NOT_FOUND]: "关联的需求不存在或你没有访问权限。",
  [TASK_ERROR_CODES.REQUIREMENT_PROJECT_MISMATCH]:
    "只能关联同一个项目下的需求（跨项目关联会让可见性判定变得无法解释）。",
  [TASK_ERROR_CODES.REQUIREMENT_READ_ONLY]: "该需求处于只读状态（已完成或已取消），不能再被关联。",
  [TASK_ERROR_CODES.LABEL_NOT_IN_PROJECT]: "标签不属于这个项目（标签是项目内私有的）。",
  [TASK_ERROR_CODES.COMMENT_NOT_FOUND]: "评论不存在（可能已被删除）。",
  [TASK_ERROR_CODES.COMMENT_REPLY_DEPTH]: "只支持一级回复：不能回复一条回复。",
  [TASK_ERROR_CODES.ATTACHMENT_NOT_FOUND]: "附件不存在（可能已被删除）。",
  [TASK_ERROR_CODES.ATTACHMENT_TOO_LARGE]: "附件超过大小上限。",
  [TASK_ERROR_CODES.ATTACHMENT_STATUS_INVALID]:
    "附件上传状态不允许该操作（只允许 上传中→可用/失败、失败→重试）。",
  [TASK_ERROR_CODES.WORK_LOG_NOT_FOUND]: "工时记录不存在（可能已被删除）。",
  [TASK_ERROR_CODES.WORK_LOG_HOURS_INVALID]: "工时数值非法（必须为正数，且不超过一天的上限）。",
  [TASK_ERROR_CODES.WORK_LOG_DATE_IN_FUTURE]: "工时日期不能是未来——尚未发生的时间不能被登记。",
  [TASK_ERROR_CODES.CUSTOM_FIELD_INVALID]: "自定义字段取值与它的类型不符，或引用的对象无效。",
  [TASK_ERROR_CODES.PERMISSION_DENIED]:
    "你在该项目里的角色不足（需要项目成员及以上）。请联系项目负责人添加你为成员。",
  [TASK_ERROR_CODES.CONFIRMATION_REQUIRED]:
    "该操作是破坏性操作，需要二次确认。请通过界面上的确认对话框提交。",
  [TASK_ERROR_CODES.MODULE_DISABLED]: "任务模块已被管理员停用。",
};

// ------------------------------------------------------------ 上限与分页

/** 任务列表默认每页条数（后端 `defaultValue = "20"`）。 */
export const TASK_PAGE_SIZE = 20;

/** 任务列表每页条数选项。上限 100（后端 `pageSize` 上限）。 */
export const TASK_PAGE_SIZE_OPTIONS = [20, 50, 100];

/** 评论 / 工时 / 变更记录默认每页条数（后端 `defaultValue = "20"`）。 */
export const TASK_SUB_PAGE_SIZE = 20;

/**
 * 各项上限的**前端兜底值**。
 *
 * 与 M06 / M07 同一处境：没有任何响应返回这些上限（`TaskDetailResponse` 没有
 * `limits` 字段）。因此只能硬编码，并在这里显式记录这是**降级**：
 *
 * | 项 | 配置键 | 默认值 |
 * |---|---|---|
 * | 树深上限 | `nexora.task.tree.max-depth` | 2（即 3 层：depth 0/1/2） |
 * | 关联需求数上限 | `nexora.task.requirement.max-count` | 20 |
 * | 标签数上限 | `nexora.task.label.max-count` | 20 |
 * | 附件数上限 | `nexora.task.attachment.max-count` | 50 |
 * | 附件大小上限 | `nexora.task.attachment.max-size-bytes` | 20 MiB |
 * | 单日工时上限 | `nexora.task.work-log.max-hours-per-day` | 24 |
 *
 * **硬编码的后果必须如实说明**：租户改了配置后，前端提示的数字会与后端不一致。
 * 因此这些值只用于**提前提示**，不作为拦截依据——真正的判定始终在后端。
 */
export const TASK_LIMITS = {
  /** 树深上限（`depth` 的最大值）。层级数 = 该值 + 1。 */
  TREE_MAX_DEPTH: 2,
  /** 单条任务可关联的需求数上限。 */
  REQUIREMENT_MAX_COUNT: 20,
  /** 单条任务可挂的标签数上限。 */
  LABEL_MAX_COUNT: 20,
  /** 单条任务的附件数上限。 */
  ATTACHMENT_MAX_COUNT: 50,
  /** 单个附件的大小上限（字节）。 */
  ATTACHMENT_MAX_SIZE_BYTES: 20 * 1024 * 1024,
  /** 单条工时记录的小时数上限。 */
  WORK_LOG_MAX_HOURS: 24,
  /** 评论正文长度上限（后端 `@Size(max = 4000)`）。 */
  COMMENT_MAX_LENGTH: 4000,
  /** 标题长度上限（后端 `@Size(max = 256)`）。 */
  TITLE_MAX_LENGTH: 256,
  /** 描述长度上限（后端 `@Size(max = 20000)`）。 */
  DESCRIPTION_MAX_LENGTH: 20000,
  /** 理由（取消 / 重开 / 打回）长度上限（后端 `@Size(max = 1000)`）。 */
  REASON_MAX_LENGTH: 1000,
} as const;

/** 树深上限对应的人类可读说明。 */
export const TASK_TREE_DEPTH_HINT = `任务树最多 ${TASK_LIMITS.TREE_MAX_DEPTH + 1} 层`;

/**
 * 附件区块的常驻说明。
 *
 * ⚠️ **2026-10-31（O-47）已解除「不提供下载」**：M19 提供了按**对象键**
 * 签发的 `GET /storage/download-url?key=...`，而 M08 的响应现在**返回 `storageKey`**
 * ⇒ 下载链路完整。原决策 D85（「不做一个假的下载按钮」）仍然成立：
 * 按钮只在 `downloadable === true` 且 `storageKey` 非空时出现。
 */
export const TASK_ATTACHMENT_UPLOAD_NOTE =
  "附件上传走对象存储（M19）：服务端预分配键 → 浏览器直传 → 服务端核实；只有核实通过的附件才能下载。";

/**
 * 评论分页的额外语义（契约与实现不一致的第 3 处）。
 *
 * `TaskCommentListResponse` 是 `{items, total}`，`total` 是**未删除评论总数**，
 * 且回复是**内联**在顶层评论里的。因此「共 N 条」与用户看到的条数可能不同
 * ——后端在分页之后才内联回复，同一条顶层评论的回复可能落在下一页。
 *
 * 前端不掩盖这一点：评论面板底部常驻这句话。
 */
export const TASK_COMMENT_PAGINATION_NOTE =
  "「共 N 条」指未删除的评论总条数（含回复）；回复内联在顶层评论里，分页按评论条数计算。";

// ------------------------------------------------------------ 响应 DTO

/**
 * 任务列表项（`TaskSummaryResponse`）。
 *
 * ⚠️ **不含** `projectName` / `assigneeName`（M08 的列表响应只给标识）——
 * 与 M07 的 `RequirementSummary` 不同。因此列表里的负责人只能显示
 * 「员工 #88」这类标识，除非另取 M06 / M02 的数据。**不为此逐行请求**：
 * 列表有几十行，逐行翻译会放大请求量，而「负责人」在列表里只是辅助信息。
 */
export interface TaskSummary {
  id: number;
  /** 任务编码（如 `TASK000123`），创建后不可修改。 */
  code: string;
  projectId: number;
  title: string;
  taskType: string;
  status: string;
  /** 优先级 code（M04 字典项），可为 `null`。 */
  priority: string | null;
  assigneeEmployeeId: number | null;
  /** `LocalDate`，格式 `YYYY-MM-DD`。 */
  dueDate: string | null;
  /** `BigDecimal` 序列化为字符串或数字，前端按可空数值处理。 */
  estimatedHours: number | null;
  /** 派生值（工时明细之和）；**前端不自己求和**（`07-ui-pages.md` §8 对齐点 8）。 */
  actualHours: number | null;
  /** 标签标识列表（列表响应只给 id，不给标签详情）。 */
  labelIds: number[];
  cycleId: number | null;
  updatedAt: string;
  severity?: string | null;
  resolution?: string | null;
  storyPoints?: number | null;
}

/** 项目任务聚合概览（`TaskProjectOverviewResponse`）。 */
export interface TaskProjectOverview {
  total: number;
  completed: number;
  completionRate: number;
  overdue: number;
  assignees: TaskAssigneeOverview[];
}

export interface TaskAssigneeOverview {
  employeeId: number | null;
  name: string;
  total: number;
  completed: number;
  overdue: number;
}

/**
 * 任务详情（`TaskDetailResponse`）。
 *
 * ## 与契约的两处关键差异
 *
 * | 项 | 说明 |
 * |---|---|
 * | **`labels` / `requirements` 已内联** | 详情响应**已经含**标签与关联需求，因此详情页的「标签」「关联需求」两个区块**不需要**再调独立接口。独立接口（`GET .../labels`、`GET .../requirements`）只在**编辑**时用来拿「全部候选」 |
 * | **`myRole` 是字符串，且治理者时为 `null`** | 治理者的 `myRole` 也是 `null`，因此**判断「能否作为 OWNER 操作」必须同时看 `myRole` 与 `governor`**（O-25 的正面解决）。但**动作按钮的显隐不看它们**——`allowedActions` 已经算进去了 |
 *
 * ## 三个布尔字段的用途（**都不是判定依据**）
 *
 * | 字段 | 用途 |
 * |---|---|
 * | `governor` | **只用于显示**治理者提示（`allowedActions` 已含治理者规则） |
 * | `projectWritable` | **只用于解释**「为什么按钮都没了」（归档时 `allowedActions` 为空） |
 * | `assigneeActive` | **只用于显示**「负责人已不在项目内」 |
 */
export interface TaskDetail {
  id: number;
  tenantId: number;
  projectId: number;
  code: string;
  title: string;
  description: string | null;
  taskType: string;
  status: string;
  priority: string | null;
  parentId: number | null;
  /** 物化路径（如 `/12/7/78/`）。前端只用它做面包屑的 id 序列，不做层级推断。 */
  path: string | null;
  /** 树深（根 = 0）。前端**不用它算缩进**（用递归层级，决策 D91）。 */
  depth: number;
  assigneeEmployeeId: number | null;
  reporterEmployeeId: number | null;
  cycleId: number | null;
  dueDate: string | null;
  estimatedHours: number | null;
  actualHours: number | null;
  completedAt: string | null;
  cancelledAt: string | null;
  cancelledReason: string | null;
  reopenedAt: string | null;
  reopenReason: string | null;
  verifiedAt: string | null;
  verifiedByEmployeeId: number | null;
  /** 乐观锁版本，更新 / 流转 / 移动 / 改类型 / 关联 / 工时 都必须带上。 */
  version: number;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
  /**
   * 当前状态下允许的动作名集合（**唯一的状态机来源**）。
   *
   * 后端 `TaskStatusPolicy` 的注释明确「前端直接用它渲染按钮、不判断状态」。
   * 项目归档时它为**空数组**（`projectWritable = false`）。
   */
  allowedActions: string[];
  /** 是否因数据范围为 `ALL` 而在本项目内等同 `OWNER`（决策 D78）。**只用于显示**。 */
  governor: boolean;
  /** 当前用户在本项目里的真实成员角色；治理者 / 非成员时为 `null`。 */
  myRole: string | null;
  /** 项目是否可写（未归档）。**只用于解释按钮为何消失**。 */
  projectWritable: boolean;
  /** 负责人是否仍在项目内（被移除后为 `false`）。 */
  assigneeActive: boolean;
  /** 已内联的标签（含 `deleted` 标记：标签被删除后仍保留，**不丢弃**）。 */
  labels: TaskLabel[];
  /** 已内联的关联需求。 */
  requirements: TaskRequirement[];
  /** 直接子任务数。 */
  childCount: number;
  commentCount: number;
  attachmentCount: number;
  severity?: string | null;
  resolution?: string | null;
  environment?: string | null;
  reproductionSteps?: string | null;
  storyPoints?: number | null;
}

/**
 * 状态流转的响应（`TaskTransitionResponse`）。
 *
 * ⚠️ **不是完整详情**（契约与实现不一致的第 2 处）：只有 `id` / `status` /
 * `version` / 四个时间戳 / `allowedActions`。因此动作成功后前端**合并**进
 * 缓存的详情（`status` / `version` / 时间戳 / `allowedActions`），
 * 而不是整体替换——否则会把 `title` / `description` / `labels` 等字段抹掉。
 *
 * 合并而不是重新请求详情，是 `07-ui-pages.md` §6.5 的要求：
 * 「动作成功后用响应里的新 `allowedActions` 覆盖 → 不需要重新请求」。
 */
export interface TaskTransitionResult {
  id: number;
  status: string;
  version: number;
  completedAt: string | null;
  cancelledAt: string | null;
  reopenedAt: string | null;
  verifiedAt: string | null;
  allowedActions: string[];
}

/** 移动任务的响应（`TaskMoveResponse`）。`affectedCount` 是**连带改动的后代数**。 */
export interface TaskMoveResult {
  taskId: number;
  parentId: number | null;
  path: string | null;
  depth: number;
  /** 被连带改动层级与路径的后代数量——界面据此如实反馈影响面。 */
  affectedCount: number;
}

/**
 * 关联 / 标签整体替换的响应（`TaskLinkReplaceResponse`）。
 *
 * `added` / `removed` 让界面能如实提示「已关联 1 条、已解除 1 条」
 * （`07-ui-pages.md` §8 对齐点 5），而不是只说一句「已保存」。
 */
export interface TaskLinkReplaceResult {
  taskId: number;
  version: number;
  ids: number[];
  added: number[];
  removed: number[];
}

/** 任务树节点（`TaskTreeNodeResponse`）。 */
export interface TaskTreeNode {
  id: number;
  code: string;
  title: string;
  taskType: string;
  status: string;
  /** 树深（根 = 0）。**前端不用它算缩进**（决策 D91）。 */
  depth: number;
  /** 子节点。**后端保证是数组而不是 `null`**，因此前端不必判空。 */
  children: TaskTreeNode[];
}

/**
 * 任务树响应（`TaskTreeResponse`）。
 *
 * `total` 是**已加载到的节点总数**（不是根节点数，也不受 `maxDepth` 影响）。
 */
export interface TaskTreeResult {
  items: TaskTreeNode[];
  total: number;
}

/** 迭代摘要（`TaskCycleResponse`，来自 M06 的 `cyclesOf`）。 */
export interface TaskCycle {
  id: number;
  name: string;
  status: string;
  startDate: string | null;
  endDate: string | null;
}

/**
 * 看板响应（`TaskBoardResponse`）。
 *
 * **扁平列表 + 迭代信息**：后端不做「列」，列由前端按 `status` 分组（决策 D52）。
 * `cycle` 来自 M06，M06 不可用时为 `null` 并带 `degradations`。
 */
export interface TaskBoardResult {
  items: TaskSummary[];
  total: number;
  pageNumber: number;
  pageSize: number;
  cycle: TaskCycle | null;
}

/** 评论（`TaskCommentResponse`，递归含一级回复）。 */
export interface TaskComment {
  id: number;
  content: string;
  parentCommentId: number | null;
  /** 作者员工标识；M02 不可用时为 `null`。 */
  authorEmployeeId: number | null;
  /** 作者用户标识（IAM 用户 id 的字符串形式）。 */
  authorId: string;
  createdAt: string;
  /** 软删除时间。**非空即表示已删除**（行仍在，列表里占位）。 */
  deletedAt: string | null;
  replies: TaskComment[];
}

/** 评论列表（`TaskCommentListResponse`，**不是分页结构**）。 */
export interface TaskCommentListResult {
  items: TaskComment[];
  total: number;
}

/**
 * 附件（`TaskAttachmentResponse`）。
 *
 * ⚠️ **2026-10-31（O-47）起响应含 `storageKey`**：三模块（M07/M08/M09）统一口径。
 * 下载 = 用它调 `storageApi.downloadUrlByKey(key, fileName)` 换一个短时效地址
 * （M19 的 `GET /storage/download-url?key=...`）。
 *
 * ⚠️ 早先不返回它，理由是「对象键属敏感值」；那条理由的**前提**是
 * 「服务端能代换临时地址」，而 M08 没有这个入口 ⇒ 附件**根本没有下载能力**。
 */
export interface TaskAttachment {
  id: number;
  fileName: string;
  fileSize: number;
  contentType: string | null;
  /** 对象存储键（`PENDING` 时可能为 `null`）。⚠️ 换下载地址要用它。 */
  storageKey: string | null;
  uploadStatus: string;
  /** 后端标记的「是否可下载」（只有 `READY` 为真）。 */
  downloadable: boolean;
  createdAt: string;
  createdBy: string;
}

/** 关联需求（`TaskRequirementResponse`）。 */
export interface TaskRequirement {
  id: number;
  code: string;
  title: string;
  status: string;
  requirementType: string;
  projectId: number | null;
}

/** 关联需求列表（`TaskRequirementListResponse`）。 */
export interface TaskRequirementListResult {
  items: TaskRequirement[];
  total: number;
}

/**
 * 标签（`TaskLabelResponse`）。
 *
 * `deleted` 为真表示**标签定义已被删除**（M06 删标签时不检查 M08 的引用，
 * 依赖方向禁止 M06 读 M08 的数据）。界面必须**显示「标签已删除」而不是丢弃**
 * （`07-ui-pages.md` §8 对齐点 9）。
 */
export interface TaskLabel {
  id: number;
  code: string;
  name: string;
  color: string | null;
  deleted: boolean;
}

/** 标签列表（`TaskLabelListResponse`）。 */
export interface TaskLabelListResult {
  items: TaskLabel[];
  total: number;
}

/** 工时记录（`TaskWorkLogResponse`）。 */
export interface TaskWorkLog {
  id: number;
  employeeId: number;
  /** `LocalDate`，格式 `YYYY-MM-DD`。 */
  workDate: string;
  hours: number;
  note: string | null;
  createdAt: string;
  version: number;
}

/** 工时列表（`TaskWorkLogListResponse`）。`totalHours` 由后端算，**前端不自己求和**。 */
export interface TaskWorkLogListResult {
  items: TaskWorkLog[];
  total: number;
  totalHours: number | null;
}

/** 变更记录（`TaskChangeLogResponse`）。 */
export interface TaskChangeLog {
  id: number;
  changeType: string;
  /** 字段名（仅 `FIELD` 类型有），可为 `null`。 */
  fieldName: string | null;
  /** 旧值，可为 `null`（新增字段时）。 */
  oldValue: string | null;
  /** 新值，可为 `null`（清空字段时）。 */
  newValue: string | null;
  operatorId: string;
  operatorEmployeeId: number | null;
  /** 以什么角色执行（`OWNER` / `MEMBER` / `VIEWER` / `GOVERNOR`），可为 `null`。 */
  asRole: string | null;
  changedAt: string;
}

/** 自定义字段的一个可选项（`TaskCustomFieldOptionResponse`）。 */
export interface TaskCustomFieldOption {
  code: string;
  label: string;
}

/**
 * 自定义字段（`TaskCustomFieldResponse`）。
 *
 * **键是 `fieldCode`（字符串标识）**，不是数字 id——与 M07 的
 * `RequirementCustomFieldValues`（键是字段标识的字符串形式）**不同**。
 * 写请求的 `values` 因此也用 `fieldCode` 作键（见
 * {@link ReplaceTaskCustomFieldValuesPayload}）。
 */
export interface TaskCustomField {
  fieldCode: string;
  name: string;
  fieldType: string;
  value: string | null;
  options: TaskCustomFieldOption[];
}

/** 自定义字段列表（`TaskCustomFieldListResponse`，读与写的响应形状相同）。 */
export interface TaskCustomFieldListResult {
  items: TaskCustomField[];
  total: number;
}

// ------------------------------------------------------------ 请求体

/** 任务池列表的查询参数。 */
export interface TaskListParams {
  projectId?: number;
  requirementId?: number;
  /** **单值**（后端 `statusesOf` 只接受一个值，多值会 400）。 */
  status?: string;
  /** **单值**（后端 `typesOf` 只接受一个值，多值会 400）。 */
  taskType?: string;
  assigneeEmployeeId?: number;
  reporterEmployeeId?: number;
  /** 标题关键字（大小写不敏感）。 */
  keyword?: string;
  /** `YYYY-MM-DD` 上界。 */
  dueBefore?: string;
  page: number;
  pageSize: number;
}

/** 项目内任务列表的查询参数（项目由路径决定）。 */
export interface ProjectTaskListParams {
  status?: string;
  taskType?: string;
  assigneeEmployeeId?: number;
  cycleId?: number;
  /** 标题关键字（大小写不敏感）。 */
  keyword?: string;
  page: number;
  pageSize: number;
}

/** 缺陷列表的查询参数（项目由路径决定，类型限四类之一）。 */
export interface ProjectIssueListParams {
  /** 四类缺陷之一；不传则返回全部四类。 */
  taskType?: string;
  status?: string;
  assigneeEmployeeId?: number;
  /** 标题关键字（大小写不敏感）。 */
  keyword?: string;
  page: number;
  pageSize: number;
}

/** 任务树的查询参数。 */
export interface TaskTreeParams {
  rootTaskId?: number;
  taskType?: string;
  maxDepth?: number;
}

/** 看板的查询参数。 */
export interface TaskBoardParams {
  cycleId?: number;
  assigneeEmployeeId?: number;
  page?: number;
  pageSize?: number;
}

/** 评论 / 工时的分页参数。 */
export interface TaskPageParams {
  page: number;
  pageSize: number;
}

/**
 * 变更记录的查询参数。
 *
 * ⚠️ **没有 `changeType`**：后端参数存在但**非空即 400**（契约与实现不一致的
 * 第 6 处），界面也不提供该筛选项。
 */
export type TaskChangeLogParams = TaskPageParams;

/** 创建任务的请求体。`projectId` 必填（任务必然属于一个项目）。 */
export interface CreateTaskPayload {
  projectId: number;
  title: string;
  description?: string;
  taskType?: string;
  priority?: string;
  parentId?: number | null;
  assigneeEmployeeId?: number | null;
  reporterEmployeeId?: number | null;
  cycleId?: number | null;
  /** `YYYY-MM-DD`。 */
  dueDate?: string;
  estimatedHours?: number;
  severity?: string;
  resolution?: string;
  environment?: string;
  reproductionSteps?: string;
  storyPoints?: number;
}

/**
 * 更新任务的请求体（`PATCH` 语义）。
 *
 * ⚠️ **后端把「非 `null` 即视为要改」**（`UpdateTaskRequest.toCommand` 用
 * `field != null` 判断 `presentFields`）——因此**没有 `clearXxx` 标志**，
 * 与 M07 的 `UpdateRequirementRequest` **不同**。后果：**清空一个可空字段
 * 无法通过本接口表达**（传 `null` 等于「不修改」）。
 *
 * 界面的处理：不提供「清空」按钮，只提供「改成别的值」；清空的替代做法是
 * 填一个语义上的空（例如截止日期改到更晚、优先级改回默认项）。
 * 这是一处**如实记录的功能缺口**，不是前端偷懒。
 */
export interface UpdateTaskPayload {
  title?: string;
  description?: string;
  priority?: string;
  /** `YYYY-MM-DD`。 */
  dueDate?: string;
  estimatedHours?: number;
  cycleId?: number;
  version: number;
  severity?: string;
  resolution?: string;
  environment?: string;
  reproductionSteps?: string;
  storyPoints?: number;
  clearDescription?: boolean;
  clearPriority?: boolean;
  clearDueDate?: boolean;
  clearEstimatedHours?: boolean;
  clearCycle?: boolean;
  clearSeverity?: boolean;
  clearResolution?: boolean;
  clearEnvironment?: boolean;
  clearReproductionSteps?: boolean;
  clearStoryPoints?: boolean;
}

/** 变更任务类型的请求体（**高危，`confirmed` 必填**）。 */
export interface ChangeTaskTypePayload {
  version: number;
  taskType: string;
  confirmed: boolean;
}

/** 分配负责人的请求体。`assigneeEmployeeId = null` 表示取消负责人。 */
export interface AssignTaskPayload {
  version: number;
  assigneeEmployeeId: number | null;
}

/** 移动任务的请求体（**高危，`confirmed` 必填**）。`parentId = null` 表示提升为顶层。 */
export interface MoveTaskPayload {
  version: number;
  parentId: number | null;
  confirmed: boolean;
}

/** 简单流转（`start` / `submit-review` / `complete` / `verify`）的请求体。 */
export interface TransitionPayload {
  version: number;
}

/** 取消任务的请求体（**高危，`confirmed` 必填，理由必填**）。 */
export interface CancelTaskPayload {
  reason: string;
  version: number;
  confirmed: boolean;
}

/** 重新打开的请求体（理由必填；`reopen` **不是**高危动作，不需要 `confirmed`）。 */
export interface ReopenTaskPayload {
  reason: string;
  version: number;
}

/** 打回的请求体（理由必填；`request-changes` **不是**高危动作，不需要 `confirmed`）。 */
export interface RequestChangesPayload {
  reason: string;
  version: number;
}

/** 添加评论的请求体。`parentCommentId` 只能指向顶层评论（**只支持一级回复**）。 */
export interface AddTaskCommentPayload {
  content: string;
  parentCommentId?: number | null;
}

/**
 * 登记附件元数据的请求体。
 *
 * ⚠️ **2026-10-09 更新**：`storageKey` 改为**由 M19 服务端预分配**
 * （不再是前端生成），登记时后端会调 `requireIssued` 复核。
 * `uploadStatus` **不再接受 `READY`**（是否可用由 M19 的核实结果驱动）。
 */
export interface RegisterTaskAttachmentPayload {
  fileName: string;
  fileSize: number;
  contentType?: string;
  storageKey: string;
  uploadStatus?: string;
}

/** 删除附件的请求体（**高危，`confirmed` 必填**）。 */
export interface DeleteTaskAttachmentPayload {
  confirmed: boolean;
}

/** 整体替换关联需求的请求体（**不是增量**：未出现的需求被解除关联）。 */
export interface ReplaceTaskRequirementsPayload {
  version: number;
  requirementIds: number[];
}

/** 整体替换标签的请求体（**不是增量**：未出现的标签被摘掉）。 */
export interface ReplaceTaskLabelsPayload {
  version: number;
  labelIds: number[];
}

/** 登记工时的请求体。 */
export interface AddTaskWorkLogPayload {
  employeeId: number;
  /** `YYYY-MM-DD`。 */
  workDate: string;
  hours: number;
  note?: string;
}

/** 修改工时的请求体（`version` 必填，乐观锁）。 */
export interface UpdateTaskWorkLogPayload {
  workDate: string;
  hours: number;
  note?: string;
  version: number;
}

/** 删除工时的请求体（**高危，`confirmed` 必填**）。 */
export interface DeleteTaskWorkLogPayload {
  confirmed: boolean;
}

/**
 * 整体替换自定义字段取值的请求体。
 *
 * **键是 `fieldCode`（字符串）**——与 M07 的 `RequirementWebSupport.fieldValues`
 * （键是字段标识的数字形式）**不同**。后端 `TaskWebSupport.fieldValues` 用
 * `Map<String,String>` 原样接收，因此键必须与 `TaskCustomFieldResponse.fieldCode` 一致。
 *
 * **整体替换而不是增量**：未出现的字段被清空。因此提交前必须把**所有字段**
 * （含未改动的）都带上。
 */
export interface ReplaceTaskCustomFieldValuesPayload {
  values: Record<string, string>;
  version: number;
}

// ------------------------------------------------------------ 筛选草稿

/**
 * 任务池 / 项目内列表的筛选草稿（**纯数据，不含 UI 状态**）。
 *
 * 状态与类型是**单值**（后端 `statusesOf` / `typesOf` 只接受一个值，
 * 传逗号分隔的多值会 400）。这与 M07 的「逗号分隔多值」**不同**——
 * 前端必须跟住各自的写法。
 */
export interface TaskFilterDraft {
  /** 标题关键字；空串表示不筛选。 */
  keyword: string;
  /** 单值；空串表示不筛选。 */
  status: string;
  /** 单值；空串表示不筛选。 */
  taskType: string;
  /** 负责人员工标识；`undefined` 表示不筛选。 */
  assigneeEmployeeId?: number;
  /** 迭代标识；`undefined` 表示不筛选（仅项目内列表有）。 */
  cycleId?: number;
  /** `YYYY-MM-DD` 上界。 */
  dueBefore: string;
  /** 项目标识；`undefined` 表示不筛选（仅任务池有）。 */
  projectId?: number;
  /** 「我负责的」快捷筛选（设置 `assigneeEmployeeId`）。 */
  mineAssignee: boolean;
  /** 「我提的」快捷筛选（设置 `reporterEmployeeId`）。 */
  mineReporter: boolean;
}

/** 空筛选草稿。 */
export function emptyTaskFilterDraft(): TaskFilterDraft {
  return {
    keyword: "",
    status: "",
    taskType: "",
    assigneeEmployeeId: undefined,
    cycleId: undefined,
    dueBefore: "",
    projectId: undefined,
    mineAssignee: false,
    mineReporter: false,
  };
}

/** 筛选草稿是否含任何条件（决定空态显示「清空筛选」还是「新建任务」）。 */
export function hasTaskFilters(draft: TaskFilterDraft): boolean {
  return (
    draft.keyword.trim() !== "" ||
    draft.status !== "" ||
    draft.taskType !== "" ||
    draft.assigneeEmployeeId !== undefined ||
    draft.cycleId !== undefined ||
    draft.dueBefore !== "" ||
    draft.projectId !== undefined ||
    draft.mineAssignee ||
    draft.mineReporter
  );
}
