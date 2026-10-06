/**
 * Nexora_Resource 的格式化与错误识别辅助。
 *
 * ## ⚠️⚠️ 本文件最要紧的一条：**值对象在 JSON 里是纯字符串**
 *
 * 本模块**直接返回领域读模型**（不是专门 DTO），因此后端给单值包装类型加了
 * `@JsonValue` —— `containerId` / `name` / `imageRef` / `appKey` 在响应里是
 * **字符串**，不是 `{ value: "…" }`。
 * 后端有一条 `ValueObjectJsonShapeTest` 守着这个形状。
 *
 * ## ⚠️⚠️ 但 `state` 是**大写枚举名**（与契约文档写的不一样）
 *
 * 后端 `ContainerState` **刻意没有** `@JsonValue`（它有 `ValueObjectJsonShapeTest`
 * 的一条断言 `"state":"RUNNING"` 守着），而 `04-api-contract.md` §3.3 的示例写的是
 * 小写 `"running"` —— **以实现为准**（契约那处已回写修正）。
 * 其余枚举（`RunStatus` / `CommandStatus` / `FailureKind` / `ChangeType` / `ResourceType`）
 * 是后端用 `.code()` 拼成字符串下发的，**本来就只有大写一种形态**。
 *
 * ## ⚠️ 为什么模块错误码比对**字面量**
 *
 * `@/lib/api-client` 的 `ERROR_CODE` 是**平台通用**的那一组，
 * 里面**没有**模块级错误码（`RESOURCE_*` 属于本模块）。
 * ⚠️ 但 `CONFIRMATION_REQUIRED` **在**那一组里 —— 因为它是**平台**的 428 语义，
 * 不是 M11 发明的（M10 曾在这里踩过：新造一个 `SERVER_CONFIRMATION_REQUIRED`
 * 会让同一个 428 有两个 `code`，前端要写两套分支）。
 *
 * ## ⚠️ 跨进程契约的边界上**不用类型断言**
 *
 * {@link conflictSnapshot} / {@link operationFailureData} / {@link discoveryInProgressData}
 * 逐字段校验类型，任何一项不符即返回 `null`（调用方退回更保守的路径）。
 * 断言会让「后端改了形状」变成一个**不报错**的坏值。
 */

import { ApiError, ERROR_CODE } from "@/lib/api-client";

import type {
  ChangeType,
  CommandStatus,
  ContainerState,
  FailureKind,
  PublishedPort,
  ResourceType,
  RunStatus,
} from "../types";

/** 乐观锁冲突（409）。 */
export const RESOURCE_VERSION_CONFLICT = "RESOURCE_VERSION_CONFLICT";

/** 已有一次发现在进行中（409，`data` 带 `runId`）。 */
export const RESOURCE_DISCOVERY_IN_PROGRESS = "RESOURCE_DISCOVERY_IN_PROGRESS";

/** 命令退出码非 0（502，`data` 带 `exitCode` 与 `stderrExcerpt`）。 */
export const RESOURCE_OPERATION_FAILED = "RESOURCE_OPERATION_FAILED";

/** 非 Compose 容器不能重建（400）。 */
export const RESOURCE_NOT_COMPOSE_MANAGED = "RESOURCE_NOT_COMPOSE_MANAGED";

/** 容器名 / 工作目录不匹配白名单（400）。 */
export const RESOURCE_UNSAFE_NAME = "RESOURCE_UNSAFE_NAME";

/** 关联的目标项目不存在或不可见（400）。 */
export const RESOURCE_PROJECT_NOT_FOUND = "RESOURCE_PROJECT_NOT_FOUND";

/** 服务器不可达（502）。 */
export const RESOURCE_SERVER_UNREACHABLE = "RESOURCE_SERVER_UNREACHABLE";

/** 操作超时（504）。 */
export const RESOURCE_OPERATION_TIMEOUT = "RESOURCE_OPERATION_TIMEOUT";

/** 资源不存在（404）。 */
export const RESOURCE_NOT_FOUND = "RESOURCE_NOT_FOUND";

/** 发现轮次不存在（404）。 */
export const RESOURCE_DISCOVERY_NOT_FOUND = "RESOURCE_DISCOVERY_NOT_FOUND";

/** 版本冲突时服务端带回的现状快照。 */
export interface ConflictSnapshot {
  version: number;
}

