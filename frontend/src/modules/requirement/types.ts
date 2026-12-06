/**
 * Nexora_Requirement 前端类型与显示元数据。
 *
 * **字段名严格以后端 DTO 为准**（`backend/modules/Nexora_Requirement/.../adapter/input/web/dto`），
 * 不以契约文档为准。本次逐个核对了 DTO 与请求体，发现 **8 处契约与实现不一致**，
 * 全部在下面注明——前端必须与**真实响应**对齐（与 M06/M05 的 `types.ts` 同一处理原则）：
 *
 * | # | 契约文档 | 后端实现 | 本文件取值 |
 * |---|---|---|---|
 * | 1 | 分页用 Core 的 `PageSlice`（`items`/`pageNumber`/`pageSize`） | M07 控制器用 `PageResult.of(...)` 转换，**响应是 `records`/`page`/`pageSize`/`total`** | {@link RequirementSummary} 走 `PageResult<T>`（与 `@/lib/api-client` 一致） |
 * | 2 | ~~详情响应含 `canReview`（§3.3 / 决策 D99）~~ | ✅ **已解决（2026-10-25）**：后端已补该字段（由 `RequirementReviewPolicy` 推导），契约 §3.3 同步 | 用 `RequirementDetail.canReview` **提前禁用**「批准 / 驳回」，见 {@link RequirementDetail} |
 * | 3 | `GET /requirements/{id}/change-logs` 支持 `changeType` 筛选 | 传了就 **400**（仓储无该维度） | 不放该筛选项，见 {@link RequirementChangeLogParams} |
 * | 4 | 模板列表支持 `enabled=false`（查已停用模板） | 传了就 **400**（仓储 `listAvailable` 恒定过滤 `enabled = TRUE`） | 不放该筛选项，见 {@link RequirementTemplateListParams} |
 * | 5 | 模板更新时 `projectId = null` 表示「改为租户级」 | **领域模型不接受 `projectId`**，传不同值就 **400**（归属不可变更） | 编辑表单里项目归属**只读**，见 {@link SaveTemplatePayload} |
 * | 6 | `complete` 失败时错误响应带 `data.notDoneChildren` | Core 的 `Result.failure` 把 `data` 硬编码为 `null`（缺口 O-16），**错误响应没有 `data`** | 改用独立读接口 `GET /requirements/{id}/unfinished-children`，见 {@link RequirementUnfinishedChild} |
 * | 7 | 评论分页单位是「顶层评论」，`total` 是顶层评论数（§6.1） | 按**全部未删除评论**分页，`total` 也是未删除评论总数；同一条顶层评论的回复**可能跨页** | 界面明确写出「同一分组可能跨页」，见 {@link RequirementCommentPage} |
 * | 8 | 附件有真实的「上传」流程 | **M19（对象存储）未交付**，`storageKey` 目前只能由前端生成，文件内容无处可传 | 附件面板显式声明「只能登记元数据」，见 {@link RegisterAttachmentPayload} |
 *
 * 显示元数据（状态 / 类型 / 变更分类文案、上限、降级项文案、错误码文案）也放在本文件：
 * 它们被组件与页面共用，放在组件文件里会引入非组件的导出而触发
 * `react-refresh/only-export-components` 警告。本文件的定位就是「模块内共享的类型与定义」。
 */

// ------------------------------------------------------------ 需求状态

/**
 * 需求状态全集（8 个）。
 *
 * 类型本身由它推导，避免「联合类型」与「下拉选项」两处各写一份而漂移。
 * 顺序与后端 `RequirementStatus` 枚举一致（`02-domain-model.md` §2.3）。
 */
export const REQUIREMENT_STATUSES = [
  "DRAFT",
  "SUBMITTED",
  "REVIEWING",
  "REJECTED",
  "APPROVED",
  "IN_PROGRESS",
  "DONE",
  "CANCELLED",
] as const;

/** 需求状态。 */
export type RequirementStatus = (typeof REQUIREMENT_STATUSES)[number];

/** 需求状态文案。 */
export const REQUIREMENT_STATUS_LABELS: Record<RequirementStatus, string> = {
  DRAFT: "草稿",
  SUBMITTED: "已提交",
  REVIEWING: "评审中",
  REJECTED: "已驳回",
  APPROVED: "已批准",
  IN_PROGRESS: "开发中",
  DONE: "已完成",
  CANCELLED: "已取消",
};

/**
 * 状态徽标的颜色语义（`07-ui-pages.md` §1.2 要求「状态徽标必须有颜色语义」）。
 *
 * **颜色映射只有一处实现**（{@link REQUIREMENT_STATUS_BADGE_CLASSES}），
 * 列表、详情、树视图三处都从它取——各写一份必然漂移。
 *
 * 用的是 Tailwind 内置色板而不是主题令牌：`src/index.css` 只定义了
 * `primary` / `secondary` / `destructive` / `muted` 等语义色，**没有 `success` / `warning` / `info`**。
 * 为一个模块的徽标新增全局主题令牌会影响其它模块的观感，超出本次改动范围；
 * 用内置色板并在组件里带 `dark:` 变体是代价最小的做法。
 */
export const REQUIREMENT_STATUS_BADGE_CLASSES: Record<RequirementStatus, string> = {
  DRAFT: "border-border bg-muted text-muted-foreground",
  SUBMITTED: "border-sky-600/20 bg-sky-500/10 text-sky-700 dark:text-sky-400",
  REVIEWING: "border-indigo-600/20 bg-indigo-500/10 text-indigo-700 dark:text-indigo-400",
  REJECTED: "border-destructive/20 bg-destructive/10 text-destructive",
  APPROVED: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
  IN_PROGRESS: "border-amber-600/20 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  DONE: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
  CANCELLED: "border-border bg-muted text-muted-foreground line-through",
};

/**
 * 状态的一句话解释（用于徽标的原生 `title`）。
 *
 * 存在的理由：8 个状态里有三个容易被混淆（`SUBMITTED` / `REVIEWING` / `APPROVED`），
 * 而「评审中」与「已提交」的差别正是「有没有人接单」——不解释的话用户会以为
 * 「已提交」是「还没人看」，进而重复提交。
 */
export const REQUIREMENT_STATUS_DESCRIPTIONS: Record<RequirementStatus, string> = {
  DRAFT: "草稿：可以自由修改，提交前必须关联项目",
  SUBMITTED: "已提交：等待评审人接单或直接批准 / 驳回",
  REVIEWING: "评审中：评审人已接单，正在评审",
  REJECTED: "已驳回：可修改后重新提交",
  APPROVED: "已批准：等待开始开发",
  IN_PROGRESS: "开发中：完成后可标记完成（子需求全部完成或取消才能完成）",
  DONE: "已完成：可重开（需二次确认）",
  CANCELLED: "已取消：终态，不可再流转",
};

