/**
 * Nexora_Project 前端类型与显示元数据。
 *
 * **字段名严格以后端 DTO 为准**（`backend/modules/Nexora_Project/.../adapter/input/web/dto`），
 * 不以契约文档为准——本次已核对出四处契约与实现的差异，逐个在下面注明，
 * 因为前端必须与**真实响应**对齐（与 M05 的 `types.ts` 同一处理原则）：
 *
 * | 契约文档 | 后端实现 | 本文件取值 |
 * |---|---|---|
 * | `GET /projects/{id}` 响应含 `governor`（§8 对齐点 3） | **已补齐**（缺陷 O-25 的修复）：`myRole` 仍是「真实成员角色」（治理者非成员时为 `null`），治理者由独立的 `governor` 字段表达 | 含 `governor`，见 {@link ProjectDetail}；**列表项也带它**（2026-10-21 核实：后端 `ProjectListItemResponse` 有该字段、`ProjectQueryService` 在循环外取一次），见 {@link ProjectListItem} |
 * | `GET /projects/{id}` 响应含 `limits`（决策 D113 依赖它，Q10） | **没有该字段** | 上限值只能硬编码，见 {@link PROJECT_LIMITS} |
 * | `GET /projects` 接受 `leadEmployeeId` | 接受参数但**显式抛 400**（查询模型未暴露该维度） | 前端不放该筛选项，见 {@link ProjectListParams} |
 * | `GET /projects` 接受 `labelCode`（§2.2） | **不接受该参数**（标签项目内私有，决策 D59） | 前端不放该筛选项 |
 * | 读响应带 `degradations[]`（§1.6） | **4 个读端点带它**（`GET /projects`、`/projects/my`、`/projects/{id}`、`/projects/{id}/members`），位置是 **`Result` 信封的顶层**，不在 `data` 里。后端实发 **2 个** `impact`（见 {@link DEGRADATION_IMPACTS}） | 由 `api.getEnvelope` 读取，见 `api.ts` 文件头；**不再由「名称为 `null`」反推降级** |
 * | `ProjectCustomFieldResponse` 应含选项 | **不含 `options`**（只有 `fieldId/code/label/fieldType/value/required/enabled/sortOrder`） | 单选 / 多选只能退化为文本输入 |
 *
 * 显示元数据（状态 / 角色 / 布局文案、编码与颜色正则、上限、降级项文案）也放在本文件：
 * 它们被组件与页面共用，放在组件文件里会引入非组件的导出而触发
 * `react-refresh/only-export-components` 警告。本文件的定位就是「模块内共享的类型与定义」。
 */

// ------------------------------------------------------------ 项目状态

/** 项目状态全集。类型本身由它推导，避免「联合类型」与「下拉选项」两处各写一份而漂移。 */
export const PROJECT_STATUSES = ["ACTIVE", "ARCHIVED"] as const;

/** 项目状态。 */
export type ProjectStatus = (typeof PROJECT_STATUSES)[number];

/**
 * 项目状态文案。
 *
 * 刻意只用中性色（`07-ui-pages.md` §4.1.4）：归档是**状态**不是**错误**。
 * 把归档项目标成红色会让列表的扫描效率下降——用户要看的是「有哪些项目」。
 */
export const PROJECT_STATUS_LABELS: Record<ProjectStatus, string> = {
  ACTIVE: "活跃",
  ARCHIVED: "已归档",
};

export type ProjectStatusFilter = "ALL" | ProjectStatus;

export const PROJECT_STATUS_FILTERS: readonly ProjectStatusFilter[] = ["ALL", ...PROJECT_STATUSES];

export const PROJECT_STATUS_FILTER_LABELS: Record<ProjectStatusFilter, string> = {
  ALL: "全部",
  ACTIVE: "活跃",
  ARCHIVED: "已归档",
};

/** 项目研发模式全集。 */
export const PROJECT_TYPES = ["SCRUM", "KANBAN", "WATERFALL"] as const;
export type ProjectType = (typeof PROJECT_TYPES)[number];
export const PROJECT_TYPE_LABELS: Record<ProjectType, string> = {
  SCRUM: "Scrum 敏捷",
  KANBAN: "Kanban 看板",
  WATERFALL: "瀑布模型",
};

/** 项目健康度状态全集。 */
export const PROJECT_HEALTH_STATUSES = ["ON_TRACK", "AT_RISK", "OFF_TRACK"] as const;
export type ProjectHealthStatus = (typeof PROJECT_HEALTH_STATUSES)[number];
export const PROJECT_HEALTH_STATUS_LABELS: Record<ProjectHealthStatus, string> = {
  ON_TRACK: "正常推进",
  AT_RISK: "存在风险",
  OFF_TRACK: "严重偏离",
};

