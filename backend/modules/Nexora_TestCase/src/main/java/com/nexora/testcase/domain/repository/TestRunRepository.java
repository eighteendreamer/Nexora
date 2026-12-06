package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 测试执行轮次与明细仓储（所有查询强制带 {@code tenantId}）。
 */
public interface TestRunRepository {

    /**
     * 新增执行轮次。
     *
     * @param run 轮次
     * @return 落库后的轮次（含主键）
     */
    TestRun insertRun(TestRun run);

    /**
     * 批量新增轮次明细。
     *
     * @param items 明细列表
     * @return 落库后的明细列表
     */
    List<TestRunItem> insertItems(List<TestRunItem> items);

    /**
     * 按标识查询轮次。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @return 轮次
     */
    Optional<TestRun> findRunById(long tenantId, long runId);

    /**
     * 查询某测试项目下的执行轮次列表（最新在前）。
     *
     * @param tenantId      租户标识
     * @param testProjectId 测试项目标识
     * @return 轮次列表
     */
    List<TestRun> listByTestProject(long tenantId, long testProjectId);

    /**
     * 查询某轮次下的明细列表。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @return 明细列表
     */
    List<TestRunItem> findItemsByRunId(long tenantId, long runId);

    /**
     * 批量查询多个轮次的明细（用于汇总统计，避免 N+1）。
     *
     * @param tenantId 租户标识
     * @param runIds   轮次标识集合
     * @return 明细列表
     */
    List<TestRunItem> findItemsByRunIds(long tenantId, Collection<Long> runIds);

    /**
     * 按标识查询单条明细。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @param itemId   明细标识
     * @return 明细
     */
    Optional<TestRunItem> findItemById(long tenantId, long runId, long itemId);

    /**
     * 更新单条明细。
     *
     * @param item 明细
     * @return 更新后的明细
     */
    TestRunItem updateItem(TestRunItem item);

    /**
     * 乐观锁更新轮次状态。
     *
     * @param run 轮次
     * @return 更新后的轮次；版本冲突返回空
     */
    Optional<TestRun> updateRunWithVersion(TestRun run);
}
