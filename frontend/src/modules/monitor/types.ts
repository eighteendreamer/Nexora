/**
 * Nexora_Monitor 的接口类型。
 *
 * 与 `docs/modules/Nexora_Monitor/04-api-contract.md` §三 的响应形状**逐字对应**。
 *
 * ## ⚠️⚠️ 三个「可能没有值」的地方，各有**不同**的写法
 *
 * | 字段 | 类型 | 含义 |
 * |---|---|---|
 * | `points[].avg` | `number \| null` | 「窗口内没有可用的值」→ 前端画**断点**，**不是 0** |
 * | `points[].sampleCount` | `number` | 「采了几次」—— ⚠️ 与 `avg` 是**两个问题** |
 * | `metrics[KIND]` | `number \| null` | 同上 |
 * | `sampledAt` | `string \| null` | ⚠️ 「这份数据有多新」的**唯一**依据；`null` = 从未采过 |
 *
 * ⚠️⚠️ **`sampleCount > 0` 而 `avg === null` 是合法的**（「采了 N 次但一次也没读到」）——
 * 因此**不能**用 `sampleCount === 0` 代替「有没有值」来判断。
 * 把 `null` 渲染成 0 会让「**一台死掉的机器看起来 CPU 空闲**」。
 */

/** 聚合档位（`§59` 的**存储**结构，不是 `§42` 的展示档位）。 */
export type Granularity = "M5" | "H1" | "D1";

/** 聚合方式。 */
export type MetricAggregation = "GAUGE" | "COUNTER";

/** 告警状态。 */
export type AlertState = "OK" | "PENDING" | "FIRING" | "RESOLVED";

/** 告警级别。 */
export type AlertSeverity = "WARNING" | "CRITICAL";

/** 探测类型。 */
export type ProbeKind = "HTTP" | "TCP" | "PORT";

/** 一个聚合桶。 */
export interface MetricPoint {
  /** 桶起点（ISO-8601 带偏移）。 */
  bucketStart: string;
  /** ⚠️ 可为 `null` —— 前端画断点，**不是 0**。 */
  avg: number | null;
  min: number | null;
  max: number | null;
  /** 窗口内的样本行数。 */
  sampleCount: number;
}

/** 指标序列（端点 2）。 */
export interface MetricSeries {
  kind: string;
  unit: string;
  aggregation: MetricAggregation;
  /** ⚠️ **服务端按 `maxPoints` 选档** —— 必须回显，否则「同样的曲线为什么点数不同」无法解释。 */
  granularity: Granularity;
  points: MetricPoint[];
}

/** 指标元信息（端点 4）。 */
export interface MetricKindInfo {
  code: string;
  unit: string;
  aggregation: MetricAggregation;
  /** 是否需要 `dimension`（挂载点 / 网卡 / 设备）。 */
  needsDimension: boolean;
}

/** 一张服务器卡片（总览）。 */
export interface ServerCard {
  serverId: number;
  name: string;
  /** ⚠️ 来自 M10 的心跳判定 —— 本模块不重复判定。 */
  online: boolean;
  /** 指标码 → 读数（⚠️ 可为 `null`）。 */
  metrics: Record<string, number | null>;
  /** ⚠️ 「这份数据有多新」的唯一依据；`null` = 从未采过。 */
  sampledAt: string | null;
}

/** 总览（端点 1）。 */
export interface MonitorOverview {
  servers: ServerCard[];
  /** ⚠️ **四个键都在**（服务端补零）—— 前端不必处理「键有时不在」。 */
  alertCounts: Record<AlertState, number>;
}

/** 最新一份样本（端点 3）。 */
export interface LatestSample {
  sampledAt: string;
  metrics: Record<string, number | null>;
}

/** 探测项（端点 5 / 6 / 7）。 */
export interface Probe {
  id: number;
  serverId: number | null;
  kind: ProbeKind;
  target: string;
  intervalSeconds: number;
  timeoutMillis: number;
  failureThreshold: number;
  enabled: boolean;
  /** ⚠️ 下一次 `PATCH` 要带上它。 */
  version: number;
}

