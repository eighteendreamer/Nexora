package com.nexora.artifact.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Artifact 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 20 个**）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— <strong>请求写错了</strong>（形状 / 载荷缺失 / 字节没到齐）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 版本已存在 / 类型锁定 / 已删除 / 乐观锁）；</li>
 *   <li>{@code 502} —— <strong>平台缺模块</strong>（M19 未启用）——
 *       ⚠️ 与 400 分开：用户改不了它，下一步动作是找管理员（{@code MEMORY.md} 4.5）。</li>
 * </ul>
 *
 * <h2>⚠️ 不做成错误码的三件事（{@code 02} §六）</h2>
 * <ol>
 *   <li><strong>没有可清理的制品</strong> → {@code 200 + purged:0}（正常但没数据）；</li>
 *   <li><strong>制品已过期</strong> → 状态位 {@code expired}（它仍可用）；</li>
 *   <li><strong>fileType 与扩展名不一致</strong> → {@code warnings}（只提示不拒绝）。</li>
 * </ol>
 */
public enum ArtifactErrorCode implements NexoraError {

    // ── 仓库（4 码）────────────────────────────────────────────
    /** 仓库不存在（或不属于本租户 —— **刻意不区分**）。 */
    ARTIFACT_REPOSITORY_NOT_FOUND("ARTIFACT_REPOSITORY_NOT_FOUND", "制品仓库不存在", HttpStatus.NOT_FOUND),
    /** 租户内仓库重名。 */
    ARTIFACT_REPOSITORY_NAME_DUPLICATE(
            "ARTIFACT_REPOSITORY_NAME_DUPLICATE", "已存在同名制品仓库", HttpStatus.CONFLICT),
    /** 对**停用**仓库登记新制品（已登记的仍可读 / 可下载）。 */
    ARTIFACT_REPOSITORY_DISABLED(
            "ARTIFACT_REPOSITORY_DISABLED", "该仓库已停用（不再接受新制品）", HttpStatus.CONFLICT),
    /** 试图改仓库类型（**建时定死** —— 一个仓库里混 OCI 与文件会让「怎么下载」没有统一答案）。 */
    ARTIFACT_REPOSITORY_KIND_LOCKED(
            "ARTIFACT_REPOSITORY_KIND_LOCKED", "仓库类型建后不可改（请新建一个仓库）",
            HttpStatus.CONFLICT),

    // ── 制品（3 码）────────────────────────────────────────────
    /** 制品不存在（含已软删 / 跨租户）。 */
    ARTIFACT_NOT_FOUND("ARTIFACT_NOT_FOUND", "制品不存在", HttpStatus.NOT_FOUND),
    /** 同仓库同版本已存在（**版本不可覆盖** —— 要改内容就发新版本）。 */
    ARTIFACT_VERSION_EXISTS(
            "ARTIFACT_VERSION_EXISTS", "该仓库下已存在这个版本（版本不可覆盖，请发新版本）",
            HttpStatus.CONFLICT),
    /** 对已删除制品再删（「谁删的」是事实，重复删除不算成功）。 */
    ARTIFACT_ALREADY_DELETED("ARTIFACT_ALREADY_DELETED", "该制品已被删除", HttpStatus.CONFLICT),

    // ── 形状（5 码）────────────────────────────────────────────
    /** 仓库名形状非法。 */
    ARTIFACT_NAME_INVALID(
            "ARTIFACT_NAME_INVALID", "名称不合法（非空、≤64 字符、无控制字符）", HttpStatus.BAD_REQUEST),
    /** 版本号形状非法。 */
    ARTIFACT_VERSION_INVALID(
            "ARTIFACT_VERSION_INVALID",
            "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符",
            HttpStatus.BAD_REQUEST),
    /** sha256 形状非法（必须 64 位 hex）。 */
    ARTIFACT_CHECKSUM_INVALID(
            "ARTIFACT_CHECKSUM_INVALID", "校验和必须是 64 位十六进制（sha256）", HttpStatus.BAD_REQUEST),
    /** 大小越界。 */
    ARTIFACT_SIZE_INVALID("ARTIFACT_SIZE_INVALID", "文件大小越界", HttpStatus.BAD_REQUEST),
    /** 文件类型不在 7 种里 / FILE 缺类型。 */
    ARTIFACT_FILE_TYPE_INVALID(
            "ARTIFACT_FILE_TYPE_INVALID",
            "文件类型必须是 JAR / ZIP / TAR / BINARY / APK / DEB / RPM 之一",
            HttpStatus.BAD_REQUEST),

    // ── 载荷一致性（3 码）──────────────────────────────────────
    /** OCI 坐标形状非法（4 段）。 */
    ARTIFACT_OCI_COORDINATE_INVALID(
            "ARTIFACT_OCI_COORDINATE_INVALID",
            "OCI 坐标需要 registry / project / repository / tag 四段且不含空白",
            HttpStatus.BAD_REQUEST),
    /** 制品类型与仓库类型不一致。 */
    ARTIFACT_KIND_MISMATCH(
            "ARTIFACT_KIND_MISMATCH", "制品类型与仓库类型不一致（OCI 仓库只收镜像坐标）",
            HttpStatus.BAD_REQUEST),
    /** `FILE` 缺 `storageKey`。 */
    ARTIFACT_STORAGE_KEY_REQUIRED(
            "ARTIFACT_STORAGE_KEY_REQUIRED", "文件类制品必须带存储键（先上传再登记）",
            HttpStatus.BAD_REQUEST),

    // ── 存储（2 码）────────────────────────────────────────────
    /** 字节没到齐（`findSnapshot` 的 `isReady()` 为假）。 */
    ARTIFACT_STORAGE_NOT_READY(
            "ARTIFACT_STORAGE_NOT_READY",
            "对象存储里还没有这个文件的完整字节（先完成上传再登记）",
            HttpStatus.BAD_REQUEST),
    /** **M19 模块缺失**（平台侧问题）。 */
    ARTIFACT_STORAGE_UNAVAILABLE(
            "ARTIFACT_STORAGE_UNAVAILABLE", "对象存储模块当前不可用（平台侧问题，请联系管理员）",
            HttpStatus.BAD_GATEWAY),

    // ── 溯源与配置（3 码）──────────────────────────────────────
    /** `sourceRunId` 不存在 / 跨租户。 */
    ARTIFACT_SOURCE_RUN_NOT_FOUND(
            "ARTIFACT_SOURCE_RUN_NOT_FOUND", "来源构建运行不存在或不属于本租户", HttpStatus.NOT_FOUND),
    /** 保留期越界。 */
    ARTIFACT_RETENTION_INVALID(
            "ARTIFACT_RETENTION_INVALID", "保留天数必须在 0（永久）到上限之间", HttpStatus.BAD_REQUEST),
    /** 乐观锁冲突（**仓库**的 PATCH）。 */
    ARTIFACT_VERSION_CONFLICT(
            "ARTIFACT_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ArtifactErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
