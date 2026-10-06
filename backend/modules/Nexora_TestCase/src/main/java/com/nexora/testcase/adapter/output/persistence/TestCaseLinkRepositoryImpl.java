package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseLinkEntityTableDef.TEST_CASE_LINK_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseLinkEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseLinkMapper;
import com.nexora.testcase.domain.model.TestCaseLink;
import com.nexora.testcase.domain.repository.TestCaseLinkRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 用例外部链接仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本表的语义是「用例的外部链接」</strong>（URL），
 * <strong>不是</strong>需求 / 任务关联——那两项是 {@code test_case} 的两个单值外键。
 *
 * <p><strong>{@code url} 的 scheme 约束由库层表达</strong>
 * （{@code ck_test_case_link_url_scheme}：{@code url ~ '^https?://'}）。
 * 领域层的 {@code TestCaseLink.requireHttpUrl} 会把 scheme 归一化为小写，
 * 使两层判定一致（PostgreSQL 的 {@code ~} 区分大小写，而 RFC 3986 规定 scheme 不区分）。
 * 本仓储<strong>不重复校验</strong>——那是领域对象的职责（硬约束 ②）。
 *
 * <p>⚠️ <strong>{@code updateByQuery} 用 {@code ignoreNulls = false}</strong>：
 * 链接的 {@code title} / {@code url} 都可能被改，且 {@code sortOrder} 是基本类型，
 * 跳过 null 字段会让「改某一项」之外的字段被意外保留旧值——
 * 这与 M08 的取舍一致（那一次是「清空 parent_id」，这一次是「避免部分更新」）。
 */
@Repository
public class TestCaseLinkRepositoryImpl implements TestCaseLinkRepository {

    private final TestCaseLinkMapper linkMapper;

    /**
     * 构造仓储实现。
     *
     * @param linkMapper 链接 Mapper
     */
    public TestCaseLinkRepositoryImpl(TestCaseLinkMapper linkMapper) {
        this.linkMapper = linkMapper;
    }

    @Override
    public TestCaseLink insert(TestCaseLink link) {
        TestCaseLinkEntity entity = toEntity(link);
        linkMapper.insert(entity);
        // ⚠️ **必须回填数据库生成的 id**（与 TestCaseAttachmentRepositoryImpl.insert 同一缺陷）：
        //    返回传入的对象会让 id 为 null。当前调用方（替换链接）只用返回值计数，
        //    因此**没有用户可见的症状**——但契约是「返回带标识的链接」，
        //    下一个调用方会踩到它，而那时排查要从「为什么 id 是 null」开始。
        return TestCaseLink.restore(
                entity.getId(),
                link.tenantId(),
                link.testCaseId(),
                link.title(),
                link.url(),
                link.sortOrder(),
                link.createdAt(),
                link.createdBy());
    }

    @Override
    public int update(TestCaseLink link) {
        if (link.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id——一次更新会改掉本租户内所有链接行，且不报错。
            // 必须在这里拦下（**即使本表没有乐观锁，这条防御仍然必要**）
            throw new IllegalArgumentException("更新链接必须携带链接标识（id 不能为空）");
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.ID.eq(link.id()))
                .and(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(link.tenantId()));
        // ignoreNulls = false：见类注释——避免「部分更新」把未传的字段留成旧值
        return linkMapper.updateByQuery(toEntity(link), false, wrapper);
    }

    @Override
    public Optional<TestCaseLink> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.ID.eq(id));
        return Optional.ofNullable(linkMapper.selectOneByQuery(wrapper))
                .map(TestCaseLinkRepositoryImpl::toDomain);
    }

    @Override
    public List<TestCaseLink> listByTestCase(long tenantId, long testCaseId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.TEST_CASE_ID.eq(testCaseId))
                .orderBy(TEST_CASE_LINK_ENTITY.SORT_ORDER.asc(),
                        TEST_CASE_LINK_ENTITY.ID.asc());
        return linkMapper.selectListByQuery(wrapper).stream()
                .map(TestCaseLinkRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Map<Long, List<TestCaseLink>> listByTestCases(
            long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            return Map.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.TEST_CASE_ID.in(testCaseIds))
                .orderBy(TEST_CASE_LINK_ENTITY.SORT_ORDER.asc(),
                        TEST_CASE_LINK_ENTITY.ID.asc());
        Map<Long, List<TestCaseLink>> grouped = new LinkedHashMap<>();
        for (TestCaseLinkEntity entity : linkMapper.selectListByQuery(wrapper)) {
            grouped.computeIfAbsent(entity.getTestCaseId(), key -> new ArrayList<>())
                    .add(toDomain(entity));
        }
        return grouped;
    }

    @Override
    public int countByTestCase(long tenantId, long testCaseId) {
        return (int) linkMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.TEST_CASE_ID.eq(testCaseId)));
    }

    @Override
    public int delete(long tenantId, long id) {
        return linkMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.ID.eq(id)));
    }

    @Override
    public int deleteByTestCase(long tenantId, long testCaseId) {
        return linkMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_LINK_ENTITY.TEST_CASE_ID.eq(testCaseId)));
    }

    private static TestCaseLinkEntity toEntity(TestCaseLink link) {
        TestCaseLinkEntity entity = new TestCaseLinkEntity();
        entity.setId(link.id());
        entity.setTenantId(link.tenantId());
        entity.setTestCaseId(link.testCaseId());
        entity.setTitle(link.title());
        entity.setUrl(link.url());
        entity.setSortOrder(link.sortOrder());
        entity.setCreatedAt(link.createdAt());
        entity.setCreatedBy(link.createdBy());
        return entity;
    }

    private static TestCaseLink toDomain(TestCaseLinkEntity entity) {
        return TestCaseLink.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTestCaseId() == null ? 0L : entity.getTestCaseId(),
                entity.getTitle(),
                entity.getUrl(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(),
                entity.getCreatedBy());
    }
}
