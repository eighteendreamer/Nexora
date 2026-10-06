/**
 * 环境徽章。
 *
 * ## ⚠️ `PROD` 必须醒目
 *
 * 它是本模块唯一「**删除需要二次确认**」的环境
 * （`02-domain-model.md` 不变式 #5），而删除确认框里也会再提示一次。
 * 让 `PROD` 在列表里一眼可辨，用户就不会在「以为在删测试机」时删掉生产机。
 *
 * ## ⚠️ 不认识的取值原样展示（同状态徽章）
 */
import { Badge } from "@/components/ui/badge";

import { ENVIRONMENT_META } from "../lib/server-format";
import type { ServerEnvironment } from "../types";

/** 已知环境集合。 */
const KNOWN: ReadonlySet<string> = new Set<ServerEnvironment>(["DEV", "STAGING", "PROD"]);

/**
 * 环境徽章。
 *
 * @param props.environment 环境字符串
 */
export function ServerEnvironmentBadge({ environment }: { environment: string }) {
  const known = KNOWN.has(environment);
  const meta = known ? ENVIRONMENT_META[environment as ServerEnvironment] : null;

  return (
    <Badge
      variant="outline"
      className={meta ? meta.className : "border-border bg-muted text-muted-foreground"}
    >
      {meta ? meta.label : environment}
    </Badge>
  );
}
