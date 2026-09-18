/**
 * Nexora_Audit 前端类型与显示元数据。
 *
 * 与后端 DTO 一一对应（`docs/modules/Nexora_Audit/04-api-contract.md` 与
 * `backend/modules/Nexora_Audit/.../adapter/input/web/dto`）。
 *
 * **字段名严格以后端 DTO 为准，不以契约文档为准**——两者已发现若干处不一致，
 * 已在下面逐个字段注明：
 *
 * | 契约文档 | 后端实现 | 本文件取值 |
 * |---|---|---|
 * | `truncated` / `redacted` | `detailTruncated` / `detailRedacted` | 后者（DTO 实际字段名） |
 * | 统计 `{ byAction, byOperator }`，项为 `{ action, count }` | `{ topActions, topOperators }`，项为 `{ key, count }` | 后者 |
 * | 统计含 `denied` / `failed` | 无这两个字段，需从 `byResult` 里取 | 从 `byResult` 取 |
 * | 登录日志 `actionPrefix = iam.auth.` | 服务端固定为 `auth.` | 前端不传（服务端固定） |
 *
 * 显示元数据（结果文案、主体文案、归档状态文案与状态机顺序、各类上限）也放在本文件：
 * 它们被组件与页面共用，放在组件文件里会引入非组件的导出而触发
 * `react-refresh/only-export-components` 警告。本文件的定位就是
 * 「模块内共享的类型与定义」。
 */

// ------------------------------------------------------------ 结果与主体

/** 审计结果全集。类型本身由它推导，避免「联合类型」与「下拉选项」两处各写一份而漂移。 */
export const AUDIT_RESULTS = ["SUCCEEDED", "FAILED", "DENIED"] as const;

/** 审计结果。 */
export type AuditResult = (typeof AUDIT_RESULTS)[number];

/**
 * 结果文案。
 *
 * 刻意只用文字 + 中性色（决策 D85）：审计页是排障与取证工具，不是仪表盘。
 * 红绿灯式彩色会让人误以为「红色 = 有问题」，而「被拒绝」其实是**防护生效**。
 */
export const AUDIT_RESULT_LABELS: Record<AuditResult, string> = {
  SUCCEEDED: "成功",
  FAILED: "失败",
  DENIED: "被拒绝",
};

/** 主体类型全集。 */
export const ACTOR_TYPES = ["USER", "SYSTEM", "AGENT", "ANONYMOUS"] as const;

/** 主体类型（谁触发了这次操作）。 */
export type ActorType = (typeof ACTOR_TYPES)[number];

/** 主体类型文案。 */
export const ACTOR_TYPE_LABELS: Record<ActorType, string> = {
  USER: "人",
  SYSTEM: "系统",
  AGENT: "Agent",
  ANONYMOUS: "匿名",
};

// ------------------------------------------------------------ 查询上限

/**
 * 列表与详情查询的时间窗口上限（天）。
 *
 * 与后端 `AuditProperties.queryMaxDays` 的默认值一致。
 * 前端在**提交前**就拦住超限（决策 D86）——让用户填完一堆条件后才收到 400 是糟糕的体验，
 * 且会让人误以为系统坏了。后端仍会兜底。
 */
export const AUDIT_QUERY_MAX_DAYS = 90;

/**
 * 统计查询的时间窗口上限（天），比列表更严。
 *
 * 聚合查询比列表扫描贵得多，因此后端用了更窄的窗口（决策 D54）。
 * 前端按此禁用统计视图，而不是发出去等 400。
 */
export const AUDIT_STATISTICS_MAX_DAYS = 31;

/** 单次导出的行数上限，与后端 `AuditProperties.exportRowLimit` 一致。 */
export const AUDIT_EXPORT_ROW_LIMIT = 100_000;

/** 列表默认每页条数（后端 `defaultPageSize`）。 */
export const AUDIT_PAGE_SIZE = 20;

// ------------------------------------------------------------ 审计记录

/**
 * 审计记录（列表项与详情同构）。
 *
 * **本类型没有任何「可写」字段的对应请求体**：本模块不提供创建 / 修改 / 删除接口
 * （契约 §9）。界面上也不应出现任何编辑入口。
 */
export interface AuditLogRecord {
  id: number;
  /** 发生时间。列表按它倒序，且**必须显示到秒**——审计的第一场景是「刚才发生了什么」。 */
  occurredAt: string;
  /** 落库时间。与 `occurredAt` 的差值是**写入延迟**，是排查审计积压的直接证据。 */
  createdAt: string;
  /** 租户标识，`0` 表示平台级。 */
  tenantId: number;
  actorType: ActorType;
  /** 操作人标识；`actorType = ANONYMOUS`（如登录失败）时为 null，这是正常情况而非缺陷。 */
  operatorId: string | null;
  /** 动作标识，如 `iam.auth.login.failed`。 */
  action: string;
  resourceType: string | null;
  resourceId: string | null;
  result: AuditResult;
  highRisk: boolean;
  /** 已脱敏 + 已截断的说明文本（后端契约如此）。 */
  detail: string;
  /** 说明是否被截断（后端字段名为 `detailTruncated`）。 */
  detailTruncated: boolean;
  /** 说明是否发生过脱敏替换（后端字段名为 `detailRedacted`）。 */
  detailRedacted: boolean;
  /** 客户端 IP；定时任务与 Agent 回调本来就没有 IP，此时为 null。 */
  clientIp: string | null;
  userAgent: string | null;
  /** 链路标识。审计与业务事务独立提交，它是事后对齐两者的唯一线索。 */
  traceId: string | null;
}

