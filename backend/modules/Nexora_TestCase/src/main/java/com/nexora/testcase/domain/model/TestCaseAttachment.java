package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 用例附件聚合根（<strong>只登记元数据，不做文件上传</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §8。与 M07 的 {@code requirement_attachment} 同源。
 *
 * <p><strong>三条安全规则</strong>（库层已用 CHECK 表达，M09 照抄）：
 *
 * <table border="1">
 *   <caption>附件状态与 storageKey 的约束</caption>
 *   <tr><th>#</th><th>规则</th><th>违反的后果</th></tr>
 *   <tr><td>1</td><td>{@code READY} 时 {@code storageKey} <strong>必须非空</strong></td>
 *       <td><strong>一个用户以为存在、实际打不开的附件</strong>。
 *           这类缺陷<strong>不会在任何代码路径上报错</strong>，
 *           只在用户点击下载时表现为「文件不存在」</td></tr>
 *   <tr><td>2</td><td>{@code FAILED} 时 {@code storageKey} <strong>必须为空</strong></td>
 *       <td>失败就没产生文件，留一个键会让重试路径读到脏值</td></tr>
 *   <tr><td>3</td><td>{@code uploadStatus} 三取值合法</td><td>库层拒绝</td></tr>
 * </table>
 *
 * <p><strong>为什么没有 {@code metadata} / {@code jsonb} 列</strong>（§8.3）：
 * 附件的元数据（文件名、大小、类型）<strong>已经被结构化列表达</strong>。
 * 再加一个 {@code metadata} jsonb 会变成「<strong>任何东西都能塞进去</strong>」的通道，
 * 而它的内容<strong>没有契约、没有校验、没有类型</strong>。
 *
 * <p><strong>已知的信任缺口</strong>：{@link #confirm} 时
 * <strong>不校验对象是否真的存在</strong>（那需要 M19 的 {@code exists} 接口，尚未交付）。
 * 影响限于「某个附件下载失败」，不是安全问题
 * （{@code storage_key} 是随机生成的，猜不到）。
 */
public class TestCaseAttachment {

    /** 文件名上限（与库层 {@code varchar(256)} 一致）。 */
    public static final int MAX_FILE_NAME_LENGTH = 256;

    /** MIME 类型上限（与库层 {@code varchar(128)} 一致）。 */
    public static final int MAX_CONTENT_TYPE_LENGTH = 128;

    /** 对象存储键上限（与库层 {@code varchar(512)} 一致）。 */
    public static final int MAX_STORAGE_KEY_LENGTH = 512;

    private final Long id;
    private final long tenantId;
    private final long testCaseId;

    private final String fileName;
    private final long fileSize;
    private final String contentType;

    private String storageKey;
    private UploadStatus uploadStatus;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private long version;

    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TestCaseAttachment(
            Long id,
            long tenantId,
            long testCaseId,
            String fileName,
            long fileSize,
            String contentType,
            String storageKey,
            UploadStatus uploadStatus,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.testCaseId = testCaseId;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.contentType = contentType;
        this.storageKey = storageKey;
        this.uploadStatus = uploadStatus;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 登记附件元数据（<strong>状态恒为 {@link UploadStatus#PENDING}</strong>）。
     *
     * <p>此时 {@code storageKey} 为空——前端拿到本记录后自行上传到 M19 Storage，
     * 再回调 {@link #confirm}。
     *
     * @param tenantId    租户标识
     * @param testCaseId  所属用例
     * @param fileName    原文件名（1–256 字符，不得含路径分隔符）
     * @param fileSize    字节数（{@code >= 0}）
     * @param contentType MIME 类型，可空
     * @param operator    操作人账号标识
     * @param now         当前时间
     * @return 新附件记录
     */
    public static TestCaseAttachment register(
            long tenantId,
            long testCaseId,
            String fileName,
            long fileSize,
            String contentType,
            String operator,
            Instant now) {
        if (tenantId <= 0 || testCaseId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件必须归属某个租户与用例：tenantId=" + tenantId
                            + "、testCaseId=" + testCaseId);
        }
        if (fileSize < 0) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_SIZE_INVALID,
                    "附件大小不能为负数：fileSize=" + fileSize);
        }
        Objects.requireNonNull(now, "当前时间不能为空");
        return new TestCaseAttachment(
                null, tenantId, testCaseId,
                requireFileName(fileName), fileSize, normalizeContentType(contentType),
                null, UploadStatus.PENDING, 0L, now, operator, now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * @return 重建的附件
     */
    @SuppressWarnings("ParameterNumber")
    public static TestCaseAttachment restore(
            Long id, long tenantId, long testCaseId, String fileName, long fileSize,
            String contentType, String storageKey, UploadStatus uploadStatus, long version,
            Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        return new TestCaseAttachment(id, tenantId, testCaseId, fileName, fileSize,
                contentType, storageKey, uploadStatus, version,
                createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 确认上传完成（{@code PENDING → READY}）。
     *
     * <p><strong>{@code storageKey} 必填</strong>——这是安全规则 1 在领域层的表达。
     *
     * @param newStorageKey 对象存储键
     * @param operator      操作人
     * @param now           当前时间
     */
    public void confirm(String newStorageKey, String operator, Instant now) {
        uploadStatus.requireTransitionTo(UploadStatus.READY);
        if (newStorageKey == null || newStorageKey.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_WRITABLE,
                    "确认上传完成时必须提供对象存储键（否则会产生一个打不开的附件）");
        }
        String trimmed = newStorageKey.trim();
        if (trimmed.length() > MAX_STORAGE_KEY_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "对象存储键不能超过 " + MAX_STORAGE_KEY_LENGTH + " 个字符");
        }
        this.storageKey = trimmed;
        this.uploadStatus = UploadStatus.READY;
        touch(operator, now);
    }

    /**
     * 标记上传失败（{@code PENDING → FAILED}）。
     *
     * <p>失败时<strong>清空 {@code storageKey}</strong>——安全规则 2。
     *
     * @param operator 操作人
     * @param now      当前时间
     */
    public void markFailed(String operator, Instant now) {
        uploadStatus.requireTransitionTo(UploadStatus.FAILED);
        this.storageKey = null;
        this.uploadStatus = UploadStatus.FAILED;
        touch(operator, now);
    }

    /**
     * 重试（{@code FAILED → PENDING}）。
     *
     * @param operator 操作人
     * @param now      当前时间
     */
    public void retry(String operator, Instant now) {
        uploadStatus.requireTransitionTo(UploadStatus.PENDING);
        this.storageKey = null;
        this.uploadStatus = UploadStatus.PENDING;
        touch(operator, now);
    }

    // ── 供仓储写库使用 ──────────────────────────────────────────

    /**
     * 记录一次持久化完成（由仓储在 UPDATE 后调用）。
     *
     * @param newVersion 写库后的版本号
     */
    public void onPersisted(long newVersion) {
        this.version = newVersion;
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    private void touch(String operator, Instant now) {
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    /**
     * 校验文件名。
     *
     * <p><strong>拒绝路径分隔符与控制字符</strong>：文件名会被写入
     * {@code Content-Disposition} 响应头，含 {@code \r\n} 的文件名可以
     * <strong>注入额外的响应头</strong>（HTTP 响应拆分）。这是本模块
     * 少数几个<strong>真正的安全校验</strong>之一，不是格式洁癖。
     *
     * @param fileName 原文件名
     * @return 校验后的文件名
     */
    private static String requireFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NAME_INVALID, "附件文件名不能为空");
        }
        String trimmed = fileName.trim();
        if (trimmed.length() > MAX_FILE_NAME_LENGTH) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NAME_INVALID,
                    "附件文件名不能超过 " + MAX_FILE_NAME_LENGTH + " 个字符");
        }
        if (trimmed.indexOf('/') >= 0 || trimmed.indexOf('\\') >= 0) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NAME_INVALID,
                    "附件文件名不能包含路径分隔符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_CASE_ATTACHMENT_NAME_INVALID,
                        "附件文件名不能包含控制字符");
            }
        }
        return trimmed;
    }

    private static String normalizeContentType(String contentType) {
        if (contentType == null) {
            return null;
        }
        String trimmed = contentType.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_CONTENT_TYPE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "MIME 类型不能超过 " + MAX_CONTENT_TYPE_LENGTH + " 个字符");
        }
        return trimmed;
    }

    // ── 访问器 ──────────────────────────────────────────────────

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属用例 */
    public long testCaseId() {
        return testCaseId;
    }

    /** @return 原文件名 */
    public String fileName() {
        return fileName;
    }

    /** @return 字节数 */
    public long fileSize() {
        return fileSize;
    }

    /** @return MIME 类型，可空 */
    public String contentType() {
        return contentType;
    }

    /** @return 对象存储键；上传完成前为空（**不得进事件载荷**） */
    public String storageKey() {
        return storageKey;
    }

    /** @return 上传状态 */
    public UploadStatus uploadStatus() {
        return uploadStatus;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }
}
