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
 * <p><strong>返回 {@code storageKey}</strong>（2026-10-31 O-47 统一三模块口径）：
 * 下载地址由对象存储（M19）的协调产生，本模块<strong>不生成 URL</strong>；
 * 前端拿 key 去 {@code storageApi.downloadUrlByKey} 换临时地址。
 * ⚠️ 早先不返回它，理由是「对象键属敏感值」—— 而那条理由的前提是
 * 「服务端能代换临时地址」，本模块没有这个入口 ⇒ 附件**没有下载能力**。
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
     * 附件列表（含 {@code storageKey}，O-47）。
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
                // ⚠️ O-47：三模块统一返回 storageKey —— 没有它，M08 的附件
                //    在前端**没有任何办法**换到下载地址（M07 有、M08/M09 都没有）
                attachment.storageKey().value(),
                attachment.uploadStatus().name(),
                attachment.isDownloadable(),
                attachment.createdAt(),
                attachment.createdBy());
    }
}
