/**
 * Nexora_Database 的前端类型 —— 与后端 `04-api-contract.md` §三 的形状逐字对应。
 *
 * ## ⚠️ 三条形状纪律
 *
 * 1. **没有密文字段**（`01` D113）：响应里根本不存在 `encryptedSecret` / `keyVersion` /
 *    完整 JDBC URL —— 因此本文件也不定义它们（**形状即防线**，前端连类型都没有）；
 * 2. `rows` 是 **string 化的二维数组**（`02` §6.3：二进制 → 占位、精度不丢、**null 保 null**
 *    —— 所以单元格类型是 `string | null`，不是 `string`）；
 * 3. `truncated` 是**结果状态**不是错误（`00` D6）——出现它的地方都是「成功 + 一个标志」。
 */

/** 数据库家族（枚举白名单就是这两个 —— `03` 的 CHECK 逐字一致）。 */
export type DatabaseKind = "POSTGRESQL" | "MYSQL";

/** 连接状态（恰好两态）。 */
export type ConnectionStatus = "ENABLED" | "DISABLED";

/** 凭据摘要（⚠️ **只有**账号名与轮换计数 —— 不存在密码的任何形态）。 */
export interface CredentialSummary {
  username: string;
  rotationNo: number;
}

/** 连接读模型（`04` §3.1 的行形状）。 */
export interface DatabaseConnectionView {
  id: number;
  name: string;
  kind: DatabaseKind;
  host: string;
  port: number;
  databaseName: string | null;
  params: Record<string, string>;
  serverId: number | null;
  /** 服务器名（M10 不可用时为 null → 界面显示「—」）。 */
  serverName: string | null;
  projectId?: number | null;
  credential: CredentialSummary;
  status: ConnectionStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** 新建连接的请求体（创建**必须**带凭据 —— 成对）。 */
export interface SaveConnectionPayload {
  name: string;
  kind: DatabaseKind;
  host: string;
  port: number;
  databaseName?: string | null;
  params?: Record<string, string>;
  serverId?: number | null;
  projectId?: number | null;
  username: string;
  password: string;
  /** 二次确认（高危 —— 缺省后端判 428）。 */
  confirmed?: boolean;
}

/** 修改连接的请求体（`null` / 缺省 = 不改；清空用显式 `clearXxx`）。 */
export interface UpdateConnectionPayload {
  name?: string;
  status?: ConnectionStatus;
  host?: string;
  port?: number;
  databaseName?: string;
  clearDatabaseName?: boolean;
  params?: Record<string, string>;
  serverId?: number;
  clearServer?: boolean;
  projectId?: number | null;
  clearProject?: boolean;
  /** 账号与密码**成对**（只给其一后端 400 —— 半对更新是「不报错的错」）。 */
  username?: string;
  password?: string;
  kind?: DatabaseKind;
  version: number;
  confirmed?: boolean;
}

/** 测试连接的结论分类（六类 —— `04` §3.5 的「恰好六个」）。 */
export type TestConclusionKind =
  | "CONNECTED"
  | "HOST_UNREACHABLE"
  | "AUTH_FAILED"
  | "DATABASE_NOT_FOUND"
  | "TLS_FAILED"
  | "TIMEOUT";

/** 测试连接的结论信封（⚠️ 恒 200 —— 失败不是错误码）。 */
export interface TestConnectionResult {
  ok: boolean;
  kind: TestConclusionKind;
  message: string;
  serverVersion: string | null;
  accountReadOnly: boolean | null;
  elapsedMillis: number;
}

/** 元数据节点（四层统一形状）。 */
export interface DatabaseNode {
  name: string;
}

export interface SchemaNode {
  name: string;
}

export interface TableNode {
  name: string;
  type: string;
}

export interface ColumnNode {
  name: string;
  typeName: string;
  kind: ColumnValueKind;
  nullable: boolean;
}

/** 列档位（展示对齐用 —— 与后端 `ColumnKind` 的值逐字一致）。 */
export type ColumnValueKind = "NUMBER" | "TEXT" | "DATETIME" | "BOOLEAN" | "BINARY" | "OTHER";

/** 表层结果（带截断位 —— ⚠️ 没有 total，数总量本身就可能很贵）。 */
export interface TableListing {
  tables: TableNode[];
  truncated: boolean;
}

/** 查询执行信封（成功 / 截断**同一个 200**）。 */
export interface QueryResultEnvelope {
  status: "SUCCEEDED" | "TRUNCATED";
  columns: { name: string; typeName: string; kind: ColumnValueKind }[];
  /** string 化二维数组（null 保 null）。 */
  rows: (string | null)[][];
  rowCount: number;
  elapsedMillis: number;
  historyId: number;
}

/** 执行请求体（⚠️ **没有** confirmed —— 免确认端点；也**没有**任何「已校验」标记）。 */
export interface ExecuteQueryPayload {
  connectionId: number;
  sql: string;
}

/** 有效限额（前端**不硬编码** —— 全部从这里读）。 */
export interface DatabaseLimits {
  maxRows: number;
  timeoutSeconds: number;
  maxResultMb: number;
  historyRetentionDays: number;
}

/** 历史五态（`03` §2.3 的 CHECK 逐字一致）。 */
export type HistoryStatus = "SUCCEEDED" | "TRUNCATED" | "TIMEOUT" | "REJECTED" | "FAILED";

/** 查询历史行（`04` §3.7 —— `sqlText` **完整返回**）。 */
export interface HistoryRecord {
  id: number;
  connectionId: number;
  connectionName: string;
  userId: number;
  username: string;
  databaseName: string | null;
  sqlText: string;
  status: HistoryStatus;
  /** 被拒时命中的规则号（`R1`–`R6`；其余状态为空）。 */
  violationRule: string | null;
  rowCount: number | null;
  elapsedMillis: number | null;
  createdAt: string;
}

/** 历史查询参数。 */
export interface HistoryParams {
  connectionId?: number | null;
  status?: HistoryStatus | null;
  /** ISO-8601（含时区）。 */
  from?: string;
  to?: string;
  page: number;
  pageSize: number;
}
