package com.nexora.requirement.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 需求查询门面，供 M08 / M09 / M19 依赖。
 *
 * <p>对应 {@code 04-api-contract.md} §13。这是 Nexora_Requirement 对外暴露的
 * 查询能力边界。其它模块<strong>只能</strong>依赖本包与
 * {@code com.nexora.requirement.domain.event}，不得引用
 * domain.model / application / adapter / infrastructure 下的任何类型。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载，
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。这一条与 M06 的 {@code ProjectQueryFacade} 逐字同源。
 *
 * <p><strong>本门面刻意不做可见性（数据范围）过滤</strong>——这一点调用方必须知道，
 * 否则会以为「Facade 已经过滤过了」：
 *
 * <pre>
 * M08 的「这个任务属于哪条需求」是内部调用，不是用户请求。
 * 若 M07 在这里做数据范围过滤，M08 就必须把「当前用户 + 数据范围」传进来，
 * 而 M08 的用户可能根本没有需求权限（例如他只是任务的执行人）。
 * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 * </pre>
 *
 * <p><strong>本门面也不做权限判定</strong>：调用方拿到数据后自行决定要什么级别
 * （{@code 01-module-design.md} §4.2.5）。唯一强制的是租户隔离——它由
 * 「每个方法都要求 {@code tenantId}」这一签名约定保证。
 *
 * <p><strong>参数防御</strong>：{@code tenantId} 非正数、{@code requirementId} /
 * {@code projectId} 非正数、{@code limit} 非正数、或集合参数为空，一律抛
 * {@link RequirementApiErrorCode#API_DEPENDENCY_MISSING}——
 * 当作 0 / 当作空结果会让调用方把「参数写错了」看成「这条需求没有子需求」，
 * 而这类问题不会有人报障（M06 的 {@code ProjectQueryFacade} Javadoc 原文）。
 *
 * <p><strong>本门面没有写方法</strong>：跨模块写需求会让「谁有权改」散到别的模块里。
 * M08 / M09 需要联动时走<strong>订阅事件</strong>
 * （{@code com.nexora.requirement.domain.event}），而不是反向调用写接口。
 */
public interface RequirementQueryFacade {

    /**
     * 按标识查需求快照。
     *
     * @param tenantId      租户标识，必须为正数
     * @param requirementId 需求标识，必须为正数
     * @return 需求快照，不存在时为空
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    Optional<RequirementSnapshot> findById(long tenantId, long requirementId);

    /**
     * 批量查需求快照（避免调用方 N+1）。
     *
     * @param tenantId       租户标识，必须为正数
     * @param requirementIds 需求标识集合，不可为空
     * @return 快照列表（顺序不保证，缺失的标识被忽略）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<RequirementSnapshot> findAllByIds(long tenantId, Collection<Long> requirementIds);

    /**
     * 查某项目下的需求快照（供 M08 在项目内批量关联）。
     *
     * <p><strong>{@code status} 是字符串而不是枚举</strong>：调用方要按状态筛选时
     * 传已知取值（{@code 04-api-contract.md} §13.1 的清单）。
     * 传入未知值时返回<strong>空列表</strong>而不是抛错——
     * 「筛一个不存在的状态」与「筛一个当前没有数据的状态」对调用方是同一件事，
     * 而把前者变成异常会让调用方在版本升级后突然收到 500。
     *
     * <p><strong>{@code limit} 必填且必须为正数</strong>：不提供「不传即全量」的重载。
     * 一个项目下的需求数没有上限，无界查询会在数据量增长后变成一次慢查询，
     * 而它的表现是「某个接口偶尔很慢」，不会有人报障。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @param status    状态筛选（已知取值之一），{@code null} 表示不过滤
     * @param limit     返回上限，必须为正数
     * @return 快照列表（顺序不保证）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<RequirementSnapshot> findByProject(long tenantId, long projectId, String status, int limit);

    /**
     * 需求是否可写（状态不是 {@code DONE} / {@code CANCELLED}，且所属项目未归档）。
     *
     * <p>供 M08 / M09 在写关联前快速判定。
     *
     * <p><strong>「可写」的两个条件必须一起满足</strong>：
     *
     * <table border="1">
     *   <caption>为什么两个条件都要查</caption>
     *   <tr><th>条件</th><th>数据来源</th><th>为什么不能省</th></tr>
     *   <tr><td>状态不是只读态</td><td>本模块的表</td>
     *       <td>{@code DONE} / {@code CANCELLED} 的需求内容不可改
     *           （但评论 / 附件仍可查看，{@code 01-module-design.md} §9）</td></tr>
     *   <tr><td>所属项目未归档</td><td><strong>M06</strong>（经
     *       {@code ProjectQueryFacade.isProjectWritable}）</td>
     *       <td>项目归档后其下内容只读。<strong>本模块自己的守卫管不到这一点</strong>——
     *           归档状态存在 M06 的表里，M07 不存跨模块快照（决策 D33）</td></tr>
     * </table>
     *
     * <p><strong>{@code projectId} 为空时的返回</strong>：{@code DRAFT} 且未选项目的需求
     * 返回 {@code true}——它属于创建者的私有草稿，与项目归档状态无关。
     *
     * <p><strong>需求不存在时返回 {@code false}</strong>：与「存在但不可写」返回同一个值。
     * 这里<strong>刻意不区分</strong>——本方法只回答「能不能写」，
     * 回答「存在性」会把 Facade 变成一个可以用来枚举 id 空间的存在性探针
     * （与 {@code REQUIREMENT_NOT_FOUND} 同时表示「不存在」与「不可见」同一取舍）。
     *
     * <p><strong>M06 不可用时返回 {@code false}（fail-closed）</strong>：
     * 拿不到项目归档状态就无法证明「可以写」，此时放行会让归档项目下的内容被改写。
     * 拒绝的代价是「暂时不能写」，放行的代价是「数据被改错且无法回滚」。
     * 需要区分「不可写」与「依赖不可用」的调用方，应自行读降级标记
     * （{@code 04-api-contract.md} §1.7）。
     *
     * @param tenantId      租户标识，必须为正数
     * @param requirementId 需求标识，必须为正数
     * @return 可写返回 {@code true}；不存在 / 只读态 / 项目已归档 / 依赖不可用时返回 {@code false}
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    boolean isRequirementWritable(long tenantId, long requirementId);
}
