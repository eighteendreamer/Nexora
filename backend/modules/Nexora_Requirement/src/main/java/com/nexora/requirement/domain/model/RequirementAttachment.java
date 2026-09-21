package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 需求附件（独立聚合，<strong>只存元数据 + 外部对象键</strong>）。
 *
 * <p>不存文件内容：M19 Storage 尚未交付（{@code 01-module-design.md} §4.4.2）。
 * 上传状态机见 {@link AttachmentStatus}。
 *
 * <p><strong>已知的信任缺口</strong>（决策 D31）：{@code PENDING → READY} 时
 * M07 <strong>不校验对象是否真的存在</strong>——那需要 M19 的 {@code exists} 接口。
 * 缺口的影响限于「某个附件下载失败」，不是安全问题。
 *
 * <p><strong>大小上限分两层</strong>（决策 D56）：
 * <ul>
 *   <li>库层 {@code ck_requirement_attachment_size}：绝对上限 100MB（防止配置被误改成 10GB）</li>
 *   <li>配置项 {@code requirement.attachment.max-size-bytes}：默认 20MB（更严），
 *       由命令服务通过 {@link #create} 的 {@code maxSizeBytes} 传入</li>
 * </ul>
 * 配置是运行期可变的，而 CHECK 是建表时固定的——两层各司其职。
 *
 * @param id           主键，未持久化时为 {@code null}
 * @param tenantId     租户标识
 * @param requirementId 所属需求
 * @param fileName     文件名（不含路径分隔符与 {@code ..}）
 * @param fileSize     字节数
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   外部对象键（<strong>不是 URL</strong>）
 * @param uploadStatus 上传状态
 * @param createdAt    创建时间
 * @param createdBy    创建人账号标识，可为 {@code null}
 * @param updatedAt    更新时间
 * @param updatedBy    更新人账号标识，可为 {@code null}
 */
public record RequirementAttachment(
        Long id,
        long tenantId,
        long requirementId,
        AttachmentFileName fileName,
        long fileSize,
        String contentType,
        StorageKey storageKey,
        AttachmentStatus uploadStatus,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 库层的绝对上限（100MB），与 {@code ck_requirement_attachment_size} 一致。 */
    public static final long ABSOLUTE_MAX_SIZE_BYTES = 104857600L;

    /**
     * 构造附件并校验不变式。
     *
     * @throws NexoraException 必填字段缺失或大小越界（绝对上限）
     */
    public RequirementAttachment {
        Objects.requireNonNull(fileName, "附件文件名不能为空");
        Objects.requireNonNull(storageKey, "对象存储键不能为空");
        Objects.requireNonNull(uploadStatus, "上传状态不能为空");
        if (tenantId <= 0 || requirementId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件必须归属某个租户与需求：tenantId=" + tenantId
                            + "、requirementId=" + requirementId);
        }
        if (fileSize <= 0 || fileSize > ABSOLUTE_MAX_SIZE_BYTES) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED,
                    "附件大小必须在 1.." + ABSOLUTE_MAX_SIZE_BYTES + " 字节之间，实际：" + fileSize);
        }
    }

    /**
     * 登记附件元数据（{@code PENDING}）。
     *
     * @param tenantId      租户标识
     * @param requirementId 所属需求
     * @param fileName      文件名
     * @param fileSize      字节数
     * @param contentType   MIME 类型，可为 {@code null}
     * @param storageKey    外部对象键
     * @param maxSizeBytes  配置的大小上限（默认 20MB，必须 ≤ {@link #ABSOLUTE_MAX_SIZE_BYTES}）
     * @param createdBy     创建人账号标识，可为 {@code null}
     * @return 新附件
     * @throws NexoraException 超过配置的大小上限
     */
    public static RequirementAttachment create(
            long tenantId,
            long requirementId,
            AttachmentFileName fileName,
            long fileSize,
            String contentType,
            StorageKey storageKey,
            long maxSizeBytes,
            String createdBy) {
        if (fileSize > maxSizeBytes) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED,
                    "附件超过大小上限 " + maxSizeBytes + " 字节，实际：" + fileSize);
        }
        Instant now = Instant.now();
        return new RequirementAttachment(
                null, tenantId, requirementId, fileName, fileSize, contentType, storageKey,
                AttachmentStatus.PENDING, now, createdBy, now, createdBy);
    }

    /**
     * 确认上传完成（{@code PENDING → READY}）。
     *
     * <p><strong>先校验状态、再产生副作用</strong>：{@link AttachmentStatus#requireTransitionTo}
     * 不通过时直接抛出，任何字段都还没有被改。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的附件
     * @throws NexoraException 状态流转非法
     */
    public RequirementAttachment confirm(String operator, Instant now) {
        uploadStatus.requireTransitionTo(AttachmentStatus.READY);
        return withStatus(AttachmentStatus.READY, operator, now);
    }

    /**
     * 标记上传失败（{@code PENDING → FAILED}）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的附件
     * @throws NexoraException 状态流转非法
     */
    public RequirementAttachment fail(String operator, Instant now) {
        uploadStatus.requireTransitionTo(AttachmentStatus.FAILED);
        return withStatus(AttachmentStatus.FAILED, operator, now);
    }

    /**
     * 重试上传（{@code FAILED → PENDING}）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的附件
     * @throws NexoraException 状态流转非法
     */
    public RequirementAttachment retry(String operator, Instant now) {
        uploadStatus.requireTransitionTo(AttachmentStatus.PENDING);
        return withStatus(AttachmentStatus.PENDING, operator, now);
    }

    /**
     * 是否可下载。
     *
     * @return {@code READY} 返回 {@code true}
     */
    public boolean isDownloadable() {
        return uploadStatus.downloadable();
    }

    private RequirementAttachment withStatus(
            AttachmentStatus target, String operator, Instant now) {
        return new RequirementAttachment(
                id, tenantId, requirementId, fileName, fileSize, contentType, storageKey,
                target, createdAt, createdBy, now, operator);
    }
}