/** 探测记录（端点 9）。 */
export interface ProbeResult {
  probedAt: string;
  success: boolean;
  latencyMs: number | null;
  statusCode: number | null;
  /** ⚠️ 失败原因（**不是错误码** —— 「连不上」是探测要测的东西）。 */
  failureReason: string | null;
}

/** 「立即探测一次」的结果（端点 8）。 */
export interface ProbeRunResult {
  success: boolean;
  latencyMs: number | null;
  statusCode: number | null;
  failureReason: string | null;
}

/** 告警（端点 10 / 11 / 12）。 */
export interface Alert {
  id: number;
  ruleId: number;
  /** ⚠️ 可为 `null` —— 规则被停用或删除后，历史告警仍指向它。 */
  ruleName: string | null;
  severity: AlertSeverity | null;
  subjectKey: string;
  state: AlertState;
  consecutiveBreaches: number;
  firstBreachAt: string | null;
  startedAt: string | null;
  resolvedAt: string | null;
  silencedUntil: string | null;
  notifiedAt: string | null;
  acknowledgedAt: string | null;
  acknowledgedBy: string | null;
  version: number;
}

/** 告警历史事件类型。 */
export type AlertEventType = "FIRED" | "RESOLVED" | "ACKNOWLEDGED" | "SILENCED";

/** 告警历史事件（端点 13：GET /monitor/alerts/{id}/events）。 */
export interface AlertEvent {
  id: number;
  alertId: number;
  ruleId: number;
  subjectKey: string;
  eventType: AlertEventType;
  fromState: string | null;
  toState: string;
  operator: string | null;
  detail: string | null;
  occurredAt: string;
}

/** 告警规则（端点 13 / 14）。 */
export interface AlertRule {
  id: number;
  name: string;
  source: "METRIC" | "PROBE";
  /** ⚠️ 仅 `METRIC` 时有值，否则 `null`（**不补默认值** —— 补了会与「阈值是 0」混淆）。 */
  metricKind: string | null;
  comparator: string | null;
  threshold: number | null;
  probeId: number | null;
  /** 仅 `METRIC` 可选；`null` 表示全部服务器。 */
  serverId?: number | null;
  /** 应急处置手册链接（可选）。 */
  runbookUrl?: string | null;
  consecutiveBreaches: number;
  severity: AlertSeverity;
  silenceMinutes: number;
  /** ⚠️ 不透明字符串（M20 的渠道名）—— 前端不校验取值。 */
  channels: string[];
  enabled: boolean;
  version: number;
}

/**
 * 一个容器的实时指标快照（端点 15，`04-api-contract` §2.6）。
 *
 * ## ⚠️⚠️ `null` = 「不可得」，**不是 0**
 *
 * 速率类字段来自**两个抓取点的差分**，以下情形为 `null`：
 * 第二个抓取点缺该容器的该族指标 / **计数器重置**（容器重启）/ 第二次抓取失败。
 * ⚠️ 渲染时**必须**给「—」—— 补 0 会把「采不到」说成「容器空闲」。
 */
export interface ContainerMetric {
  /** 64 位十六进制容器 id；⚠️ 提取不到时为 `null`。 */
  containerId: string | null;
  /** Docker 容器名（显示键）。 */
  name: string;
  image: string;
  /** ⚠️ **单核百分比**（与 `docker stats` 同口径）—— 多核容器可超 100；`null` = 不可得。 */
  cpuPercent: number | null;
  memoryUsedBytes: number | null;
  /** ⚠️ `null` = **未设上限**或不得而知（cAdvisor 用 int64 哨兵表示无上限）。 */
  memoryLimitBytes: number | null;
  networkRxBytesPerSecond: number | null;
  networkTxBytesPerSecond: number | null;
  diskReadBytesPerSecond: number | null;
  diskWriteBytesPerSecond: number | null;
  /** ⚠️ **`0` 是真实值**（cAdvisor 缺 `restartcount` 标签 = 0 次，不是「未知」）。 */
  restartCount: number;
}

/** 容器指标响应（端点 15 的 `data`；`degradations` 在信封上）。 */
export interface ContainerMetrics {
  /** ⚠️ 空列表有两种含义，**看 `degradations`**：未部署 cAdvisor / 这台机器没有容器。 */
  containers: ContainerMetric[];
}
