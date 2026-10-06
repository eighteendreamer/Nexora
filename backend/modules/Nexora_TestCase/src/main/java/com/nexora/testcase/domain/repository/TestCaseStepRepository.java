package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.TestCaseStepList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 测试步骤仓储。
 *
 * <p>⚠️ <strong>{@link #replaceAll} 是本接口唯一的写方法</strong>——
 * 与 {@code 02-domain-model.md} §6.2 的约束 1 一致：
 * <strong>整组替换，不接受逐步修改</strong>。
 *
 * <p><strong>为什么用接口的形状强制这一点</strong>：
 * 「只提供整组替换」如果只写在文档里，实现者很容易顺手加一个
 * {@code updateStep(stepNo, action)}——而它会引入一个<strong>中间态</strong>：
 * 步骤 3 已被改、步骤 4 还没改，此时若另一个请求读这条用例，
 * 它看到的是<strong>一条从未被谁提交过的用例</strong>。
 * 没有方法就无法调用，这比在 Javadoc 里写「请不要逐步修改」可靠。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。
 */
public interface TestCaseStepRepository {

    /**
     * 整组替换某用例的步骤（<strong>唯一写方法</strong>）。
     *
     * <p>实现必须：① 删除该用例的全部旧步骤行；② 按列表顺序插入新行；
     * ③ 两步在<strong>同一事务内</strong>完成。
     *
     * <p><strong>不要用「先比对再增量更新」</strong>：比对需要读一次旧数据，
     * 而两次读之间可能被改；且增量更新会留下「序号空洞」
     * （{@code 1, 2, 5} 满足唯一约束，但语义上缺了 3 与 4）。
     * 整组替换的代价是「写更多行」，收益是<strong>结果与提交内容严格一致</strong>。
     *
     * <p>⚠️ <strong>序号由聚合重排后传入</strong>
     * （{@link TestCaseStepList} 的构造器已重排），
     * 本方法<strong>不得再改序号</strong>——否则「序号规则」会有两处实现。
     *
     * @param tenantId 租户标识
     * @param testCaseId 用例标识
     * @param steps    新步骤列表（序号已连续）
     * @return 写入的行数（= {@code steps.size()}）
     */
    int replaceAll(long tenantId, long testCaseId, TestCaseStepList steps);

    /**
     * 查某用例的步骤（按 {@code step_no} 升序）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 步骤列表（序号连续）
     */
    TestCaseStepList findByTestCase(long tenantId, long testCaseId);

    /**
     * 批量查多个用例的步骤（<strong>避免列表页 N+1</strong>）。
     *
     * <p>返回的是<strong>已按用例分组</strong>的映射，而不是一个平铺列表——
     * 平铺列表会让每个调用方各写一遍分组逻辑（且容易写成 O(n²)）。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例标识 → 步骤列表（没有步骤的用例不出现在映射里）
     */
    Map<Long, TestCaseStepList> findByTestCases(
            long tenantId, Collection<Long> testCaseIds);

    /**
     * 步骤数。
     *
     * <p>供巡检与「列表页展示步数」使用。
     * ⚠️ <strong>不要在 {@code test_case} 上加 {@code step_count} 计数列</strong>
     * （{@code 02-domain-model.md} §6.3）：派生值落列就要维护一致性，
     * 而「这条用例有多少步」的查询频率<strong>低于</strong>「读这条用例的步骤」。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 步骤数
     */
    int countByTestCase(long tenantId, long testCaseId);

    /**
     * 批量统计步骤数（列表页展示用）。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例标识 → 步骤数（没有步骤的用例不出现在映射里）
     */
    Map<Long, Integer> countByTestCases(
            long tenantId, Collection<Long> testCaseIds);

    /**
     * 批量按用例删除步骤（<strong>删除用例前的清理</strong>）。
     *
     * <p>⚠️ 正常情况下不需要调用它——{@code fk_test_case_step_case} 已经是
     * {@code ON DELETE CASCADE}。保留它是因为「用例删除」在 M09 里
     * <strong>不存在</strong>（本模块无物理删除，只有归档），
     * 因此本方法只服务于<strong>运维数据治理</strong>场景。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 删除的行数
     */
    int deleteByTestCases(long tenantId, Collection<Long> testCaseIds);

    /**
     * 步骤序号连续性巡检（<strong>返回序号不连续的用例标识</strong>）。
     *
     * <p>库层的 {@code uk_test_case_step_no} <strong>防不了空洞</strong>
     * （{@code 1, 2, 5} 满足唯一性），因此这是唯一能发现空洞的检查。
     * 供 {@code 03-database-design.md} §11 的巡检 SQL 与集成测试使用。
     *
     * @param tenantId 租户标识
     * @param limit    最多返回多少条（避免巡检本身拖垮库）
     * @return 序号不连续的用例标识
     */
    List<Long> findCasesWithNonContiguousStepNos(long tenantId, int limit);
}
