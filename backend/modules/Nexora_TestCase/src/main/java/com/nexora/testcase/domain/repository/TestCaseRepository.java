package com.nexora.testcase.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestCaseStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 测试用例仓储。
 *
 * <p><strong>不提供 {@code delete}</strong>——本模块没有物理删除，
 * 只有归档（{@code 02-domain-model.md} §11，与 M07 / M08 同取舍）。
 * 用接口的形状<strong>强制</strong>这一点：没有方法就无法调用，
 * 比在 Javadoc 里写「请不要删除」可靠。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供
 * 「不带租户查全部」的重载——否则调用方很容易写出跨租户查询，
 * 而这类越权<strong>不会报错</strong>，只会静默读到别人的数据。
 */
public interface TestCaseRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       用例标识
     * @return 用例，不存在时为空
     */
    Optional<TestCase> findById(long tenantId, long id);

    /**
     * 批量按标识查（避免 N+1）。
     *
     * @param tenantId 租户标识
     * @param ids      用例标识集合
     * @return 用例列表（缺失的标识被忽略）
     */
    List<TestCase> findAllByIds(long tenantId, Collection<Long> ids);

    /**
     * 新增（{@code id} 为 {@code null} 时使用）。
     *
     * @param testCase 用例
     * @return 落库后的用例（含生成的主键与初始 {@code version}）
     */
    TestCase insert(TestCase testCase);

    /**
     * 按乐观锁更新（<strong>版本不匹配时返回空</strong>，由调用方转
     * {@code TEST_CASE_VERSION_CONFLICT}）。
     *
     * <p><strong>为什么返回 {@code Optional} 而不是抛异常或返回影响行数</strong>：
     * 「更新了几行」需要调用方判断 {@code 0 == 冲突}，
     * 而 {@code 1 == 成功} 之外还可能是「WHERE 匹配了 0 行」——
     * 用 {@code Optional} 让「冲突」成为<strong>类型上可见</strong>的结果，
     * 调用方无法忽略它。
     *
     * <p>⚠️ <strong>实现者的三条硬要求</strong>（照抄 M08 的
     * {@code TaskWorkLogRepositoryImpl} 的 O-36 教训）：
     * <ol>
     *   <li><strong>递增只能有一处定义</strong>：新版本 = {@code testCase.version() + 1}。
     *       M08 曾同时让适配器写 {@code entity.setVersion(expectedVersion + 1)}、
     *       又让聚合沿用旧版本，结果是<strong>库里的 version 是 1、接口响应里的是 0</strong>
     *       （O-36）。本接口用 {@link TestCase#onPersisted(long)} 把新版本
     *       <strong>回写给聚合</strong>，因此「实体上的版本」与「返回的聚合上的版本」
     *       必须是<strong>同一个表达式算出的同一个值</strong>。</li>
     *   <li><strong>必须校验 {@code id} 非空</strong>：MyBatis-Flex 的
     *       {@code eq(null)} 会被当成「条件不生效」直接忽略，
     *       于是 {@code WHERE} 只剩 {@code tenant_id + version}——
     *       <strong>一次更新会改掉本租户内所有版本号相同的行，且不报错</strong>。
     *       必须在适配器入口显式拦下。</li>
     *   <li><strong>递增由库层完成</strong>：{@code SET version = version + 1}
     *       {@code WHERE version = :expected}，不要先读再写。</li>
     * </ol>
     *
     * @param testCase 用例（其 {@code version} 是期望的旧版本）
     * @return 更新后的用例（含新 {@code version}）；版本不匹配时为空
     */
    Optional<TestCase> updateWithVersion(TestCase testCase);

    /**
     * 列表查询（含筛选与分页）。
     *
     * <p>返回 Core 的 {@link PageSlice}（<strong>不另建同形类型</strong>）——
     * 硬约束 ②「同一规则只能有一个可信实现」同样适用于分页载体：
     * 本模块若自定义一个同形的 {@code PageSlice}，两个类型会各自演化，
     * 而<strong>编译器不会发现它们已经不一致</strong>。
     * 注意其页码字段名是 {@code pageNumber}（不是 {@code page}）。
     *
     * @param query 查询条件
     * @return 分页结果
     */
    PageSlice<TestCase> list(TestCaseQuery query);

    /**
     * 是否存在某编码（创建前的防御性查重；库层 {@code uk_test_case_code} 兜底）。
     *
     * @param tenantId 租户标识
     * @param code     编码
     * @return 存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, TestCaseCode code);

    /**
     * 统计某需求下的用例数（<strong>供 M13 覆盖率报表</strong>，走部分索引）。
     *
     * <p><strong>本方法是 M13 唯一的正确取数路径</strong>：
     * M13 禁止直接 {@code SELECT ... FROM project.test_case}
     * （那是跨模块读表，违反硬约束 1），必须调本模块的 Facade。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 用例数
     */
    long countByRequirement(long tenantId, long requirementId);

    /**
     * 统计某（M06）项目下的用例数。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 用例数
     */
    long countByProject(long tenantId, long projectId);

    /**
     * 统计某（M06）项目下<strong>指定状态</strong>的用例数。
     *
     * <p>⚠️ <strong>它必须是一次 {@code COUNT} 而不是「查出来再 size()」</strong>：
     * 后者会把整表拉回应用进程——对一个有几万条用例的项目，
     * 那是一次<strong>几 MB 的无谓传输</strong>，而调用方只要一个数字。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param status    状态
     * @return 用例数
     */
    long countByProject(long tenantId, long projectId, TestCaseStatus status);

    /**
     * 查某 M06 项目下的用例（<strong>不做可见性过滤</strong>，供对外 Facade 使用）。
     *
     * <p>⚠️ <strong>它<u>不</u>做可见性过滤</strong>——调用方是内部模块
     * （M13 / M19），不是用户请求；它的用户可能根本没有用例权限。
     * 可见性是<strong>入口（HTTP 层）</strong>的职责，不是 Facade 的职责
     * （与 M06 / M07 / M08 同一原则）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param status    状态筛选，可空（不筛）
     * @param limit     取用上限
     * @return 用例列表（按 {@code updated_at} 降序）
     */
    List<TestCase> findByProject(long tenantId, long projectId, TestCaseStatus status, int limit);

    /**
     * 查某需求关联的用例（<strong>不做可见性过滤</strong>，供 M13 覆盖率报表反查）。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @param limit         取用上限
     * @return 用例列表
     */
    List<TestCase> findByRequirement(long tenantId, long requirementId, int limit);

    /**
     * 查某任务关联的用例（<strong>不做可见性过滤</strong>）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @param limit    取用上限
     * @return 用例列表
     */
    List<TestCase> findByTask(long tenantId, long taskId, int limit);

    /**
     * 统计某测试项目下的用例数。
     *
     * @param tenantId      租户标识
     * @param testProjectId 测试项目标识
     * @return 用例数
     */
    long countByTestProject(long tenantId, long testProjectId);

    /**
     * 统计某套件下的用例数（**删除套件前的确认提示**需要它）。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @return 用例数
     */
    long countBySuite(long tenantId, long suiteId);

    /**
     * 列出某套件下的用例（移动套件 / 删除套件时批量处理）。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @return 用例列表
     */
    List<TestCase> findBySuite(long tenantId, long suiteId);

    /**
     * 把某套件下的所有用例退回「未分组」（<strong>删除套件的第 ① 步</strong>）。
     *
     * <p>⚠️ <strong>本方法必须与套件的 {@code DELETE} 在同一事务内调用</strong>，
     * 且<strong>必须在外键报错之前</strong>执行（{@code 03-database-design.md} §3.3）。
     * 顺序颠倒会被 {@code fk_test_case_suite} 挡住——那是好的，
     * 但报出来的是外键错误而不是可读提示。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @param operator 操作人
     * @param now      当前时间
     * @return 受影响的行数
     */
    int detachFromSuite(long tenantId, long suiteId, String operator, Instant now);

    /**
     * 分页条件（<strong>值对象</strong>，避免长参数列表）。
     *
     * <p>⚠️ <strong>本对象同时承载「租户」「可见性」与「筛选」三组条件</strong>——
     * 这是刻意的（与 M07 的 {@code RequirementQuery} + 独立可见性参数
     * <strong>不同</strong>）。判据来自 {@code 05-permission-matrix.md} §6.3：
     * <strong>「M09 的可见性判定只需要一次——拿到 {@code visibleProjects} 后
     * 按 {@code project_id IN (...)} 过滤」</strong>。
     * 既然可见性就是「项目集合」这一个条件，把它放进查询对象比再加一个参数类型更直接。
     *
     * <p>⚠️ <strong>{@code tenantId} 必须在这里、而不是做成仓储的实例字段</strong>：
     * 仓储是<strong>单例 bean</strong>，把租户存进实例字段会让并发请求互相覆盖，
     * 表现为<strong>跨租户读到别人的数据，且不报错</strong>。
     * 它也不能由客户端传入——{@code tenantId} 一律来自服务端上下文
     * （{@code TenantContext}），查询服务在构造本对象时填入。
     *
     * <p><strong>为什么必须有可见性字段</strong>：端点 #15
     * {@code GET /api/v1/testcases} 是<strong>跨项目</strong>的「用例池」
     * （{@code 04-api-contract.md} §4.3）——只给一个 {@code projectId} 表达不了它。
     *
     * @param tenantId         租户标识（**服务端来源**，不可由客户端指定）
     * @param projectId        所属 M06 项目；{@code null} 表示<strong>跨项目</strong>（池视图）
     * @param testProjectId    测试项目，可空（不筛）
     * @param testSuiteId      套件，可空（不筛）
     * @param ungroupedOnly    只看未分组（{@code test_suite_id IS NULL}）；
     *                         <strong>为 {@code true} 时 {@code testSuiteId} 必须为 {@code null}</strong>
     * @param status           状态，可空（不筛）
     * @param keyword          标题关键字（大小写不敏感匹配，可空）
     * @param unrestricted     可见性：数据范围是否不受限（治理者 / 平台管理员为 {@code true}）
     * @param visibleProjectIds 可见性：受限时的可见项目集合；
     *                         {@code unrestricted = false} 时使用
     * @param page             页码，从 1 开始
     * @param pageSize         每页条数（1–100）
     * @param requirementId    关联需求筛选，可为 {@code null}
     */
    record TestCaseQuery(
            long tenantId,
            Long projectId,
            Long testProjectId,
            Long testSuiteId,
            boolean ungroupedOnly,
            TestCaseStatus status,
            String keyword,
            boolean unrestricted,
            Collection<Long> visibleProjectIds,
            int page,
            int pageSize,
            Long requirementId) {

        /**
         * 兼容旧构造器（不含关联需求筛选）。
         *
         * @param tenantId          租户标识
         * @param projectId         项目标识
         * @param testProjectId     测试项目标识
         * @param testSuiteId       套件标识
         * @param ungroupedOnly     只看未分组
         * @param status            状态
         * @param keyword           关键字
         * @param unrestricted      是否治理者
         * @param visibleProjectIds 可见项目集合
         * @param page              页码
         * @param pageSize          每页条数
         */
        @SuppressWarnings("checkstyle:ParameterNumber")
        public TestCaseQuery(
                long tenantId,
                Long projectId,
                Long testProjectId,
                Long testSuiteId,
                boolean ungroupedOnly,
                TestCaseStatus status,
                String keyword,
                boolean unrestricted,
                Collection<Long> visibleProjectIds,
                int page,
                int pageSize) {
            this(tenantId, projectId, testProjectId, testSuiteId, ungroupedOnly,
                    status, keyword, unrestricted, visibleProjectIds, page, pageSize, null);
        }
    }
}