/** 判断任意字符串是不是合法的需求状态（后端将来新增状态时按「不认识」处理）。 */
export function isRequirementStatus(value: string | null | undefined): value is RequirementStatus {
  return (
    value !== null &&
    value !== undefined &&
    (REQUIREMENT_STATUSES as readonly string[]).includes(value)
  );
}

/**
 * 是否终态。
 *
 * **只有 `CANCELLED` 是终态**——`DONE` 可以 `reopen`（`02-domain-model.md` §3.2）。
 * 与后端 `RequirementStatus.isTerminal()` 同义。
 */
export function isTerminalRequirementStatus(status: string): boolean {
  return status === "CANCELLED";
}

/**
 * 是否只读（`DONE` / `CANCELLED`）。
 *
 * 与后端 `RequirementStatus.readOnly()` 同义。它**不是**「不能流转」的意思
 * （`DONE` 能重开），而是「不能再改标题 / 描述 / 负责人 / 自定义字段」。
 */
export function isReadOnlyRequirementStatus(status: string): boolean {
  return status === "DONE" || status === "CANCELLED";
}

// ------------------------------------------------------------ 需求类型

/** 需求类型全集（3 个）。 */
export const REQUIREMENT_TYPES = ["EPIC", "STORY", "SUBTASK"] as const;

/** 需求类型。 */
export type RequirementType = (typeof REQUIREMENT_TYPES)[number];

/** 需求类型文案。 */
export const REQUIREMENT_TYPE_LABELS: Record<RequirementType, string> = {
  EPIC: "史诗",
  STORY: "需求",
  SUBTASK: "子需求",
};

/**
 * 类型 → 期望的树深（与后端 `RequirementType.expectedDepth()` 一致）。
 *
 * 库层有 `CHECK (depth BETWEEN 0 AND 2)`，因此这三层就是**树深上限**。
 * 界面用它做两件事：① 表单里选类型时提示「通常在最顶层」；
 * ② 「添加子需求」时给出可读提示（`07-ui-pages.md` §4.5）。
 */
export const REQUIREMENT_TYPE_DEPTH: Record<RequirementType, number> = {
  EPIC: 0,
  STORY: 1,
  SUBTASK: 2,
};

/** 类型徽标配色（中性色系，避免与状态徽标的颜色语义打架）。 */
export const REQUIREMENT_TYPE_BADGE_CLASSES: Record<RequirementType, string> = {
  EPIC: "border-violet-600/20 bg-violet-500/10 text-violet-700 dark:text-violet-400",
  STORY: "border-border bg-muted text-muted-foreground",
  SUBTASK: "border-border bg-transparent text-muted-foreground",
};

/** 判断任意字符串是不是合法的需求类型。 */
export function isRequirementType(value: string | null | undefined): value is RequirementType {
  return (
    value !== null &&
    value !== undefined &&
    (REQUIREMENT_TYPES as readonly string[]).includes(value)
  );
}

// ------------------------------------------------------------ 优先级

/**
 * 优先级所在的字典类型编码（M04 的内置字典，M07 不新增）。
 *
 * 与后端 `RequirementPriorityValidator.DICTIONARY_TYPE` 一致。
 * **优先级是自由 code，不是前端枚举**：它的合法值由租户的 M04 字典决定，
 * 因此前端不能硬编码「低/中/高」——那会在租户改了字典后显示错误的中文。
 */
export const REQUIREMENT_PRIORITY_DICTIONARY = "PRIORITY";

// ------------------------------------------------------------ 变更分类

/** 变更分类全集。 */
export const CHANGE_TYPES = ["FIELD", "STATUS", "HIERARCHY", "LINK"] as const;

/** 变更分类。 */
export type ChangeType = (typeof CHANGE_TYPES)[number];

/** 变更分类文案。 */
export const CHANGE_TYPE_LABELS: Record<ChangeType, string> = {
  FIELD: "字段变更",
  STATUS: "状态流转",
  HIERARCHY: "层级调整",
  LINK: "关联变更",
};

/**
 * 字段名 → 中文名。
 *
 * **后端刻意返回字段名而不是中文名**（契约 §9）：中文名由前端映射。
 * 后端返回中文会让「字段名 ↔ 展示名」的映射有两处实现，字段改名后必然分叉。
 */
export const CHANGE_FIELD_LABELS: Record<string, string> = {
  title: "标题",
  description: "正文",
  priority: "优先级",
  ownerEmployeeId: "负责人",
  dueDate: "截止日期",
  requirementType: "类型",
  status: "状态",
  parentId: "父需求",
  projectId: "项目",
  acceptanceCriteria: "验收标准",
  storyPoints: "故事点",
  customFields: "自定义字段",
};

// ------------------------------------------------------------ 附件状态

/** 附件上传状态全集。 */
export const ATTACHMENT_STATUSES = ["PENDING", "READY", "FAILED"] as const;

/** 附件上传状态。 */
export type AttachmentStatus = (typeof ATTACHMENT_STATUSES)[number];

/** 附件上传状态文案。 */
export const ATTACHMENT_STATUS_LABELS: Record<AttachmentStatus, string> = {
  PENDING: "上传中",
  READY: "可用",
  FAILED: "上传失败",
};

/**
 * 附件状态允许的流转（与后端 `AttachmentStatus.requireTransitionTo` 一致）。
 *
 * **后端只允许三条边**：`PENDING → READY`、`PENDING → FAILED`、`FAILED → PENDING`。
 * 前端据此显示「标记为可用 / 标记为失败 / 重试」按钮——**不让用户点了才收到 409**。
 * 这与「流转按钮由 `allowedActions` 驱动」是同一判据：状态机只有一份实现（在后端），
 * 前端只做「把后端已表达的状态机翻译成按钮」。
 */
export const ATTACHMENT_STATUS_TRANSITIONS: Record<AttachmentStatus, AttachmentStatus[]> = {
  // ⚠️ **没有 READY** —— 「是否可用」由 M19 的核实结果驱动，**客户端置不了**
  //    （后端会返回 400：那是「自证清白」的口子）。
  //    仍可报 FAILED（客户端知道得比服务端多，例如网络断了）与重试。
  PENDING: ["FAILED"],
  READY: [],
  FAILED: ["PENDING"],
};

/** 附件状态徽标配色。 */
export const ATTACHMENT_STATUS_BADGE_CLASSES: Record<AttachmentStatus, string> = {
  PENDING: "border-sky-600/20 bg-sky-500/10 text-sky-700 dark:text-sky-400",
  READY: "border-emerald-600/20 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400",
  FAILED: "border-destructive/20 bg-destructive/10 text-destructive",
};

// ------------------------------------------------------------ 流转动作

/**
 * 状态流转动作全集（9 个）。
 *
 * **与后端 `RequirementStatusPolicy.ALLOWED` 的 `action` 字段逐字对应**
 * （`07-ui-pages.md` §8 对齐点 4）。前端**不判断状态**，只用它作为
 * `allowedActions` 的映射键——自己维护一份流转表会与后端漂移。
 */
