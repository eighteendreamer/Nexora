package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.RegisterRequirementAttachmentCommand;
import com.nexora.requirement.application.command.UpdateRequirementAttachmentStatusCommand;
import com.nexora.requirement.application.query.RequirementAttachmentView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementAttachmentAddedEvent;
import com.nexora.requirement.domain.model.AttachmentFileName;
import com.nexora.requirement.domain.model.AttachmentStatus;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.RequirementAttachment;
import com.nexora.requirement.domain.model.StorageKey;
import com.nexora.requirement.domain.repository.RequirementAttachmentRepository;
import com.nexora.requirement.infrastructure.RequirementSettings;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求附件写用例（登记 / 更新上传状态 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1 / §7.2 与 §7 的 {@code DELETE}，
 * 审计动作见 {@code 01-module-design.md} §10（{@code requirement.attachment.add} /
 * {@code .delete}）。
 *
 * <p><strong>{@code storageKey} 由前端生成（决策 D67）</strong>：M07 无法生成一个
 * 「与对象存储实际路径一致」的键（那需要 M19 的协调），而前端直传时它已经知道
 * 最终的键。这里只做两件事：① 用 {@link StorageKey} 校验形态（库层 CHECK 拒绝含
 * {@code ':'} 的值，即不接受 URL）；② 原样存下来。
 *
 * <p><strong>附件的状态机在领域层</strong>（{@link AttachmentStatus#requireTransitionTo}）：
 * {@code READY} 是终态——「就绪」是一个单向的事实。允许 {@code READY → FAILED}
 * 会让用户看到「可下载的附件突然变成失败」，而文件其实还在。
 *
 * <p><strong>终态需求仍可加附件（决策 D66）</strong>，理由与评论相同；但项目归档
 * 仍然拦住（走 {@code requireWritableRequirement}，归档项目内容只读）。
 *
 * <p><strong>{@code updateStatus} 只更新状态与 {@code updated_at}</strong>：
 * 仓储接口没有 {@code updated_by} 参数，因此「谁改了状态」只落在审计里
 * （{@code requirement.attachment.status-change}），不落在附件行上。
 * 这是本轮不改动持久化层的已知代价。
 */
@Service
public class RequirementAttachmentCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "requirement";

    private final RequirementAccessGuard guard;
    private final RequirementAttachmentRepository attachmentRepository;
    private final RequirementSettings settings;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard                需求访问守卫
     * @param attachmentRepository 附件仓储
     * @param settings             本模块配置（大小与数量上限）
     * @param auditPublisher       审计发布器
     * @param eventPublisher       领域事件发布器
     */
    public RequirementAttachmentCommandService(
            RequirementAccessGuard guard,
            RequirementAttachmentRepository attachmentRepository,
            RequirementSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 登记附件元数据（初始状态 {@code PENDING}）。
     *
     * <p>校验顺序是「角色 → 数量 → 值对象形态 → 大小」：
     *
     * <ol>
     *   <li>可见性 / 归档 / 角色（走守卫，与其它写路径同源）；</li>
     *   <li>数量上限：<strong>先数后插</strong>。并发下两个请求可能同时通过计数检查，
     *       因此这是一个「软上限」——真正的兜底需要库层触发器，而本轮不改迁移脚本。
     *       软上限能拦住正常使用，突发并发最多多存几条；</li>
     *   <li>值对象形态（文件名、存储键）由领域层校验；</li>
     *   <li>大小上限由 {@link RequirementAttachment#create} 校验
     *       （配置上限与绝对上限 {@code ABSOLUTE_MAX_SIZE_BYTES} 取小）。</li>
     * </ol>
     *
     * @param requirementId 需求标识
     * @param command       登记命令
     * @return 附件读模型
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         数量或大小超限（409）／文件名或存储键非法（400）
     */
    @Transactional
    public RequirementAttachmentView register(
            long requirementId, RegisterRequirementAttachmentCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "附件登记请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);

        int maxCount = settings.attachmentMaxCount(tenantId);
        int current = attachmentRepository.countByRequirement(tenantId, requirementId);
        if (maxCount > 0 && current >= maxCount) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED,
                    "附件数量已达上限 " + maxCount + "，请先删除不再需要的附件");
        }

        RequirementAttachment attachment = RequirementAttachment.create(
                tenantId,
                requirementId,
                new AttachmentFileName(command.fileName()),
                command.fileSize() == null ? 0L : command.fileSize(),
                command.contentType(),
                new StorageKey(command.storageKey()),
                maxSizeBytes(tenantId),
                operator);
        RequirementAttachment saved = attachmentRepository.insert(attachment);

        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.attachment.add",
                String.valueOf(requirementId),
                false,
                "attachmentId=" + saved.id() + ", fileSize=" + saved.fileSize()
                        + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new RequirementAttachmentAddedEvent(
                        tenantId,
                        requirementId,
                        saved.id(),
                        saved.fileName().value(),
                        operator,
                        Instant.now())));
        return RequirementAttachmentQueryService.toView(saved);
    }

    /**
     * 更新附件上传状态（{@code PENDING → READY / FAILED}，{@code FAILED → PENDING}）。
     *
     * <p>顺序<strong>不可调换</strong>：先由聚合校验状态机（非法流转抛 409，
     * 此时没有任何字段被改），再落库。反过来会让「库里已是新状态、但响应说非法」
     * 同时成立。
     *
     * @param requirementId 需求标识
     * @param attachmentId  附件标识
     * @param command       状态更新命令
     * @return 更新后的附件读模型
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         附件不存在或不属于该需求（404）／状态名非法（400）／
     *                         流转非法（409）
     */
    @Transactional
    public RequirementAttachmentView updateStatus(
            long requirementId,
            long attachmentId,
            UpdateRequirementAttachmentStatusCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null || command.uploadStatus() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须提供 uploadStatus");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        RequirementAttachment attachment = requireAttachment(tenantId, requirementId, attachmentId);

        AttachmentStatus target = parseStatus(command.uploadStatus());
        Instant now = Instant.now();
        RequirementAttachment updated;
        if (target == AttachmentStatus.READY) {
            updated = attachment.confirm(operator, now);
        } else if (target == AttachmentStatus.FAILED) {
            updated = attachment.fail(operator, now);
        } else {
            updated = attachment.retry(operator, now);
        }
        if (attachmentRepository.updateStatus(tenantId, attachmentId, target) == 0) {
            // 读到了却更新不到：行在两次调用之间被删了
            throw notFound(attachmentId);
        }

        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.attachment.status-change",
                String.valueOf(requirementId),
                false,
                "attachmentId=" + attachmentId
                        + ", from=" + attachment.uploadStatus()
                        + ", to=" + target
                        + ", asRole=" + access.auditRole());
        return RequirementAttachmentQueryService.toView(updated);
    }

    /**
     * 删除附件（物理删除，权限 {@code requirement:attachment:delete}）。
     *
     * <p><strong>物理删除而不是软删除</strong>（与评论刻意不同）：附件的元数据行
     * 删掉之后对象存储里的文件由 M19 的清理任务回收；保留一行「已删除的附件」
     * 既没有展示价值（契约没有「已删除附件」的视角），又会占着数量上限。
     *
     * <p><strong>不需要二次确认</strong>：契约 §7 的 {@code DELETE} 没有
     * {@code confirmed} 字段，且删除单个附件的影响面就是它自己
     * （模板删除要确认是因为它是共享配置）。
     *
     * @param requirementId 需求标识
     * @param attachmentId  附件标识
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         附件不存在或不属于该需求（404）
     */
    @Transactional
    public void delete(long requirementId, long attachmentId) {
        long tenantId = guard.tenantId();
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        RequirementAttachment attachment = requireAttachment(tenantId, requirementId, attachmentId);
        if (attachmentRepository.delete(tenantId, attachmentId) == 0) {
            throw notFound(attachmentId);
        }
        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.attachment.delete",
                String.valueOf(requirementId),
                false,
                "attachmentId=" + attachmentId
                        + ", fileName=" + attachment.fileName().value()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 加载附件并断言它属于该需求。
     *
     * <p>「属于别的需求」与「不存在」返回同一个 404：区分两者会让
     * 「这个附件 id 存在」变成一个可以被枚举的事实。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @param attachmentId  附件标识
     * @return 附件
     * @throws NexoraException 附件不存在或不属于该需求（404）
     */
    private RequirementAttachment requireAttachment(
            long tenantId, long requirementId, long attachmentId) {
        return attachmentRepository.findById(tenantId, attachmentId)
                .filter(found -> found.requirementId() == requirementId)
                .orElseThrow(() -> notFound(attachmentId));
    }

    /**
     * 解析目标上传状态名。
     *
     * <p>这是「外部状态名 → 枚举」的<strong>唯一</strong>转换点。
     *
     * @param raw 原始状态名
     * @return 状态枚举
     * @throws NexoraException 状态名非法（400）
     */
    private AttachmentStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "uploadStatus 不能为空");
        }
        try {
            return AttachmentStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件上传状态非法（只能是 READY / FAILED / PENDING）：" + raw,
                    ex);
        }
    }

    /**
     * 取附件大小上限。
     *
     * <p>配置值调大时以领域层的绝对上限为准——否则会出现「校验通过、
     * 插入时被 {@code ABSOLUTE_MAX_SIZE_BYTES} 拒绝」这种两个上限打架的情况。
     *
     * @param tenantId 租户标识
     * @return 大小上限（字节）
     */
    private long maxSizeBytes(long tenantId) {
        int configured = settings.attachmentMaxSizeBytes(tenantId);
        if (configured <= 0) {
            return RequirementAttachment.ABSOLUTE_MAX_SIZE_BYTES;
        }
        return Math.min(configured, RequirementAttachment.ABSOLUTE_MAX_SIZE_BYTES);
    }

    /**
     * 构造「附件不存在」异常。
     *
     * @param attachmentId 附件标识
     * @return 异常
     */
    private NexoraException notFound(long attachmentId) {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_ATTACHMENT_NOT_FOUND,
                "附件不存在或不属于该需求：" + attachmentId);
    }
}
