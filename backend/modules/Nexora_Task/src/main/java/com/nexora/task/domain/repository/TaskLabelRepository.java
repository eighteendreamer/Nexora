package com.nexora.task.domain.repository;

import com.nexora.task.domain.model.ReplaceResult;
import java.util.List;

/**
 * 任务 ↔ 项目标签关联仓储（多对多，<strong>不独立成聚合</strong>）。
 *
 * <p>所有方法显式带 {@code tenantId}。
 *
 * <p><strong>标签的定义在 M06</strong>（{@code project.project_label}，项目内私有）；
 * M08 <strong>只存 {@code label_id}</strong>（{@code 02-domain-model.md} §9.3 的取舍）。
 *
 * <p><strong>为什么不建到 {@code project.project_label} 的外键</strong>（跨模块）：
 * 后果是标签被 M06 删除后本表会留下孤儿行 → <strong>读时容错</strong>
 * （显示「标签已删除」），巡检 SQL 见 {@code 03-database-design.md} §11.3。
 */
public interface TaskLabelRepository {

    /**
     * 某任务挂载的标签 id 列表。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 标签 id 列表
     */
    List<Long> labelIdsOf(long tenantId, long taskId);

    /**
     * 整体替换某任务的标签。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @param labelIds 目标标签 id 集合
     * @param operator 操作人账号标识
     * @return 差集（{@code removed} = 摘掉的，{@code added} = 新挂上的）
     */
    ReplaceResult replace(long tenantId, long taskId, List<Long> labelIds, String operator);

    /**
     * 反查：某标签下有哪些任务（按标签筛选是看板的常见操作）。
     *
     * @param tenantId 租户标识
     * @param labelId  标签标识
     * @return 任务 id 列表
     */
    List<Long> taskIdsOfLabel(long tenantId, long labelId);
}