export const REQUIREMENT_ACTIONS = [
  "submit",
  "start-review",
  "approve",
  "reject",
  "resubmit",
  "start",
  "complete",
  "reopen",
  "cancel",
] as const;

/** 状态流转动作。 */
export type RequirementAction = (typeof REQUIREMENT_ACTIONS)[number];

/** 判断任意字符串是不是已知的流转动作。 */
export function isRequirementAction(value: string): value is RequirementAction {
  return (REQUIREMENT_ACTIONS as readonly string[]).includes(value);
}

// ------------------------------------------------------------ 降级

/**
 * Core 的降级记录（`Result.success(data, degradations)` 的第二个参数）。
 *
 * **定义已下沉到共享的 `@/lib/api-client`**——它是**响应信封**的一部分，
 * 不属于某个业务模块，各模块只应转发而不应各写一份（AGENTS.md：同一规则
 * 只能有一个可信实现）。这里保留转发以维持既有的导入路径 `../types` 不变。
 *
 * 历史：本模块曾因为「共享客户端只返回 `data`、会丢掉 `degradations`」而
 * 自建一条 `fetch` 路径，结果那条路径没带 `X-Tenant-Id`（O-24）。现在共享
 * 客户端提供 `api.getEnvelope`，该绕行已删除。
 */
export type { Degradation } from "@/lib/api-client";

/** 依赖模块标识常量（与后端适配器的 `DEPENDENCY` 常量一致）。 */
export const DEGRADATION_DEPENDENCIES = {
  PROJECT: "project",
  ORGANIZATION: "organization",
  SYSTEM: "system",
  /**
   * **本模块自己**（O-67）。
   *
   * 需求树节点数超限是 M07 自己的上限，不是外部依赖故障；
   * 用 `requirement` 而不是借用 `project`，否则前端会把「树太大」与
   * 「项目模块不可用」聚合成同一组提示。
   */
  REQUIREMENT: "requirement",
} as const;

/**
 * 降级影响标识常量（**稳定契约**，`04-api-contract.md` §1.7 / `07-ui-pages.md` §8 对齐点 7）。
 *
 * 后端把它们定义为适配器里的 `private static final String`，
 * 前端**必须按字面量比较**——它们是对外契约，不是内部实现细节。
 *
 * ⚠️ **这张表必须与后端源码一一对应**：
 * `grep 'IMPACT_[A-Z_]* = "' backend/modules/Nexora_Requirement/src/main/java`
 * 实测 **9 个**（2026-11-01 核对；第 9 个是 O-67 新增的 `TREE_TRUNCATED`）。
 *
 * ## 这张表此前只有 2 个（2026-10-31 修正）
 *
 * 其余 6 个（`VISIBLE_SCOPE_UNAVAILABLE` / `PROJECT_READ_FAILED` /
 * `PROJECT_ROLE_READ_FAILED` / `EMPLOYEE_READ_FAILED` /
 * `PRIORITY_LABEL_READ_FAILED` / `CUSTOM_FIELD_READ_FAILED`）**全部落到兜底分支**，
 * 表现为把内部标识直接显示给用户：
 *
 * > 依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员。
 *
 * 不报错、不崩溃，只是文案变成了一句没人看得懂的话 —— 而 `describeDegradations`
 * 当时**一条测试都没有**，所以一直没人发现。与 M08 第一百五十轮是同一个病。
 */
export const DEGRADATION_IMPACTS = {
  /** 可见项目过多，本次列表已按「与我相关」收窄（有「按项目筛选」按钮）。 */
  VISIBLE_SCOPE_TRUNCATED: "VISIBLE_SCOPE_TRUNCATED",
  /**
   * 需求树节点数超限，本次只返回顶层（O-67）。
   *
   * ⚠️ **不能与 `VISIBLE_SCOPE_TRUNCATED` 合并**：两者的下一步动作不同 ——
   * 前者是「用项目筛选器指定一个项目」，后者是「逐层展开」（需求树页面
   * 本身已经在一个项目内，「按项目筛选」没有指涉对象）。
   */
  TREE_TRUNCATED: "TREE_TRUNCATED",
  /** 依赖模块**没装配上**（Bean 缺失）；读路径降级为「看得少」，写路径是 503。 */
  DEPENDENCY_UNAVAILABLE: "DEPENDENCY_UNAVAILABLE",
  /** 依赖模块在，但**这一次**算可见范围时抛了（运行期）。列表可能不完整。 */
  VISIBLE_SCOPE_UNAVAILABLE: "VISIBLE_SCOPE_UNAVAILABLE",
  /** 项目名 / 项目信息读失败 → 退回「项目 #12」。 */
  PROJECT_READ_FAILED: "PROJECT_READ_FAILED",
  /** 项目角色读失败 → 可操作范围可能偏保守（后端仍按真实角色校验）。 */
  PROJECT_ROLE_READ_FAILED: "PROJECT_ROLE_READ_FAILED",
  /** 员工姓名读失败 → 退回「员工 #88」。 */
  EMPLOYEE_READ_FAILED: "EMPLOYEE_READ_FAILED",
  /** 优先级字典读失败 → 显示原始编码（不翻译成中文）。 */
  PRIORITY_LABEL_READ_FAILED: "PRIORITY_LABEL_READ_FAILED",
  /** 自定义字段读失败 → 该区域暂不渲染，字段值本身没丢。 */
  CUSTOM_FIELD_READ_FAILED: "CUSTOM_FIELD_READ_FAILED",
} as const;

// ------------------------------------------------------------ 错误码

/**
 * 本模块的错误码常量（与后端 `RequirementErrorCode` 一一对应）。
 *
 * 只列**前端需要按码分支处理**的那些：其余错误码交给
 * {@link REQUIREMENT_ERROR_MESSAGES} 的文案映射即可。
 */
