package com.nexora.task.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 任务查询门面（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §13.1。供 M09（测试用例关联任务）/
 * M13（报表：按项目统计任务、按项目汇总工时）调用。
 *
 * <p><strong>六条与 M06 / M07 门面逐字同源的规则</strong>：
 *
 * <ol>
 *   <li><strong>所有方法显式带 {@code tenantId}</strong>，不提供「不带租户查全部」的重载
 *       ——否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 *       只会静默读到别人的数据。</li>
 *   <li><strong>不做可见性（数据范围）过滤，也不做权限判定</strong>：调用方是内部模块，
 *       不是用户请求；它的用户可能根本没有任务权限（例如他只是报表的使用者）。
 *       可见性是入口（HTTP 层）的职责。唯一强制的是<strong>租户隔离</strong>——
 *       租户由调用方显式给出，本门面<strong>不读 {@code TenantContext}</strong>，
 *       读上下文会让「跨模块调用恰好发生在某个用户请求线程里」时静默使用那个用户的租户。</li>
 *   <li><strong>参数防御</strong>：{@code tenantId} / {@code taskId} / {@code projectId} /
 *       {@code requirementId} 非正数、集合为空、{@code limit} 非正数 →
 *       抛 {@link TaskApiErrorCode#API_DEPENDENCY_MISSING}。
 *       当作 0 或当作空结果会让调用方把「参数写错了」看成「没有数据」。</li>
 *   <li><strong>{@code status} 是 {@code String} 而不是枚举</strong>：调用方须处理未知值。
 *       已知取值清单见 {@link TaskSnapshot} 的 Javadoc。传未知值时本门面
 *       <strong>返回空列表而不是抛错</strong>——「升级 M08 后旧调用方开始 500」
 *       是不必要的破坏性变更。</li>
 *   <li><strong>{@link #isTaskWritable} 的三个边界</strong>（逐条照抄 M07 的
 *       {@code isRequirementWritable}）：
 *       <ul>
 *         <li>任务不存在 → {@code false}（<strong>与「存在但不可写」同一个值</strong>，
 *             刻意不区分——否则门面变成可以用来枚举 id 空间的存在性探针）</li>
 *         <li><strong>M06 不可用时 → {@code false}（fail-closed）</strong>：
 *             拿不到项目归档状态就无法证明「可以写」</li>
 *         <li>「可写」的<strong>两个条件必须一起满足</strong>：状态不是终态（本模块的表）
 *             <strong>且</strong> 所属项目未归档（<strong>M06</strong> 的表）</li>
 *       </ul></li>
 *   <li><strong>没有写方法</strong>（与 M06 / M07 同源）：「跨模块写任务会让『谁有权改』
 *       散到别的模块里」。M09 / M13 / M19 需要联动时<strong>订阅事件</strong>
 *       （{@code com.nexora.task.domain.event}）。</li>
 * </ol>
 */
public interface TaskQueryFacade {

    /**
     * 按标识查询任务快照。
     *
     * @param tenantId 租户标识（必须为正数）
     * @param taskId   任务标识（必须为正数）
     * @return 任务快照；不存在时为空
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    Optional<TaskSnapshot> findById(long tenantId, long taskId);

    /**
     * 批量按标识查询任务快照（避免调用方 N+1）。
     *
     * @param tenantId 租户标识（必须为正数）
     * @param taskIds  任务标识集合（不可为空，元素必须为正数）
     * @return 任务快照列表（顺序不保证，缺失的标识被忽略）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    List<TaskSnapshot> findAllByIds(long tenantId, Collection<Long> taskIds);

    /**
     * 查某项目下的任务快照（供 M09 在项目内批量关联）。
     *
     * @param tenantId  租户标识（必须为正数）
     * @param projectId 项目标识（必须为正数）
     * @param status    状态筛选；{@code null} 或空白表示不限；未知值返回空列表
     * @param limit     返回条数上限（必须为正数）
     * @return 任务快照列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    List<TaskSnapshot> findByProject(long tenantId, long projectId, String status, int limit);

    /**
     * 任务是否可写（状态不是终态，且所属项目未归档）。
     *
     * <p>供 M09 在写关联前快速判定。三个边界见类注释第 5 条。
     *
     * @param tenantId 租户标识（必须为正数）
     * @param taskId   任务标识（必须为正数）
     * @return 可写返回 {@code true}；不存在、终态、项目已归档或 M06 不可用返回 {@code false}
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    boolean isTaskWritable(long tenantId, long taskId);

    /**
     * 查某需求关联的任务快照（供 M09 / M13 反查）。
     *
     * @param tenantId      租户标识（必须为正数）
     * @param requirementId 需求标识（必须为正数）
     * @param limit         返回条数上限（必须为正数）
     * @return 任务快照列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    List<TaskSnapshot> findByRequirement(long tenantId, long requirementId, int limit);

    /**
     * 查某项目在时间范围内的工时明细（供 M13 汇总）。
     *
     * <p><strong>时间范围必填</strong>：不限范围的汇总会让一次调用扫全表，
     * 而 M13 的报表本来就是按周期出的。
     *
     * @param tenantId  租户标识（必须为正数）
     * @param projectId 项目标识（必须为正数）
     * @param fromDate  起始日期（含，ISO-8601 date，不可为空）
     * @param toDate    结束日期（含，ISO-8601 date，不可为空）
     * @param limit     返回条数上限（必须为正数）
     * @return 工时明细列表
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    List<TaskWorkLogSnapshot> workLogsOf(
            long tenantId, long projectId, String fromDate, String toDate, int limit);

    /**
     * 查项目下的任务数（供 M13 统计 / 企业停用前的影响评估）。
     *
     * @param tenantId  租户标识（必须为正数）
     * @param projectId 项目标识（必须为正数）
     * @param status    状态筛选；{@code null} 或空白表示不限；未知值返回 {@code 0}
     * @return 任务数
     * @throws com.nexora.core.common.exception.NexoraException 参数非法（500）
     */
    long countByProject(long tenantId, long projectId, String status);
}
