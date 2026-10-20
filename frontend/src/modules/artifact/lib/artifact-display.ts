/**
 * Nexora_Artifact 的展示格式化（纯函数 —— 每个都能直测）。
 *
 * ⚠️ **时间格式化不在这里**：相对时间 / 绝对时间已上提到 `@/lib/time-format`
 * （`ROADMAP` `TD-18`，M16 交付时结清）—— 本模块是第 4 个需要它的模块，
 * 再抄一份就是第 4 份实现。
 */

import type { Artifact, ArtifactFileType, ArtifactKind, ArtifactStatus } from "../types";

/** 文件类型的展示文案（`JAR` → `JAR`；保留原始大写 —— 它是行业通用写法）。 */
export function formatFileType(fileType: ArtifactFileType | null): string {
  return fileType ?? "—";
}

/**
 * 类型列（`FILE` 显示具体格式，`OCI` 显示 `OCI`）。
 *
 * @param kind     类型
 * @param fileType 文件类型（`OCI` 为 null）
 * @returns 文案
 */
export function formatKind(kind: ArtifactKind, fileType: ArtifactFileType | null): string {
  return kind === "OCI" ? "OCI" : formatFileType(fileType);
}

/**
 * 状态文案（⚠️ **只有两态** —— 过期不是状态）。
 *
 * @param status   状态
 * @param expired  是否已过期（派生值）
 * @returns 文案
 */
export function formatArtifactStatus(status: ArtifactStatus, expired: boolean): string {
  if (status === "DELETED") {
    return "已删除";
  }
  return expired ? "已过期" : "正常";
}

/**
 * 人类可读大小（`0 B` / `1.2 KiB` / `3.4 MiB`）。
 *
 * ⚠️ `OCI` 且大小为 0 → `—`（不是 `0 B`）：坐标**不带大小**
 * （`02` §3.1：`size_bytes` 对 OCI 可为 0），显示 `0 B` 会让用户以为镜像为空。
 *
 * @param sizeBytes 字节数
 * @param kind      类型
 * @returns 文案
 */
export function formatSize(sizeBytes: number, kind: ArtifactKind): string {
  if (kind === "OCI" && sizeBytes === 0) {
    return "—";
  }
  if (sizeBytes < 1024) {
    return `${sizeBytes} B`;
  }
  const kib = sizeBytes / 1024;
  if (kib < 1024) {
    return `${trim(kib)} KiB`;
  }
  const mib = kib / 1024;
  if (mib < 1024) {
    return `${trim(mib)} MiB`;
  }
  return `${trim(mib / 1024)} GiB`;
}

/**
 * 保留期文案（`永久` / `30 天`）。
 *
 * @param retentionDays 天数（0 = 永久）
 * @returns 文案
 */
export function describeRetention(retentionDays: number): string {
  return retentionDays === 0 ? "永久" : `${retentionDays} 天`;
}

/**
 * 过期说明（⚠️ 过期**不影响可用性** —— `01` D204）。
 *
 * @param artifact 制品
 * @returns 需要展示的提示；不需要时为 `null`
 */
export function describeExpiry(artifact: Artifact): string | null {
  if (!artifact.expired) {
    return null;
  }
  return "已过期只表示「该清理了」—— 制品仍可下载，清理由管理员手动执行";
}

/**
 * 校验和的短形态（`9f2c…7788`）—— 表格里不占三行，完整值进 `title`。
 *
 * @param sha256 完整校验和
 * @returns 短形态
 */
export function shortChecksum(sha256: string): string {
  if (sha256.length <= 16) {
    return sha256;
  }
  return `${sha256.slice(0, 4)}…${sha256.slice(-4)}`;
}

/**
 * OCI 坐标的单行形态（`registry/project/repo:tag`）。
 *
 * @param artifact 制品
 * @returns 坐标；`FILE` 为 `—`
 */
export function formatOciCoordinate(artifact: Artifact): string {
  if (artifact.kind !== "OCI" || artifact.ociRegistry === null) {
    return "—";
  }
  return `${artifact.ociRegistry}/${artifact.ociProject}/${artifact.ociRepository}:${artifact.ociTag}`;
}

/** 去掉多余小数（`1.0` → `1`，`1.25` → `1.25`）。 */
function trim(value: number): string {
  return Number(value.toFixed(1)).toString();
}

/** 色调（与 M15 的 `DEPLOY_TONE_CLASS` 同一套 —— 平台内颜色语义一致）。 */
export const ARTIFACT_TONE_CLASS = {
  muted: "text-muted-foreground",
  info: "text-sky-600",
  success: "text-emerald-600",
  warning: "text-amber-600",
  danger: "text-red-600",
} as const;

export type ArtifactTone = keyof typeof ARTIFACT_TONE_CLASS;

/**
 * 状态 → 色调。
 *
 * ⚠️ **已过期用 warning（不是 danger）**：过期制品**仍可下载**（`01` D204），
 * 它不是故障，是「该清理了」。用 danger 会让用户以为它坏了。
 *
 * @param status  状态
 * @param expired 是否已过期
 * @returns 色调
 */
export function artifactStatusTone(status: ArtifactStatus, expired: boolean): ArtifactTone {
  if (status === "DELETED") {
    return "muted";
  }
  return expired ? "warning" : "success";
}

/**
 * 仓库启用态 → 色调。
 *
 * @param enabled 是否启用
 * @returns 色调
 */
export function repositoryEnabledTone(enabled: boolean): ArtifactTone {
  return enabled ? "success" : "muted";
}

/**
 * 待清理数量 → 色调（>0 醒目）。
 *
 * @param expiredCount 已过期数
 * @returns 色调
 */
export function expiredCountTone(expiredCount: number): ArtifactTone {
  return expiredCount > 0 ? "warning" : "muted";
}
