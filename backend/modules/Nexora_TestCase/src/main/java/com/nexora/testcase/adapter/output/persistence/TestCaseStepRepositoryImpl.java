package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseStepEntityTableDef.TEST_CASE_STEP_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseStepEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseStepMapper;
import com.nexora.testcase.domain.model.StepNo;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestCaseStepList;
import com.nexora.testcase.domain.repository.TestCaseStepRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 测试步骤仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本类只有 {@code replaceAll} 一个写方法</strong>——
 * 步骤只接受整组替换。「逐步修改」会引入一个<strong>中间态</strong>：
 * 步骤 3 已被改、步骤 4 还没改，此时另一个请求读这条用例，
 * 它看到的是一条<strong>从未被谁提交过的用例</strong>。
 *
 * <p><strong>★ 先删后插，且两步必须在同一事务内</strong>：
 * 实现刻意<strong>不做「比对后增量更新」</strong>——
 * 比对要读一次旧数据（两次读之间可能被改），且增量更新会留下
 * <strong>序号空洞</strong>（{@code 1, 2, 5} 满足 {@code uk_test_case_step_no}，
 * 但语义上缺了 3 与 4）。整组替换的代价是「写更多行」，
 * 收益是<strong>结果与提交内容严格一致</strong>。
 *
 * <p>⚠️ <strong>序号由聚合重排后传入</strong>（{@code TestCaseStepList} 的构造器
 * 已经调过 {@code TestCaseStep.renumber}），本类<strong>不得再改序号</strong>——
 * 否则「序号规则」会有两处实现。
 *
 * <p>⚠️ <strong>{@code created_at} 用显式值而不是库层默认</strong>：
 * 库层的 {@code DEFAULT now()} 只在 INSERT 未提供该列时生效，
 * 而整组替换是「删旧插新」，若不给显式值，同一批步骤的 {@code created_at}
 * 会各自不同（{@code now()} 在同一语句内其实是相同的，但跨语句不同）——
 * 给一个统一的时间戳让「这一组步骤是同一次提交的」在数据上可见。
 */
@Repository
public class TestCaseStepRepositoryImpl implements TestCaseStepRepository {