// ------------------------------------------------------------ 项目角色

/** 项目角色全集。 */
export const PROJECT_ROLES = ["OWNER", "MEMBER", "VIEWER"] as const;

/** 项目角色。 */
export type ProjectRole = (typeof PROJECT_ROLES)[number];

/** 项目角色文案。 */
export const PROJECT_ROLE_LABELS: Record<ProjectRole, string> = {
  OWNER: "负责人",
  MEMBER: "成员",
  VIEWER: "观察者",
};

/**
 * 判断任意字符串是不是合法的项目角色。
 *
 * 后端 `ProjectQueryFacade.projectRoleOf` 刻意返回 `String` 而不是枚举
 * （决策 D61：M06 将来加角色值不应让 M08 编译失败）。前端同样按「可能不认识的值」
 * 处理：认识就按角色渲染，不认识就当没有角色，**不抛错也不假设**。
 *
 * @param value 待判定的值
 */
export function isProjectRole(value: string | null | undefined): value is ProjectRole {
  return value === "OWNER" || value === "MEMBER" || value === "VIEWER";
}

// ------------------------------------------------------------ 成员状态

/** 成员状态筛选值全集（`ALL` 只在筛选里出现，不是成员的真实状态）。 */
export const MEMBER_STATUS_FILTERS = ["ALL", "ACTIVE", "INACTIVE"] as const;

/** 成员状态筛选值。 */
export type MemberStatusFilter = (typeof MEMBER_STATUS_FILTERS)[number];

/** 成员状态筛选文案。 */
export const MEMBER_STATUS_FILTER_LABELS: Record<MemberStatusFilter, string> = {
  ALL: "全部",
  ACTIVE: "在职",
  INACTIVE: "已离职",
};

/** 成员真实状态。 */
export type MemberStatus = "ACTIVE" | "INACTIVE";

/** 成员真实状态文案。 */
export const MEMBER_STATUS_LABELS: Record<MemberStatus, string> = {
  ACTIVE: "在职",
  INACTIVE: "已离职",
};

/** 成员离开原因。 */
export type MemberLeftReason = "REMOVED" | "RESIGNED";

/** 成员离开原因文案。 */
export const MEMBER_LEFT_REASON_LABELS: Record<MemberLeftReason, string> = {
  REMOVED: "被移出项目",
  RESIGNED: "员工离职",
};

// ------------------------------------------------------------ 迭代状态

/** 迭代状态全集。 */
export const CYCLE_STATUSES = ["PLANNED", "ACTIVE", "COMPLETED"] as const;

/** 迭代状态。 */
export type CycleStatus = (typeof CYCLE_STATUSES)[number];

/** 迭代状态文案。 */
export const CYCLE_STATUS_LABELS: Record<CycleStatus, string> = {
  PLANNED: "计划中",
  ACTIVE: "进行中",
  COMPLETED: "已关闭",
};

// ------------------------------------------------------------ 里程碑状态

/** 里程碑状态全集。 */
export const MILESTONE_STATUSES = ["OPEN", "COMPLETED"] as const;

/** 里程碑状态。 */
export type MilestoneStatus = (typeof MILESTONE_STATUSES)[number];

/** 里程碑状态文案。 */
export const MILESTONE_STATUS_LABELS: Record<MilestoneStatus, string> = {
  OPEN: "进行中",
  COMPLETED: "已完成",
};

// ------------------------------------------------------------ 视图布局

/** 视图布局全集（与后端 `SaveProjectViewRequest.layout` 的正则一致）。 */
export const VIEW_LAYOUTS = ["LIST", "BOARD", "CALENDAR", "TIMELINE", "TABLE"] as const;

/** 视图布局。 */
export type ViewLayout = (typeof VIEW_LAYOUTS)[number];

/** 视图布局文案。 */
export const VIEW_LAYOUT_LABELS: Record<ViewLayout, string> = {
  LIST: "列表",
  BOARD: "看板",
  CALENDAR: "日历",
  TIMELINE: "时间线",
  TABLE: "表格",
};

// ------------------------------------------------------------ 校验规则

/**
 * 项目编码正则。
 *
 * 与后端 `CreateProjectRequest.code` 的 `@Pattern` **逐字一致**（`^[A-Za-z][A-Za-z0-9]{1,9}$`，
 * 长度 2–10）。注意契约 §2.2 写的是 `^[A-Z][A-Z0-9]{1,9}$`（仅大写），
 * 而后端接受小写并在服务端 `toUpperCase` 归一——**以实现的字符类为准**，
 * 否则用户输入小写会被前端拦下、而后端本来接受。
 */
