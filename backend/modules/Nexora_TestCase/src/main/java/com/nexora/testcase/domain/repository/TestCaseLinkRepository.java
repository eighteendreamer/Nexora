package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.TestCaseLink;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 用例外部链接仓储。
 *
 * <p>⚠️ <strong>本表的语义是「用例的外部链接」，不是「需求 / 任务关联」</strong>——
 * 需求关联 = {@code test_case.requirement_id}（单值可空外键），
 * 任务关联 = {@code test_case.task_id}（单值可空外键）。
 * 本仓储管的是指向<strong>外部 URL</strong>（脑图 / 设计稿 / 外部平台的用例页）的记录。
 *
 * <p><strong>本接口<u>有</u> {@code delete}</strong>：外部链接是
 * <strong>「资料」而不是「内容」</strong>，删掉一条不会让用例本身变得不可理解
 * （与附件同一判断）。
 */
public interface TestCaseLinkRepository {

    /**
     * 插入链接。
     *
     * @param link 链接（{@code id} 为空）
     * @return 落库后的链接（含生成的主键）
     */
    TestCaseLink insert(TestCaseLink link);

    /**
     * 更新链接（<strong>无乐观锁</strong>）。
     *
     * <p>⚠️ <strong>本表<u>没有</u> {@code version} 列</strong>，因此本方法
     * <strong>不是</strong> {@code updateWithVersion}——这与
     * {@code TestCaseRepository} / {@code TestProjectRepository} /
     * {@code TestCaseAttachmentRepository} 的三处乐观锁更新<strong>刻意不同</strong>。
     *
     * <p><strong>为什么链接不需要乐观锁</strong>：链接是<strong>整组替换</strong>的
     * （{@link #deleteByTestCase} + {@link #insert}），调用方从不「基于读到的旧值做局部修改」——
     * 而乐观锁要解决的问题正是「两个请求各自读了旧值、又各自写了新值」。
     * 没有读-改-写，就没有需要保护的窗口。
     *
     * <p>⚠️ <strong>不要把「没有乐观锁」当成「可以随便写」</strong>：
     * 整组替换必须在<strong>同一事务内</strong>，否则中途失败会留下
     * 「旧链接已删、新链接未插」的空窗。
     *
     * @param link 链接（{@code id} 必填）
     * @return 更新的行数（0 表示不存在或不属于该租户）
     */
    int update(TestCaseLink link);

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       链接标识
     * @return 链接，不存在时为空
     */
    Optional<TestCaseLink> findById(long tenantId, long id);

    /**
     * 列出某用例的链接（按 {@code sort_order} 升序）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 链接列表
     */
    List<TestCaseLink> listByTestCase(long tenantId, long testCaseId);

    /**
     * 批量列出多个用例的链接（<strong>避免列表页 N+1</strong>）。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例标识 → 链接列表
     */
    Map<Long, List<TestCaseLink>> listByTestCases(
            long tenantId, Collection<Long> testCaseIds);

    /**
     * 链接数。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 链接数
     */
    int countByTestCase(long tenantId, long testCaseId);

    /**
     * 删除链接。
     *
     * @param tenantId 租户标识
     * @param id       链接标识
     * @return 删除的行数（0 表示不存在或不属于该租户）
     */
    int delete(long tenantId, long id);

    /**
     * 删除某用例的全部链接（<strong>整体替换的第 ① 步</strong>）。
     *
     * <p>⚠️ <strong>「整体替换链接」的调用顺序不能反</strong>：
     * 先删后插，且两步在<strong>同一事务内</strong>。
     * 若先插后删，同一次替换里「保留的旧链接」会因
     * {@code uk_test_case_link_* }（若有唯一约束）冲突。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 删除的行数
     */
    int deleteByTestCase(long tenantId, long testCaseId);
}
