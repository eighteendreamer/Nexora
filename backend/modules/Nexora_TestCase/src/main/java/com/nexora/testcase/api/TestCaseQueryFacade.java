package com.nexora.testcase.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 测试用例查询门面（跨模块契约，<strong>供 M13 覆盖率报表 / M19 通知调用</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。
 *
 * <p><strong>六条与 M06 / M07 / M08 门面逐字同源的规则</strong>：
 *
 * <table border="1">
 *   <caption>门面契约</caption>
 *   <tr><th>#</th><th>规则</th><th>为什么</th></tr>
 *   <tr><td>1</td><td><strong>所有方法显式带 {@code tenantId}</strong>，
 *       不提供「不带租户查全部」的重载</td>
 *       <td>否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 *           只会静默读到别人的数据</td></tr>
 *   <tr><td>2</td><td><strong>不做可见性过滤，也不做权限判定</strong></td>
 *       <td>调用方是内部模块（M13 / M19），不是用户请求；它的用户可能根本
 *           没有用例权限。<strong>可见性是入口（HTTP 层）的职责，不是 Facade 的职责</strong>
 *           （与 M06 / M07 / M08 同一原则）</td></tr>
 *   <tr><td>3</td><td><strong>参数防御</strong>：标识非正数、集合为空、
 *       {@code limit} 非正数 → 抛 {@link TestCaseApiErrorCode#API_DEPENDENCY_MISSING}</td>
 *       <td>当作 0 或空结果会让调用方把「参数写错了」看成「没有数据」</td></tr>
 *   <tr><td>4</td><td><strong>{@code status} 是 {@code String} 而不是枚举</strong>；
 *       传未知值<strong>返回空列表而不抛错</strong></td>
 *       <td>「M09 加了一个状态值 → M13 编译失败 / 开始 500」是不必要的破坏性变更</td></tr>
 *   <tr><td>5</td><td><strong>没有写方法</strong></td>
 *       <td>跨模块写用例会让「谁有权改」散到别的模块里。
 *           M13 / M19 需要联动时<strong>订阅事件</strong></td></tr>
 *   <tr><td>6</td><td><strong>{@link #countByRequirement} 必须走部分索引</strong></td>
 *       <td>它是 M13 覆盖率报表的取数路径
 *           （{@code 03-database-design.md} §7.2 第 2 条的 {@code EXPLAIN} 断言）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>第 5 条带来一个必须说明的缺口</strong>：
 * <strong>M09 不提供「M08 的 {@code isTestCaseWritable}」这类方法</strong>——
 * 因为<strong>没有任何模块需要往用例上写关联</strong>
 * （M09 是链条的末端：它引用需求与任务，而<strong>不被它们引用</strong>）。
 * 若将来有模块需要（如 M13 要「标记用例已被覆盖」），
 * <strong>那时按 M07 / M08 的形状新增</strong>（fail-closed 三步边界），
 * <strong>而不是现在就造一个用不上的</strong>。
 *
 * <p>⚠️ <strong>本门面当前的调用方为零</strong>（M13 / M19 都未交付）。
 * 处置见 {@code 06-event-contract.md} §8.3 与 {@code ROADMAP.md} §5.2.1 第 3 条：
 * <strong>每个方法要么有调用方、要么有守卫测试断言它存在且契约完整</strong>。
 */
public interface TestCaseQueryFacade {

    /**
     * 按标识查用例快照。
     *
     * @param tenantId   租户标识，必须为正数
     * @param testCaseId 用例标识，必须为正数
     * @return 用例快照；不存在时为空
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    Optional<TestCaseSnapshot> findById(long tenantId, long testCaseId);

    /**
     * 批量按标识查（避免调用方 N+1）。
     *
     * @param tenantId    租户标识，必须为正数
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例快照列表（缺失的标识被忽略）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    List<TestCaseSnapshot> findAllByIds(long tenantId, Collection<Long> testCaseIds);

    /**
     * 查某 M06 项目下的用例快照。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @param status    状态筛选，可空（不筛）；<strong>传未知值返回空列表</strong>
     * @param limit     取用上限，必须为正数
     * @return 用例快照列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    List<TestCaseSnapshot> findByProject(long tenantId, long projectId, String status, int limit);

    /**
     * 查某需求关联的用例快照（供 M13 覆盖率报表反查）。
     *
     * @param tenantId      租户标识，必须为正数
     * @param requirementId 需求标识，必须为正数
     * @param limit         取用上限，必须为正数
     * @return 用例快照列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    List<TestCaseSnapshot> findByRequirement(long tenantId, long requirementId, int limit);

    /**
     * 查某任务关联的用例快照。
     *
     * @param tenantId 租户标识，必须为正数
     * @param taskId   任务标识，必须为正数
     * @param limit    取用上限，必须为正数
     * @return 用例快照列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    List<TestCaseSnapshot> findByTask(long tenantId, long taskId, int limit);

    /**
     * 统计某需求关联的用例数（供 M13 覆盖率报表的<strong>分子</strong>）。
     *
     * <p>⚠️ <strong>M13 的「覆盖率」是一个比值</strong>：分母（需求总数）来自 M07。
     * M09 <strong>刻意不造一个「覆盖率快照」类型</strong>——
     * 那等于替 M13 决定分母（{@code 01-module-design.md} §7.3 的方案 A）。
     *
     * @param tenantId      租户标识，必须为正数
     * @param requirementId 需求标识，必须为正数
     * @return 用例数（走部分索引）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    long countByRequirement(long tenantId, long requirementId);

    /**
     * 统计某 M06 项目下的用例数（供 M13 统计 / 企业停用前的影响评估）。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @param status    状态筛选，可空（不筛）；<strong>传未知值返回 0</strong>
     * @return 用例数
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（503）
     */
    long countByProject(long tenantId, long projectId, String status);
}
