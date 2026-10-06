/**
 * 资源模块的徽章组件。
 *
 * ## ⚠️ 不认识的取值**原样展示**
 *
 * 后端将来新增状态时，界面应该显示「有个我没见过的状态」，
 * 而不是让用户以为加载失败（与 M10 的 `ServerStatusBadge` 同一处理）。
 * ⚠️ 尤其 `ContainerState`：Docker 加一个新状态是**正常演进**，
 * 而后端的 `fromCode` 会把它归成 `UNKNOWN` 并**保留原文**。
 *
 * ## ⚠️⚠️ 「未知」与「已停止」是两件事
 *
 * `UNKNOWN` 是「Docker 报了一个我们不认识的状态」，
 * 而 `EXITED` 才是「已停止」。把前者显示成后者会让用户以为容器被关了。
 */
import { Badge } from "@/components/ui/badge";

import {
  CHANGE_TYPE_META,
  COMMAND_STATUS_META,
  CONTAINER_STATE_META,
  RESOURCE_TYPE_LABELS,
  RUN_STATUS_META,
} from "../lib/resource-format";
import type {
  ChangeType,
  CommandStatus,
  ContainerState,
  ResourceType,
  RunStatus,
} from "../types";

/** 已知的容器状态集合（用于判断取值是否认识）。 */
const KNOWN_CONTAINER_STATES: ReadonlySet<string> = new Set<ContainerState>([
  "RUNNING",
  "EXITED",
  "CREATED",
  "PAUSED",
  "RESTARTING",
  "DEAD",
  "REMOVING",
  "UNKNOWN",
]);

/**
 * 容器状态徽章。
 *
 * @param props.status 状态字符串（后端返回的是 `string`，不保证在已知集合内）
 * @param props.statusText 人读状态（`Up 2 days`）—— **悬浮提示用**
 */
export function ContainerStateBadge({
  status,
  statusText,
}: {
  status: string;
  statusText?: string | null;
}) {
  const known = KNOWN_CONTAINER_STATES.has(status);
  const meta = known ? CONTAINER_STATE_META[status as ContainerState] : null;

  return (
    <Badge
      variant="outline"
      className={meta ? meta.className : "border-border bg-muted text-muted-foreground"}
      title={statusText ?? (meta ? undefined : `前端不认识的状态取值：${status}`)}
    >
      {meta ? meta.label : status}
    </Badge>
  );
}

/**
 * 发现轮次状态徽章。
 *
 * ⚠️ `PARTIAL` 必须能点开看详情 —— 「部分成功」本身不说明任何问题，
 * 用户需要知道**哪一条命令失败、为什么**。
 *
 * @param props.status 状态字符串
 */
export function RunStatusBadge({ status }: { status: string }) {
  const meta = RUN_STATUS_META[status as RunStatus];

  return (
    <Badge
      variant="outline"
      className={meta ? meta.className : "border-border bg-muted text-muted-foreground"}
      title={meta ? undefined : `前端不认识的状态取值：${status}`}
    >
      {meta ? meta.label : status}
    </Badge>
  );
}

/**
 * 逐条命令状态徽章。
 *
 * ⚠️ `SKIPPED`（未执行）与 `FAILED`（失败）是两件事；
 * `UNPARSEABLE`（命令成功但不认识输出）是第三件。
 *
 * @param props.status 状态字符串
 */
export function CommandStatusBadge({ status }: { status: string }) {
  const meta = COMMAND_STATUS_META[status as CommandStatus];

  return (
    <Badge
      variant="outline"
      className={meta ? meta.className : "border-border bg-muted text-muted-foreground"}
    >
      {meta ? meta.label : status}
    </Badge>
  );
}

/**
 * 差异类型徽章。
 *
 * @param props.changeType 变化类型
 */
export function ChangeTypeBadge({ changeType }: { changeType: ChangeType }) {
  const meta = CHANGE_TYPE_META[changeType];

  return (
    <Badge variant="outline" className={meta.className}>
      {meta.label}
    </Badge>
  );
}

/**
 * 资源类型徽章。
 *
 * @param props.resourceType 资源类型（后端返回 `string`）
 */
export function ResourceTypeBadge({ resourceType }: { resourceType: string }) {
  const label = RESOURCE_TYPE_LABELS[resourceType as ResourceType] ?? resourceType;

  return <Badge variant="secondary">{label}</Badge>;
}
