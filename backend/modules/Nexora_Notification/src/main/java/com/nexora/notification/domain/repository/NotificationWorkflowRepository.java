package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationWorkflow;
import java.util.Optional;

/**
 * 工作流仓储（{@code 03-database-design.md}）。
 *
 * <h2>⚠️ 身份是<u>事件码</u></h2>
 * <p>{@code uk_notification_workflow_event} 在 {@code (tenant_id, event_code)} 上 ——
 * 因此「按事件码查」是<strong>主查询</strong>，而「按 id 查」只是为了
 * {@code 04} §2.4 的详情端点（与 {@code PUT} 的乐观锁）。
 *
 * <p>⚠️ <strong>不提供 {@code delete}</strong>：历史通知的 {@code template_code} 与
 * 事件码的对应关系要靠它解释（{@code 04} §六）。
 */
public interface NotificationWorkflowRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       工作流标识
     * @return 工作流，不存在时为空
     */
    Optional<NotificationWorkflow> findById(long tenantId, long id);

    /**
     * 按事件码查（带租户过滤）。
     *
     * <p>⚠️ 发送链路用本方法 —— 调用方手里只有事件码。
     *
     * @param tenantId  租户标识
     * @param eventCode 事件码
     * @return 工作流，不存在时为空
     */
    Optional<NotificationWorkflow> findByEventCode(long tenantId, EventCode eventCode);

    /**
     * 列表查询。
     *
     * @param tenantId 租户标识
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    PageSlice<NotificationWorkflow> list(long tenantId, int page, int pageSize);

    /**
     * 插入并回填主键（{@code MEMORY.md} 2.11）。
     *
     * @param workflow 新工作流（{@code id} 为 {@code null}）
     * @return 带主键的工作流
     */
    NotificationWorkflow insert(NotificationWorkflow workflow);

    /**
     * 乐观锁更新。
     *
     * @param workflow 带当前 {@code version} 的工作流
     * @return 更新后的工作流；版本不匹配时为空
     */
    Optional<NotificationWorkflow> updateWithVersion(NotificationWorkflow workflow);
}