/** 统计分组计数项（后端 `AuditStatisticsResponse.GroupCount`）。 */
export interface AuditGroupCount {
  key: string;
  count: number;
}

/** 审计统计。 */
export interface AuditStatistics {
  total: number;
  highRisk: number;
  byResult: AuditGroupCount[];
  topActions: AuditGroupCount[];
  topOperators: AuditGroupCount[];
}

// ------------------------------------------------------------ 查询入参

/** 除时间范围外的过滤维度。 */
export interface AuditFilters {
  /** 用户标识或登录名。 */
  operatorId?: string;
  /** 动作精确匹配。 */
  action?: string;
  /** 动作前缀匹配，如 `iam.auth.`。 */
  actionPrefix?: string;
  resourceType?: string;
  resourceId?: string;
  result?: AuditResult;
  /** `undefined` = 不过滤（后端 `null` 三态）。 */
  highRisk?: boolean;
  actorType?: ActorType;
  /** 链路标识（排障用）。 */
  traceId?: string;
}

/** 时间范围（ISO 字符串）。**必填**：后端强制要求，缺任一端返回 `AUDIT_QUERY_TIME_RANGE_REQUIRED`。 */
export interface AuditTimeRange {
  from: string;
  to: string;
}

/** 查询条件 = 时间范围 + 维度过滤。 */
export interface AuditQueryParams extends AuditFilters, AuditTimeRange {}

/** 列表查询入参。 */
export interface AuditListParams extends AuditQueryParams {
  page: number;
  pageSize: number;
}

/** 视角页（登录 / 高危 / 权限拒绝）的列表入参：后端只接受时间范围与分页。 */
export interface AuditPageParams extends AuditTimeRange {
  page: number;
  pageSize: number;
}

/** 平台级审计入参：后端只接受时间范围、`action`、`result` 与分页。 */
export interface PlatformAuditParams extends AuditPageParams {
  /**
   * 租户过滤：`undefined` = 全部（含平台级）、`0` = 只看平台级、其它 = 只看该租户。
   *
   * 这是**缩小范围**的过滤器而不是越权开关（契约 §5）：平台方本来就有权看所有租户。
   * 它受 `audit:platform:view` 保护（仅平台管理员持有），且每次调用自身会产生审计记录
   * ——「平台方看了谁的审计」这件事本身要被记录。
   */
  tenantId?: number;
  action?: string;
  result?: AuditResult;
}

/**
 * 导出请求体。
 *
 * `confirmed` 是契约强制的二次确认（后端缺它返回 `AUDIT_EXPORT_NOT_CONFIRMED`）：
 * 导出内容含操作人与 IP，是一份完整的内部人员行为档案。
 */
export interface ExportAuditPayload extends AuditQueryParams {
  confirmed: boolean;
}

// ------------------------------------------------------------ 归档批次

/** 归档批次状态全集。 */
export const ARCHIVE_BATCH_STATUSES = [
  "PENDING",
  "EXPORTED",
  "VERIFIED",
  "DETACHED",
  "PURGED",
  "FAILED",
] as const;

/** 归档批次状态。 */
export type ArchiveBatchStatus = (typeof ARCHIVE_BATCH_STATUSES)[number];

/** 归档批次状态文案。 */
export const ARCHIVE_STATUS_LABELS: Record<ArchiveBatchStatus, string> = {
  PENDING: "待导出",
  EXPORTED: "已导出",
  VERIFIED: "已验证",
  DETACHED: "已分离",
  PURGED: "已清除",
  FAILED: "失败",
};

/**
 * 正常流程的状态顺序（不含 `FAILED`）。
 *
 * 由它驱动 `ArchiveBatchTimeline` 的时间轴，也由它推导
 * 「当前状态只允许哪一个下一步操作」——**界面不提供跳步入口**。
 */
export const ARCHIVE_STATE_FLOW: readonly ArchiveBatchStatus[] = [
  "PENDING",
  "EXPORTED",
  "VERIFIED",
  "DETACHED",
  "PURGED",
];

/**
 * 归档批次。
 *
 * 与本模块其它数据不同，它是**状态机**（可推进），因此有 `updatedAt` / `updatedBy`。
 * 但推进不等于可编辑：只有状态机允许的那一个转换可执行。
 */
export interface ArchiveBatch {
  id: number;
  partitionName: string;
  rangeStart: string;
  rangeEnd: string;
  /** 导出行数；未导出时为 null。 */
  rowCount: number | null;
  /** 归档文件 SHA-256；未导出时为 null。 */
  checksum: string | null;
  targetUri: string | null;
  status: ArchiveBatchStatus;
  /** 失败原因；成功时为 null。 */
  failureReason: string | null;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
}

/** 创建归档批次请求。 */
export interface CreateArchiveBatchPayload {
  /** 分区名，格式 `audit_log_YYYY_MM`。 */
  partitionName: string;
  /** 归档目标，由调用方给出（部署环境相关），服务端校验其在归档根目录内。 */
  targetUri: string;
  confirmed: boolean;
}

/** 分区名格式，与后端 `ArchivePartitionName` 一致。 */
export const ARCHIVE_PARTITION_PATTERN = /^audit_log_\d{4}_\d{2}$/;

// ------------------------------------------------------------ 登录日志

/**
 * 登录相关动作名（M03 实际落库的动作名）。
 *
 * 用于登录日志页的统计卡：统计接口按动作返回 Top N，这三项从中取。
 * 注意服务端的登录日志视角固定用前缀 `auth.` 过滤，与这里的完整动作名不是一回事。
 */
export const LOGIN_ACTIONS = {
  SUCCESS: "iam.auth.login",
  FAILED: "iam.auth.login.failed",
  LOGOUT: "iam.auth.logout",
} as const;
