package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseEntityTableDef.TEST_CASE_ENTITY;
import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseStepEntityTableDef.TEST_CASE_STEP_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseEntity;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseStepEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseMapper;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseStepMapper;
import com.nexora.testcase.domain.model.StepNo;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestCaseStepList;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 测试用例仓储实现（MyBatis-Flex）。
 *
 * <p><strong>★ 聚合必须被完整加载</strong>：{@link TestCase} 内嵌
 * {@link TestCaseStepList}，而步骤在**另一张表**。若 {@link #findById} 只读主表，
 * 返回的聚合会带着一个**空的步骤列表**——而它<strong>看起来是合法的</strong>
 * （{@code DRAFT} 允许 0 步），后果是
 * {@code canActivate()} 恒为 {@code false}、{@code DRAFT → ACTIVE} 恒被拒。
 * 因此本类<strong>在加载主表之后一并装配步骤</strong>，
 * 且列表查询用<strong>一次批量查询</strong>装配（不是 N+1）。
 *
 * <p><strong>可见性过滤在 SQL 里完成</strong>：{@code 05-permission-matrix.md} §6.3
 * 明确「拿到 {@code visibleProjects} 后按 {@code project_id IN (...)} 过滤」。
 * <strong>不</strong>「先查全量再在 Java 里 {@code if (!visible)}」——
 * 后者会让分页的 {@code total} 与条目数不一致、在两次调用之间产生
 * 「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>降级方向指向更严</strong>：受限且可见项目集合为空时拼 {@code 1 = 0}
 * （看得少），<strong>不是</strong>「不过滤」（看得多）——
 * 方向反了会让「M06 抖动」直接升级为「任何租户成员都能看到全部用例」，一个静默的越权。
 *
 * <p><strong>★ 计数与列表各自新建 wrapper</strong>（M05 的 O-26 教训）：
 * {@code selectCountByQuery} 会临时改写查询列，但<strong>保留 ORDER BY</strong>——
 * PostgreSQL 拒绝 {@code SELECT COUNT(*) ... ORDER BY}。
 *
 * <p><strong>★ 关键字用 {@code ILIKE} 而不是 {@code LIKE}</strong>：
 * 契约要求大小写不敏感，而 MyBatis-Flex 的 {@code like} 生成的是 {@code LIKE}，
 * 在 PostgreSQL 下区分大小写——搜索 {@code "login"} 会漏掉 {@code "Login"}，且不报错。
 *
 * <p><strong>一处刻意的例外</strong>：{@link #detachFromSuite} 用
 * {@link JdbcTemplate} 写原生 SQL。原因见该方法的注释——
 * 「把一列置为 {@code NULL}」用 {@code updateByQuery} 表达不了。
 */
@Repository
public class TestCaseRepositoryImpl implements TestCaseRepository {

    private final TestCaseMapper testCaseMapper;

    private final TestCaseStepMapper testCaseStepMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param testCaseMapper     用例 Mapper
     * @param testCaseStepMapper 步骤 Mapper（装配内嵌集合）
     * @param jdbcTemplate       JDBC 模板（仅用于「退回未分组」的批量置空）
     */
    public TestCaseRepositoryImpl(
            TestCaseMapper testCaseMapper,
            TestCaseStepMapper testCaseStepMapper,
            JdbcTemplate jdbcTemplate) {
        this.testCaseMapper = testCaseMapper;
        this.testCaseStepMapper = testCaseStepMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<TestCase> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.ID.eq(id));
        TestCaseEntity entity = testCaseMapper.selectOneByQuery(wrapper);
        if (entity == null) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity, loadSteps(tenantId, List.of(id))));
    }

    @Override
    public List<TestCase> findAllByIds(long tenantId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            // 不能把空集合交给 in()：那会生成 IN ()，多数数据库直接语法错误
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.ID.in(ids));
        List<TestCaseEntity> entities = testCaseMapper.selectListByQuery(wrapper);
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, TestCaseStepList> steps =
                loadSteps(tenantId, entities.stream().map(TestCaseEntity::getId).toList());
        return entities.stream().map(entity -> toDomain(entity, steps)).toList();
    }

    @Override
    public TestCase insert(TestCase testCase) {
        TestCaseEntity entity = toEntity(testCase);
        testCaseMapper.insert(entity);
        // ⚠️ **步骤不在本方法里写**：唯一的步骤写路径是
        //    TestCaseStepRepository.replaceAll（整组替换）。
        //    命令服务在插入用例之后调用它——两步必须**在同一事务内**
        return TestCase.restore(
                entity.getId(), testCase.tenantId(), testCase.projectId(),
                testCase.testProjectId(), testCase.testSuiteId(), testCase.code(),
                testCase.title(), testCase.description(), testCase.precondition(),
                testCase.expectedResult(), testCase.status(), testCase.priority(),
                testCase.requirementId(), testCase.taskId(), testCase.version(),
                testCase.currentVersionNo(), testCase.steps(),
                testCase.createdAt(), testCase.createdBy(),
                testCase.updatedAt(), testCase.updatedBy());
    }

    @Override
    public Optional<TestCase> updateWithVersion(TestCase testCase) {
        if (testCase.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的用例行，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带用例标识（id 不能为空）");
        }
        long expectedVersion = testCase.version();
        TestCaseEntity entity = toEntity(testCase);
        // 版本递增只能有一处定义：新版本 = 期望版本 + 1。
        // ⚠️ M08 的 O-36 是这条纪律的来处：适配器与聚合各递增一次，
        //    结果「库里的 version 是 1、接口响应里的是 0」
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.ID.eq(testCase.id()))
                .and(TEST_CASE_ENTITY.TENANT_ID.eq(testCase.tenantId()))
                .and(TEST_CASE_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：解除关联需求 / 任务、把套件退回未分组都要把列写成 NULL
        int rows = testCaseMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        testCase.onPersisted(expectedVersion + 1);
        return Optional.of(testCase);
    }

    @Override
    public PageSlice<TestCase> list(TestCaseQuery query) {
        // ★ 计数与列表用**同一组条件**，否则「列表有 3 条、总数说 10 条」。
        //   两次都新建 wrapper：selectCountByQuery 会临时改写查询列
        long total = testCaseMapper.selectCountByQuery(listWrapper(query));
        QueryWrapper listQuery = listWrapper(query)
                // 排序由后端固定为「最近活跃优先」；id 参与排序是为了给同一 updated_at
                // 的多条用例一个稳定顺序，否则分页时它们可能重复或遗漏
                .orderBy(TEST_CASE_ENTITY.UPDATED_AT.desc(), TEST_CASE_ENTITY.ID.desc())
                .limit((query.page() - 1) * query.pageSize(), query.pageSize());
        List<TestCaseEntity> entities = testCaseMapper.selectListByQuery(listQuery);
        Map<Long, TestCaseStepList> steps = entities.isEmpty()
                ? Map.of()
                : loadSteps(query.tenantId(), entities.stream()
                        .map(TestCaseEntity::getId).toList());
        List<TestCase> items = entities.stream()
                .map(entity -> toDomain(entity, steps))
                .toList();
        return new PageSlice<>(items, total, query.page(), query.pageSize());
    }

    @Override
    public boolean existsByCode(long tenantId, TestCaseCode code) {
        // 应用层的检查只为给出可读的冲突信息；真正的唯一性由库层
        // uk_test_case_code 保证——并发创建时「先查后插」会漏
        return testCaseMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.CODE.eq(code.value()))) > 0L;
    }

    @Override
    public long countByRequirement(long tenantId, long requirementId) {
        // ⚠️ 本方法是 M13 覆盖率报表的**分子**取数路径，
        //    必须走 idx_test_case_by_requirement（部分索引，03-database-design.md §7.2）
        return testCaseMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.REQUIREMENT_ID.eq(requirementId)));
    }

    @Override
    public long countByProject(long tenantId, long projectId) {
        return testCaseMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.PROJECT_ID.eq(projectId)));
    }

    @Override
    public long countByProject(long tenantId, long projectId, TestCaseStatus status) {
        // ★ 只建一个**不带 ORDER BY** 的 wrapper（M05 的 O-26 教训）：
        //   计数查询加上 ORDER BY 会被 PostgreSQL 拒绝
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(TEST_CASE_ENTITY.STATUS.eq(status.name()));
        }
        return testCaseMapper.selectCountByQuery(wrapper);
    }

    @Override
    public List<TestCase> findByProject(
            long tenantId, long projectId, TestCaseStatus status, int limit) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(TEST_CASE_ENTITY.STATUS.eq(status.name()));
        }
        wrapper.orderBy(TEST_CASE_ENTITY.UPDATED_AT.desc(), TEST_CASE_ENTITY.ID.desc())
                .limit(limit);
        return assemble(tenantId, testCaseMapper.selectListByQuery(wrapper));
    }

    @Override
    public List<TestCase> findByRequirement(long tenantId, long requirementId, int limit) {
        // 走 idx_test_case_by_requirement（部分索引，03-database-design.md §7.2）
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.REQUIREMENT_ID.eq(requirementId))
                .orderBy(TEST_CASE_ENTITY.ID.asc())
                .limit(limit);
        return assemble(tenantId, testCaseMapper.selectListByQuery(wrapper));
    }

    @Override
    public List<TestCase> findByTask(long tenantId, long taskId, int limit) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.TASK_ID.eq(taskId))
                .orderBy(TEST_CASE_ENTITY.ID.asc())
                .limit(limit);
        return assemble(tenantId, testCaseMapper.selectListByQuery(wrapper));
    }

    /**
     * 批量装配步骤（<strong>一次查询</strong>，不是 N+1）。
     *
     * @param tenantId 租户标识
     * @param entities 用例实体列表
     * @return 领域对象列表
     */
    private List<TestCase> assemble(long tenantId, List<TestCaseEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, TestCaseStepList> steps =
                loadSteps(tenantId, entities.stream().map(TestCaseEntity::getId).toList());
        return entities.stream().map(entity -> toDomain(entity, steps)).toList();
    }

    @Override
    public long countByTestProject(long tenantId, long testProjectId) {
        return testCaseMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.TEST_PROJECT_ID.eq(testProjectId)));
    }

    @Override
    public long countBySuite(long tenantId, long suiteId) {
        return testCaseMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.TEST_SUITE_ID.eq(suiteId)));
    }

    @Override
    public List<TestCase> findBySuite(long tenantId, long suiteId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.TEST_SUITE_ID.eq(suiteId));
        List<TestCaseEntity> entities = testCaseMapper.selectListByQuery(wrapper);
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, TestCaseStepList> steps =
                loadSteps(tenantId, entities.stream().map(TestCaseEntity::getId).toList());
        return entities.stream().map(entity -> toDomain(entity, steps)).toList();
    }

    @Override
    public int detachFromSuite(long tenantId, long suiteId, String operator, Instant now) {
        // ⚠️ **必须走原生 SQL**：要把 test_suite_id 写成 NULL。
        //    updateByQuery 用 ignoreNulls=true 时不会把 null 字段放进 SET 子句
        //    （于是「置空」静默无效），而 ignoreNulls=false 会把**实体上所有** null
        //    字段都写成 NULL（于是把标题、状态、描述全部清掉）。
        //    两者都不能表达「只把这一列置空」——所以这里没有 ORM 方案。
        //
        // ★ 同时递增 version：这是批量写，不递增会让并发的「改这条用例」请求
        //   带着旧的 version 更新成功（乐观锁失效）
        return jdbcTemplate.update(
                "UPDATE project.test_case"
                        + " SET test_suite_id = NULL,"
                        + " version = version + 1,"
                        + " updated_at = ?,"
                        + " updated_by = ?"
                        + " WHERE tenant_id = ?"
                        + " AND test_suite_id = ?",
                java.sql.Timestamp.from(now),
                operator,
                tenantId,
                suiteId);
    }

    /**
     * 分页条件 → 查询包装器（<strong>不含排序与分页</strong>）。
     *
     * <p>计数与列表共用它，保证 {@code PageSlice.total} 与条目数来自同一组条件。
     *
     * @param query 查询条件
     * @return 查询包装器
     */
    private QueryWrapper listWrapper(TestCaseQuery query) {
        QueryWrapper wrapper = QueryWrapper.create();
        // ① 租户（永远的第一维）
        wrapper.and(TEST_CASE_ENTITY.TENANT_ID.eq(query.tenantId()));
        // ② 可见性：受限时按项目集合过滤；集合为空 → 1 = 0（**方向指向更严**）
        if (!query.unrestricted()) {
            Collection<Long> visible = query.visibleProjectIds();
            if (visible == null || visible.isEmpty()) {
                wrapper.and(QueryMethods.raw("1 = 0"));
            } else {
                wrapper.and(TEST_CASE_ENTITY.PROJECT_ID.in(visible));
            }
        }
        // ③ 筛选
        if (query.projectId() != null) {
            wrapper.and(TEST_CASE_ENTITY.PROJECT_ID.eq(query.projectId()));
        }
        if (query.testProjectId() != null) {
            wrapper.and(TEST_CASE_ENTITY.TEST_PROJECT_ID.eq(query.testProjectId()));
        }
        if (query.testSuiteId() != null) {
            wrapper.and(TEST_CASE_ENTITY.TEST_SUITE_ID.eq(query.testSuiteId()));
        }
        if (query.ungroupedOnly()) {
            // ⚠️ 必须显式判 IS NULL：eq(null) 会被 MyBatis-Flex 当成
            //    「条件不生效」直接忽略，于是「只看未分组」会退化成「看全部」——
            //    而它**不报错**，只让用户看到一个多出几十倍的列表
            wrapper.and(TEST_CASE_ENTITY.TEST_SUITE_ID.isNull());
        }
        if (query.status() != null) {
            wrapper.and(TEST_CASE_ENTITY.STATUS.eq(query.status().name()));
        }
        if (query.requirementId() != null) {
            wrapper.and(TEST_CASE_ENTITY.REQUIREMENT_ID.eq(query.requirementId()));
        }
        if (query.keyword() != null && !query.keyword().isBlank()) {
            // 契约要求 ILIKE（大小写不敏感）。MyBatis-Flex 的 like 生成 LIKE，
            // 在 PostgreSQL 下区分大小写——搜索 "login" 会漏掉 "Login"，且不报错
            wrapper.and(QueryMethods.raw(
                    "title ILIKE ?", "%" + query.keyword().trim() + "%"));
        }
        return wrapper;
    }

    /**
     * 批量装配步骤（<strong>一次查询</strong>，不是 N+1）。
     *
     * @param tenantId 租户标识
     * @param caseIds  用例标识集合
     * @return 用例标识 → 步骤列表（没有步骤的用例映射到空列表）
     */
    private Map<Long, TestCaseStepList> loadSteps(long tenantId, Collection<Long> caseIds) {
        Map<Long, List<TestCaseStep>> grouped = new LinkedHashMap<>();
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.in(caseIds))
                .orderBy(TEST_CASE_STEP_ENTITY.TEST_CASE_ID.asc(),
                        TEST_CASE_STEP_ENTITY.STEP_NO.asc());
        for (TestCaseStepEntity step : testCaseStepMapper.selectListByQuery(wrapper)) {
            grouped.computeIfAbsent(step.getTestCaseId(), key -> new ArrayList<>())
                    .add(new TestCaseStep(
                            StepNo.fromIndex(step.getStepNo() == null ? 1 : step.getStepNo()),
                            step.getAction(),
                            step.getTestData(),
                            step.getExpectedResult()));
        }
        Map<Long, TestCaseStepList> result = new LinkedHashMap<>();
        for (Long caseId : caseIds) {
            result.put(caseId, TestCaseStepList.of(grouped.getOrDefault(caseId, List.of())));
        }
        return result;
    }

    private static TestCaseEntity toEntity(TestCase testCase) {
        TestCaseEntity entity = new TestCaseEntity();
        entity.setId(testCase.id());
        entity.setTenantId(testCase.tenantId());
        entity.setProjectId(testCase.projectId());
        entity.setTestProjectId(testCase.testProjectId());
        entity.setTestSuiteId(testCase.testSuiteId());
        entity.setCode(testCase.code().value());
        entity.setTitle(testCase.title());
        entity.setDescription(testCase.description());
        entity.setPrecondition(testCase.precondition());
        entity.setExpectedResult(testCase.expectedResult());
        entity.setStatus(testCase.status().name());
        entity.setPriority(testCase.priority());
        entity.setCaseType(testCase.caseType());
        entity.setAutomationStatus(testCase.automationStatus());
        entity.setRequirementId(testCase.requirementId());
        entity.setTaskId(testCase.taskId());
        entity.setVersion(testCase.version());
        entity.setCurrentVersionNo(testCase.currentVersionNo());
        entity.setCreatedAt(testCase.createdAt());
        entity.setCreatedBy(testCase.createdBy());
        entity.setUpdatedAt(testCase.updatedAt());
        entity.setUpdatedBy(testCase.updatedBy());
        return entity;
    }

    private static TestCase toDomain(
            TestCaseEntity entity, Map<Long, TestCaseStepList> steps) {
        TestCaseStepList stepList = steps.getOrDefault(entity.getId(), TestCaseStepList.empty());
        return TestCase.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getTestProjectId() == null ? 0L : entity.getTestProjectId(),
                entity.getTestSuiteId(),
                new TestCaseCode(entity.getCode()),
                entity.getTitle(),
                entity.getDescription(),
                entity.getPrecondition(),
                entity.getExpectedResult(),
                // 取值由库层 ck_test_case_status 保证，直接 valueOf
                TestCaseStatus.valueOf(entity.getStatus()),
                entity.getPriority(),
                entity.getCaseType(),
                entity.getAutomationStatus(),
                entity.getRequirementId(),
                entity.getTaskId(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCurrentVersionNo() == null ? 0 : entity.getCurrentVersionNo(),
                stepList,
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
