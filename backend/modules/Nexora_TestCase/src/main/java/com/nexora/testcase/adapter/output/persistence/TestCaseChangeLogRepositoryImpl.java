package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseChangeLogEntityTableDef.TEST_CASE_CHANGE_LOG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseChangeLogEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseChangeLogMapper;
import com.nexora.testcase.domain.model.ChangeType;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import com.nexora.testcase.domain.repository.TestCaseChangeLogRepository;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 用例变更记录仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本类只有 {@code append} / {@code appendAll} 两个写方法</strong>——
 * 变更记录回答的是「谁在什么时候改了什么」。一个能被修改的变更记录
 * <strong>不能回答这个问题</strong>，而「能改」这件事一旦存在，
 * 就一定会有人为了「修一个笔误」去改它，于是审计链断裂，
 * 且<strong>没有任何报错</strong>。
 *
 * <p>⚠️ <strong>第一版不提供「按 {@code changeType} 筛选」</strong>
 * （{@code 04-api-contract.md} §10 的 O-41 教训）：从而
 * <strong>不可能出现「契约说可选、实现拒绝」的错位</strong>。
 * 本类相应地<strong>也不提供</strong>带类型的重载——契约没承诺的能力，
 * 仓储层不应先有。
 */
@Repository
public class TestCaseChangeLogRepositoryImpl implements TestCaseChangeLogRepository {

    private final TestCaseChangeLogMapper changeLogMapper;

    /**
     * 构造仓储实现。
     *
     * @param changeLogMapper 变更记录 Mapper
     */
    public TestCaseChangeLogRepositoryImpl(TestCaseChangeLogMapper changeLogMapper) {
        this.changeLogMapper = changeLogMapper;
    }

    @Override
    public TestCaseChangeLog append(TestCaseChangeLog changeLog) {
        TestCaseChangeLogEntity entity = toEntity(changeLog);
        changeLogMapper.insert(entity);
        // ⚠️ **必须回填数据库生成的 id**（与 TestCaseAttachmentRepositoryImpl.insert 同一缺陷）
        return TestCaseChangeLog.restore(
                entity.getId(),
                changeLog.tenantId(),
                changeLog.testCaseId(),
                changeLog.changeType(),
                changeLog.fieldName(),
                changeLog.oldValue(),
                changeLog.newValue(),
                changeLog.createdAt(),
                changeLog.createdBy());
    }

    @Override
    public int appendAll(List<TestCaseChangeLog> changeLogs) {
        if (changeLogs == null || changeLogs.isEmpty()) {
            // ⚠️ 空集合时**不得**执行 SQL：某些驱动会把 IN () 退化成
            //    「无条件的 INSERT」，那会写入一整表的数据
            return 0;
        }
        int written = 0;
        for (TestCaseChangeLog changeLog : changeLogs) {
            changeLogMapper.insert(toEntity(changeLog));
            written++;
        }
        return written;
    }

    @Override
    public PageSlice<TestCaseChangeLog> listByTestCase(
            long tenantId, long testCaseId, int pageNumber, int pageSize) {
        // ★ 计数与列表各自新建 wrapper（M05 的 O-26）：
        //   selectCountByQuery 保留 ORDER BY，而 PostgreSQL 拒绝 COUNT(*) ... ORDER BY
        long total = changeLogMapper.selectCountByQuery(scoped(tenantId, testCaseId));
        QueryWrapper listWrapper = scoped(tenantId, testCaseId)
                // id 参与排序是为了给同一 created_at 的多条记录一个稳定顺序，
                // 否则分页时它们可能重复或遗漏
                .orderBy(TEST_CASE_CHANGE_LOG_ENTITY.CREATED_AT.desc(),
                        TEST_CASE_CHANGE_LOG_ENTITY.ID.desc())
                .limit((pageNumber - 1) * pageSize, pageSize);
        List<TestCaseChangeLog> items =
                changeLogMapper.selectListByQuery(listWrapper).stream()
                        .map(TestCaseChangeLogRepositoryImpl::toDomain)
                        .toList();
        return new PageSlice<>(items, total, pageNumber, pageSize);
    }

    @Override
    public long countByTestCase(long tenantId, long testCaseId) {
        return changeLogMapper.selectCountByQuery(scoped(tenantId, testCaseId));
    }

    private static QueryWrapper scoped(long tenantId, long testCaseId) {
        return QueryWrapper.create()
                .where(TEST_CASE_CHANGE_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_CHANGE_LOG_ENTITY.TEST_CASE_ID.eq(testCaseId));
    }

    private static TestCaseChangeLogEntity toEntity(TestCaseChangeLog changeLog) {
        TestCaseChangeLogEntity entity = new TestCaseChangeLogEntity();
        entity.setId(changeLog.id());
        entity.setTenantId(changeLog.tenantId());
        entity.setTestCaseId(changeLog.testCaseId());
        entity.setChangeType(changeLog.changeType().name());
        entity.setFieldName(changeLog.fieldName());
        entity.setOldValue(changeLog.oldValue());
        entity.setNewValue(changeLog.newValue());
        entity.setCreatedAt(changeLog.createdAt());
        entity.setCreatedBy(changeLog.createdBy());
        return entity;
    }

    private static TestCaseChangeLog toDomain(TestCaseChangeLogEntity entity) {
        return TestCaseChangeLog.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTestCaseId() == null ? 0L : entity.getTestCaseId(),
                // 取值由库层 ck_test_case_change_log_type 保证，这里直接 valueOf；
                // 出现非法值说明库层约束被绕过（那是一个必须暴露的问题，不该静默兜底）
                ChangeType.valueOf(entity.getChangeType()),
                entity.getFieldName(),
                entity.getOldValue(),
                entity.getNewValue(),
                entity.getCreatedAt(),
                entity.getCreatedBy());
    }
}
