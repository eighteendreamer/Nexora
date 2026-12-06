/**
 * Nexora_Deployment 的前端类型。
 *
 * 与 `04-api-contract.md` §三 的形状**逐字对应**（字段名 = JSON 键名）。
 * ⚠️ 后端用 `Instant` 序列化 → ISO-8601 字符串，前端一律当 `string`（**不 new Date**：
 * 时区/格式化统一走 `lib/deploy-display.ts`）。
 */

/** 环境保护级别（`02` §2.1）。 */
export type ProtectionLevel = "NORMAL" | "PROTECTED";

/** 发布状态（八态 —— `02` §4.2）。 */
export type ReleaseStatus =
  | "PENDING_APPROVAL"
  | "APPROVED"
  | "RUNNING"
  | "SUCCEEDED"
  | "FAILED"
  | "ROLLED_BACK"
  | "REJECTED"
  | "CANCELLED";

/** 发布类型（`02` §4.1）。 */
export type ReleaseKind = "DEPLOY" | "ROLLBACK";

/** 部署阶段（五段 —— `02` §五）。 */
export type DeployStage = "PRE_CHECK" | "BACKUP" | "DEPLOY" | "HEALTH_CHECK" | "ROLLBACK";

/** 单阶段结果（`02` §五）。 */
export type StepStatus = "SUCCEEDED" | "FAILED" | "SKIPPED";

/** 环境（端点 1 / 2 / 3）。 */
export interface Environment {
  id: number;
  name: string;
  protectionLevel: ProtectionLevel;
  description: string | null;
  /** 该环境下的目标数（未软删） */
  targetCount: number;
  /** 乐观锁 —— PATCH 必须回传 */
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** 部署目标（端点 4 / 5 / 6 / 7）。 */
export interface DeployTarget {
  id: number;
  environmentId: number;
  environmentName: string;
  serverId: number;
  /** ⚠️ 可空 —— M10 不可用（读可降级） */
  serverName: string | null;
  name: string;
  deployPath: string;
  /** 五段命令（可空 = 未配置） */
  preCheckCommand: string | null;
  backupCommand: string | null;
  deployCommand: string;
  healthCheckCommand: string | null;
  rollbackCommand: string | null;
  healthCheckRetries: number;
  healthCheckIntervalSeconds: number;
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
  projectId?: number | null;
}

/** 发布（端点 9 / 10 / 11 / 13–17）。 */
export interface Release {
  id: number;
  targetId: number;
  /** 快照 —— 不是「当前值」 */
  targetNameSnapshot: string;
  environmentId: number;
  environmentNameSnapshot: string;
  /** 快照 —— 之后环境改级别**不影响**这条发布 */
  protectionSnapshot: ProtectionLevel;
  versionLabel: string;
  artifactRef: string | null;
  kind: ReleaseKind;
  rollbackOfReleaseId: number | null;
  status: ReleaseStatus;
  requestedBy: string;
  requestedAt: string;
  approvedBy: string | null;
  approvedAt: string | null;
  rejectReason: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  failedStage: DeployStage | null;
}

/** 阶段时间线的一条（端点 12）。 */
export interface DeployStep {
  id: number;
  stage: DeployStage;
  status: StepStatus;
  /** ⚠️ `SKIPPED` 为 null（不是 0） */
  exitCode: number | null;
  /** ⚠️ `SKIPPED` 为 null（不是空串）；已按配置截断 */
  output: string | null;
  truncated: boolean;
  startedAt: string;
  finishedAt: string;
}

/** 限额（端点 18 —— 前端**不硬编码**上下界）。 */
export interface DeployLimits {
  maxOutputKb: number;
  maxCommandLength: number;
  maxHealthCheckRetries: number;
  maxHealthCheckIntervalSeconds: number;
  maxHealthCheckTotalSeconds: number;
}

/** 新建 / 修改环境的请求体（`null` = 不改）。 */
export interface SaveEnvironmentPayload {
  name: string;
  protectionLevel: ProtectionLevel;
  description?: string | null;
  version?: number;
  confirmed: boolean;
}

/** 新建 / 修改部署目标的请求体。 */
export interface SaveTargetPayload {
  environmentId?: number;
  serverId?: number;
  name: string;
  deployPath: string;
  preCheckCommand?: string | null;
  backupCommand?: string | null;
  deployCommand: string;
  healthCheckCommand?: string | null;
  rollbackCommand?: string | null;
  healthCheckRetries?: number;
  healthCheckIntervalSeconds?: number;
  enabled?: boolean;
  version?: number;
  confirmed: boolean;
  projectId?: number | null;
  clearProject?: boolean;
}

/** 发起发布的请求体。 */
export interface CreateReleasePayload {
  targetId: number;
  versionLabel: string;
  artifactRef?: string | null;
  confirmed: boolean;
}
