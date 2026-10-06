/**
 * Nexora_Resource 的接口类型。
 *
 * 与 `docs/modules/Nexora_Resource/04-api-contract.md` 及后端
 * `adapter/input/web/` 对应。**以实现为准**，差异在下面逐条记录。
 *
 * ## ⚠️⚠️ 与 M06–M10 的一处差异：**值对象在 JSON 里是纯字符串**
 *
 * M10 的响应是专门的 DTO，而本模块**直接返回领域读模型** ——
 * 因此后端给值对象加了 `@JsonValue`，它们在 JSON 里是**字符串**：
 *
 * ```json
 * { "containerId": "e098…", "name": "web-1", "imageRef": "app:1" }
 * ```
 * ⚠️ **不是** `{"containerId": {"value": "e098…"}}`。
 * 后端有一条 `ValueObjectJsonShapeTest` 守着这个形状。
 *
 * ## ⚠️ 契约与实现的已知差异
 *
 * | 项 | 契约 | 实现 | 本文件的处理 |
 * |---|---|---|---|
 * | 分页参数名 | `page` | **`pageNumber`** | 全部列表接口发 `pageNumber` |
 * | 428 的 `code` | `SERVER_CONFIRMATION_REQUIRED`（**契约原写错**） | **`CONFIRMATION_REQUIRED`** | 见 `lib/resource-format.ts` |
 * | `state` / `environment` | 可多值 | **单值**（多值 400） | 只发单值 |
 * | 容器 `state` | 小写 `"running"` | **大写枚举名 `"RUNNING"`** | 按大写匹配（见下） |
 * | 应用清单路径 | `/resources/applications` | **`/resources/applications`** | 已按契约实现（原实现缺此端点） |
 * | 进程响应 | 结构化 `{truncated, processes[]}` | **同左** | 已按契约实现（原实现返回原始文本） |
 *
 * ## ⚠️⚠️ 容器 `state` 是**大写枚举名**
 *
 * 后端 `ContainerState` **刻意没有** `@JsonValue`，并由
 * `ValueObjectJsonShapeTest` 的 `"state":"RUNNING"` 断言守住 ——
 * 因此**大写是对的**，`04-api-contract.md` §3.3 的示例（小写）才是错的（已回写）。
 * ⚠️ 其余枚举（`RunStatus` / `CommandStatus` / `FailureKind` / `ChangeType` / `ResourceType`）
 * 由后端用 `.code()` 拼成字符串下发，**同样是大写**。
 */

/** 环境（三值）。 */
export type ServerEnvironment = "DEV" | "STAGING" | "PROD";

/** 在线状态（三值）。 */
export type OnlineStatus = "ONLINE" | "OFFLINE" | "UNKNOWN";

/**
 * 容器状态（7 值 + 未知）。
 *
 * ⚠️ `UNKNOWN` **不是**「停止」—— 它是「Docker 加了一个我们不认识的状态」。
 */
export type ContainerState =
  | "RUNNING"
  | "EXITED"
  | "CREATED"
  | "PAUSED"
  | "RESTARTING"
  | "DEAD"
  | "REMOVING"
  | "UNKNOWN";

/** 资源类型（6 类）。 */
export type ResourceType = "CONTAINER" | "IMAGE" | "VOLUME" | "NETWORK" | "COMPOSE" | "NGINX_SITE";

/** 差异类型。 */
export type ChangeType = "ADDED" | "REMOVED" | "CHANGED";

/** 发现轮次状态。 */
export type RunStatus = "RUNNING" | "SUCCEEDED" | "PARTIAL" | "FAILED";

/** 命令状态。 */
export type CommandStatus = "OK" | "FAILED" | "UNPARSEABLE" | "SKIPPED";

/** 失败分类。 */
export type FailureKind =
  | "NOT_INSTALLED"
  | "PERMISSION_DENIED"
  | "DAEMON_NOT_RUNNING"
  | "TIMEOUT"
  | "OTHER";

/**
 * 一个已发布的端口映射。
 *
 * ⚠️ **宿主端口与容器端口都要显示** —— 实测 `0.0.0.0:2222->22/tcp` 两者**不相等**。
 * 只显示一个会让用户看到「22」而不知道从外面连是哪个。
 *
 * ⚠️ `hostPort` 可为 `null`（**仅暴露、未发布** —— `Dockerfile` 里 `EXPOSE` 但没配 `-p`）。
 * 此时界面显示 `rawText`（如 `443/tcp`）。
 */
