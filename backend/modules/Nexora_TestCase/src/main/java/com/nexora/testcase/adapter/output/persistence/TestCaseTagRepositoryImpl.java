package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseTagEntityTableDef.TEST_CASE_TAG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseTagEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseTagMapper;
import com.nexora.testcase.domain.repository.TestCaseTagRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 用例 ↔ 项目标签 关联仓储实现（MyBatis-Flex）。
 *
 * <p><strong>标签的定义在 M06</strong>（{@code project.project_label}），
 * M09 只存 {@code label_id}。本仓储<strong>不校验标签是否属于项目</strong>——
 * 那是 {@code ProjectFacadeAdapter.requireLabelsInProject} 的职责，
 * 仓储只负责「存 / 取 / 替换」。
 *
 * <p>⚠️ <strong>本表没有代理键</strong>（主键是复合的
 * {@code (test_case_id, label_id)}），因此<strong>不得</strong>使用
 * {@code updateById} / {@code deleteById}——它们只按 {@code testCaseId} 定位，
 * 会<strong>改/删掉该用例的所有标签行</strong>。删除一律走 {@code QueryWrapper}。
 */
@Repository
public class TestCaseTagRepositoryImpl implements TestCaseTagRepository {

    private final TestCaseTagMapper tagMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param tagMapper    标签关联 Mapper
     * @param jdbcTemplate JDBC 模板（仅用于孤儿行巡检）
     */
    public TestCaseTagRepositoryImpl(TestCaseTagMapper tagMapper, JdbcTemplate jdbcTemplate) {
        this.tagMapper = tagMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public int replaceAll(long tenantId, long testCaseId, Collection<Long> labelIds) {
        // ① 先删全部旧关联。
        //    ⚠️ **空集合也必须执行 DELETE**：「把标签全部清空」是一个合法请求，
        //       若把空集合当成「没有变化」跳过，用户会发现标签删不掉且不报错
        tagMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_TAG_ENTITY.TEST_CASE_ID.eq(testCaseId)));
        if (labelIds == null || labelIds.isEmpty()) {
            return 0;
        }
        // ② 插新。⚠️ **必须先按 LinkedHashSet 去重**：
        //    (test_case_id, label_id) 是复合主键，重复的 labelId 会报主键冲突
        //    （用户看到的是「保存失败」这种没有信息量的错误）。
        //    去重属于「规范化」，应用层也会做一遍；这里兜底是刻意的
        LinkedHashSet<Long> distinct = new LinkedHashSet<>(labelIds);
        Instant now = Instant.now();
        List<TestCaseTagEntity> rows = new ArrayList<>(distinct.size());
        for (Long labelId : distinct) {
            if (labelId == null) {
                continue;
            }
            TestCaseTagEntity entity = new TestCaseTagEntity();
            entity.setTestCaseId(testCaseId);
            entity.setTenantId(tenantId);
            entity.setLabelId(labelId);
            entity.setCreatedAt(now);
            rows.add(entity);
        }
        for (TestCaseTagEntity row : rows) {
            tagMapper.insert(row);
        }
        return rows.size();
    }

    @Override
    public List<Long> findLabelIds(long tenantId, long testCaseId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_TAG_ENTITY.TEST_CASE_ID.eq(testCaseId))
                .orderBy(TEST_CASE_TAG_ENTITY.CREATED_AT.asc());
        return tagMapper.selectListByQuery(wrapper).stream()
                .map(TestCaseTagEntity::getLabelId)
                .toList();
    }

    @Override
    public Map<Long, List<Long>> findLabelIdsByTestCases(
            long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            return Map.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_TAG_ENTITY.TEST_CASE_ID.in(testCaseIds))
                .orderBy(TEST_CASE_TAG_ENTITY.CREATED_AT.asc());
        Map<Long, List<Long>> grouped = new LinkedHashMap<>();
        for (TestCaseTagEntity entity : tagMapper.selectListByQuery(wrapper)) {
            grouped.computeIfAbsent(entity.getTestCaseId(), key -> new ArrayList<>())
                    .add(entity.getLabelId());
        }
        return grouped;
    }

    @Override
    public List<Long> findTestCaseIdsByLabel(long tenantId, long labelId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_TAG_ENTITY.LABEL_ID.eq(labelId))
                .orderBy(TEST_CASE_TAG_ENTITY.TEST_CASE_ID.asc());
        return tagMapper.selectListByQuery(wrapper).stream()
                .map(TestCaseTagEntity::getTestCaseId)
                .toList();
    }

    @Override
    public int deleteByTestCase(long tenantId, long testCaseId) {
        return tagMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_TAG_ENTITY.TEST_CASE_ID.eq(testCaseId)));
    }

    @Override
    public List<Long> findOrphanLabelIds(long tenantId, int limit) {
        // ⚠️ **本查询跨模块读 M06 的表**（project.project_label）——
        //    这与硬约束 1 冲突，因此它**不是常规查询**：
        //    它是**运维巡检**，运行在数据治理脚本里，不在应用请求路径上。
        //    参照 M08 的 TaskLabelRepositoryImpl.findOrphanLabelIds 的同一取舍。
        //
        //    为什么要这样做：标签被 M06 删除后本表会留孤儿行，而
        //    **M09 不订阅 ProjectLabelChangedEvent**（01-module-design.md §4.7），
        //    因此巡检 + 界面降级是唯一的防线。
        //    （它是够的——悬空引用不影响用例本身的可读性。）
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT t.label_id FROM project.test_case_tag t"
                        + " LEFT JOIN project.project_label l"
                        + "   ON l.id = t.label_id AND l.tenant_id = t.tenant_id"
                        + " WHERE t.tenant_id = ? AND l.id IS NULL"
                        + " ORDER BY t.label_id"
                        + " LIMIT ?",
                Long.class,
                tenantId,
                limit);
    }
}
