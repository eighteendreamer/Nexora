package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestProjectEntityTableDef.TEST_PROJECT_ENTITY;
import static com.nexora.testcase.adapter.output.persistence.entity.table.TestSuiteEntityTableDef.TEST_SUITE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.adapter.output.persistence.entity.TestProjectEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestProjectMapper;
import com.nexora.testcase.adapter.output.persistence.mapper.TestSuiteMapper;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestProjectStatus;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 测试项目仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本类<u>有</u> {@code deleteById}</strong>
 * （与 {@code TestCaseRepository} 相反）：测试项目是<strong>容器</strong>，
 * 用户可以删掉一个建错的空容器。但删除有前置条件——
 * 调用方必须先确认它下面没有套件（{@link #hasSuites}），
 * 否则会被 {@code fk_test_suite_test_project} 挡住，
 * 用户看到的是外键错误而不是可读提示。
 *
 * <p><strong>「测试项目归档 ⇒ 其下用例只读」是<u>读时判定</u></strong>
 * （{@code 02-domain-model.md} §4.3）：本类<strong>不做任何批量更新</strong>——
 * 批量把用例改成 {@code ARCHIVED} 会<strong>不可逆</strong>
 * （取消归档时无法知道哪些用例原本就是归档的），且一次操作产生 N 条审计。
 */
@Repository
public class TestProjectRepositoryImpl implements TestProjectRepository {

    private final TestProjectMapper testProjectMapper;

    private final TestSuiteMapper testSuiteMapper;

    /**
     * 构造仓储实现。
     *
     * @param testProjectMapper 测试项目 Mapper
     * @param testSuiteMapper   套件 Mapper（删除前的影响预览需要计数）
     */
    public TestProjectRepositoryImpl(
            TestProjectMapper testProjectMapper, TestSuiteMapper testSuiteMapper) {
        this.testProjectMapper = testProjectMapper;
        this.testSuiteMapper = testSuiteMapper;
    }

    @Override
    public TestProject insert(TestProject testProject) {
        TestProjectEntity entity = toEntity(testProject);
        testProjectMapper.insert(entity);
        // 返回**回填了主键**的新对象（与 M08 的 TaskRepositoryImpl.insert 同一形态）：
        // 聚合是不可变的语义载体，id 由数据库序列生成，
        // 若 insert 不返回，调用方就拿不到新测试项目的 id，创建接口无法返回结果。
        // 版本恒为 0（新建），与库层 DEFAULT 0 一致，无需回写
        return TestProject.restore(
                entity.getId(), testProject.tenantId(), testProject.projectId(),
                testProject.name(), testProject.description(), testProject.status(), 0L,
                testProject.createdAt(), testProject.createdBy(),
                testProject.updatedAt(), testProject.updatedBy());
    }

    @Override
    public Optional<TestProject> updateWithVersion(TestProject testProject) {
        if (testProject.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的测试项目行，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带测试项目标识（id 不能为空）");
        }
        long expectedVersion = testProject.version();
        TestProjectEntity entity = toEntity(testProject);
        // 版本递增只能有一处定义：新版本 = 期望版本 + 1（M08 的 O-36 教训）
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_PROJECT_ENTITY.ID.eq(testProject.id()))
                .and(TEST_PROJECT_ENTITY.TENANT_ID.eq(testProject.tenantId()))
                .and(TEST_PROJECT_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：描述允许被清空（传空串 → 领域层归一化为 null）
        int rows = testProjectMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        testProject.onPersisted(expectedVersion + 1);
        return Optional.of(testProject);
    }

    @Override
    public Optional<TestProject> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_PROJECT_ENTITY.ID.eq(id));
        return Optional.ofNullable(testProjectMapper.selectOneByQuery(wrapper))
                .map(TestProjectRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<TestProject> listByProject(
            long tenantId, long projectId, TestProjectStatus status,
            int pageNumber, int pageSize) {
        // ★ 计数与列表各自新建 wrapper（M05 的 O-26）：
        //   selectCountByQuery 保留 ORDER BY，而 PostgreSQL 拒绝 COUNT(*) ... ORDER BY
        long total = testProjectMapper.selectCountByQuery(
                scoped(tenantId, projectId, status));
        QueryWrapper listWrapper = scoped(tenantId, projectId, status)
                .orderBy(TEST_PROJECT_ENTITY.CREATED_AT.desc(), TEST_PROJECT_ENTITY.ID.desc())
                .limit((pageNumber - 1) * pageSize, pageSize);
        List<TestProject> items = testProjectMapper.selectListByQuery(listWrapper).stream()
                .map(TestProjectRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(items, total, pageNumber, pageSize);
    }

    @Override
    public List<TestProject> listActiveByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = scoped(tenantId, projectId, TestProjectStatus.ACTIVE)
                .orderBy(TEST_PROJECT_ENTITY.CREATED_AT.asc());
        return testProjectMapper.selectListByQuery(wrapper).stream()
                .map(TestProjectRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean existsName(long tenantId, long projectId, String name, Long excludeId) {
        // 应用层的检查只为给出可读的冲突信息（409 TEST_PROJECT_NAME_DUPLICATED）；
        // 真正的唯一性由库层 uk_test_project_name 保证——并发创建时「先查后插」会漏
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_PROJECT_ENTITY.PROJECT_ID.eq(projectId))
                .and(TEST_PROJECT_ENTITY.NAME.eq(name));
        if (excludeId != null) {
            wrapper.and(TEST_PROJECT_ENTITY.ID.ne(excludeId));
        }
        return testProjectMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public boolean hasSuites(long tenantId, long testProjectId) {
        return countSuites(tenantId, testProjectId) > 0L;
    }

    @Override
    public long countSuites(long tenantId, long testProjectId) {
        // ★ 只建一个**不带 ORDER BY** 的 wrapper
        return testSuiteMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.TEST_PROJECT_ID.eq(testProjectId)));
    }

    @Override
    public int deleteById(long tenantId, long id) {
        return testProjectMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_PROJECT_ENTITY.ID.eq(id)));
    }

    private static QueryWrapper scoped(
            long tenantId, long projectId, TestProjectStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_PROJECT_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(TEST_PROJECT_ENTITY.STATUS.eq(status.name()));
        }
        return wrapper;
    }

    private static TestProjectEntity toEntity(TestProject testProject) {
        TestProjectEntity entity = new TestProjectEntity();
        entity.setId(testProject.id());
        entity.setTenantId(testProject.tenantId());
        entity.setProjectId(testProject.projectId());
        entity.setName(testProject.name());
        entity.setDescription(testProject.description());
        entity.setStatus(testProject.status().name());
        entity.setVersion(testProject.version());
        entity.setCreatedAt(testProject.createdAt());
        entity.setCreatedBy(testProject.createdBy());
        entity.setUpdatedAt(testProject.updatedAt());
        entity.setUpdatedBy(testProject.updatedBy());
        return entity;
    }

    private static TestProject toDomain(TestProjectEntity entity) {
        return TestProject.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getName(),
                entity.getDescription(),
                // 取值由库层 ck_test_project_status 保证，直接 valueOf
                TestProjectStatus.valueOf(entity.getStatus()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