export const REQUIREMENT_ERROR_CODES = {
  /** 需求不存在**或不可见**（刻意不区分，与 M06 的 D58 同构）。 */
  NOT_FOUND: "REQUIREMENT_NOT_FOUND",
  /** 项目不存在或不可见。 */
  PROJECT_NOT_FOUND: "REQUIREMENT_PROJECT_NOT_FOUND",
  /** 提交前必须关联项目（409）。 */
  PROJECT_REQUIRED: "REQUIREMENT_PROJECT_REQUIRED",
  /** 项目已归档，不能写需求（409）。 */
  PROJECT_ARCHIVED: "REQUIREMENT_PROJECT_ARCHIVED",
  /** 项目角色不足（403）。 */
  PROJECT_ROLE_INSUFFICIENT: "REQUIREMENT_PROJECT_ROLE_INSUFFICIENT",
  /** 状态不允许该操作（409）。 */
  STATUS_TRANSITION_INVALID: "REQUIREMENT_STATUS_TRANSITION_INVALID",
  /** 四眼原则：不能评审自己创建的需求（403）。 */
  SELF_REVIEW_FORBIDDEN: "REQUIREMENT_SELF_REVIEW_FORBIDDEN",
  /** 还有子需求未完成或未取消（409）。 */
  CHILDREN_NOT_DONE: "REQUIREMENT_CHILDREN_NOT_DONE",
  /** 不能把需求移到自己下面（409）。 */
  HIERARCHY_SELF_PARENT: "REQUIREMENT_HIERARCHY_SELF_PARENT",
  /** 移动会形成环（409）。 */
  HIERARCHY_CYCLE: "REQUIREMENT_HIERARCHY_CYCLE",
  /** 跨项目移动禁止（409）。 */
  HIERARCHY_CROSS_PROJECT: "REQUIREMENT_HIERARCHY_CROSS_PROJECT",
  /** 树深超过上限（409）。 */
  TREE_DEPTH_EXCEEDED: "REQUIREMENT_TREE_DEPTH_EXCEEDED",
  /** 子需求数已达上限（409）。 */
  CHILDREN_LIMIT_EXCEEDED: "REQUIREMENT_CHILDREN_LIMIT_EXCEEDED",
  /** 优先级不在 M04 字典中（400）。 */
  PRIORITY_INVALID: "REQUIREMENT_PRIORITY_INVALID",
  /** 乐观锁冲突（409）。 */
  CONCURRENT_MODIFICATION: "REQUIREMENT_CONCURRENT_MODIFICATION",
  /** 评论已软删除（409）。 */
  COMMENT_DELETED: "REQUIREMENT_COMMENT_DELETED",
  /** 评论不存在（404）。 */
  COMMENT_NOT_FOUND: "REQUIREMENT_COMMENT_NOT_FOUND",
  /** 附件不存在（404）。 */
  ATTACHMENT_NOT_FOUND: "REQUIREMENT_ATTACHMENT_NOT_FOUND",
  /** 附件数已达上限（409）。 */
  ATTACHMENT_LIMIT_EXCEEDED: "REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED",
  /** 附件超过大小上限（400）。 */
  ATTACHMENT_SIZE_EXCEEDED: "REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED",
  /** 附件上传状态不允许该操作（409）。 */
  ATTACHMENT_STATUS_INVALID: "REQUIREMENT_ATTACHMENT_STATUS_INVALID",
  /** 模板不存在或已停用（404）。 */
  TEMPLATE_NOT_FOUND: "REQUIREMENT_TEMPLATE_NOT_FOUND",
  /** 模板名已存在（409）。 */
  TEMPLATE_NAME_CONFLICT: "REQUIREMENT_TEMPLATE_NAME_CONFLICT",
  /** 模板的默认值已失效（409）。 */
  TEMPLATE_DEFAULT_INVALID: "REQUIREMENT_TEMPLATE_DEFAULT_INVALID",
  /** 自定义字段不存在（400）。 */
  CUSTOM_FIELD_UNKNOWN: "REQUIREMENT_CUSTOM_FIELD_UNKNOWN",
  /** 必填的自定义字段未提供取值（400）。 */
  CUSTOM_FIELD_REQUIRED: "REQUIREMENT_CUSTOM_FIELD_REQUIRED",
  /** 自定义字段取值与类型不符（400）。 */
  CUSTOM_FIELD_TYPE_INVALID: "REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID",
  /** 自定义字段引用的对象无效（400）。 */
  CUSTOM_FIELD_REFERENCE_INVALID: "REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID",
  /** 自定义字段取值疑似凭据，拒绝写入（400）。 */
  CUSTOM_FIELD_SENSITIVE: "REQUIREMENT_CUSTOM_FIELD_SENSITIVE",
  /** M06 不可用（503）。 */
  PROJECT_UNAVAILABLE: "REQUIREMENT_PROJECT_UNAVAILABLE",
  /** M02 不可用（503）。 */
  ORGANIZATION_UNAVAILABLE: "REQUIREMENT_ORGANIZATION_UNAVAILABLE",
  /** M04 字典不可用（503）。 */
  DICTIONARY_UNAVAILABLE: "REQUIREMENT_DICTIONARY_UNAVAILABLE",
  /** M04 自定义字段不可用（503）。 */
  CUSTOM_FIELD_UNAVAILABLE: "REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE",
  /** 平台级：权限点不足。 */
  FORBIDDEN: "FORBIDDEN",
  /** 平台级：高危操作缺二次确认。 */
  CONFIRMATION_REQUIRED: "CONFIRMATION_REQUIRED",
  /** 平台级：模块被停用。 */
  MODULE_DISABLED: "MODULE_DISABLED",
} as const;

/**
 * 错误码 → 用户可读文案。
 *
 * 只覆盖「后端 message 不够可操作」的那些：
 * 后端 message 已经是可读中文（`RequirementErrorCode` 的注释明确「domain 的错误码是给用户看的」），
 * 因此这里补的是**「然后我该做什么」**——例如 `TREE_DEPTH_EXCEEDED` 后端只说
 * 「需求树深超过上限」，用户需要知道「上限是 3 层、请换个父需求」。
 */