export const PROJECT_CODE_PATTERN = /^[A-Za-z][A-Za-z0-9]{1,9}$/;

/** 项目编码的提示文案（与 {@link PROJECT_CODE_PATTERN} 同一事实来源）。 */
export const PROJECT_CODE_HINT = "以字母开头，由字母与数字组成，长度 2–10（服务端会转为大写）";

/** 标签编码正则（创建后不可改）。 */
export const LABEL_CODE_PATTERN = /^[a-z][a-z0-9_-]{1,63}$/;

/** 标签颜色正则（`#RRGGBB`）。 */
export const LABEL_COLOR_PATTERN = /^#[0-9A-Fa-f]{6}$/;

/** 文档链接允许的协议。后端领域值对象与库层约束双重保证，前端只做提前提示。 */
export const DOC_LINK_URL_PATTERN = /^https?:\/\/.+/i;

/** 标签颜色预设（8 色）。界面同时允许自定义 hex，格式必然合法（决策 D114 的对应做法）。 */
export const LABEL_COLOR_PRESETS = [
  "#DC2626",
  "#EA580C",
  "#CA8A04",
  "#16A34A",
  "#0891B2",
  "#2563EB",
  "#7C3AED",
  "#DB2777",
];

// ------------------------------------------------------------ 上限与分页

/** 项目列表默认每页条数（后端 `defaultPageSize`）。 */
export const PROJECT_PAGE_SIZE = 20;

/** 项目列表每页条数选项。上限 100（`01-module-design.md` §9）。 */
export const PROJECT_PAGE_SIZE_OPTIONS = [20, 50, 100];

/** 成员列表默认每页条数（后端上限 200）。 */
export const MEMBER_PAGE_SIZE = 20;

/**
 * 各项上限的**前端兜底值**。
 *
 * 决策 D113 要求「从接口读而不是硬编码」，但**契约 §2.3 的响应里没有 `limits`
 * 字段**（`10-open-questions.md` Q10 已确认，且后端 `ProjectDetailResponse`
 * 确实没有该字段）。因此只能硬编码，并在这里显式记录这是**降级**：
 * 后端调整配置后，界面的「12 / 上限 500」提示会失真。
 *
 * 一旦后端补上 `limits`，只需改本对象与读取处，界面文案不用动。
 */
export const PROJECT_LIMITS = {
  MEMBER_MAX_COUNT: 500,
  VIEW_MAX_COUNT: 100,
  DOC_LINK_MAX_COUNT: 50,
} as const;

// ------------------------------------------------------------ 降级项

/**
 * 降级来源（`degradations[].dependency`）。
 *
 * 本模块**只有 `organization` 一个来源**：M06 的跨模块依赖只有 M02（企业 / 员工 / 部门名）
 * 与 M04（自定义字段），而 M04 的降级不经过 `degradations`（它在写路径上直接 503，
 * 见 `PROJECT_ERROR_CODES.DEPENDENCY_UNAVAILABLE`）。
 */
export const DEGRADATION_DEPENDENCIES = {
  ORGANIZATION: "organization",
} as const;

/**
 * 降级影响标识（`degradations[].impact`）。
 *
 * ⚠️ **这张表必须与后端源码一一对应**：
 * `grep 'IMPACT_[A-Z_]* = "' backend/modules/Nexora_Project/src/main/java`
 * 实测只有 **2 个**（`OrganizationFacadeAdapter` 里）：
 *
 * | 常量 | 取值 | 何时产生 |
 * |---|---|---|
 * | `IMPACT_NAME_UNAVAILABLE` | `ORGANIZATION_NAME_UNAVAILABLE` | M02 的 Bean **不在**（模块未装配） |
 * | `IMPACT_ORGANIZATION_READ_FAILED` | `ORGANIZATION_READ_FAILED` | M02 在，但**这一次调用抛了** |
 *
 * 两者**必须分开**：降级收集按 `dependency + impact` 去重，共用一个值会让
 * 「模块整体没装配上」与「这一次查库失败」互相吞并，最终留下哪条取决于调用顺序
 * （后端 `OrganizationFacadeAdapter` 的注释原文）。
 *
 * ## 这张表此前是错的（2026-10-31 修正）
 *
 * 原表叫 `DEGRADATION_IMPACT_LABELS`，有 4 个键：
 * `ORGANIZATION_NAME_UNAVAILABLE` / `EMPLOYEE_NAME_UNAVAILABLE` /
 * `DEPARTMENT_NAME_UNAVAILABLE` / `CUSTOM_FIELD_UNAVAILABLE` ——
 * **后三个后端从来没有发过**，而真实存在的 `ORGANIZATION_READ_FAILED` **不在表里**。
 * 按那张表写 `switch` 的结果是：一条命中也命中不了，全部走兜底。
 *
 * 这与 M09 第一百四十九轮踩的是同一个坑（契约表里的常量名是设计期拟的、一个都没实现）。
 * 判据同一条：**常量以后端源码为准，文档与旧代码只做转述。**
 */
