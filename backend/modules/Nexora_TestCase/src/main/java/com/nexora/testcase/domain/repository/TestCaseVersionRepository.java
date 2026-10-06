package com.nexora.testcase.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.domain.model.TestCaseVersion;
import com.nexora.testcase.domain.model.VersionNo;
import java.util.List;
import java.util.Optional;

/**
 * 用例版本快照仓储（<strong>只追加、不可变</strong>）。
 *
 * <p>⚠️ <strong>{@link #append} 是本接口唯一的写方法</strong>——
 * 与 {@code 02-domain-model.md} §11 一致：
 * <strong>用接口的形状强制不可变，而不是靠约定</strong>
 * （与 M07 的 {@code RequirementChangeLogRepository} 同）。
 *
 * <p><strong>为什么没有 {@code update} / {@code delete}</strong>：
 * 版本快照是<strong>历史事实</strong>。一个能被修改的「历史」在语义上自相矛盾，
 * 而「能改」这件事一旦存在，就一定会有人为了「修一个笔误」去改它——
 * 于是审计链断裂，且<strong>没有任何报错</strong>。
 * 没有方法就无法调用。
 */
public interface TestCaseVersionRepository {

    /**
     * 追加一版快照（<strong>唯一写方法</strong>）。
     *
     * <p>实现必须：① 写入 {@code snapshot} 时<strong>按 jsonb 绑定</strong>
     * （PostgreSQL 驱动需要 {@code Types.OTHER} 或等价的类型处理器）——
     * 用 varchar 绑定会被库层拒绝：
     * {@code column "snapshot" is of type jsonb but expression is of type character varying}。
     * 这条错误已在真实 PG 18 上实测复现（{@code 03-database-design.md} §14.2 用例 A），
     * 它<strong>不是理论风险</strong>。
     *
     * <p>② 版本号冲突（并发追加同一 {@code versionNo}）会被
     * {@code uk_test_case_version_no} 拒绝——此时应转
     * {@code TEST_CASE_VERSION_CONFLICT} 而不是把库层异常直接抛给用户。
     *
     * @param version 版本（{@code id} 为空）
     * @return 落库后的版本（含生成的主键）
     */
    TestCaseVersion append(TestCaseVersion version);

    /**
     * 最新一版。
     *
     * <p>走 {@code idx_test_case_version_latest}（{@code version_no DESC}）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 最新版本；从未生成过版本时为空
     */
    Optional<TestCaseVersion> findLatest(long tenantId, long testCaseId);

    /**
     * 按版本号查。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @param versionNo  版本号
     * @return 版本；不存在时为空
     */
    Optional<TestCaseVersion> findByVersionNo(long tenantId, long testCaseId, VersionNo versionNo);

    /**
     * 分页列出某用例的全部版本（{@code version_no DESC}，最新的在前）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（1–100）
     * @return 版本分页
     */
    PageSlice<TestCaseVersion> listByTestCase(
            long tenantId, long testCaseId, int pageNumber, int pageSize);

    /**
     * 最大版本号（<strong>不返回版本对象</strong>，供一致性校验使用）。
     *
     * <p>⚠️ <strong>本方法是「{@code current_version_no} 冗余列」的校验入口</strong>
     * （{@code 02-domain-model.md} §7.4）：
     * {@code TestCase.currentVersionNo} <strong>必须等于</strong>
     * 本方法返回的值。这个冗余是刻意保留的（「取最新版号」是列表页必读字段，
     * 每次都 {@code MAX()} 聚合会让查询变重），
     * <strong>但它的守卫测试不是可选的</strong>——
     * 「只追加的表 + 冗余的计数」是一处典型的「静默不一致」风险。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 最大版本号；从未生成过版本时为 0
     */
    int maxVersionNo(long tenantId, long testCaseId);

    /**
     * 列出「{@code current_version_no} 与真实最大版本号不一致」的用例
     * （<strong>巡检用</strong>，{@code 03-database-design.md} §11）。
     *
     * @param tenantId 租户标识
     * @param limit    最多返回多少条
     * @return 不一致的用例标识
     */
    List<Long> findCasesWithVersionNoDrift(long tenantId, int limit);
}