export const REQUIREMENT_ERROR_MESSAGES: Record<string, string> = {
  [REQUIREMENT_ERROR_CODES.NOT_FOUND]:
    "需求不存在或你没有访问权限。出于安全考虑，两种情况返回同一个提示——请确认链接是否正确，或联系管理员确认你的数据范围。",
  [REQUIREMENT_ERROR_CODES.PROJECT_NOT_FOUND]:
    "项目不存在或你没有访问权限。请确认需求归属的项目，或联系管理员确认你的数据范围。",
  [REQUIREMENT_ERROR_CODES.PROJECT_REQUIRED]:
    "提交前必须关联项目：没有项目的需求提交后除创建者外没人看得见，评审无法进行。请先补上项目。",
  [REQUIREMENT_ERROR_CODES.PROJECT_ARCHIVED]:
    "项目已归档，不能写需求。如需继续推进，请先让项目负责人恢复归档。",
  [REQUIREMENT_ERROR_CODES.PROJECT_ROLE_INSUFFICIENT]:
    "你在该项目里的角色不足（需要项目成员及以上）。请联系项目负责人添加你为成员。",
  [REQUIREMENT_ERROR_CODES.STATUS_TRANSITION_INVALID]:
    "该操作在当前状态下不可用——通常是别人先操作了。已为你刷新最新状态，请确认后重试。",
  [REQUIREMENT_ERROR_CODES.SELF_REVIEW_FORBIDDEN]:
    "不能评审自己创建的需求（四眼原则）。请让其他有评审权限的人处理。",
  [REQUIREMENT_ERROR_CODES.CHILDREN_NOT_DONE]:
    "还有子需求未完成或未取消，无法完成本需求。已列出未完成的子需求，请先处理它们，或改用「取消」并选择级联取消。",
  [REQUIREMENT_ERROR_CODES.HIERARCHY_SELF_PARENT]: "不能把需求移到自己下面。",
  [REQUIREMENT_ERROR_CODES.HIERARCHY_CYCLE]:
    "不能把需求移到自己的子需求下面——那会形成环，子需求会变成自己的祖先。",
  [REQUIREMENT_ERROR_CODES.HIERARCHY_CROSS_PROJECT]:
    "子需求必须与父需求属于同一个项目，不支持跨项目移动。",
  [REQUIREMENT_ERROR_CODES.TREE_DEPTH_EXCEEDED]:
    "需求树深超过上限（史诗 → 需求 → 子需求，最多 3 层）。请换一个层级更浅的父需求。",
  [REQUIREMENT_ERROR_CODES.CHILDREN_LIMIT_EXCEEDED]:
    "该父需求的子需求数已达上限。请拆到另一个父需求下，或先把部分子需求归档。",
  [REQUIREMENT_ERROR_CODES.PRIORITY_INVALID]:
    "优先级不在租户的 PRIORITY 字典中（字典项可能刚被删除）。请重新选择。",
  [REQUIREMENT_ERROR_CODES.CONCURRENT_MODIFICATION]:
    "这条需求已被他人修改，你的修改尚未保存。请选择「刷新最新数据」（放弃我的修改）或「以我的修改覆盖」。",
  [REQUIREMENT_ERROR_CODES.COMMENT_DELETED]: "这条评论已被删除。",
  [REQUIREMENT_ERROR_CODES.COMMENT_NOT_FOUND]: "评论不存在（可能已被删除）。",
  [REQUIREMENT_ERROR_CODES.ATTACHMENT_NOT_FOUND]: "附件不存在（可能已被删除）。",
  [REQUIREMENT_ERROR_CODES.ATTACHMENT_LIMIT_EXCEEDED]: "附件数已达上限。请先删除不再需要的附件。",
  [REQUIREMENT_ERROR_CODES.ATTACHMENT_SIZE_EXCEEDED]: "附件超过大小上限。",
  [REQUIREMENT_ERROR_CODES.ATTACHMENT_STATUS_INVALID]:
    "附件上传状态不允许该操作（只允许 上传中→可用/失败、失败→重试）。",
  [REQUIREMENT_ERROR_CODES.TEMPLATE_NOT_FOUND]: "模板不存在或已停用。",
  [REQUIREMENT_ERROR_CODES.TEMPLATE_NAME_CONFLICT]:
    "模板名已存在（同一作用域内唯一）。请换一个名字。",
  [REQUIREMENT_ERROR_CODES.TEMPLATE_DEFAULT_INVALID]:
    "模板的默认值已失效（某个自定义字段的默认取值不再合法）。请修改模板后重试。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_UNKNOWN]: "自定义字段不存在（定义可能已被删除）。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_REQUIRED]: "有必填的自定义字段未填写。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_TYPE_INVALID]: "自定义字段取值与它的类型不符。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_REFERENCE_INVALID]:
    "自定义字段引用的对象无效（员工或部门可能已停用）。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_SENSITIVE]:
    "自定义字段的取值疑似凭据（密码 / 令牌 / 密钥），已拒绝写入。请改为引用凭据管理系统。",
  [REQUIREMENT_ERROR_CODES.PROJECT_UNAVAILABLE]:
    "项目模块暂时不可用，无法完成该操作。需求列表与详情也依赖它，请稍后重试。",
  [REQUIREMENT_ERROR_CODES.ORGANIZATION_UNAVAILABLE]:
    "组织模块暂时不可用，无法完成该操作。负责人姓名为空是它的表现之一。",
  [REQUIREMENT_ERROR_CODES.DICTIONARY_UNAVAILABLE]:
    "字典服务暂时不可用，无法校验优先级。请稍后重试。",
  [REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_UNAVAILABLE]:
    "自定义字段服务暂时不可用。需求的其它字段不受影响。",
  [REQUIREMENT_ERROR_CODES.CONFIRMATION_REQUIRED]:
    "该操作是破坏性操作，需要二次确认。请通过界面上的确认对话框提交。",
  [REQUIREMENT_ERROR_CODES.MODULE_DISABLED]: "需求模块已被管理员停用。",
};

// ------------------------------------------------------------ 上限与分页

/** 需求列表默认每页条数（后端 `defaultValue = "20"`）。 */
export const REQUIREMENT_PAGE_SIZE = 20;

/** 需求列表每页条数选项。上限 100（后端 `pageSize` 上限）。 */
export const REQUIREMENT_PAGE_SIZE_OPTIONS = [20, 50, 100];

/** 评论 / 变更记录默认每页条数（后端 `defaultValue = "20"`）。 */
export const REQUIREMENT_SUB_PAGE_SIZE = 20;

/**
 * 各项上限的**前端兜底值**。
 *
 * 与 M06 的 `PROJECT_LIMITS` 同一处境：决策 D113 要求「从接口读而不是硬编码」，
 * 但**没有任何响应返回这些上限**（`RequirementDetailResponse` 没有 `limits` 字段）。
 * 因此只能硬编码，并在这里显式记录这是**降级**：
 *
 * | 项 | 配置键 | 默认值 |
 * |---|---|---|
 * | 树深上限 | `requirement.tree.max-depth` | 2（即 3 层：depth 0/1/2，与库层 CHECK 耦合） |
 * | 子需求数上限 | `requirement.children.max-count` | 100 |
 * | 附件数上限 | `requirement.attachment.max-count` | 50 |
 * | 附件大小上限 | `requirement.attachment.max-size-bytes` | 20 MiB |
 *
 * **硬编码的后果必须如实说明**：租户改了配置后，前端提示的数字会与后端不一致。
 * 因此这些值只用于**提前提示**，不作为拦截依据——真正的判定始终在后端，
 * 前端在超出时会把后端的错误码原样展示（不吞掉）。
 */
export const REQUIREMENT_LIMITS = {
  /** 树深上限（`depth` 的最大值）。层级数 = 该值 + 1。 */
  TREE_MAX_DEPTH: 2,
  /** 单个父需求下的子需求数上限。 */
  CHILDREN_MAX_COUNT: 100,
  /** 单条需求的附件数上限。 */
  ATTACHMENT_MAX_COUNT: 50,
  /** 单个附件的大小上限（字节）。 */
  ATTACHMENT_MAX_SIZE_BYTES: 20 * 1024 * 1024,
} as const;

/** 树深上限对应的人类可读说明（用于「新增子需求」的提示与树深超限的说明）。 */
export const REQUIREMENT_TREE_DEPTH_HINT = `需求树最多 ${REQUIREMENT_LIMITS.TREE_MAX_DEPTH + 1} 层（史诗 → 需求 → 子需求）`;