export const DEGRADATION_IMPACTS = {
  ORGANIZATION_NAME_UNAVAILABLE: "ORGANIZATION_NAME_UNAVAILABLE",
  ORGANIZATION_READ_FAILED: "ORGANIZATION_READ_FAILED",
} as const;

/**
 * 单条降级记录（`Result` 信封顶层的 `degradations[]`）。
 *
 * **它不在 `data` 里**：`degradations` 挂在 `Result` 上，与 `data` 的形状
 * （分页 `PageResult` 还是数组）无关。此前本模块据此认为「`PageResult` 没有承载
 * 该字段的位置 ⇒ 接口带不了降级」，把两个层次搞混了，于是 `api.ts` 全部用
 * `api.get`，降级在客户端第一层就被丢掉。
 *
 * 现在由 `api.getEnvelope` 读取，见 `api.ts` 文件头那张表。
 */
export interface Degradation {
  dependency: string;
  impact: string;
  hint: string | null;
}

// ------------------------------------------------------------ 错误码

/**
 * 本模块错误码（`ProjectErrorCode`）。
 *
 * 只列出**前端有专门处理**的那些。映射到可读提示，而不是把后端的英文码直接甩给用户
 * （`07-ui-pages.md` §6.2 的五个特有错误态）。
 */
export const PROJECT_ERROR_CODES = {
  NOT_FOUND: "PROJECT_NOT_FOUND",
  CODE_INVALID: "PROJECT_CODE_INVALID",
  CODE_DUPLICATE: "PROJECT_CODE_DUPLICATE",
  ORGANIZATION_REQUIRED: "PROJECT_ORGANIZATION_REQUIRED",
  ORGANIZATION_NOT_FOUND: "PROJECT_ORGANIZATION_NOT_FOUND",
  ORGANIZATION_DISABLED: "PROJECT_ORGANIZATION_DISABLED",
  ORGANIZATION_UNAVAILABLE: "PROJECT_ORGANIZATION_UNAVAILABLE",
  ARCHIVED: "PROJECT_ARCHIVED",
  NOT_ARCHIVED: "PROJECT_NOT_ARCHIVED",
  CONCURRENT_MODIFICATION: "PROJECT_CONCURRENT_MODIFICATION",
  LEAD_NOT_FOUND: "PROJECT_LEAD_NOT_FOUND",
  MEMBER_NOT_FOUND: "PROJECT_MEMBER_NOT_FOUND",
  MEMBER_DUPLICATE: "PROJECT_MEMBER_DUPLICATE",
  MEMBER_EMPLOYEE_NOT_FOUND: "PROJECT_MEMBER_EMPLOYEE_NOT_FOUND",
  MEMBER_EMPLOYEE_INACTIVE: "PROJECT_MEMBER_EMPLOYEE_INACTIVE",
  MEMBER_LIMIT_EXCEEDED: "PROJECT_MEMBER_LIMIT_EXCEEDED",
  LAST_OWNER_REMOVAL: "PROJECT_LAST_OWNER_REMOVAL",
  ROLE_INSUFFICIENT: "PROJECT_ROLE_INSUFFICIENT",
  CYCLE_NOT_FOUND: "PROJECT_CYCLE_NOT_FOUND",
  CYCLE_STATE_INVALID: "PROJECT_CYCLE_STATE_INVALID",
  CYCLE_DATE_INVALID: "PROJECT_CYCLE_DATE_INVALID",
  MILESTONE_NOT_FOUND: "PROJECT_MILESTONE_NOT_FOUND",
  LABEL_NOT_FOUND: "PROJECT_LABEL_NOT_FOUND",
  LABEL_CODE_DUPLICATE: "PROJECT_LABEL_CODE_DUPLICATE",
  LABEL_COLOR_INVALID: "PROJECT_LABEL_COLOR_INVALID",
  VIEW_NOT_FOUND: "PROJECT_VIEW_NOT_FOUND",
  VIEW_LIMIT_EXCEEDED: "PROJECT_VIEW_LIMIT_EXCEEDED",
  VIEW_LAYOUT_INVALID: "PROJECT_VIEW_LAYOUT_INVALID",
  VIEW_FILTER_INVALID: "PROJECT_VIEW_FILTER_INVALID",
  CUSTOM_FIELD_UNKNOWN: "PROJECT_CUSTOM_FIELD_UNKNOWN",
  CUSTOM_FIELD_DISABLED: "PROJECT_CUSTOM_FIELD_DISABLED",
  CUSTOM_FIELD_REQUIRED_MISSING: "PROJECT_CUSTOM_FIELD_REQUIRED_MISSING",
  CUSTOM_FIELD_TYPE_MISMATCH: "PROJECT_CUSTOM_FIELD_TYPE_MISMATCH",
  CUSTOM_FIELD_REFERENCE_INVALID: "PROJECT_CUSTOM_FIELD_REFERENCE_INVALID",
  CUSTOM_FIELD_UNSUPPORTED_TYPE: "PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE",
  CUSTOM_FIELD_SENSITIVE_VALUE: "PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE",
  DOC_LINK_NOT_FOUND: "PROJECT_DOC_LINK_NOT_FOUND",
  DOC_LINK_URL_INVALID: "PROJECT_DOC_LINK_URL_INVALID",
  DOC_LINK_LIMIT_EXCEEDED: "PROJECT_DOC_LINK_LIMIT_EXCEEDED",
  DEPENDENCY_UNAVAILABLE: "PROJECT_DEPENDENCY_UNAVAILABLE",
  DATA_SCOPE_UNSUPPORTED: "PROJECT_DATA_SCOPE_UNSUPPORTED",
  FORBIDDEN: "FORBIDDEN",
  MODULE_DISABLED: "MODULE_DISABLED",
  CONFIRMATION_REQUIRED: "CONFIRMATION_REQUIRED",
} as const;