/** 命令失败时服务端带回的现场。 */
export interface OperationFailureData {
  exitCode: number;
  stderrExcerpt: string | null;
}

/** 「已有发现在跑」时服务端带回的现场。 */
export interface DiscoveryInProgressData {
  runId: number;
  startedAt: string | null;
}

/**
 * 判断一个错误是否为版本冲突（409）。
 *
 * @param error 捕获到的错误
 * @returns 是版本冲突返回 `true`
 */
export function isVersionConflict(error: unknown): boolean {
  return error instanceof ApiError && error.code === RESOURCE_VERSION_CONFLICT;
}

/**
 * 判断一个错误是否为「需要二次确认」（428）。
 *
 * ⚠️ 用**平台**的 `CONFIRMATION_REQUIRED`，不是 `RESOURCE_CONFIRMATION_REQUIRED`
 * —— 后者不存在（`04-api-contract` §四）。
 *
 * @param error 捕获到的错误
 * @returns 需要二次确认返回 `true`
 */
export function isConfirmationRequired(error: unknown): boolean {
  return error instanceof ApiError && error.code === ERROR_CODE.CONFIRMATION_REQUIRED;
}

/**
 * 判断一个错误是否为「已有一次发现在进行中」（409）。
 *
 * ⚠️ 它不是失败：`data` 里带 `runId`，前端**可以直接开始轮询那一次**，
 * 而不是弹「请稍后再试」让用户干等。
 *
 * @param error 捕获到的错误
 * @returns 是「进行中」返回 `true`
 */
export function isDiscoveryInProgress(error: unknown): boolean {
  return error instanceof ApiError && error.code === RESOURCE_DISCOVERY_IN_PROGRESS;
}

/**
 * 判断一个错误是否为「命令在被管的机器上失败了」（502）。
 *
 * @param error 捕获到的错误
 * @returns 是操作失败返回 `true`
 */
export function isOperationFailed(error: unknown): boolean {
  return error instanceof ApiError && error.code === RESOURCE_OPERATION_FAILED;
}

/**
 * 判断一个错误是否为「非 Compose 容器不能重建」（400）。
 *
 * @param error 捕获到的错误
 * @returns 不能重建返回 `true`
 */
export function isNotComposeManaged(error: unknown): boolean {
  return error instanceof ApiError && error.code === RESOURCE_NOT_COMPOSE_MANAGED;
}

/**
 * 从版本冲突错误里取出现场快照（**逐字段校验形状**）。
 *
 * ⚠️ **可能取不到**：只有「服务端能确定当前版本」的那条路径才带 `data`
 * （`ResourceWriteSupport.requireVersion`）；
 * 而「更新时才发现版本已被别人改掉」那条路径**拿不到新版本**（它没读过），
 * 因此不带 `data` —— 此时本函数返回 `null`，调用方退回「请刷新后重试」。
 *
 * @param error 捕获到的错误
 * @returns 快照；形状不符或缺失时返回 `null`
 */
