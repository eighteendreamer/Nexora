package com.nexora.artifact.domain.model;

/**
 * 文件类制品的 7 种类型（上游 §26 的 8 种格式减去 Docker Image）。
 *
 * <h2>⚠️ 这是「登记者的声明」，不是平台嗅探的结果</h2>
 * <p>平台**不解析**文件内容（不读 JAR 的 manifest、不读 DEB 的控制段）——
 * 每种格式一个库，且都不是本模块的业务（`00` §三）。
 * <p>因此「声明值与扩展名不一致」**只提示不拒绝**（`04` 的 `warnings`）：
 * CI 产物常常扩展名与实际内容不一致。
 */
public enum FileType {

    /** Java 归档（`.jar`）。 */
    JAR,

    /** ZIP 归档。 */
    ZIP,

    /** TAR 归档（含 `.tar.gz` / `.tgz`）。 */
    TAR,

    /** 无扩展名的可执行文件。 */
    BINARY,

    /** Android 安装包。 */
    APK,

    /** Debian 安装包。 */
    DEB,

    /** RPM 安装包。 */
    RPM;

    /**
     * 解析（大小写不敏感 —— 扩展名常见大写）。
     *
     * @param raw 原始值（可空）
     * @return 枚举或 {@code null}（空表示「没给」）
     * @throws com.nexora.core.common.exception.NexoraException 值非法（400）
     */
    public static FileType parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.artifact.domain.ArtifactErrorCode.ARTIFACT_FILE_TYPE_INVALID,
                    "文件类型必须是 JAR / ZIP / TAR / BINARY / APK / DEB / RPM 之一，实际：" + raw);
        }
    }
}
