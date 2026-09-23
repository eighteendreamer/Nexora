package com.nexora.task.domain.repository;

import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.UploadStatus;
import java.util.List;
import java.util.Optional;

/**
 * 任务附件仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>附件用物理删除</strong>（与评论的软删除刻意不同）：
 * 附件是「文件」的元数据，删掉元数据后文件本身仍在对象存储里（M19 的事），
 * 而「某个附件曾经存在过」这个信息由审计承载。评论是<strong>业务内容</strong>
 * （讨论上下文会因删除而断裂），因此它用软删除。
 */
public interface TaskAttachmentRepository {

    /**
     * 插入附件元数据。
     *
     * @param attachment 附件（{@code id} 为空）
     * @return 插入后的附件（含生成的标识）
     */
    TaskAttachment insert(TaskAttachment attachment);

    /**
     * 更新上传状态（并顺带刷新 {@code updated_at}）。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @param status   目标状态
     * @return 影响行数（0 表示附件不存在）
     */
    int updateStatus(long tenantId, long id, UploadStatus status);

    /**
     * 物理删除附件元数据。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 影响行数（0 表示附件不存在）
     */
    int delete(long tenantId, long id);

    /**
     * 按标识查询。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 附件，不存在时为空
     */
    Optional<TaskAttachment> findById(long tenantId, long id);

    /**
     * 某任务的附件列表（按上传时间升序）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 附件列表
     */
    List<TaskAttachment> listByTask(long tenantId, long taskId);

    /**
     * 某任务的附件计数（用于上限校验）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 附件数
     */
    int countByTask(long tenantId, long taskId);
}