/** 本模块错误码取值。 */
export type ProjectErrorCode = (typeof PROJECT_ERROR_CODES)[keyof typeof PROJECT_ERROR_CODES];

/**
 * 错误码 → 用户可读提示。
 *
 * 只写**需要补充解释**的那些（把后端英文码翻译成「我该做什么」）；
 * 没列出的码由 {@link import("./lib/project-format").describeProjectError} 回落到
 * 后端 `message`（M03 的拒绝响应里带权限点编码，见 `10-open-questions.md` Q23）。
 */
export const PROJECT_ERROR_MESSAGES: Partial<Record<ProjectErrorCode, string>> = {
  PROJECT_NOT_FOUND: "项目不存在或你没有访问权限。",
  PROJECT_ARCHIVED: "项目已归档，内容为只读。恢复归档后可继续编辑。",
  PROJECT_NOT_ARCHIVED: "项目未归档，无需恢复。",
  PROJECT_CONCURRENT_MODIFICATION: "该项目已被他人修改，请刷新后重试。",
  PROJECT_ROLE_INSUFFICIENT: "你在本项目中的角色不足，请联系项目负责人。",
  PROJECT_LAST_OWNER_REMOVAL: "项目必须至少有一个负责人：请先指定新的负责人。",
  PROJECT_CODE_DUPLICATE: "该编码在本租户内已被占用，请换一个。",
  PROJECT_CODE_INVALID: "项目编码格式非法（编码创建后不可修改）。",
  PROJECT_ORGANIZATION_DISABLED: "归属企业已停用，不能在其下创建项目。",
  PROJECT_ORGANIZATION_UNAVAILABLE: "组织服务暂时不可用，无法校验企业与员工，请稍后重试。",
  PROJECT_DEPENDENCY_UNAVAILABLE: "依赖服务暂时不可用，请稍后重试。",
  PROJECT_MEMBER_DUPLICATE: "该员工已经是项目成员。",
  PROJECT_MEMBER_EMPLOYEE_NOT_FOUND: "员工不存在或不属于本租户。",
  PROJECT_MEMBER_EMPLOYEE_INACTIVE: "员工已离职或已禁用，不可加入项目。",
  PROJECT_MEMBER_LIMIT_EXCEEDED: "成员数已达上限，请联系管理员调整。",
  PROJECT_VIEW_LIMIT_EXCEEDED: "视图数已达上限，请先删除不再使用的视图。",
  PROJECT_DOC_LINK_LIMIT_EXCEEDED: "文档链接数已达上限，请先删除不再使用的链接。",
  PROJECT_CYCLE_STATE_INVALID: "当前迭代状态不允许该操作（同一时间只能有一个进行中的迭代）。",
  PROJECT_CYCLE_DATE_INVALID: "迭代的结束日期不能早于开始日期。",
  PROJECT_VIEW_LAYOUT_INVALID: "视图布局不在允许的取值内。",
  PROJECT_VIEW_FILTER_INVALID: "视图筛选条件必须是合法的 JSON 对象。",
  PROJECT_LABEL_CODE_DUPLICATE: "该标签编码在项目内已存在。",
  PROJECT_LABEL_COLOR_INVALID: "标签颜色格式非法，须为 #RRGGBB。",
  PROJECT_DOC_LINK_URL_INVALID: "文档链接必须是 http / https 绝对地址。",
  PROJECT_CUSTOM_FIELD_UNKNOWN: "自定义字段定义不存在（可能已被停用或删除）。",
  PROJECT_CUSTOM_FIELD_DISABLED: "该自定义字段已停用，无法写入取值。",
  PROJECT_CUSTOM_FIELD_REQUIRED_MISSING: "必填的自定义字段未提供取值。",
  PROJECT_CUSTOM_FIELD_TYPE_MISMATCH: "自定义字段取值与字段类型不符。",
  PROJECT_CUSTOM_FIELD_REFERENCE_INVALID: "自定义字段引用的用户 / 部门 / 项目无效。",
  PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE: "取值命中凭据形态，已拒绝写入。",
  PROJECT_DATA_SCOPE_UNSUPPORTED: "当前数据范围类型（CUSTOM）第一阶段不支持。",
  MODULE_DISABLED: "项目模块当前已停用，写操作不可用（读操作仍可正常浏览）。",
};

