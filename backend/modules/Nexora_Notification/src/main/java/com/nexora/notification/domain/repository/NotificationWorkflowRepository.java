package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import java.util.List;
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
     * 按<strong>模板码</strong>反查工作流（⚠️ 返回**列表**，因为不唯一）。
     *
     * <h2>⚠️⚠️ 为什么需要这个方法 —— 一处契约缺口</h2>
     * <p>{@code 04-api-contract} §3.2 写着「{@code channels} 可省略：省略时按
     * {@code notification_workflow} 的配置」，但<strong>没说按什么键查</strong> ——
     * 而发送请求里给的是 <strong>{@code templateCode}</strong>，工作流的唯一键却是
     * <strong>{@code eventCode}</strong>（{@code uk_notification_workflow_event}）。
     *
     * <p>⚠️ 本模块取的读法是「**按 {@code template_code} 反查**」——
     * 语义上是「**哪个工作流用了这个模板**」，比「把事件码当成模板码用」诚实得多
     * （后者会把两个概念<strong>悄悄等同起来</strong>）。
     *
     * <p>⚠️ 它返回<strong>列表</strong>而不是 {@code Optional}：**不唯一是真实可能**
     * （{@code task.assigned} 与 {@code task.reassigned} 可以共用一个模板）——
     * 返回 {@code Optional} 会把「有多条」变成「随机取一条」。
     *
     * @param tenantId     租户标识
     * @param templateCode 模板码
     * @return 用到该模板的工作流（可能为空、可能多条）
     */
    List<NotificationWorkflow> listByTemplateCode(long tenantId, TemplateCode templateCode);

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
