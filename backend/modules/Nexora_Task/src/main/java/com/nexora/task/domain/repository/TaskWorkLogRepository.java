package com.nexora.task.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.domain.model.TaskWorkLog;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * 工时明细仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>工时<strong>可改可删</strong></strong>（与只追加的变更记录相反），
 * 因此有 {@code update} / {@code delete} 与乐观锁。
 *
 * <p><strong>本表是 M13 Report 的唯一工时数据源</strong>（{@code 03-database-design.md} §6.3）：
 * M13 <strong>不得直读本表</strong>，走 {@code TaskQueryFacade}——直读会绕过
 * 租户隔离，且会让本模块的表结构变成事实上的公共契约。
 */
public interface TaskWorkLogRepository {

    /**
     * 插入工时明细。
     *
     * @param workLog 工时明细（{@code id} 为空）
     * @return 插入后的工时明细（含生成的标识）
     */
    TaskWorkLog insert(TaskWorkLog workLog);

    /**
     * 乐观锁更新。
     *
     * <p><strong>版本递增由领域对象负责</strong>（{@code TaskWorkLog.update} 返回的实例
     * 已带 {@code version + 1}）：仓储把 {@code workLog.version()} 原样写下去，
     * <strong>不再自增</strong>。`expectedVersion` 只用于 {@code WHERE ... AND version = ?} 的
     * 冲突检测。递增只能有一处定义——O-36 的根因就是「领域沿用旧版本 + 仓储自增」
     * 两处并存，导致响应与库里的版本号不一致。
     *
     * @param workLog         工时明细（{@code version} 应为递增后的值）
     * @param expectedVersion 期望版本（加载时读到的值）
     * @return 更新成功返回 {@code true}；版本不匹配返回 {@code false}
     */
    boolean update(TaskWorkLog workLog, long expectedVersion);

    /**
     * 物理删除。
     *
     * @param tenantId 租户标识
     * @param id       工时明细标识
     * @return 影响行数（0 表示不存在）
     */
    int delete(long tenantId, long id);

    /**
     * 按标识查询。
     *
     * @param tenantId 租户标识
     * @param id       工时明细标识
     * @return 工时明细，不存在时为空
     */
    Optional<TaskWorkLog> findById(long tenantId, long id);

    /**
     * 某任务的工时列表（按工作日期倒序）。
     *
     * @param tenantId   租户标识
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 工时分页
     */
    PageSlice<TaskWorkLog> listByTask(long tenantId, long taskId, int pageNumber, int pageSize);

    /**
     * 某任务的工时合计（<strong>派生值</strong>，不落列）。
     *
     * <p>落列就要维护（工时增删改时同步更新），而同步会漏——「漏了」的表现是
     * 「工时数字对不上」，不会报错。<strong>派生值用查询算，永远一致。</strong>
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 合计工时（无记录时为 {@code 0}）
     */
    BigDecimal sumByTask(long tenantId, long taskId);
}
