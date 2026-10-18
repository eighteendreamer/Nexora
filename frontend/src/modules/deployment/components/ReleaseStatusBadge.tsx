/**
 * 发布状态 badge（`07` §8.2 —— 发布列表 / 详情两处以上出现才抽）。
 *
 * ⚠️ 文案与色调都来自 `lib/deploy-display.ts`（**单一来源**）——
 * 本组件不做第二套映射（否则「列表说待审批、详情说待审」这类不一致迟早出现）。
 */
import { Badge } from "@/components/ui/badge";

import { DEPLOY_TONE_CLASS, formatReleaseStatus, releaseStatusTone } from "../lib/deploy-display";
import type { ReleaseStatus } from "../types";

/**
 * 发布状态徽标。
 *
 * @param props.status 状态（八态）
 * @param props.className 额外类名
 */
export function ReleaseStatusBadge({
  status,
  className,
}: {
  status: ReleaseStatus;
  className?: string;
}) {
  return (
    <Badge variant="outline" className={className}>
      <span className={DEPLOY_TONE_CLASS[releaseStatusTone(status)]}>
        {formatReleaseStatus(status)}
      </span>
    </Badge>
  );
}