export function conflictSnapshot(error: unknown): ConflictSnapshot | null {
  if (!isVersionConflict(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { version } = data as Record<string, unknown>;
  if (typeof version !== "number") {
    return null;
  }
  return { version };
}

/**
 * 从 502 错误里取出失败现场（**逐字段校验形状**）。
 *
 * @param error 捕获到的错误
 * @returns 现场；形状不符时返回 `null`
 */
export function operationFailureData(error: unknown): OperationFailureData | null {
  if (!isOperationFailed(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { exitCode, stderrExcerpt } = data as Record<string, unknown>;
  if (typeof exitCode !== "number") {
    return null;
  }
  return {
    exitCode,
    stderrExcerpt: typeof stderrExcerpt === "string" ? stderrExcerpt : null,
  };
}

/**
 * 从「已有发现在跑」的 409 里取出轮次（**逐字段校验形状**）。
 *
 * @param error 捕获到的错误
 * @returns 现场；形状不符时返回 `null`
 */
export function discoveryInProgressData(error: unknown): DiscoveryInProgressData | null {
  if (!isDiscoveryInProgress(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { runId, startedAt } = data as Record<string, unknown>;
  if (typeof runId !== "number") {
    return null;
  }
  return { runId, startedAt: typeof startedAt === "string" ? startedAt : null };
}

/**
 * 容器状态的展示元数据。
 *
 * ⚠️ `UNKNOWN` **不是**「已停止」—— 它是「Docker 报了一个我们不认识的状态」。
 * 显示成「已停止」会让用户以为容器被关了，而实际可能是新版本的新状态。
 */
export const CONTAINER_STATE_META: Record<
  ContainerState,
  { label: string; className: string }
> = {
  RUNNING: {
    label: "运行中",
    className: "bg-emerald-100 text-emerald-800 border-emerald-200",
  },
  EXITED: { label: "已退出", className: "bg-slate-100 text-slate-600 border-slate-200" },
  CREATED: { label: "已创建", className: "bg-sky-100 text-sky-800 border-sky-200" },
  PAUSED: { label: "已暂停", className: "bg-amber-100 text-amber-800 border-amber-200" },
  // ⚠️ RESTARTING 用黄色：它此刻**没有在提供服务**
  RESTARTING: { label: "重启中", className: "bg-amber-100 text-amber-800 border-amber-200" },
  DEAD: { label: "已死", className: "bg-red-100 text-red-800 border-red-200" },
  REMOVING: { label: "移除中", className: "bg-amber-100 text-amber-800 border-amber-200" },
  // ⚠️ UNKNOWN 用灰色且文案明说「不认识」——它不是「已停止」
  UNKNOWN: {
    label: "未知状态",
    className: "bg-slate-100 text-slate-600 border-slate-200",
  },
};

/** 发现轮次状态的展示元数据。 */
export const RUN_STATUS_META: Record<RunStatus, { label: string; className: string }> = {
  RUNNING: { label: "进行中", className: "bg-sky-100 text-sky-800 border-sky-200" },
  SUCCEEDED: {
    label: "成功",
    className: "bg-emerald-100 text-emerald-800 border-emerald-200",
  },
  // ⚠️ PARTIAL 用黄色且**必须能点开看详情** —— 「部分成功」本身不说明任何问题
  PARTIAL: { label: "部分成功", className: "bg-amber-100 text-amber-800 border-amber-200" },
  FAILED: { label: "失败", className: "bg-red-100 text-red-800 border-red-200" },
};

/** 差异类型的展示元数据。 */
export const CHANGE_TYPE_META: Record<ChangeType, { label: string; className: string }> = {
  ADDED: { label: "新增", className: "bg-emerald-100 text-emerald-800 border-emerald-200" },
  REMOVED: { label: "消失", className: "bg-red-100 text-red-800 border-red-200" },
  CHANGED: { label: "变化", className: "bg-amber-100 text-amber-800 border-amber-200" },
};

/** 逐条命令状态的展示元数据。 */
export const COMMAND_STATUS_META: Record<CommandStatus, { label: string; className: string }> = {
  OK: { label: "成功", className: "bg-emerald-100 text-emerald-800 border-emerald-200" },
  FAILED: { label: "失败", className: "bg-red-100 text-red-800 border-red-200" },
  // ⚠️ UNPARSEABLE 与 FAILED 是两件事：命令**成功了**，只是我们不认识它的输出
  UNPARSEABLE: {
    label: "输出无法解析",
    className: "bg-amber-100 text-amber-800 border-amber-200",
  },
  // ⚠️ SKIPPED 不是失败：它**没被执行过**
  SKIPPED: { label: "未执行", className: "bg-slate-100 text-slate-600 border-slate-200" },
};

/** 资源类型的中文名。 */
export const RESOURCE_TYPE_LABELS: Record<ResourceType, string> = {
  CONTAINER: "容器",
  IMAGE: "镜像",
  VOLUME: "卷",
  NETWORK: "网络",
  COMPOSE: "Compose 项目",
  NGINX_SITE: "Nginx 站点",
};

/** 命令失败分类的说明（**分类而不是原始报错**）。 */
export const FAILURE_KIND_LABELS: Record<FailureKind, string> = {
  NOT_INSTALLED: "命令不存在（这台机器上没装）",
  PERMISSION_DENIED: "权限不足（需要 root 或加入 docker 组）",
  DAEMON_NOT_RUNNING: "守护进程没在运行",
  TIMEOUT: "执行超时",
  OTHER: "其他失败",
};

/** 发现脚本里 9 个分节的中文名（`DiscoveryCommandKey` 的取值）。 */
export const COMMAND_KEY_LABELS: Record<string, string> = {
  CONTAINERS: "容器",
  IMAGES: "镜像",
  VOLUMES: "卷",
  NETWORKS: "网络",
  COMPOSE_PROJECTS: "Compose 项目",
  NGINX_SITES: "Nginx 站点",
  SERVICES: "系统服务",
  LISTENING_PORTS: "监听端口",
  PROCESSES: "进程",
};

/**
 * 格式化时间（与 M06–M10 同形）。
 *
 * @param iso ISO 时间串，可为 `null`
 * @returns 本地时间串；缺失时返回「—」
 */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  return date.toLocaleString("zh-CN", { hour12: false });
}

/**
 * 格式化百分比。
 *
 * ⚠️ **`null` 恒返回「—」，不是 `0%`** —— 与后端「采不到 ≠ 0」同源
 * （`01-module-design` D2）。
 *
 * @param value 数值，可为 `null`
 * @param digits 小数位
 * @returns 展示串
 */
export function formatPercent(
  value: number | null | undefined,
  digits = 1,
): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return "—";
  }
  return `${value.toFixed(digits)}%`;
}

/**
 * 格式化耗时（毫秒）。
 *
 * @param ms 毫秒，可为 `null`
 * @returns 展示串
 */
export function formatDurationMs(ms: number | null | undefined): string {
  if (ms === null || ms === undefined || Number.isNaN(ms)) {
    return "—";
  }
  if (ms < 1000) {
    return `${ms} ms`;
  }
  return `${(ms / 1000).toFixed(2)} s`;
}

/**
 * 渲染一个已发布的端口。
 *
 * ## ⚠️⚠️ 宿主端口与容器端口**都要显示**
 *
 * 实测 `0.0.0.0:2222->22/tcp` 两者**不相等**。
 * 只显示一个会让用户看到「22」而不知道从外面连是哪个。
 *
 * ## ⚠️⚠️ `hostPort` 为 `null` 时显示 `rawText`
 *
 * 那是「**仅暴露、未发布**」（`Dockerfile` 里 `EXPOSE` 但没配 `-p`）——
 * 此时没有宿主端口，显示 `rawText`（如 `443/tcp`）比显示「—」更有信息量。
 *
 * ## ⚠️ 端口范围必须显示 `rawText`
 *
 * `0.0.0.0:2181-2182->2181-2182/tcp` 的机器可读值取第一个（2181），
 * 但界面显示 `2181` 会**丢掉范围信息** —— 因此范围形态一律用 `rawText`。
 *
 * @param port 端口
 * @returns 展示串
 */
export function formatPort(port: PublishedPort): string {
  if (port.hostPort === null || port.hostIp === null) {
    return port.rawText;
  }
  // ⚠️⚠️ 端口范围的判定必须用 `\d-\d`，**不能**用 `rawText.includes("-")`：
  //    每一条普通映射里都有 `->`（**箭头本身含一个连字符**），
  //    因此 `includes("-")` 对**所有**端口都为真 → 友好格式那一支**永远走不到**
  //    （它是死代码，而代码与注释说的不一致 —— 这类不一致**不报错**）。
  //    ⚠️ 由 `resource-format.test.ts` 抓到。
  if (/\d-\d/.test(port.rawText)) {
    return port.rawText;
  }
  return `${port.hostIp}:${port.hostPort} → ${port.containerPort}/${port.protocol}`;
}

/**
 * 渲染一组端口。
 *
 * @param ports 端口列表
 * @returns 展示串
 */
export function formatPorts(ports: PublishedPort[]): string {
  if (ports.length === 0) {
    return "—";
  }
  return ports.map(formatPort).join("，");
}

/**
 * 截断长标识（保留头尾）。
 *
 * ⚠️ 容器 id 是 64 位十六进制 —— 全显示会把表格撑破，
 * 只显示前 12 位又会**与 Docker 自己的截断规则重复**（且不保证唯一）。
 * 因此这里保留头 12 + 尾 4，明确表示「中间被省掉了」。
 *
 * @param value 标识
 * @param head 头部保留长度
 * @param tail 尾部保留长度
 * @returns 展示串
 */
export function shortId(value: string, head = 12, tail = 4): string {
  if (value.length <= head + tail + 1) {
    return value;
  }
  return `${value.slice(0, head)}…${value.slice(-tail)}`;
}