    private final TestCaseStepMapper stepMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param stepMapper   步骤 Mapper
     * @param jdbcTemplate JDBC 模板（仅用于序号连续性巡检）
     */
    public TestCaseStepRepositoryImpl(
            TestCaseStepMapper stepMapper, JdbcTemplate jdbcTemplate) {
        this.stepMapper = stepMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public int replaceAll(long tenantId, long testCaseId, TestCaseStepList steps) {
        // ① 删旧
        stepMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.eq(testCaseId)));
        if (steps == null || steps.isEmpty()) {
            return 0;
        }
        // ② 插新（序号已由 TestCaseStepList 的构造器重排，这里原样写入）
        Instant now = Instant.now();
        List<TestCaseStep> ordered = steps.steps();
        List<TestCaseStepEntity> rows = new ArrayList<>(ordered.size());
        for (TestCaseStep step : ordered) {
            TestCaseStepEntity entity = new TestCaseStepEntity();
            entity.setTenantId(tenantId);
            entity.setTestCaseId(testCaseId);
            entity.setStepNo(step.stepNo().value());
            entity.setAction(step.action());
            entity.setTestData(step.testData());
            entity.setExpectedResult(step.expectedResult());
            entity.setCreatedAt(now);
            rows.add(entity);
        }
        for (TestCaseStepEntity row : rows) {
            stepMapper.insert(row);
        }
        return rows.size();
    }

    @Override
    public TestCaseStepList findByTestCase(long tenantId, long testCaseId) {
        return TestCaseStepList.of(selectSteps(tenantId, testCaseId).stream()
                .map(TestCaseStepRepositoryImpl::toDomain)
                .toList());
    }

    @Override
    public Map<Long, TestCaseStepList> findByTestCases(
            long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            // 不能把空集合交给 in()：那会生成 IN ()，多数数据库直接语法错误
            return Map.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.in(testCaseIds))
                .orderBy(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.asc(),
                        TEST_CASE_STEP_ENTITY.STEP_NO.asc());
        Map<Long, List<TestCaseStep>> grouped = new LinkedHashMap<>();
        for (TestCaseStepEntity entity : stepMapper.selectListByQuery(wrapper)) {
            grouped.computeIfAbsent(entity.getTestCaseId(), key -> new ArrayList<>())
                    .add(toDomain(entity));
        }
        Map<Long, TestCaseStepList> result = new LinkedHashMap<>();
        grouped.forEach((caseId, list) -> result.put(caseId, TestCaseStepList.of(list)));
        return result;
    }

    @Override
    public int countByTestCase(long tenantId, long testCaseId) {
        // ★ 只建一个**不带 ORDER BY** 的 wrapper（M05 的 O-26）：
        //   计数查询加上 ORDER BY 会被 PostgreSQL 拒绝
        return (int) stepMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.eq(testCaseId)));
    }

    @Override
    public Map<Long, Integer> countByTestCases(
            long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            // 不能把空集合交给 in()：那会生成 IN ()，多数数据库直接语法错误
            return Map.of();
        }
        // 用原生 SQL 而不是 QueryWrapper：GROUP BY + 动态长度的 IN 列表
        // 用 QueryWrapper 拼出来要手工处理占位符个数，可读性反而更差。
        // 这与本模块其它巡检方法（findCasesWithNonContiguousStepNos /
        // findCasesWithVersionNoDrift）的取舍一致
        String placeholders = String.join(",", java.util.Collections.nCopies(
                testCaseIds.size(), "?"));
        Object[] args = new Object[testCaseIds.size() + 1];
        args[0] = tenantId;
        int index = 1;
        for (Long id : testCaseIds) {
            args[index++] = id;
        }
        Map<Long, Integer> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT test_case_id, COUNT(*) AS cnt FROM project.test_case_step"
                        + " WHERE tenant_id = ? AND test_case_id IN (" + placeholders + ")"
                        + " GROUP BY test_case_id",
                rs -> {
                    counts.put(rs.getLong("test_case_id"), rs.getInt("cnt"));
                },
                args);
        return counts;
    }

    @Override
    public int deleteByTestCases(long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            return 0;
        }
        return stepMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.in(testCaseIds)));
    }

    @Override
    public List<Long> findCasesWithNonContiguousStepNos(long tenantId, int limit) {
        // 巡检：某用例的步骤数 <> 最大序号（序号从 1 连续 ⇒ 两者必须相等）。
        // uk_test_case_step_no 防重复但**防不了空洞**，这是唯一能发现空洞的检查。
        // ⚠️ 用 COUNT(*) 与 MAX(step_no) 比较，而不是「逐个比对 1..n」——
        //    后者在 SQL 里要生成序列，代价大得多
        return jdbcTemplate.queryForList(
                "SELECT s.test_case_id FROM project.test_case_step s"
                        + " WHERE s.tenant_id = ?"
                        + " GROUP BY s.test_case_id"
                        + " HAVING COUNT(*) <> MAX(s.step_no)"
                        + " ORDER BY s.test_case_id"
                        + " LIMIT ?",
                Long.class,
                tenantId,
                limit);
    }

    /**
     * 查某用例的全部步骤（按 {@code step_no} 升序）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 步骤实体列表
     */
    private List<TestCaseStepEntity> selectSteps(long tenantId, long testCaseId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.eq(testCaseId))
                .orderBy(TEST_CASE_STEP_ENTITY.STEP_NO.asc());
        return stepMapper.selectListByQuery(wrapper);
    }

    /**
     * 实体 → 领域值对象。
     *
     * <p>⚠️ <strong>刻意不传 {@code entity.getId()}</strong>：
     * {@link TestCaseStep} 是<strong>内嵌值对象</strong>（{@code 02-domain-model.md} §6.1
     * 的属性表列了 {@code id}，实际落点<strong>没有它</strong>——见该节 §6.1.1 的登记）。
     * 理由是：步骤只接受<strong>整组替换</strong>（删旧插新），
     * 每次保存都会重新生成 id，因此领域对象上带一个 id 只会得到一个
     * <strong>永远过期、且没有任何调用方能使用</strong>的字段。
     * 表的 {@code id} 仍然存在（它是主键与外键的锚点），只是不进领域模型。
     *
     * @param entity 步骤实体
     * @return 步骤值对象
     */
    private static TestCaseStep toDomain(TestCaseStepEntity entity) {
        return new TestCaseStep(
                StepNo.fromIndex(entity.getStepNo() == null ? 1 : entity.getStepNo()),
                entity.getAction(),
                entity.getTestData(),
                entity.getExpectedResult());
    }
}
