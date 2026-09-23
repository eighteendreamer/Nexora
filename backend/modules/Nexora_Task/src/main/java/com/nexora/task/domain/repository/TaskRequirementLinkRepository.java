package com.nexora.task.domain.repository;

import com.nexora.task.domain.model.ReplaceResult;
import java.util.List;

/**
 * 任务 ↔ 需求关联仓储（多对多，<strong>不独立成聚合</strong>）。
 *
 * <p>所有方法显式带 {@code tenantId}。
 *
 * <p><strong>为什么不建到 {@code project.requirement} 的外键</strong>
 * （{@code 03-database-design.md} §5.1）：跨模块不建外键（M07 的规则）。
 * 后果是需求被物理删除时本表的行不会自动清理——但 M07 <strong>不提供物理删除</strong>
 * （它的需求用 {@code CANCELLED} 表达），因此这个缺口在正常路径上不会出现。
 * 运维直连库物理删除需求会留下孤儿行（巡检 SQL 见 {@code 03-database-design.md} §11.2）。
 *
 * <p><strong>只存 {@code requirement_id}，不存 {@code code}</strong>：
 * 存 {@code code} 就是第二个真相来源——M07 的需求被删后重建（同 {@code code} 新 {@code id}），
 * 任务会关联到一个<strong>看起来一样但其实是新的</strong>需求上，而这<strong>不会报错</strong>。
 */
public interface TaskRequirementLinkRepository {

    /**
     * 某任务关联的需求 id 列表。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 需求 id 列表（按挂载时间升序）
     */
    List<Long> requirementIdsOf(long tenantId, long taskId);

    /**
     * 整体替换某任务的需求关联。
     *
     * <p>「整体替换」= 删掉不在 {@code requirementIds} 里的、插入新增的。
     * 关联是「挂上 / 摘掉」，<strong>没有「修改」这个动作</strong>，
     * 因此保留首次挂上的时间与人（{@code created_at} / {@code created_by}）。
     *
     * @param tenantId       租户标识
     * @param taskId         任务标识
     * @param requirementIds 目标需求 id 集合
     * @param operator       操作人账号标识
     * @return 差集（{@code removed} = 摘掉的，{@code added} = 新挂上的）
     */
    ReplaceResult replace(long tenantId, long taskId, List<Long> requirementIds, String operator);

    /**
     * 反查：某需求被哪些任务关联。
     *
     * <p>M09（用例覆盖）、M13（报表）会从<strong>需求侧</strong>问
     * 「这条需求有哪些任务」，而唯一约束的前导列是 {@code task_id} → 用不上，
     * 因此需要 {@code idx_task_requirement_link_req}。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 任务 id 列表
     */
    List<Long> taskIdsOfRequirement(long tenantId, long requirementId);
}
