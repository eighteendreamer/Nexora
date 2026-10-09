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
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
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
 * <p><strong>⚠️ {@code storageKey} 由 M19 <u>服务端预分配</u></strong>（M19 的 D2 裁决了
 * 本模块原决策 D67）。本模块做两件事：
 *
 * <ol>
 *   <li>用 {@link StorageKey} 校验<strong>形态</strong>（库层 CHECK 拒绝含 {@code ':'} 的值，
 *       即不接受 URL）；</li>
 *   <li>⚠️ 调 {@link StorageFacade#requireIssued(String, long)} 校验
 *       <strong>「这个 key 是不是 M19 为本租户签发的」</strong>。</li>
 * </ol>
 *
 * <p>⚠️⚠️ <strong>第 2 步不是可选的</strong>：只把「生成权」收到服务端，
 * 攻击面只是从「自选任意 key」变成「<strong>自选别人签发的 key</strong>」——
 * 而那是<strong>不报错</strong>的（跨租户前缀写进别人的空间）。
 * 「生成权」与「认可权」必须<strong>成对</strong>收回。
 *
 * <p><strong>附件的状态机在领域层</strong>（{@link AttachmentStatus#requireTransitionTo}）：
 * {@code READY} 是终态——「就绪」是一个单向的事实。允许 {@code READY → FAILED}
 * 会让用户看到「可下载的附件突然变成失败」，而文件其实还在。
 *
 * <p>⚠️ <strong>{@code PENDING → READY} 不由客户端驱动</strong>：
 * 它改由 M19 的 {@code StorageObjectVerifiedEvent} 驱动（见
 * {@code com.nexora.requirement.infrastructure.StorageObjectEventListener}）。
 * 客户端仍然可以报 {@code FAILED} 与请求重试（{@code PENDING}）——
 * 那两件事是「客户端知道得比服务端多」的情形；而「已就绪」不是。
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
    private final StorageFacade storageFacade;

    /**
     * 构造服务。
     *
     * @param guard                需求访问守卫
     * @param attachmentRepository 附件仓储
     * @param settings             本模块配置（大小与数量上限）
     * @param auditPublisher       审计发布器
     * @param eventPublisher       领域事件发布器
     * @param storageFacade        M19 的对象存储门面（只用于 {@code requireIssued}）
     */
    public RequirementAttachmentCommandService(
            RequirementAccessGuard guard,
            RequirementAttachmentRepository attachmentRepository,
            RequirementSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher,
            StorageFacade storageFacade) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
        this.storageFacade = storageFacade;
    }

    /**
     * 登记附件元数据（初始状态 {@code PENDING}）。
     *
     * <p>校验顺序是「角色 → 数量 → 值对象形态 → **M19 是否签发过这个键** → 大小」：
     *
     * <ol>
     *   <li>可见性 / 归档 / 角色（走守卫，与其它写路径同源）；</li>
     *   <li>数量上限：<strong>先数后插</strong>。并发下两个请求可能同时通过计数检查，
     *       因此这是一个「软上限」——真正的兜底需要库层触发器，而本轮不改迁移脚本。
     *       软上限能拦住正常使用，突发并发最多多存几条；</li>
     *   <li>值对象形态（文件名、存储键）由领域层校验；</li>
     *   <li>⚠️ <strong>{@code storageFacade.requireIssued}</strong>：键必须是 M19
     *       <strong>为本租户签发过</strong>的（未签发 400 / 别的租户 404 / 已删除 409）。</li>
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

        // ⚠️ 顺序不可调换：**形态校验在前（400），「是不是我们签发的」在后（400 / 404）**。
        //    反过来的话，一个格式非法的 key（例如一个 https:// URL）会先去查库 ——
        //    既浪费一次查询，也让「400 形态错」与「400 未签发」的报错理由混在一起。
        StorageKey storageKey = new StorageKey(command.storageKey());
        storageFacade.requireIssued(storageKey.value(), tenantId);

        RequirementAttachment attachment = RequirementAttachment.create(
                tenantId,
                requirementId,
                new AttachmentFileName(command.fileName()),
                command.fileSize() == null ? 0L : command.fileSize(),
                command.contentType(),
                storageKey,
                maxSizeBytes(tenantId),
                operator);
        RequirementAttachment saved = attachmentRepository.insert(attachment);

        // ⚠️⚠️ D10 规定的顺序是「③ 核实 → ④ 登记」—— 那种顺序下 M19 的
        //    StorageObjectVerifiedEvent 在本次登记**之前**就发完了，订阅者当时影响 0 行。
        //    因此这里补一次快照检查，否则附件会**永远停在 PENDING**
        //    （「事件订阅」与「登记时查快照」两件都要做，缺一条就有一种顺序不成立）。
        //
        // ⚠️ 只查一次，且只在 requireIssued 已经通过之后 —— 快照必然存在。
        boolean alreadyVerified = storageFacade
                .findSnapshot(tenantId, storageKey.value())
                .map(StorageObjectSnapshot::isReady)
                .orElse(false);
        if (alreadyVerified) {
            attachmentRepository.updateStatus(tenantId, saved.id(), AttachmentStatus.READY);
            saved = saved.confirm(operator, Instant.now());
        }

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
     * 更新附件上传状态（{@code PENDING → FAILED}，{@code FAILED → PENDING} 重试）。
     *
     * <p>⚠️ <strong>目标状态不接受 {@code READY}</strong>（400）：它是「服务端的事实」，
     * 只能由 M19 的核实结果驱动 —— 见 {@code StorageObjectEventListener}
     * 与本类 {@code register} 里的 {@code findSnapshot}。
     * 客户端仍可报 {@code FAILED}（它知道得比服务端多：网络断了）
     * 与请求重试（{@code PENDING}）。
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
     *                         **目标是 {@code READY}（400）**／流转非法（409）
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

        AttachmentStatus target = parseStatus(command.uploadStatus());
        // ⚠️⚠️ **客户端不得置 READY** —— 这正是「自证清白」的口子（D31 → M19 D4）：
        //    前端可以回调 READY 而实际没上传，此时列表显示「可下载」、点击后 404。
        //    「已就绪」只能由 M19 的核实结果驱动：
        //      ① 登记时 findSnapshot（先核实后登记的顺序）
        //      ② StorageObjectEventListener（先登记后核实的顺序）
        //
        // ⚠️ 它放在**加载附件之前**：这是「请求形状」的拒绝（400），
        //    与状态机无关，因此不必先读一次库。
        if (target == AttachmentStatus.READY) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件是否已就绪由对象存储的核实结果决定，不能由客户端置 READY；"
                            + "请先调 M19 的 POST /storage/objects/{key}/verify");
        }

        RequirementAttachment attachment = requireAttachment(tenantId, requirementId, attachmentId);

        Instant now = Instant.now();
        RequirementAttachment updated;
        if (target == AttachmentStatus.FAILED) {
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
