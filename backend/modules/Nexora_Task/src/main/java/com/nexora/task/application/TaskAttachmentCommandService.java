package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.DeleteTaskAttachmentCommand;
import com.nexora.task.application.command.RegisterTaskAttachmentCommand;
import com.nexora.task.application.query.TaskAttachmentView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.AttachmentFileName;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.StorageKey;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.infrastructure.TaskSettings;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import java.time.Instant;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务附件写用例：登记元数据 / 删除。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1 / §7.2。
 *
 * <p><strong>本模块不代理文件上传</strong>：前端直传对象存储，拿到 {@code storageKey}
 * 后调本接口登记元数据。
 *
 * <p>⚠️ <strong>2026-10-09：{@code storageKey} 改由 M19 <u>服务端预分配</u></strong>
 * （M19 的 D2 裁决了 M07 的 D67，M08 同办）。登记时本模块会：
 * <ol>
 *   <li>用值对象 {@link StorageKey} 校验<strong>形态</strong>；</li>
 *   <li>调 {@link StorageFacade#requireIssued(String, long)} 校验
 *       <strong>「这个键是不是 M19 为本租户签发的」</strong>（未签发 400 / 别的租户 404）；</li>
 *   <li>查一次快照 —— <strong>已核实则直接登记为 {@code READY}</strong>。</li>
 * </ol>
 * 接口<strong>不接受 URL</strong>：库层 CHECK 拒绝含 {@code ':'} 的值。
 *
 * <p>⚠️ <strong>客户端不得置 {@code READY}</strong>（400）：那是「自证清白」的口子
 * （{@code UploadStatus} 的类注释把它记为「已知的信任缺口」）。
 * 「已就绪」只能由 M19 的核实结果驱动 —— 登记时的快照，或
 * {@code com.nexora.task.infrastructure.StorageObjectEventListener} 收到的事件。
 *
 * <p><strong>大小上限来自配置</strong>（{@code nexora.task.attachment.max-size-bytes}，
 * 默认 20MB），值对象之上还有一层运行期可调的更严限制；
 * 库层 {@code ck_task_attachment_size}（100MB）是兜底，防止配置被误改成 10GB。
 */
@Service
public class TaskAttachmentCommandService {

    private final TaskAccessGuard guard;
    private final TaskAttachmentRepository attachmentRepository;
    private final TaskWriteSupport writeSupport;
    private final TaskSettings settings;
    private final StorageFacade storageFacade;

    /**
     * 构造服务。
     *
     * @param guard                任务访问守卫
     * @param attachmentRepository 附件仓储
     * @param writeSupport         写用例公共动作
     * @param settings             本模块配置（附件大小上限）
     * @param storageFacade        M19 的对象存储门面（只用于 {@code requireIssued} / 快照）
     */
    public TaskAttachmentCommandService(
            TaskAccessGuard guard,
            TaskAttachmentRepository attachmentRepository,
            TaskWriteSupport writeSupport,
            TaskSettings settings,
            StorageFacade storageFacade) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
        this.writeSupport = writeSupport;
        this.settings = settings;
        this.storageFacade = storageFacade;
    }

    /**
     * 登记附件元数据。
     *
     * <p>登记时状态先落 {@code PENDING}，再按请求的 {@code uploadStatus} 做一次
     * 合法流转（{@code FAILED}）——<strong>不直接构造终态</strong>，
     * 因为「元数据已登记」与「文件已上传成功」是两件事，状态机的唯一实现
     * 在 {@link UploadStatus#requireTransitionTo}，绕过它会多出第二条状态真相。
     *
     * <p>⚠️ <strong>{@code READY} 不由客户端决定</strong>：它来自
     * {@code storageFacade.findSnapshot(...)}（本方法内）或
     * {@code StorageObjectEventListener}（先登记后核实的顺序）。
     *
     * @param taskId  任务标识
     * @param command 登记命令
     * @return 附件视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         文件名或对象键非法（400）／**键不是 M19 签发的（400/404）**／
     *                         大小超限（400）／**目标是 {@code READY}（400）**／状态名非法（409）
     */
    @Transactional
    public TaskAttachmentView register(long taskId, RegisterTaskAttachmentCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);

        if (command.fileSize() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "附件大小不能为空");
        }

        // ⚠️ 顺序：形态校验（400）→ requireIssued（400/404）→ 快照（决定是否已就绪）
        StorageKey storageKey = new StorageKey(command.storageKey());
        storageFacade.requireIssued(storageKey.value(), tenantId);
        // ⚠️ M19 D10 的顺序是「③ 核实 → ④ 登记」—— 那种顺序下 Verified 事件
        //    在本次登记**之前**就发完了，订阅者影响 0 行。这里补一次快照检查，
        //    否则附件会**永远停在 PENDING**（两条路径各兜一种顺序，缺一不可）。
        boolean alreadyVerified = storageFacade
                .findSnapshot(tenantId, storageKey.value())
                .map(StorageObjectSnapshot::isReady)
                .orElse(false);

        TaskAttachment attachment = TaskAttachment.create(
                tenantId,
                taskId,
                new AttachmentFileName(command.fileName()),
                command.fileSize(),
                command.contentType(),
                storageKey,
                settings.attachmentMaxSizeBytes(tenantId),
                guard.operator());
        attachment = applyRequestedStatus(attachment, command.uploadStatus(), alreadyVerified);

        TaskAttachment saved = attachmentRepository.insert(attachment);
        writeSupport.audit(taskId, "task.attachment.add", false,
                "asRole=" + access.auditRole() + "; attachmentId=" + saved.id());
        return TaskAttachmentQueryService.toView(saved);
    }

    /**
     * 删除附件（<strong>高危</strong>，需二次确认，物理删除）。
     *
     * @param taskId      任务标识
     * @param attachmentId 附件标识
     * @param command     删除命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未二次确认（428）／附件不存在或不属于该任务（404）
     */
    @Transactional
    public void delete(long taskId, long attachmentId, DeleteTaskAttachmentCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        CommandSupport.requireConfirmed(command.confirmed(), "删除附件");

        attachmentRepository.findById(tenantId, attachmentId)
                .filter(found -> found.taskId() == taskId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_ATTACHMENT_NOT_FOUND,
                        "附件不存在或不属于该任务：" + attachmentId));
        if (attachmentRepository.delete(tenantId, attachmentId) == 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ATTACHMENT_NOT_FOUND, "附件不存在：" + attachmentId);
        }
        writeSupport.audit(taskId, "task.attachment.delete", true,
                "asRole=" + access.auditRole() + "; attachmentId=" + attachmentId);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 按请求的 {@code uploadStatus} 做一次合法流转。
     *
     * <p>⚠️ <strong>{@code alreadyVerified} 优先于客户端自述</strong>：
     * 若 M19 的快照说对象已核实，那它<strong>就是</strong> {@code READY}
     * —— 客户端报什么都不该覆盖一个服务端核实过的事实。
     *
     * @param attachment      已登记的附件（{@code PENDING}）
     * @param uploadStatus    请求的状态名，可为 {@code null} / 空白（视为 {@code PENDING}）
     * @param alreadyVerified M19 是否已核实该对象
     * @return 流转后的附件
     * @throws NexoraException 状态名非法（409）／**目标是 {@code READY}（400）**
     */
    private static TaskAttachment applyRequestedStatus(
            TaskAttachment attachment, String uploadStatus, boolean alreadyVerified) {
        if (alreadyVerified) {
            return attachment.confirm(attachment.createdBy(), Instant.now());
        }
        if (uploadStatus == null || uploadStatus.isBlank()) {
            return attachment;
        }
        UploadStatus target;
        try {
            target = UploadStatus.valueOf(uploadStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ATTACHMENT_STATUS_INVALID,
                    "附件上传状态不合法：" + uploadStatus);
        }
        // ⚠️⚠️ **客户端不得置 READY** —— 「自证清白」的口子：
        //    前端可以报 READY 而实际没上传，此时列表显示「可下载」、点开 404。
        if (target == UploadStatus.READY) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件是否已就绪由对象存储的核实结果决定，不能由客户端置 READY；"
                            + "请先调 M19 的 POST /storage/objects/{key}/verify");
        }
        if (target == UploadStatus.PENDING) {
            return attachment;
        }
        Instant now = Instant.now();
        return attachment.fail(attachment.createdBy(), now);
    }
}
