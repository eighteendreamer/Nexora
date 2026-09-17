/**
 * 配置来源徽标。
 *
 * 区分「租户覆盖」与「平台默认」——管理员据此判断自己看到的值是自己改过的，
 * 还是从平台继承来的。没有这个标记，改完配置就只能靠猜（后端决策 D24）。
 */
import { Badge } from "@/components/ui/badge";

import type { ConfigOrigin } from "../types";

const ORIGIN_TEXT: Record<ConfigOrigin, string> = {
  TENANT: "租户覆盖",
  PLATFORM_DEFAULT: "平台默认",
};

export function ConfigOriginBadge({ origin }: { origin: ConfigOrigin }) {
  // 租户覆盖用实心（更醒目：这是有人动过的值），平台默认用描边。
  return <Badge variant={origin === "TENANT" ? "default" : "outline"}>{ORIGIN_TEXT[origin]}</Badge>;
}