// ------------------------------------------------------------ 实体

/**
 * 项目列表项。
 *
 * 与 `ProjectListItemResponse` 逐字段对齐。**没有 `version`**（那是详情才有的，
 * 更新接口需要它做乐观锁）。
 */
export interface ProjectListItem {
  id: number;
  /** 项目编码。**列表与详情都必须显示**，且用等宽字体（`07-ui-pages.md` §1.2）。 */
  code: string;
  name: string;
  description: string | null;
  organizationId: number;
  /** 企业名；组织模块不可用时为 `null`，此时显示 `企业 #id`（§6.4）。 */
  organizationName: string | null;
  status: ProjectStatus;
  leadEmployeeId: number | null;
  /** 负责人姓名；组织模块不可用时为 `null`。离职时后端仍返回姓名。 */
  leadEmployeeName: string | null;
  startDate: string | null;
  targetDate: string | null;
  memberCount: number;
  cycleCount: number;
  milestoneCount: number;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
  /**
   * 当前用户在该项目里的**真实成员角色**；不是成员时为 `null`。
   *
   * 注意：数据范围为 `ALL` 的「治理者」（决策 D78）在**不是成员**时这里也是 `null`
   * ——「治理者」由独立的 `governor` 字段表达，**不要**从 `myRole` 推断。
   * 前端据此只做「按钮显隐」，真正的拦截在后端。
   */
  myRole: string | null;
  /**
   * 当前用户是否因数据范围为 `ALL` 而在本项目内等同 `OWNER`（决策 D78）。
   *
   * **用户级事实**：同一列表响应里每一项的值必然相同（它只看数据范围，
   * 与具体项目无关）。列表项也带它，是为了让前端不必为了判断「我能不能写」
   * 而逐个项目去调详情接口（O-25 遗留）。
   */
  governor: boolean;
  /** 项目研发模式（SCRUM / KANBAN / WATERFALL）。 */
  projectType?: ProjectType;
  /** 项目健康度（ON_TRACK / AT_RISK / OFF_TRACK）。 */
  healthStatus?: ProjectHealthStatus;
  /** 代码仓库地址。 */
  repoUrl?: string | null;
}

/** 项目级自定义字段（定义 + 取值，两者已由后端合并）。 */
export interface ProjectCustomField {
  fieldId: number;
  code: string;
  label: string;
  /** 字段类型的外部名（`string` / `decimal` / `select` …），与 M04 一致。 */
  fieldType: string;
  /** 取值；未填时为 `null`。 */
  value: string | null;
  required: boolean;
  enabled: boolean;
  sortOrder: number;
}

/** 项目成员。 */
export interface ProjectMember {
  id: number;
  employeeId: number;
  /** 员工姓名；组织模块不可用时为 `null`。 */
  employeeName: string | null;
  /** IAM 用户标识；员工未绑定账号时为 `null`（这不影响成员身份）。 */
  userId: string | null;
  role: string;
  departmentId: number | null;
  /** 部门名快照；组织模块不可用时为 `null`，此时显示 `部门 #id`。 */
  departmentName: string | null;
  status: string;
  joinedAt: string;
  leftAt: string | null;
  leftReason: string | null;
}

/** 文档链接。 */
export interface ProjectDocLink {
  id: number;
  title: string;
  url: string;
  sortOrder: number;
}

