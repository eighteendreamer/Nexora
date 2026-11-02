package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseEntityTableDef.TEST_CASE_ENTITY;
import static com.nexora.testcase.adapter.output.persistence.entity.table.TestSuiteEntityTableDef.TEST_SUITE_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.adapter.output.persistence.entity.TestSuiteEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseMapper;
import com.nexora.testcase.adapter.output.persistence.mapper.TestSuiteMapper;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 测试套件仓储实现（MyBatis-Flex）。
 *
 * <p><strong>★ 前缀匹配一律用 {@code likeLeft}</strong>：MyBatis-Flex 的
 * {@code likeLeft(x)} 生成 {@code LIKE 'x%'}（前缀匹配），{@code likeRight(x)}
 * 生成 {@code LIKE '%x'}（后缀匹配）。用错方向<strong>不报错</strong>，
 * 只会让子树查询静默返回空集。
 *
 * <p><strong>★ 物化路径还额外要求尾斜杠</strong>：{@code '/1/5%'} 会命中
 * {@code '/1/50/'}，把无关套件的路径改坏——而这类损坏<strong>不报错</strong>，
 * 只在后续查询时表现为「某些套件从树里消失了」。
 * {@link #assertTrailingSlash} 是这条纪律的唯一检查点。
 *
 * <p><strong>一处刻意的例外</strong>：{@link #updatePathPrefix} 用
 * {@link JdbcTemplate} 写原生 SQL。原因与 M08 的 {@code moveSubtree} 相同——
 * 批量前缀替换需要 {@code substring(path from n)}，这不是「实体字段赋值」能表达的形状，
 * 而 {@code replace(path, old, new)} 会替换<strong>所有</strong>出现，与「前缀拼接」语义不符。
 *
 * <p>⚠️ <strong>删除套件是「两步走」，顺序不能反</strong>
 * （{@code 03-database-design.md} §3.3，已在真实 PG 18 实测）：
 * ① 先把该套件下的用例退回「未分组」（{@code test_suite_id = NULL}）；
 * ② 再删套件行。顺序颠倒会被 {@code fk_test_case_suite} 挡住——
 * <strong>那是好的</strong>（数据不会坏），但报出来的是外键错误而不是可读提示。
 */
@Repository
public class TestSuiteRepositoryImpl implements TestSuiteRepository {

    private final TestSuiteMapper testSuiteMapper;

    private final TestCaseMapper testCaseMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param testSuiteMapper 套件 Mapper
     * @param testCaseMapper  用例 Mapper（删除前的影响预览需要计数）
     * @param jdbcTemplate    JDBC 模板（仅用于批量前缀替换）
     */
    public TestSuiteRepositoryImpl(
            TestSuiteMapper testSuiteMapper,
            TestCaseMapper testCaseMapper,
            JdbcTemplate jdbcTemplate) {
        this.testSuiteMapper = testSuiteMapper;
        this.testCaseMapper = testCaseMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TestSuite insert(TestSuite suite) {
        TestSuiteEntity entity = toEntity(suite);
        // 第一步：以占位路径 '/0/' 插入并拿到 id。
        // '/0/' 是**格式合法但语义非法**的中间态，库层刻意不拒绝它——
        // 若用 NULL 占位，漏执行第二步时会被索引跳过、无迹可寻
        entity.setPath(SuitePath.placeholder().value());
        testSuiteMapper.insert(entity);
        Long persistedId = entity.getId();
        if (persistedId == null) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_PATH_INVALID,
                    "插入套件后未取到数据库生成的 id，无法回填物化路径");
        }
        // 第二步：在同一事务内回填真实路径（根为 /id/，子为父路径 + id + /）
        SuitePath persistedPath = suite.parentId() == null
                ? SuitePath.rootOf(persistedId)
                : SuitePath.childOf(
                        requireParentPath(suite.tenantId(), suite.parentId()), persistedId);
        TestSuiteEntity patch = new TestSuiteEntity();
        patch.setPath(persistedPath.value());
        testSuiteMapper.updateByQuery(patch, true, QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.ID.eq(persistedId))
                .and(TEST_SUITE_ENTITY.TENANT_ID.eq(suite.tenantId())));
        return TestSuite.restore(
                persistedId, suite.tenantId(), suite.projectId(), suite.testProjectId(),
                suite.parentId(), persistedPath, persistedPath.depth(), suite.name(),
                suite.sortOrder(), suite.version(), suite.createdAt(), suite.createdBy(),
                suite.updatedAt(), suite.updatedBy());
    }

    @Override
    public Optional<TestSuite> updateWithVersion(TestSuite suite) {
        if (suite.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的套件行，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带套件标识（id 不能为空）");
        }
        long expectedVersion = suite.version();
        TestSuiteEntity entity = toEntity(suite);
        // 版本递增只能有一处定义（M08 的 O-36 教训）
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.ID.eq(suite.id()))
                .and(TEST_SUITE_ENTITY.TENANT_ID.eq(suite.tenantId()))
                .and(TEST_SUITE_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：移动为根套件时要把 parent_id 置空
        int rows = testSuiteMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        suite.onPersisted(expectedVersion + 1);
        return Optional.of(suite);
    }

    @Override
    public int updatePathPrefix(
            long tenantId, String oldPrefix, String newPrefix, int depthDelta, long excludeId) {
        assertTrailingSlash(oldPrefix, "旧路径前缀");
        assertTrailingSlash(newPrefix, "新路径前缀");
        // 用 substring(path from n) 而不是 replace(path, old, new)：
        // replace 会替换**所有**出现，而前缀拼接是精确的（仓储接口的约定）。
        // 这里必须走原生 SQL：path = 前缀 || 剩余部分 不是「实体字段赋值」的形状。
        // ★ 同时递增 version：这是批量写，不递增会让并发的「改这个子套件」请求
        //   带着旧的 version 更新成功（乐观锁失效）
        return jdbcTemplate.update(
                "UPDATE project.test_suite"
                        + " SET path = ? || substring(path from ?),"
                        + " depth = depth + ?,"
                        + " version = version + 1"
                        + " WHERE tenant_id = ?"
                        + " AND path LIKE ?"
                        + " AND id <> ?",
                newPrefix,
                oldPrefix.length() + 1,
                depthDelta,
                tenantId,
                oldPrefix + "%",
                excludeId);
    }

    @Override
    public Optional<TestSuite> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.ID.eq(id));
        return Optional.ofNullable(testSuiteMapper.selectOneByQuery(wrapper))
                .map(TestSuiteRepositoryImpl::toDomain);
    }

    @Override
    public List<TestSuite> findSubtree(long tenantId, String pathPrefix, boolean includeSelf) {
        assertTrailingSlash(pathPrefix, "子树前缀");
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                // likeLeft 生成 LIKE '前缀%'。用 likeRight 会生成 LIKE '%前缀'，
                // 整棵子树会静默变成空集，且不报任何错
                .and(TEST_SUITE_ENTITY.PATH.likeLeft(pathPrefix));
        if (!includeSelf) {
            // 自身的 path 恰好等于前缀（物化路径的末段是自身 id），按值排除即可
            wrapper.and(TEST_SUITE_ENTITY.PATH.ne(pathPrefix));
        }
        // 按 path 升序：父路径是子路径的前缀，因此父子天然相邻
        wrapper.orderBy(TEST_SUITE_ENTITY.PATH.asc());
        return testSuiteMapper.selectListByQuery(wrapper).stream()
                .map(TestSuiteRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<TestSuite> findChildren(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.PARENT_ID.eq(parentId))
                .orderBy(TEST_SUITE_ENTITY.SORT_ORDER.asc(), TEST_SUITE_ENTITY.ID.asc());
        return testSuiteMapper.selectListByQuery(wrapper).stream()
                .map(TestSuiteRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<TestSuite> listByTestProject(long tenantId, long testProjectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.TEST_PROJECT_ID.eq(testProjectId))
                .orderBy(TEST_SUITE_ENTITY.PATH.asc());
        return testSuiteMapper.selectListByQuery(wrapper).stream()
                .map(TestSuiteRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int subtreeHeight(long tenantId, SuitePath rootPath) {
        // 子树包含自身（'/1/2/' LIKE '/1/2/%' 成立，% 可以匹配空串），
        // 因此「最深后代的深度 − 根路径深度」就是高度（没有后代时为 0）
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.max(TEST_SUITE_ENTITY.DEPTH))
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.PATH.likeLeft(rootPath.descendantPrefix()));
        Integer maxDepth = testSuiteMapper.selectObjectByQueryAs(wrapper, Integer.class);
        return maxDepth == null ? 0 : maxDepth - rootPath.depth();
    }

    @Override
    public int subtreeSize(long tenantId, SuitePath rootPath) {
        // ⚠️ 与 `subtreeHeight` 同一前缀语义：子树**包含自身**
        //    （'/1/2/' LIKE '/1/2/%' 成立，% 可匹配空串）。
        //    但这里数的是**行数**，不是 max(depth) —— 「高度」回答「会不会超树深」，
        //    「节点数」回答「这条批量 UPDATE 要改多少行」，两个问题不能互相替代。
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.count())
                .from(TEST_SUITE_ENTITY)
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.PATH.likeLeft(rootPath.descendantPrefix()));
        Long count = testSuiteMapper.selectObjectByQueryAs(wrapper, Long.class);
        return count == null ? 0 : count.intValue();
    }

    @Override
    public int maxSortOrder(long tenantId, Long parentId) {
        // ★ 只建一个**不带 ORDER BY** 的 wrapper（M05 的 O-26）
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.max(TEST_SUITE_ENTITY.SORT_ORDER))
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId));
        if (parentId == null) {
            // ⚠️ 必须显式判 IS NULL：eq(null) 会被 MyBatis-Flex 当成
            //    「条件不生效」直接忽略，于是根层级会拿到**全表**最大值
            wrapper.and(TEST_SUITE_ENTITY.PARENT_ID.isNull());
        } else {
            wrapper.and(TEST_SUITE_ENTITY.PARENT_ID.eq(parentId));
        }
        Integer max = testSuiteMapper.selectObjectByQueryAs(wrapper, Integer.class);
        return max == null ? 0 : max;
    }

    @Override
    public boolean existsSiblingName(long tenantId, Long parentId, String name, Long excludeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.NAME.eq(name));
        if (parentId == null) {
            // 同 maxSortOrder：根层级必须显式判 IS NULL
            wrapper.and(TEST_SUITE_ENTITY.PARENT_ID.isNull());
        } else {
            wrapper.and(TEST_SUITE_ENTITY.PARENT_ID.eq(parentId));
        }
        if (excludeId != null) {
            wrapper.and(TEST_SUITE_ENTITY.ID.ne(excludeId));
        }
        return testSuiteMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public long countCasesInSubtree(long tenantId, long suiteId) {
        // ⚠️ **必须与删除使用同一套「子树」定义**（都是带尾斜杠的前缀匹配）。
        //    两者若用了不同的定义，用户会看到「将删除 5 个用例」而实际删了 7 个——
        //    而这是**不可逆操作**（01-module-design.md §9 的判据：
        //    降级的底线是「不可逆操作不能在没有完整信息时执行」）。
        //
        //    实现方式：先取该套件的 path（一次查询），再用 likeLeft 前缀匹配
        SuitePath path = requireSuitePath(tenantId, suiteId);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ENTITY.TEST_SUITE_ID.in(
                        QueryWrapper.create()
                                .select(TEST_SUITE_ENTITY.ID)
                                .from(TEST_SUITE_ENTITY)
                                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                                .and(TEST_SUITE_ENTITY.PATH.likeLeft(path.descendantPrefix()))));
        return testCaseMapper.selectCountByQuery(wrapper);
    }

    @Override
    public int deleteById(long tenantId, long id) {
        // ⚠️ 本方法**不删子树**，也**不把用例退回未分组**——
        //    调用方必须按「① detachFromSuite → ② deleteById」的顺序执行
        //    （见类注释）。顺序颠倒会被 fk_test_case_suite 挡住，
        //    那是好的（数据不会坏），但报出来的是外键错误而不是可读提示
        return testSuiteMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_SUITE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_SUITE_ENTITY.ID.eq(id)));
    }

    /**
     * 读取套件的物化路径（「影响预览」与「移动」都需要它）。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @return 套件的路径
     * @throws NexoraException 套件不存在
     */
    private SuitePath requireSuitePath(long tenantId, long suiteId) {
        return findById(tenantId, suiteId)
                .map(TestSuite::path)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_SUITE_NOT_FOUND,
                        "套件不存在或无权访问：" + suiteId));
    }

    /**
     * 读取父套件的物化路径（「两步插入」的第二步需要它）。
     *
     * <p>父套件必然存在（库层 {@code fk_test_suite_parent} 会在插入时拒绝悬空引用），
     * 走到「不存在」说明父子关系在同一事务里被别的路径改过——此时直接失败，
     * 而不是拼出一个错误的路径。
     *
     * @param tenantId 租户标识
     * @param parentId 父套件标识
     * @return 父套件的物化路径
     */
    private SuitePath requireParentPath(long tenantId, long parentId) {
        return findById(tenantId, parentId)
                .map(TestSuite::path)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_SUITE_PATH_INVALID,
                        "父套件不存在，无法拼接物化路径：parentId=" + parentId));
    }

    /**
     * 前缀必须以 {@code '/'} 结尾。
     *
     * <p>没有尾斜杠时 {@code '/1/5'} 会同时命中 {@code '/1/50/'}：在子树查询里表现为
     * 「多查到无关套件」，在批量前缀替换里表现为「把无关套件的 path 改坏」——
     * 后者<strong>不报错</strong>，只在后续查询时表现为「某些套件从树里消失了」。
     *
     * @param prefix 前缀
     * @param field  字段描述，用于错误信息
     * @throws IllegalArgumentException 前缀为空或不以 {@code '/'} 结尾
     */
    private static void assertTrailingSlash(String prefix, String field) {
        if (prefix == null || !prefix.endsWith("/")) {
            throw new IllegalArgumentException(
                    field + "必须以 '/' 结尾，否则会误匹配相邻编号（'/1/5' 命中 '/1/50/'）：" + prefix);
        }
    }

    private static TestSuiteEntity toEntity(TestSuite suite) {
        TestSuiteEntity entity = new TestSuiteEntity();
        entity.setId(suite.id());
        entity.setTenantId(suite.tenantId());
        entity.setProjectId(suite.projectId());
        entity.setTestProjectId(suite.testProjectId());
        entity.setParentId(suite.parentId());
        entity.setPath(suite.path().value());
        entity.setDepth(suite.depth());
        entity.setName(suite.name());
        entity.setSortOrder(suite.sortOrder());
        entity.setVersion(suite.version());
        entity.setCreatedAt(suite.createdAt());
        entity.setCreatedBy(suite.createdBy());
        entity.setUpdatedAt(suite.updatedAt());
        entity.setUpdatedBy(suite.updatedBy());
        return entity;
    }

    private static TestSuite toDomain(TestSuiteEntity entity) {
        return TestSuite.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getTestProjectId() == null ? 0L : entity.getTestProjectId(),
                entity.getParentId(),
                new SuitePath(entity.getPath()),
                entity.getDepth() == null ? 0 : entity.getDepth(),
                entity.getName(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