export interface PublishedPort {
  hostIp: string | null;
  hostPort: number | null;
  containerPort: number;
  protocol: string;
  /** 原始条目文本（**保留端口范围等形态** —— `2181-2182` 不会被显示成 `2181`）。 */
  rawText: string;
}

/** 容器（观测记录）。 */
export interface DiscoveredContainer {
  /** 64 位十六进制 —— **自然键**。 */
  containerId: string;
  name: string;
  imageRef: string;
  state: ContainerState;
  /** 人读状态（`Up 2 days`）—— **可为 null**，只展示。 */
  statusText: string | null;
  composeProject: string | null;
  composeService: string | null;
  composeWorkingDir: string | null;
  publishedPorts: PublishedPort[];
}

/** 镜像。 */
export interface DiscoveredImage {
  imageId: string;
  repository: string;
  tag: string;
  /** 人读大小（`1.92GB`）—— **可为 null**，只展示。 */
  sizeText: string | null;
  /** 人读创建时间（`2 weeks ago`）—— **可为 null**，只展示。 */
  createdText: string | null;
}

/** 卷。 */
export interface DiscoveredVolume {
  name: string;
  driver: string | null;
  scope: string | null;
  mountpoint: string | null;
}

/** 网络。 */
export interface DiscoveredNetwork {
  networkId: string | null;
  name: string;
  driver: string | null;
  scope: string | null;
  internal: boolean;
}

/** Compose 项目。 */
export interface DiscoveredComposeProject {
  name: string;
  /** **带退出码的串**（`running` / `exited(14)`）—— 不是枚举值。 */
  status: string;
  configFiles: string[];
}

/** Nginx 站点。 */
export interface DiscoveredNginxSite {
  /** 自然键（sha256 哈希）—— ⚠️ **不可读**，展示用 `serverNames`。 */
  siteKey: string;
  serverNames: string[];
  listenPorts: string[];
  configFile: string | null;
  rootPath: string | null;
  proxyPasses: string[];
}

/** 一条「应用 → 项目」的**建议**（**读时现算，不落库**）。 */
export interface SuggestionView {
  projectId: number;
  projectName: string;
  /** ⚠️ **为什么这么建议** —— 用户能否信任它的唯一依据。 */
  reason: string;
  confidence: "HIGH" | "MEDIUM";
}

/**
 * 一个应用。
 *
 * ⚠️⚠️ `suggestion` **只在未确认时非空** ——
 * 已确认的应用不该再显示建议（那会让用户以为「平台想改我的选择」）。
 */
export interface ApplicationView {
  id: number;
  /** 应用身份（`compose:dify` / `container:redis-cache`）。 */
  appKey: string;
  displayName: string;
  /** 所属服务器标识。 */
  serverId: number;
  /**
   * 所属服务器名（**「来源」列**）。
   *
   * ⚠️ 服务器在两次请求之间被删掉时后端会**取不到名字**，
   * 此时是空串而不是 `null`（后端刻意如此：一台机器消失不该让整页打不开）。
   */
  serverName: string;
  projectId: number | null;
  /**
   * 项目名。
   *
   * ⚠️ **`projectId` 非空时它就该有值** —— 后端为此专门按 id 直查项目
   * （候选集有 500 上限且按可见性过滤，用它解析「已确认的关联」会**静默丢名字**）。
   * 取不到时后端给 `null`（项目已不存在），界面显示「（项目已不存在）」。
   */
  projectName: string | null;
  confirmedAt: string | null;
  suggestion: SuggestionView | null;
  containerCount: number;
  version: number;
}

/** 一台服务器的完整资源（**6 类一次给**）。 */
export interface ServerResourceView {
  serverId: number;
  lastRunId: number | null;
  lastRunStatus: RunStatus | null;
  discoveredAt: string | null;
  applications: ApplicationView[];
  containers: DiscoveredContainer[];
  images: DiscoveredImage[];
  volumes: DiscoveredVolume[];
  networks: DiscoveredNetwork[];
  composeProjects: DiscoveredComposeProject[];
  nginxSites: DiscoveredNginxSite[];
}