// ------------------------------------------------------------ 响应 DTO

/** 需求列表项（`RequirementSummaryResponse`）。 */
export interface RequirementSummary {
  id: number;
  /** 需求编码（如 `REQ000042`），创建后不可修改。 */
  code: string;
  title: string;
  status: string;
  requirementType: string;
  /** 优先级 code（M04 字典项），可为 `null`。 */
  priority: string | null;
  projectId: number | null;
  /** M06 不可用时为 `null`。 */
  projectName: string | null;
  ownerEmployeeId: number | null;
  /** M02 不可用时为 `null`（前端显示 `#88`）。 */
  ownerName: string | null;
  /** `LocalDate`，格式 `YYYY-MM-DD`。 */
  dueDate: string | null;
  /** 直接子需求数。 */
  childCount: number;
  commentCount: number;
  updatedAt: string;
}

/**
 * 需求详情（`RequirementDetailResponse`）。
 *
 * ✅ **含 `canReview`**（决策 D99，2026-10-25 落地）：四眼原则判定结果 ——
 * **创建者本人为 `false`**，即「我不能批准/驳回自己创建的需求」。
 *
 * ⚠️ **它是后端算好的，前端不得自行推断** —— 前端**拿不到**「当前用户的员工 id」
 * （M03 的 `/auth/me` 不返回员工标识；M02 有 `findEmployeeByUserId` 门面但**无 HTTP 端点**）。
 * ⇒ 与本模块的 `allowedActions` / `myRole` / `asGovernor` **同一原则**：
 * 「我能不能做这件事」由后端给出。
 *
 * 处理方式：
 * - `canReview = false` 时，「批准 / 驳回」**提前禁用**并给出 Tooltip 说明原因；
 * - 仍保留「收到 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` 时给明确解释」作为**纵深防御**
 *   （契约漂移或并发下的兜底）。
 */
export interface RequirementDetail {
  id: number;
  code: string;
  title: string;
  description: string | null;
  status: string;
  requirementType: string;
  priority: string | null;
  /** M04 给出的优先级中文标签；M04 不可用时为 `null`（前端退回显示原始 code）。 */
  priorityLabel: string | null;
  projectId: number | null;
  projectName: string | null;
  parentId: number | null;
  /**
   * 物化路径（如 `/12/7/78/`）。
   *
   * 前端**只用它做面包屑的 id 序列**，不做层级推断——层级由 `depth` 表达。
   */
  path: string | null;
  /** 树深（0 = 史诗层）。库层 `CHECK (depth BETWEEN 0 AND 2)`。 */
  depth: number;
  ownerEmployeeId: number | null;
  ownerName: string | null;
  dueDate: string | null;
  /** 创建者用户标识（IAM 用户 id 的字符串形式）。 */
  createdBy: string;
  createdByEmployeeId: number | null;
  createdByName: string | null;
  submittedAt: string | null;
  approvedAt: string | null;
  rejectReason: string | null;
  completedAt: string | null;
  cancelledAt: string | null;
  cancelledReason: string | null;
  /** 字段标识（字符串形式的 id）→ 取值。 */
  customFields: Record<string, string>;
  customFieldDefinitions: CustomFieldDefinition[];
  /**
   * 当前状态下允许的动作名集合（**唯一的状态机来源**）。
   *
   * 后端 `RequirementStatusPolicy` 的注释明确「前端直接用它渲染按钮、不判断状态」。
   * 它**永不依赖外部模块**，因此永不为空（可能是空数组——终态时没有动作）。
   */
  allowedActions: string[];
  /** 当前用户在该需求所属项目里的真实角色。 */
  myRole: string;
  /** 是否以「治理者」（数据范围不受限）身份操作。 */
  asGovernor: boolean;
  /**
   * 当前用户是否可以评审（`approve` / `reject`）——四眼原则判定结果，决策 D99。
   *
   * ⚠️ **前端不得自行判断**：它拿不到「当前用户的员工 id」。
   * 少了它，创建者会看到**可以点**的「批准」按钮，点了才收到 403 —— 那是「看起来像 Bug 的失败」。
   */
  canReview: boolean;
  /** 乐观锁版本，更新 / 流转 / 移动 / 取消都必须带上。 */
  version: number;
  createdAt: string;
  updatedAt: string;
  acceptanceCriteria?: string | null;
  storyPoints?: number | null;
}

/** 创建需求的响应（`RequirementCreatedResponse`，201）。 */
export interface RequirementCreated {
  id: number;
  code: string;
  title: string;
  status: string;
  requirementType: string;
  priority: string | null;
  projectId: number | null;
  parentId: number | null;
  path: string | null;
  depth: number;
  ownerEmployeeId: number | null;
  dueDate: string | null;
  allowedActions: string[];
  myRole: string;
  /** 乐观锁版本（流转时必须回传 `TransitionRequest.version`）。 */
  version: number;
  createdAt: string;
}

/** 需求树节点（`RequirementTreeNodeResponse`）。 */
export interface RequirementTreeNode {
  id: number;
  code: string;
  title: string;
  requirementType: string;
  status: string;
  priority: string | null;
  depth: number;
  childCount: number;
  /** 子节点。**后端保证是数组而不是 `null`**，因此前端不必判空。 */
  children: RequirementTreeNode[];
}

/** 需求树响应（`RequirementTreeResponse`）。 */
export interface RequirementTreeResult {
  items: RequirementTreeNode[];
  /** **已加载到的节点总数**（不是「根节点数」，也不受 `maxDepth` 影响）。 */
  total: number;
}

/** 评论（`RequirementCommentResponse`，递归含一级回复）。 */
export interface RequirementComment {
  id: number;
  content: string;
  parentCommentId: number | null;
  /** 作者用户标识（IAM 用户 id 的字符串形式）。 */
  authorId: string;
  /** M02 不可用时为 `null`。 */
  authorName: string | null;
  /** 是否已软删除。**已删除的评论仍在列表里**（占位，不显示正文）。 */
  deleted: boolean;
  createdAt: string;
  replies: RequirementComment[];
}

/**
 * 评论分页的额外语义（{@link REQUIREMENT_ERROR_MESSAGES} 之外的一条 UI 提示）。
 *
 * 契约 §6.1 要求「分页单位是顶层评论，`total` 是顶层评论数」，但后端实现是
 * **按全部未删除评论分页**，返回的 `total` 也是未删除评论总数（后端注释已如实记录）。
 * 后果：**同一条顶层评论的回复可能落在下一页**，而 `total` 也不是用户看到的条数。
 *
 * 前端不掩盖这一点：评论面板底部显示这句话，并把分页说明写成「按评论条数分页」。
 */
export const REQUIREMENT_COMMENT_PAGINATION_NOTE =
  "分页按评论条数（含回复）计算：同一条顶层评论的回复可能落在下一页，「共 N 条」指的是未删除的评论总条数。";

