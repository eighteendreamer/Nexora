import { Badge } from "@/components/ui/badge";

import { ACTOR_TYPE_LABELS, type ActorType } from "../types";

/**
 * 操作人单元格：操作人标识 + 主体类型徽标。
 *
 * `operatorId` 为 null 时显示 `—` 而**不是空白**：`actorType = ANONYMOUS`
 * （登录失败、未认证回调等）本来就没有操作人，这是正常情况而非采集缺陷。
 * 空白会让人以为「这条记录有问题」，`—` 加上悬浮说明才说得清。
 */
export function AuditActorCell({
  actorType,
  operatorId,
}: {
  actorType: ActorType;
  operatorId: string | null;
}) {
  return (
    <span className="flex items-center gap-2">
      <span
        className={operatorId === null ? "text-muted-foreground" : "font-mono text-xs"}
        title={
          operatorId === null
            ? "匿名调用（actorType = ANONYMOUS）：登录失败等未认证场景本来就没有操作人，不是采集缺陷"
            : undefined
        }
      >
        {operatorId ?? "—"}
      </span>
      <Badge variant="outline" className="font-normal">
        {ACTOR_TYPE_LABELS[actorType]}
      </Badge>
    </span>
  );
}