/** 一条命令的结果。 */
export interface RunCommandView {
  key: string;
  status: CommandStatus;
  exitCode: number | null;
  failureKind: FailureKind | null;
  itemCount: number;
  stderrExcerpt: string | null;
}

/** 一条差异。 */
export interface ChangeView {
  resourceType: ResourceType;
  changeType: ChangeType;
  naturalKey: string;
  displayName: string;
  changedFields: Record<string, { from: string; to: string }> | null;
}

/** 一轮发现的详情。 */
export interface DiscoveryRunView {
  id: number;
  serverId: number;
  status: RunStatus;
  startedAt: string;
  finishedAt: string | null;
  triggerSource: string;
  triggeredBy: string;
  counts: Record<string, number>;
  commands: RunCommandView[];
  changes: ChangeView[];
}

/** 轮次列表项。 */
export interface RunSummaryView {
  id: number;
  status: RunStatus;
  startedAt: string;
  finishedAt: string | null;
  triggerSource: string;
  triggeredBy: string;
}

/** 触发发现后的响应（**202**）。 */
export interface TriggerResponse {
  /** ⚠️ 前端**据此轮询**。 */
  runId: number;
  status: RunStatus;
  startedAt: string;
}

/** 容器 + 行标识（**操作端点用行 id**）。 */
export interface ResourceContainerRef {
  /** ⚠️ **操作端点的路径参数**（不是 Docker 的 64 位 id）。 */
  rowId: number;
  serverId: number;
  container: DiscoveredContainer;
}

/**
 * 一条进程（`04-api-contract` §3.7）。
 *
 * ⚠️ **进程不落库**（`00-scope` D6）—— 每拉一次都是一份**新的即时快照**，
 * 因此没有「第 2 页」，`pid` 也可能在两次拉取之间指向另一个进程。
 */
export interface ProcessEntry {
  pid: number;
  /** ⚠️ 可能是**数字 uid**（用户名查不到时 `ps` 就给数字）。 */
  user: string;
  /** 命令行（`ps` 的 `args`，**含参数**）。 */
  command: string;
  /** ⚠️ 可为 `null` —— 「采不到」与「是 0%」是两件事。 */
  cpuPct: number | null;
  /** ⚠️ 可为 `null`，同上。 */
  memPct: number | null;
}

/**
 * 进程快照（**不是分页结果**）。
 *
 * ⚠️ `truncated` 必须展示：`ps … | head N` 会截断，
 * 用户不知道「这不是全部」时会以为「那个进程不见了」。
 */
export interface ProcessListView {
  serverId: number;
  /** 本次最多返回多少条。 */
  limit: number;
  /** **是否被截断**（实际进程数超过 `limit`）。 */
  truncated: boolean;
  processes: ProcessEntry[];
}

/**
 * 一次操作的结果。
 *
 * ⚠️ `stdout` / `stderr` **原样返回，不脱敏** —— 与 M10 同源：
 * **「日志里不留」与「不还给本人」是两件事**。
 */
export interface OperationOutcome {
  containerRowId: number | null;
  action: string;
  exitCode: number;
  stdout: string;
  stderr: string;
  durationMs: number;
}

/** 容器操作的动作。 */
export type OperationAction =
  | "START"
  | "STOP"
  | "RESTART"
  | "REMOVE"
  | "REBUILD"
  | "CLEAN"
  | "LOGS"
  | "INSPECT"
  | "PROCESSES";

/** 跨服务器容器列表的筛选条件（**与后端 `ResourceController.containers` 逐字对应**）。 */
export interface ContainerListQuery {
  serverId?: number;
  /**
   * ⚠️ **单值** —— 后端按单值解析，多值会被判非法并返回 400
   * （与 M06–M10 同一处理）。
   */
  state?: ContainerState;
  keyword?: string;
  pageNumber?: number;
  pageSize?: number;
}

/** 跨服务器应用列表的筛选条件。 */
export interface ApplicationListQuery {
  serverId?: number;
  /** 项目标识 —— 非空时是「某个项目下的应用」（项目详情页的 Tab 用）。 */
  projectId?: number;
  keyword?: string;
  pageNumber?: number;
  pageSize?: number;
}