/** 附件（`RequirementAttachmentResponse`）。 */
export interface RequirementAttachment {
  id: number;
  fileName: string;
  fileSize: number;
  contentType: string | null;
  storageKey: string;
  uploadStatus: string;
  createdAt: string;
}

/** 变更记录（`RequirementChangeLogResponse`）。 */
export interface RequirementChangeLog {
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
  /** M02 不可用时为 `null`。 */
  operatorName: string | null;
  /** 以什么角色执行（`OWNER` / `MEMBER` / `VIEWER`），可为 `null`。 */
  asRole: string | null;
  changedAt: string;
}

/** 自定义字段定义（`CustomFieldDefinitionResponse`）。 */
export interface CustomFieldDefinition {
  id: number;
  code: string;
  name: string;
  /** 字段类型（`string` / `number` / `date` / `boolean` / ...）。 */
  type: string;
  required: boolean;
}

/** 需求自定义字段的读响应（`RequirementCustomFieldResponse`）。 */
export interface RequirementCustomFieldValues {
  definitions: CustomFieldDefinition[];
  /** 字段标识（字符串形式的 id）→ 取值。 */
  values: Record<string, string>;
}

/** 需求模板（`RequirementTemplateResponse`）。 */
export interface RequirementTemplate {
  id: number;
  name: string;
  description: string | null;
  /** `null` 表示**租户级**模板（所有项目可用）。 */
  projectId: number | null;
  defaultType: string | null;
  defaultPriority: string | null;
  defaultOwnerEmployeeId: number | null;
  /** 相对创建时间的截止天数偏移，可为 `null`。 */
  defaultDueOffsetDays: number | null;
  /** 字段标识（字符串形式的 id）→ 默认取值。 */
  defaultCustomFields: Record<string, string>;
  enabled: boolean;
  version: number;
}

/** 模板列表响应（`RequirementTemplateListResponse`，**不是分页**）。 */
export interface RequirementTemplateListResult {
  items: RequirementTemplate[];
  total: number;
}

/** 移动需求的响应（`RequirementMoveResponse`）。 */
export interface RequirementMoveResult {
  id: number;
  parentId: number | null;
  path: string | null;
  depth: number;
  /** 本次移动连带改动的后代节点数。 */
  affectedDescendants: number;
  version: number;
}

/** 取消需求的响应（`RequirementCancelResponse`）。 */
export interface RequirementCancelResult {
  id: number;
  status: string;
  cancelledAt: string;
  cancelledReason: string;
  /** 级联取消的子需求数（未勾选级联时为 0）。 */
  cascadedCount: number;
  version: number;
}

/**
 * 未完成的子需求（`RequirementUnfinishedChildResponse`）。
 *
 * 走**独立接口** `GET /requirements/{id}/unfinished-children` 而不是
 * 「从 `complete` 的失败响应里读 `data.notDoneChildren`」：
 * Core 的 `Result.failure` 把 `data` 硬编码为 `null`（缺口 O-16），
 * 错误响应**没有 `data`**。后端因此提供了一次独立的读，前端照它实现。
 */
export interface RequirementUnfinishedChild {
  id: number;
  code: string;
  title: string;
  status: string;
}

// ------------------------------------------------------------ 请求参数

/** 分页参数。 */
export interface PageParams {
  page: number;
  pageSize: number;
}

/**
 * 需求池列表参数（`GET /requirements`）。
 *
 * **不放 `changeType` / `labelCode` 之类后端不支持的参数**——
 * 「筛了但没筛干净」比「明确不支持」更难排查（后端注释的取舍）。
 */
export interface RequirementListParams extends PageParams {
  /** 多值，后端按逗号分隔解析。空数组表示不筛。 */
  statuses?: string[];
  types?: string[];
  priorities?: string[];
  ownerEmployeeId?: number;
  projectId?: number;
  keyword?: string;
  /** `LocalDate` 上界（`YYYY-MM-DD`）。 */
  dueBefore?: string;
  /** `LocalDate` 下界（`YYYY-MM-DD`）。 */
  dueAfter?: string;
  /** 只看「我提的 + 我负责的」。 */
  mine?: boolean;
}

/** 项目内需求列表参数（`GET /projects/{projectId}/requirements`）：项目由路径决定，**没有 `projectId`**。 */
export type ProjectRequirementListParams = Omit<RequirementListParams, "projectId">;

/** 需求树参数（`GET /projects/{projectId}/requirements/tree`）。 */
export interface RequirementTreeParams {
  /** 子树根标识；不传返回整个项目。 */
  rootId?: number;
  /** 最大展开深度；不传用后端配置值（`requirement.tree.max-depth`，默认 2）。 */
  maxDepth?: number;
}

/** 评论列表参数。 */
export type RequirementCommentParams = PageParams;

/**
 * 变更记录列表参数。
 *
 * **刻意没有 `changeType`**：后端传该参数直接 400（仓储接口没有该维度），
 * 因此界面也不提供该筛选项。分类分组在**前端**做（当页数据内分组，
 * 并在界面上写清「分组只针对本页」）。
 */
export type RequirementChangeLogParams = PageParams;

/**
 * 模板列表参数。
 *
 * **刻意没有 `enabled`**：后端传 `enabled=false` 直接 400
 * （仓储 `listAvailable` 恒定过滤 `enabled = TRUE`），因此界面不提供「包含已停用」开关。
 *
 * `projectId` 的语义需要说清：**不传只返回租户级模板**，传了返回
 * 「该项目级模板 + 租户级模板」。因此模板管理页的「作用域」筛选是
 * 「租户级」/「某个项目」二选一，而不是「全部 / 租户级 / 项目级」三选一——
 * 后端没有「列出所有项目级模板」的能力。
 */
export interface RequirementTemplateListParams {
  projectId?: number;
}

// ------------------------------------------------------------ 请求体

/**
 * 创建需求（`CreateRequirementRequest`）。
 *
 * `templateId` 与显式字段的关系：**显式字段优先，模板只补空缺**
 * （`01-module-design.md` §4.4.1，决策 D110）。前端用模板预填表单是**体验**，
 * 提交时同时带 `templateId` 是**契约**（绕过前端调用时模板仍然生效，
 * 且自定义字段的默认值必须经过后端校验）。
 */
export interface CreateRequirementPayload {
  /** 创建时可为空（`DRAFT` 允许无项目）。 */
  projectId?: number | null;
  title: string;
  description?: string | null;
  requirementType?: string | null;
  priority?: string | null;
  parentId?: number | null;
  ownerEmployeeId?: number | null;
  dueDate?: string | null;
  /** 字段标识（字符串形式的 id）→ 取值。 */
  customFields?: Record<string, string> | null;
  templateId?: number | null;
  acceptanceCriteria?: string | null;
  storyPoints?: number | null;
}

