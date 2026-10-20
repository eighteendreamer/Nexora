package com.nexora.artifact.domain.model;

/**
 * 制品的两种类型（{@code 02} §3.1 —— 与仓库的 `kind` **必须一致**，`02` §3.3 不变式 5）。
 *
 * <h2>⚠️ 这个区分决定「怎么下载」</h2>
 * <ul>
 *   <li>{@link #FILE} —— 字节在 M19 对象存储里，本模块只记 `storageKey`；</li>
 *   <li>{@link #OCI} —— 字节在 Harbor 里，本模块只记**坐标**（`01` D203：不自建 registry）。</li>
 * </ul>
 * ⚠️ 因此**一个仓库里不能混两种**（`01` D207 / `ARTIFACT_REPOSITORY_KIND_LOCKED`）。
 */
public enum ArtifactKind {

    /** OCI 镜像（只记坐标 —— registry / project / repository / tag）。 */
    OCI,

    /** 文件制品（JAR / ZIP / TAR / BINARY / APK / DEB / RPM）。 */
    FILE;

    /**
     * 是否文件类（决定要不要 `storageKey` / `fileType`）。
     *
     * @return {@code true} 表示 FILE
     */
    public boolean isFile() {
        return this == FILE;
    }

    /**
     * 解析（大小写不敏感；空 / 未知 → {@code null}，由调用方给「必填」或「非法」的专属消息）。
     *
     * <p>⚠️ 与 M15 的 `ProtectionLevel.parseOrNull` 同一手法：**不在这里抛异常** ——
     * 「没填」与「填了个不存在的值」在 API 上应是两种消息（前者说「必填」，
     * 后者说「只能是 OCI 或 FILE」），而本方法看不到是哪种。
     *
     * @param raw 原始值（可空）
     * @return 枚举或 {@code null}
     */
    public static ArtifactKind parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (ArtifactKind kind : values()) {
            if (kind.name().equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
