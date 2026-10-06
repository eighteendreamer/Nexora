package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseVersionEntityTableDef.TEST_CASE_VERSION_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseVersionEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseVersionMapper;
import com.nexora.testcase.domain.model.TestCaseVersion;
import com.nexora.testcase.domain.model.VersionNo;
import com.nexora.testcase.domain.repository.TestCaseVersionRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 用例版本仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本类只有 {@code append} 一个写方法</strong>——
 * 版本快照是历史事实，「能改」这件事一旦存在，就一定会有人为了「修一个笔误」去改它，
 * 于是审计链断裂，且<strong>没有任何报错</strong>。
 *
 * <p><strong>★ {@code snapshot} 的写入必须走 {@code JsonbStringTypeHandler}</strong>
 * （由 {@code TestCaseVersionEntity} 上的 {@code @Column(typeHandler = ...)} 声明）：
 * MyBatis 默认的 {@code StringTypeHandler} 用 {@code setString} 绑定，
 * PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar} 不能隐式转成
 * {@code jsonb}，插入直接失败。该场景已在真实 PostgreSQL 18 上<strong>实测复现</strong>
 * （{@code 03-database-design.md} §14.2 用例 A）。
 *
 * <p><strong>★ 计数与列表各自新建 wrapper</strong>（M05 的 O-26 教训）：
 * {@code selectCountByQuery} 会临时改写查询列，但<strong>保留 ORDER BY</strong>——
 * PostgreSQL 拒绝 {@code SELECT COUNT(*) ... ORDER BY}。
 *
 * <p><strong>{@code maxVersionNo} 与 {@code findCasesWithVersionNoDrift} 是
 * 「{@code current_version_no} 冗余列」的守卫</strong>（{@code 02-domain-model.md} §7.4）：
 * 「只追加的表 + 冗余的计数」是一处典型的<strong>静默不一致</strong>风险——
 * 它不会报错，只会让「最新版本号」在某天开始说谎。
 *
 * <p><strong>一处刻意的例外</strong>：{@link #findCasesWithVersionNoDrift} 用
 * {@link JdbcTemplate} 写原生 SQL。原因与 M08 的 {@code moveSubtree} 相同——
 * 它需要「相关子查询 + COALESCE」这种<b>不是「实体字段条件」的形状</b>，
 * 用 QueryWrapper 拼出来可读性更差、也更容易写错（而它是<strong>巡检</strong>，
 * 读的人比写的人多）。
 */
@Repository
public class TestCaseVersionRepositoryImpl implements TestCaseVersionRepository {

    private final TestCaseVersionMapper versionMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param versionMapper 版本 Mapper
     * @param jdbcTemplate  JDBC 模板（仅用于版本号漂移巡检）
     */
    public TestCaseVersionRepositoryImpl(
            TestCaseVersionMapper versionMapper, JdbcTemplate jdbcTemplate) {
        this.versionMapper = versionMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TestCaseVersion append(TestCaseVersion version) {
        TestCaseVersionEntity entity = toEntity(version);
        // 版本号冲突（并发追加同一 versionNo）会被 uk_test_case_version_no 拒绝。
        // 这里不 catch——版本号由 TestCase.advanceVersionNo 在聚合内递增，
        // 正常路径上不可能重复，出现即代码缺陷
        versionMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<TestCaseVersion> findLatest(long tenantId, long testCaseId) {
        // 走 idx_test_case_version_latest（version_no DESC）
        QueryWrapper wrapper = scoped(tenantId, testCaseId)
                .orderBy(TEST_CASE_VERSION_ENTITY.VERSION_NO.desc())
                .limit(1);
        return Optional.ofNullable(versionMapper.selectOneByQuery(wrapper))
                .map(TestCaseVersionRepositoryImpl::toDomain);
    }

    @Override
    public Optional<TestCaseVersion> findByVersionNo(
            long tenantId, long testCaseId, VersionNo versionNo) {
        QueryWrapper wrapper = scoped(tenantId, testCaseId)
                .and(TEST_CASE_VERSION_ENTITY.VERSION_NO.eq(versionNo.value()));
        return Optional.ofNullable(versionMapper.selectOneByQuery(wrapper))
                .map(TestCaseVersionRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<TestCaseVersion> listByTestCase(
            long tenantId, long testCaseId, int pageNumber, int pageSize) {
        // ★ 计数与列表各自新建 wrapper：selectCountByQuery 保留 ORDER BY，
        //   而 PostgreSQL 拒绝 SELECT COUNT(*) ... ORDER BY
        long total = versionMapper.selectCountByQuery(scoped(tenantId, testCaseId));
        QueryWrapper listWrapper = scoped(tenantId, testCaseId)
                .orderBy(TEST_CASE_VERSION_ENTITY.VERSION_NO.desc())
                .limit((pageNumber - 1) * pageSize, pageSize);
        List<TestCaseVersion> items = versionMapper.selectListByQuery(listWrapper).stream()
                .map(TestCaseVersionRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(items, total, pageNumber, pageSize);
    }

    @Override
    public int maxVersionNo(long tenantId, long testCaseId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.max(TEST_CASE_VERSION_ENTITY.VERSION_NO))
                .where(TEST_CASE_VERSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_VERSION_ENTITY.TEST_CASE_ID.eq(testCaseId));
        Integer max = versionMapper.selectObjectByQueryAs(wrapper, Integer.class);
        return max == null ? 0 : max;
    }

    @Override
    public List<Long> findCasesWithVersionNoDrift(long tenantId, int limit) {
        // ⚠️ 必须用 COALESCE：从未生成过版本的用例，子查询返回 NULL，
        //    而 NULL <> 0 在 SQL 三值逻辑下是 UNKNOWN（不成立）——
        //    不加 COALESCE 会把最严重的一种漂移漏掉：
        //    「一条版本都没有，但 current_version_no 被误设成 3」
        return jdbcTemplate.queryForList(
                "SELECT c.id FROM project.test_case c"
                        + " WHERE c.tenant_id = ?"
                        + " AND c.current_version_no <> COALESCE("
                        + "     (SELECT MAX(v.version_no) FROM project.test_case_version v"
                        + "      WHERE v.test_case_id = c.id), 0)"
                        + " ORDER BY c.id"
                        + " LIMIT ?",
                Long.class,
                tenantId,
                limit);
    }

    /**
     * 「租户 + 用例」这个所有读方法都必须有的下界。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 查询包装器
     */
    private static QueryWrapper scoped(long tenantId, long testCaseId) {
        return QueryWrapper.create()
                .where(TEST_CASE_VERSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_VERSION_ENTITY.TEST_CASE_ID.eq(testCaseId));
    }

    private static TestCaseVersionEntity toEntity(TestCaseVersion version) {
        TestCaseVersionEntity entity = new TestCaseVersionEntity();
        entity.setId(version.id());
        entity.setTenantId(version.tenantId());
        entity.setTestCaseId(version.testCaseId());
        entity.setVersionNo(version.versionNo().value());
        entity.setSnapshot(version.snapshot());
        entity.setChangeSummary(version.changeSummary());
        entity.setCreatedAt(version.createdAt());
        entity.setCreatedBy(version.createdBy());
        return entity;
    }

    private static TestCaseVersion toDomain(TestCaseVersionEntity entity) {
        return TestCaseVersion.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTestCaseId() == null ? 0L : entity.getTestCaseId(),
                VersionNo.of(entity.getVersionNo() == null ? 1 : entity.getVersionNo()),
                entity.getSnapshot(),
                entity.getChangeSummary(),
                entity.getCreatedAt(),
                entity.getCreatedBy());
    }
}