/**
 * 项目详情。
 *
 * 与 `ProjectDetailResponse` 对齐：列表项的全部字段 + 三个子资源 + `version`
 * + `governor`。**不含迭代 / 里程碑 / 标签 / 视图**（各有独立接口，契约 §2.3）。
 * **不含 `limits`**（见文件头）。
 */
export interface ProjectDetail extends ProjectListItem {
  customFields: ProjectCustomField[];
  members: ProjectMember[];
  docLinks: ProjectDocLink[];
  /**
   * 是否因数据范围为 `ALL` 而在本项目内**等同 `OWNER`**（「治理者」，决策 D78）。
   *
   * 与 `myRole` 是两回事：`myRole` 是「成员表里的角色」，本字段是「后端会不会按
   * 治理者规则放行写操作」。**界面必须用它参与角色门禁**，否则会挡住后端允许的操作
   * 且没有任何错误信息（缺陷 O-25）。
   *
   * 后端保证：数据范围为 `ALL` → `true`；普通成员 / 跨租户 → `false`。
   */
  governor: boolean;
  /** 乐观锁版本号。更新接口必填，缺失会让调用方无法更新。 */
  version: number;
}

/** 迭代。 */
export interface ProjectCycle {
  id: number;
  projectId: number;
  name: string;
  goal: string | null;
  status: string;
  startDate: string | null;
  endDate: string | null;
  closedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

/** 里程碑。**没有 `progress` 字段**（进度在 M08 由任务推导，M06 不存也不猜）。 */
export interface ProjectMilestone {
  id: number;
  projectId: number;
  name: string;
  description: string | null;
  status: string;
  targetDate: string | null;
  completedAt: string | null;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
}

/** 标签（项目内私有）。 */
export interface ProjectLabel {
  id: number;
  projectId: number;
  /** 编码，项目内唯一且**创建后不可修改**（它会被 M08 引用）。 */
  code: string;
  name: string;
  color: string | null;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
}

/** 保存的视图（「筛选配置」，**M06 不渲染它的内容**）。 */
export interface ProjectSavedView {
  id: number;
  projectId: number;
  name: string;
  layout: string;
  /** 筛选条件。服务端只校验「是合法 JSON 对象」，**不解析语义**（决策 D67）。 */
  filter: Record<string, unknown> | null;
  groupBy: string | null;
  sortSpec: string | null;
  shared: boolean;
  /** 归属用户标识；`shared = false` 时只有他本人（或项目 OWNER）可见。 */
  ownerId: string;
  createdAt: string;
  updatedAt: string;
}

/** 统计里的「进行中迭代」。最多一个（库层部分唯一索引保证）。 */
export interface ActiveCycle {
  id: number;
  name: string;
  endDate: string | null;
}

/**
 * 项目统计。
 *
 * **只含 M06 自有数据**（决策 D68）：刻意没有 `taskCount` / `doneRate`。
 * 界面上必须同时显示这一条免责说明，否则用户会问「为什么任务数是 0」
 * ——而实际是「M06 不知道任务数」。
 */
export interface ProjectStatistics {
  memberCount: number;
  activeMemberCount: number;
  ownerCount: number;
  cycleCount: number;
  activeCycle: ActiveCycle | null;
  milestoneTotal: number;
  milestoneCompleted: number;
  /** 完成率；无里程碑时为 `null`。 */
  milestoneCompletionRate: number | null;
  docLinkCount: number;
  /** 已填值的必填字段数 / 必填字段总数；无必填字段时为 `null`。 */
  customFieldCompletionRate: number | null;
  /** 项目 `updated_at`。**不是「任务最后更新时间」**（那在 M08）。 */
  lastActivityAt: string | null;
}

// ------------------------------------------------------------ 查询入参

/**
 * 项目列表筛选条件。
 *
 * **刻意不含 `leadEmployeeId`**：后端接受该参数但**显式抛 400**
 * （`ProjectQueryService.list` 的查询模型未暴露该维度）。放上必然报错，
 * 所以界面上没有这个筛选项——不是「漏做」。
 *
 * **刻意不含 `labelCode`**：后端不接受该参数（决策 D59）。
 *
 * **不含 `organizationId` 的界面入口**：M02 没有「当前用户可见的企业列表」接口
 * （Q9 已查证），做成手输企业 id 的输入框不可用，因此决策 D107 降级为「先不做」。
 * API 层保留该参数以备将来接入。
 */
export interface ProjectListParams {
  organizationId?: number;
  /** `ALL` / `ACTIVE` / `ARCHIVED`。不传默认 `ACTIVE`。 */
  status?: ProjectStatusFilter;
  /** 按成员筛选（「他参与了哪些项目」）。 */
  memberEmployeeId?: number;
  keyword?: string;
  page: number;
  pageSize: number;
}

/** 项目列表的界面筛选草稿（与提交条件分开，避免每敲一个字就请求一次）。 */
export interface ProjectFilterDraft {
  /** 范围：全部项目 / 我的项目（决策 D108，走 URL 的 `?scope=`）。 */
  scope: ProjectScope;
  status: ProjectStatusFilter;
  keyword: string;
}

/** 列表范围。 */
export type ProjectScope = "all" | "my";

/** 成员列表入参。 */
export interface MemberListParams {
  status: MemberStatusFilter;
  role?: string;
  keyword?: string;
  page: number;
  pageSize: number;
}

// ------------------------------------------------------------ 请求体

/** 创建项目请求。 */
export interface CreateProjectPayload {
  organizationId: number;
  code: string;
  name: string;
  description?: string;
  leadEmployeeId?: number;
  startDate?: string;
  targetDate?: string;
  /**
   * 自定义字段取值（字段标识 → 值）。
   *
   * **已知实现缺口**：M04 尚未交付 `CustomFieldWriteFacade`，因此「取值非空」时
   * 创建会返回 503（`PROJECT_DEPENDENCY_UNAVAILABLE`）。前端在创建表单里
   * **不提供**自定义字段输入，避免用户填完才失败（见 `07-ui-pages.md` 的对应处理）。
   */
  customFields?: Record<string, string>;
  projectType?: ProjectType;
  healthStatus?: ProjectHealthStatus;
  repoUrl?: string;
}

/**
 * 更新项目请求（局部更新）。
 *
 * **`code` 不在请求里**：编码不可修改（后端收到非空 `code` 直接返回
 * `PROJECT_CODE_INVALID`）。`version` 必填（乐观锁）。
 *
 * 字段为 `undefined` 表示「不修改」。注意后端把 `null` 与「未提供」都当「不修改」，
 * 因此**「清空描述」在当前契约下无法表达**——这是如实记录的契约限制，
 * 前端不假装能清空（把描述改成空串会被后端当作不修改）。
 */
export interface UpdateProjectPayload {
  name?: string;
  description?: string;
  leadEmployeeId?: number;
  startDate?: string;
  targetDate?: string;
  version: number;
  /** 改 `leadEmployeeId` 时等价于转移负责人，需二次确认位。 */
  confirmed?: boolean;
  projectType?: ProjectType;
  healthStatus?: ProjectHealthStatus;
  repoUrl?: string;
}

/** 转移负责人请求（高危）。 */
export interface TransferLeadPayload {
  newLeadEmployeeId: number;
  /** `true`：原负责人保留 `OWNER`；`false`：降为 `MEMBER`。 */
  keepOldLeadAsOwner: boolean;
  confirmed: boolean;
}

/** 添加成员请求（**整批成功或整批失败**，决策 D63）。 */
export interface AddMembersPayload {
  employeeIds: number[];
  role: ProjectRole;
}

/** 变更成员角色请求。 */
export interface ChangeMemberRolePayload {
  role: ProjectRole;
}

/** 保存迭代请求（创建与修改共用，字段集一致）。 */
export interface SaveCyclePayload {
  name: string;
  goal?: string;
  startDate?: string;
  endDate?: string;
}

/** 保存里程碑请求。 */
export interface SaveMilestonePayload {
  name: string;
  description?: string;
  targetDate?: string;
  sortOrder?: number;
}

/** 创建标签请求（编码创建后不可改）。 */
export interface CreateLabelPayload {
  code: string;
  name: string;
  color?: string;
  sortOrder?: number;
}

/** 修改标签请求（**不含编码**）。 */
export interface UpdateLabelPayload {
  name: string;
  color?: string;
  sortOrder?: number;
}

/** 保存视图请求。 */
export interface SaveViewPayload {
  name: string;
  layout: ViewLayout;
  filter?: Record<string, unknown> | null;
  groupBy?: string;
  sortSpec?: string;
  shared?: boolean;
}

/** 保存文档链接请求。 */
export interface SaveDocLinkPayload {
  title: string;
  url: string;
  sortOrder?: number;
}

/** 替换项目自定义字段取值请求（**整体替换**，不是增量）。 */
export interface ReplaceCustomFieldValuesPayload {
  values: Record<string, string | null>;
}

/** 迭代关闭响应（含「未搬运未完成项」的纯文本提示）。 */
export interface CycleCloseResult {
  id: number;
  status: string;
  unfinishedHint: string | null;
}

/** 创建接口的通用响应（后端 `IdResponse`）。 */
export interface IdResult {
  id: number;
}
