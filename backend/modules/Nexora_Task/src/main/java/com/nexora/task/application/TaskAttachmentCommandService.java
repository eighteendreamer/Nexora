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
 * 后调本接口登记元数据。{@code storageKey} 由<strong>调用方传入</strong>
 * ——M19 Storage 尚未交付，登记为跨模块待办（交付后应改为后端生成）。
 * 接口<strong>不接受 URL</strong>：库层 CHECK 拒绝含 {@code ':'} 的值，
 * 值对象 {@link StorageKey} 会先给出一个可读的 400。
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

    /**
     * 构造服务。
     *
     * @param guard                任务访问守卫
     * @param attachmentRepository 附件仓储
     * @param writeSupport         写用例公共动作
     * @param settings             本模块配置（附件大小上限）
     */
    public TaskAttachmentCommandService(
            TaskAccessGuard guard,
            TaskAttachmentRepository attachmentRepository,
            TaskWriteSupport writeSupport,
            TaskSettings settings) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
        this.writeSupport = writeSupport;
        this.settings = settings;
    }

    /**
     * 登记附件元数据。
     *
     * <p>登记时状态先落 {@code PENDING}，再按请求的 {@code uploadStatus} 做一次
     * 合法流转（{@code READY} / {@code FAILED}）——<strong>不直接构造终态</strong>，
     * 因为「元数据已登记」与「文件已上传成功」是两件事，状态机的唯一实现
     * 在 {@link UploadStatus#requireTransitionTo}，绕过它会多出第二条状态真相。
     *
     * @param taskId  任务标识
     * @param command 登记命令
     * @return 附件视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         文件名或对象键非法（400）／大小超限（400）／状态非法（409）
     */
    @Transactional
    public TaskAttachmentView register(long taskId, RegisterTaskAttachmentCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);

        if (command.fileSize() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "附件大小不能为空");
        }
        TaskAttachment attachment = TaskAttachment.create(
                tenantId,
                taskId,
                new AttachmentFileName(command.fileName()),
                command.fileSize(),
                command.contentType(),
                new StorageKey(command.storageKey()),
                settings.attachmentMaxSizeBytes(tenantId),
                guard.operator());
        attachment = applyRequestedStatus(attachment, command.uploadStatus());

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
        CommandSupport.requireConfirmed(
                command != null && Boolean.TRUE.equals(command.confirmed()), "删除附件");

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
     * @param attachment  已登记的附件（{@code PENDING}）
     * @param uploadStatus 请求的状态名，可为 {@code null} / 空白（视为 {@code PENDING}）
     * @return 流转后的附件
     * @throws NexoraException 状态名非法（409）
     */
    private static TaskAttachment applyRequestedStatus(
            TaskAttachment attachment, String uploadStatus) {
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
        if (target == UploadStatus.PENDING) {
            return attachment;
        }
        Instant now = Instant.now();
        return target == UploadStatus.READY
                ? attachment.confirm(attachment.createdBy(), now)
                : attachment.fail(attachment.createdBy(), now);
    }
}