/**
 * 更新需求（`UpdateRequirementRequest`）。
 *
 * **「不传」与「传 `null`」的区别**（契约 §3.4）：前者表示不修改，后者表示设为空。
 * 请求体用显式的 `clearXxx` 标志表达后者，且**「同时传值与标志」后端返回 400**——
 * 矛盾输入在命令构造之前就被拒绝，因此前端**不能**两个都传。
 *
 * 本类型刻意让「值」与「clear 标志」并存而不是用联合类型：表单是「勾选清空」的
 * 交互，提交前由 `RequirementFormDialog` 组装，用联合类型会让组装代码到处做类型收窄。
 * 互斥性由 `buildUpdatePayload`（`lib/requirement-format.ts`）保证**只产出一种**。
 *
 * **不含 `projectId`**：非 `DRAFT` 不能换项目（决策 D101），且后端更新接口
 * 根本没有该字段——换项目会改变需求的可见性归属，是比改标题危险得多的操作。
 */
export interface UpdateRequirementPayload {
  title?: string;
  description?: string;
  clearDescription?: boolean;
  priority?: string;
  clearPriority?: boolean;
  ownerEmployeeId?: number;
  clearOwner?: boolean;
  dueDate?: string;
  clearDueDate?: boolean;
  requirementType?: string;
  /** 仅允许为未关联项目的 DRAFT 草稿绑定所属项目。 */
  projectId?: number;
  acceptanceCriteria?: string;
  clearAcceptanceCriteria?: boolean;
  storyPoints?: number;
  clearStoryPoints?: boolean;
  /** 乐观锁，必填。 */
  version: number;
}

/** 移动需求（`MoveRequirementRequest`）。 */
export interface MoveRequirementPayload {
  /** 新父需求标识；`null` + `parentProvided = true` 表示**提升为根**。 */
  newParentId: number | null;
  /**
   * 是否显式提供了「父需求」这个字段。
   *
   * **必填且为 `true`**：后端未提供时按 `false` 处理并返回 400，
   * 而不是「猜成提升为根」——猜错会把一棵子树挪到根下，
   * 而用户以为自己只是改了个名字（后端注释的原文）。
   */
  parentProvided: boolean;
  version: number;
  /** 高危操作，二次确认。 */
  confirmed: boolean;
}

/** 取消需求（`CancelRequirementRequest`）。 */
export interface CancelRequirementPayload {
  cancelReason: string;
  /** 是否级联取消未完成的子需求。 */
  cascadeCancel: boolean;
  version: number;
  confirmed: boolean;
}

/** 重开需求（`ReopenRequirementRequest`）。 */
export interface ReopenRequirementPayload {
  version: number;
  confirmed: boolean;
}

/** 批准需求（`ApproveRequirementRequest`）。 */
export interface ApproveRequirementPayload {
  version: number;
  confirmed: boolean;
  /** 是否以治理者身份批准（决定审计动作名 `approve-as-governor`）。 */
  asGovernor: boolean;
}

/** 驳回需求（`RejectRequirementRequest`）。 */
export interface RejectRequirementPayload {
  rejectReason: string;
  version: number;
}

/** 添加评论（`AddRequirementCommentRequest`）。 */
export interface AddCommentPayload {
  content: string;
  /** 回复的目标评论；`null` 表示顶层评论。**只支持一级回复**。 */
  parentCommentId: number | null;
}

/**
 * 登记附件元数据（`RegisterRequirementAttachmentRequest`）。
 *
 * ⚠️ **M19（对象存储）未交付**：`storageKey` 目前只能由前端生成
 * （形如 `requirement/{id}/{时间戳}-{文件名}`），**文件内容没有地方可传**。
 * 因此界面必须明确写出「当前只能登记元数据，文件本体尚未接入对象存储」，
 * 而不是假装上传成功了——那会让用户以为文件已经存好了。
 */
export interface RegisterAttachmentPayload {
  fileName: string;
  fileSize: number;
  contentType?: string | null;
  storageKey: string;
}

/** 更新附件上传状态（`UpdateRequirementAttachmentStatusRequest`）。 */
export interface UpdateAttachmentStatusPayload {
  uploadStatus: string;
}

/** 整体替换需求自定义字段取值（`ReplaceCustomFieldValuesRequest`）。 */
export interface ReplaceCustomFieldValuesPayload {
  /** 字段标识（字符串形式的 id）→ 取值。**不是增量**：未出现的字段被清空。 */
  values: Record<string, string>;
  version: number;
}

/**
 * 保存需求模板（`SaveRequirementTemplateRequest`）。
 *
 * `projectProvided` 的作用与 `MoveRequirementPayload.parentProvided` 同构：
 * 区分「显式选了租户级（`projectId = null` 且 `projectProvided = true`）」
 * 与「没说清楚」。**创建时**后端需要它来判定是「租户级模板」还是「漏填了项目」。
 *
 * **更新时 `projectId` 不可变更**：后端领域模型不接受该字段，传不同值返回 400
 * （归属变更会让所有用它的项目突然多出一个同名模板）。因此编辑表单里
 * 项目归属是**只读展示**，`projectProvided` 在更新时恒为 `false`。
 */
export interface SaveTemplatePayload {
  name: string;
  description?: string | null;
  /** 创建时用：`null` + `projectProvided = true` 表示租户级模板。 */
  projectId?: number | null;
  projectProvided?: boolean;
  defaultType?: string | null;
  defaultPriority?: string | null;
  defaultOwnerEmployeeId?: number | null;
  defaultDueOffsetDays?: number | null;
  /** 字段标识（字符串形式的 id）→ 默认取值。 */
  defaultCustomFields?: Record<string, string> | null;
  enabled?: boolean;
  /** 更新时必填（乐观锁）；创建时不传。 */
  version?: number;
}

// ------------------------------------------------------------ 筛选草稿

/**
 * 需求列表筛选条件的**界面草稿**。
 *
 * 与 M06 的 `ProjectFilterDraft` 同构：它是「表单里的值」，
 * 而 URL 里的值（`useSearchParams`）由页面持有（决策 D105 的实现指引：
 * M06 的 URL 状态在**页面**里，筛选组件是**纯展示组件**——M07 对齐同一做法）。
 *
 * 多值筛选用 `string[]`：后端按逗号分隔解析，空数组表示不筛。
 */
export interface RequirementFilterDraft {
  statuses: string[];
  types: string[];
  /** 优先级 code 列表（来自 M04 字典）。 */
  priorities: string[];
  /** 负责人员工标识；`undefined` 表示不筛。 */
  ownerEmployeeId?: number;
  /** 项目标识；`undefined` 表示不筛。需求池有该筛选，项目内列表没有。 */
  projectId?: number;
  dueAfter: string;
  dueBefore: string;
  keyword: string;
  /** 只看「我提的 + 我负责的」。 */
  mine: boolean;
}
