/**
 * 类型 / 状态徽标（列表与详情两处以上出现才抽 —— `07` §7.2）。
 *
 * ⚠️ 文案与色调都来自 `lib/artifact-display.ts`（**单一来源**）——
 * 本组件不做第二套映射（否则「列表说已过期、详情说正常」这类不一致迟早出现）。
 */
import { Badge } from "@/components/ui/badge";

import {
  ARTIFACT_TONE_CLASS,
  artifactStatusTone,
  formatArtifactStatus,
  formatKind,
} from "../lib/artifact-display";
import type { ArtifactFileType, ArtifactKind, ArtifactStatus } from "../types";

/**
 * 类型徽标（`FILE` 显示具体格式，`OCI` 显示 `OCI`）。
 *
 * @param props.kind     类型
 * @param props.fileType 文件类型（`OCI` 为 null）
 * @param props.className 额外类名
 */
export function ArtifactTypeBadge({
  kind,
  fileType,
  className,
}: {
  kind: ArtifactKind;
  fileType: ArtifactFileType | null;
  className?: string;
}) {
  return (
    <Badge variant="outline" className={className}>
      <span className={kind === "OCI" ? ARTIFACT_TONE_CLASS.info : ARTIFACT_TONE_CLASS.muted}>
        {formatKind(kind, fileType)}
      </span>
    </Badge>
  );
}

/**
 * 状态徽标（⚠️ 过期不是状态 —— 它由 `expired` 位叠加在 `AVAILABLE` 上）。
 *
 * @param props.status    状态
 * @param props.expired   是否已过期
 * @param props.className 额外类名
 */
export function ArtifactStatusBadge({
  status,
  expired,
  className,
}: {
  status: ArtifactStatus;
  expired: boolean;
  className?: string;
}) {
  return (
    <Badge variant="outline" className={className}>
      <span className={ARTIFACT_TONE_CLASS[artifactStatusTone(status, expired)]}>
        {formatArtifactStatus(status, expired)}
      </span>
    </Badge>
  );
}
