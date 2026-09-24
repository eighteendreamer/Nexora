package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.query.TaskAttachmentView;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务附件读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §7 的 {@code GET .../attachments}。
 *
 * <p><strong>不返回 {@code storageKey}</strong>：它是内部对象标识，
 * 暴露它会让调用方开始依赖存储布局（且对象键可被用来直接访问对象存储）。
 * 下载地址由对象存储（M19）的协调产生，本模块<strong>不生成 URL</strong>。
 *
 * <p><strong>不分页</strong>：单条任务的附件数由「附件是协作痕迹」这一事实
 * 自然收敛（且 {@code 03-database-design.md} 未给附件数配置项），
 * 分页只会增加一层前端不需要的复杂度。这与 M07 的附件列表做法一致。
 */
@Service
public class TaskAttachmentQueryService {

    private final TaskAccessGuard guard;
    private final TaskAttachmentRepository attachmentRepository;

    /**
     * 构造服务。
     *
     * @param guard                任务访问守卫
     * @param attachmentRepository 附件仓储
     */
    public TaskAttachmentQueryService(
            TaskAccessGuard guard, TaskAttachmentRepository attachmentRepository) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
    }

    /**
     * 附件列表（不含 {@code storageKey}）。
     *
     * @param taskId 任务标识
     * @return 附件视图列表
     * @throws NexoraException 项目模块不可用（503）／任务不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public List<TaskAttachmentView> list(long taskId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTask(taskId);
        List<TaskAttachment> attachments = attachmentRepository.listByTask(tenantId, taskId);
        List<TaskAttachmentView> views = new ArrayList<>(attachments.size());
        for (TaskAttachment attachment : attachments) {
            views.add(toView(attachment));
        }
        return views;
    }

    /**
     * 附件视图（供命令服务复用，保证「同一条附件」两处形状一致）。
     *
     * @param attachment 附件
     * @return 附件视图
     */
    static TaskAttachmentView toView(TaskAttachment attachment) {
        return new TaskAttachmentView(
                attachment.id(),
                attachment.fileName().value(),
                attachment.fileSize(),
                attachment.contentType(),
                attachment.uploadStatus().name(),
                attachment.isDownloadable(),
                attachment.createdAt(),
                attachment.createdBy());
    }
}
