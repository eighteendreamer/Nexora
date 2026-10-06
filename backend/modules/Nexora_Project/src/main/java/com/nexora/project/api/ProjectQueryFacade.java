package com.nexora.project.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 项目查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_Project 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包与 {@code com.nexora.project.domain.event}，不得引用
 * domain.model / application / adapter / infrastructure 下的任何类型。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载，
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。
 *
 * <p><strong>本门面刻意不做可见性（数据范围）过滤</strong>——这一点调用方必须知道，
 * 否则会以为「Facade 已经过滤过了」：
 *
 * <pre>
 * M07 的「这个需求属于哪个项目」是内部调用，不是用户请求。
 * 若 M06 在这里做数据范围过滤，M07 就必须把「当前用户 + 数据范围」传进来，
 * 而 M07 的用户可能根本没有项目权限（例如他只是需求的处理人）。
 * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 * </pre>
 *
 * <p><strong>本门面也不做权限判定</strong>：调用方拿到数据后自行决定要什么级别
 * （{@code 01-module-design.md} §4.2.5）。唯一强制的是租户隔离——它由
 * 「每个方法都要求 {@code tenantId}」这一签名约定保证。
 *
 * <p><strong>参数防御</strong>：{@code tenantId} 非正数、{@code projectId} 非正数、
 * 或集合参数为空，一律抛 {@link ProjectApiErrorCode#API_DEPENDENCY_MISSING}——
 * 当作 0 / 当作空结果会让调用方把「参数写错了」看成「这个项目没有成员」，
 * 而这类问题不会有人报障。
 */
public interface ProjectQueryFacade {

    /**
     * 按标识查项目快照。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 项目快照，不存在时为空
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    Optional<ProjectSnapshot> findById(long tenantId, long projectId);

    /**
     * 批量查项目快照（避免调用方 N+1）。
     *
     * @param tenantId   租户标识，必须为正数
     * @param projectIds 项目标识集合，不可为空
     * @return 项目快照列表（顺序不保证，缺失的标识被忽略）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<ProjectSnapshot> findAllByIds(long tenantId, Collection<Long> projectIds);

    /**
     * 查某员工在某项目内的项目角色。
     *
     * <p>返回空表示「不是该项目成员」（含成员已 {@code INACTIVE}）。
     * <strong>本模块不替调用方做权限判定</strong>：调用方拿到角色后自行决定要什么级别
     * （{@code 01-module-design.md} §4.2.5）。
     *
     * <p><strong>返回 {@code String} 而不是枚举</strong>（决策 D61）：项目角色是
     * 演进中的概念（将来可能加 {@code GUEST}），而「M08 因为 M06 加了一个角色值
     * 而编译失败」是不必要的耦合。调用方需自行处理未知值。
     *
     * <p><strong>注意治理者规则</strong>（决策 D78）：数据范围为 {@code ALL} 的用户
     * 在<strong>项目内等同 OWNER</strong>，但他未必是成员，因此本方法对他返回空。
     * 需要「能否作为 OWNER 操作」的调用方应自行叠加自己的数据范围判断——
     * 本门面只回答「成员表里是什么」，不回答「他能做什么」。
     *
     * @param tenantId   租户标识，必须为正数
     * @param projectId  项目标识，必须为正数
     * @param employeeId 员工标识，必须为正数
     * @return 项目角色名（{@code OWNER} / {@code MEMBER} / {@code VIEWER}），非成员时为空
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId);

    /**
     * 项目是否可写（未归档）。供 M07 / M08 在写操作前快速判定。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 未归档返回 {@code true}；项目不存在也返回 {@code false}
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    boolean isProjectWritable(long tenantId, long projectId);

    /**
     * 查项目成员（只含 {@code ACTIVE}）。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 成员快照列表（按角色等级 + 加入时间排序）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<ProjectMemberSnapshot> membersOf(long tenantId, long projectId);

    /**
     * 查项目的标签（供 M08 校验标签引用）。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 标签快照列表（按排序序号）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<ProjectLabelSnapshot> labelsOf(long tenantId, long projectId);

    /**
     * 查项目的迭代（供 M08 的迭代看板）。
     *
     * @param tenantId  租户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 迭代快照列表（按开始日期倒序）
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    List<ProjectCycleSnapshot> cyclesOf(long tenantId, long projectId);

    /**
     * 查项目在某企业下的数量（供企业停用前的影响评估）。
     *
     * @param tenantId       租户标识，必须为正数
     * @param organizationId 企业标识，必须为正数
     * @param status         状态筛选（{@code ACTIVE} / {@code ARCHIVED}），{@code null} 表示不过滤
     * @return 项目数
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    long countByOrganization(long tenantId, long organizationId, String status);

    /**
     * 列出本租户的项目（**按上限截断**）。
     *
     * <h2>⚠️⚠️ 为什么需要它（M11 交付时新增）</h2>
     * <p>{@code ProjectVisibilityFacade.visibleProjects} 在「数据范围为 ALL」时
     * 返回 {@code VisibleProjects.all()} —— 它<strong>不带 id 列表</strong>
     * （M06 的实现注释：「展开成 IN 列表既慢又无意义」）。
     * <p>而 M11 有两处<strong>必须拿到项目清单</strong>：
     * <ol>
     *   <li><strong>「应用 → 项目」的建议</strong> —— 要把应用名与项目编码/名称比对；</li>
     *   <li><strong>关联对话框</strong> —— 用户要从列表里选一个项目。</li>
     * </ol>
     * <p>没有本方法时，这两处在「数据范围为 ALL」的用户（**正是最常用到的租户所有者**）
     * 上会<strong>静默退化成空</strong>。
     *
     * <h2>⚠️ 本方法<u>不做可见性过滤</u></h2>
     * <p>与 {@link ProjectQueryFacade} 的其它方法一致 ——
     * 可见性是 HTTP 入口的职责。⚠️ 因此调用方（M11）
     * <strong>必须自己按可见性过滤</strong>，否则会建议用户打不开的项目。
     *
     * <h2>⚠️ 上限 {@code limit} 会被夹到 100</h2>
     * <p>因为底层是分页查询（{@code ProjectQuery.MAX_PAGE_SIZE = 100}）。
     * <p>⚠️ <strong>这是已知的能力缺口</strong>：项目超过 100 个的租户，
     * 建议只能在前 100 个里匹配。
     * <p>将来需要「按名称批量查」的方法（{@code findByCodesOrNames}）来消除这个上限。
     *
     * @param tenantId 租户标识
     * @param limit    最多返回多少个（**夹到 1–100**）
     * @return 项目列表
     */
    List<ProjectSnapshot> findAllByTenant(long tenantId, int limit);
}
