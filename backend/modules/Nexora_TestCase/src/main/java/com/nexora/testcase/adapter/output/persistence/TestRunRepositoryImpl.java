package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestRunEntityTableDef.TEST_RUN_ENTITY;
import static com.nexora.testcase.adapter.output.persistence.entity.table.TestRunItemEntityTableDef.TEST_RUN_ITEM_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestRunEntity;
import com.nexora.testcase.adapter.output.persistence.entity.TestRunItemEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestRunItemMapper;
import com.nexora.testcase.adapter.output.persistence.mapper.TestRunMapper;
import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import com.nexora.testcase.domain.model.TestRunItemResult;
import com.nexora.testcase.domain.model.TestRunStatus;
import com.nexora.testcase.domain.repository.TestRunRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 测试执行轮次与明细仓储实现（MyBatis-Flex）。
 */
@Repository
public class TestRunRepositoryImpl implements TestRunRepository {

    private final TestRunMapper runMapper;
    private final TestRunItemMapper itemMapper;

    /**
     * 构造。
     *
     * @param runMapper  轮次 Mapper
     * @param itemMapper 明细 Mapper
     */
    public TestRunRepositoryImpl(TestRunMapper runMapper, TestRunItemMapper itemMapper) {
        this.runMapper = runMapper;
        this.itemMapper = itemMapper;
    }

    @Override
    public TestRun insertRun(TestRun run) {
        TestRunEntity entity = toRunEntity(run);
        runMapper.insert(entity);
        return toRunDomain(entity);
    }

    @Override
    public List<TestRunItem> insertItems(List<TestRunItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<TestRunItem> saved = new ArrayList<>(items.size());
        for (TestRunItem item : items) {
            TestRunItemEntity entity = toItemEntity(item);
            itemMapper.insert(entity);
            saved.add(toItemDomain(entity));
        }
        return saved;
    }

    @Override
    public Optional<TestRun> findRunById(long tenantId, long runId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_RUN_ENTITY.ID.eq(runId));
        return Optional.ofNullable(runMapper.selectOneByQuery(wrapper))
                .map(TestRunRepositoryImpl::toRunDomain);
    }

    @Override
    public List<TestRun> listByTestProject(long tenantId, long testProjectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_RUN_ENTITY.TEST_PROJECT_ID.eq(testProjectId))
                .orderBy(TEST_RUN_ENTITY.CREATED_AT.desc(), TEST_RUN_ENTITY.ID.desc());
        return runMapper.selectListByQuery(wrapper).stream()
                .map(TestRunRepositoryImpl::toRunDomain)
                .toList();
    }

    @Override
    public List<TestRunItem> findItemsByRunId(long tenantId, long runId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ITEM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_RUN_ITEM_ENTITY.TEST_RUN_ID.eq(runId))
                .orderBy(TEST_RUN_ITEM_ENTITY.ID.asc());
        return itemMapper.selectListByQuery(wrapper).stream()
                .map(TestRunRepositoryImpl::toItemDomain)
                .toList();
    }

    @Override
    public List<TestRunItem> findItemsByRunIds(long tenantId, Collection<Long> runIds) {
        if (runIds == null || runIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ITEM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_RUN_ITEM_ENTITY.TEST_RUN_ID.in(runIds))
                .orderBy(TEST_RUN_ITEM_ENTITY.ID.asc());
        return itemMapper.selectListByQuery(wrapper).stream()
                .map(TestRunRepositoryImpl::toItemDomain)
                .toList();
    }

    @Override
    public Optional<TestRunItem> findItemById(long tenantId, long runId, long itemId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ITEM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_RUN_ITEM_ENTITY.TEST_RUN_ID.eq(runId))
                .and(TEST_RUN_ITEM_ENTITY.ID.eq(itemId));
        return Optional.ofNullable(itemMapper.selectOneByQuery(wrapper))
                .map(TestRunRepositoryImpl::toItemDomain);
    }

    @Override
    public TestRunItem updateItem(TestRunItem item) {
        if (item.id() == null) {
            throw new IllegalArgumentException("更新执行明细必须携带主键 id");
        }
        TestRunItemEntity entity = toItemEntity(item);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ITEM_ENTITY.TENANT_ID.eq(item.tenantId()))
                .and(TEST_RUN_ITEM_ENTITY.TEST_RUN_ID.eq(item.testRunId()))
                .and(TEST_RUN_ITEM_ENTITY.ID.eq(item.id()));
        itemMapper.updateByQuery(entity, false, wrapper);
        return toItemDomain(entity);
    }

    @Override
    public Optional<TestRun> updateRunWithVersion(TestRun run) {
        if (run.id() == null) {
            throw new IllegalArgumentException("乐观锁更新轮次必须携带主键 id");
        }
        long expectedVersion = run.version();
        TestRunEntity entity = toRunEntity(run);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_RUN_ENTITY.ID.eq(run.id()))
                .and(TEST_RUN_ENTITY.TENANT_ID.eq(run.tenantId()))
                .and(TEST_RUN_ENTITY.VERSION.eq(expectedVersion));
        int rows = runMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        run.onPersisted(expectedVersion + 1);
        return Optional.of(run);
    }

    private static TestRunEntity toRunEntity(TestRun run) {
        TestRunEntity entity = new TestRunEntity();
        entity.setId(run.id());
        entity.setTenantId(run.tenantId());
        entity.setProjectId(run.projectId());
        entity.setTestProjectId(run.testProjectId());
        entity.setName(run.name());
        entity.setStatus(run.status().name());
        entity.setEnvironment(run.environment());
        entity.setCreatedBy(run.createdBy());
        entity.setCreatedAt(run.createdAt());
        entity.setCompletedAt(run.completedAt());
        entity.setUpdatedAt(run.updatedAt());
        entity.setVersion(run.version());
        return entity;
    }

    private static TestRun toRunDomain(TestRunEntity entity) {
        return TestRun.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getTestProjectId() == null ? 0L : entity.getTestProjectId(),
                entity.getName(),
                TestRunStatus.valueOf(entity.getStatus()),
                entity.getEnvironment(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getCompletedAt(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }

    private static TestRunItemEntity toItemEntity(TestRunItem item) {
        TestRunItemEntity entity = new TestRunItemEntity();
        entity.setId(item.id());
        entity.setTenantId(item.tenantId());
        entity.setTestRunId(item.testRunId());
        entity.setTestCaseId(item.testCaseId());
        entity.setCaseCode(item.caseCode());
        entity.setCaseTitle(item.caseTitle());
        entity.setExternalItemId(item.externalItemId());
        entity.setResult(item.result().name());
        entity.setActualResult(item.actualResult());
        entity.setDefectTaskId(item.defectTaskId());
        entity.setExecutedBy(item.executedBy());
        entity.setExecutedAt(item.executedAt());
        entity.setUpdatedAt(item.updatedAt());
        return entity;
    }

    private static TestRunItem toItemDomain(TestRunItemEntity entity) {
        return TestRunItem.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTestRunId() == null ? 0L : entity.getTestRunId(),
                entity.getTestCaseId() == null ? 0L : entity.getTestCaseId(),
                entity.getCaseCode(),
                entity.getCaseTitle(),
                entity.getExternalItemId(),
                TestRunItemResult.valueOf(entity.getResult()),
                entity.getActualResult(),
                entity.getDefectTaskId(),
                entity.getExecutedBy(),
                entity.getExecutedAt(),
                entity.getUpdatedAt());
    }
}
