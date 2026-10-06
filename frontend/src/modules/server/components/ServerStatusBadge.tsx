/**
 * 在线状态徽章。
 *
 * ## ⚠️⚠️ 「未知」是**灰色**，且不是「离线」
 *
 * `00-scope.md` §1.4 与 `02-domain-model.md` §2.2：
 * `UNKNOWN` 是「**还没探测过**」，`OFFLINE` 是「**探测了，连不上**」。
 *
 * 把 `UNKNOWN` 显示成 `OFFLINE` 会让用户以为「服务器挂了」，
 * 从而去重启一台其实好好的机器 —— 而新建的服务器**恒为 `UNKNOWN`**
 * （还没测过），所以这个误判在「刚登记完」时必然发生。
 *
 * ## ⚠️ 不认识的取值原样展示
 *
 * 后端将来新增状态时，界面应该显示「有个我没见过的状态」，
 * 而不是让用户以为加载失败（与 M09 的徽章同一处理）。
 */
import { Badge } from "@/components/ui/badge";

import { ONLINE_STATUS_META } from "../lib/server-format";
import type { OnlineStatus } from "../types";

/** 已知状态集合（用于判断取值是否认识）。 */
const KNOWN: ReadonlySet<string> = new Set<OnlineStatus>(["ONLINE", "OFFLINE", "UNKNOWN"]);

/**
 * 在线状态徽章。
 *
 * @param props.status 状态字符串（后端返回的是 `string`，不保证在已知集合内）
 */
export function ServerStatusBadge({ status }: { status: string }) {
  const known = KNOWN.has(status);
  const meta = known ? ONLINE_STATUS_META[status as OnlineStatus] : null;

  return (
    <Badge
      variant="outline"
      className={meta ? meta.className : "border-border bg-muted text-muted-foreground"}
      title={meta ? meta.title : `前端不认识的状态取值：${status}`}
    >
      {meta ? meta.label : status}
    </Badge>
  );
}
