package com.nexora.project.api;

/**
 * 项目可见性门面：项目可见性（数据范围）的<strong>唯一对外出口</strong>。
 *
 * <p>对应 {@code Nexora_Requirement/01-module-design.md} §4.1.3 与
 * {@code 04-api-contract.md} §10。供 M07 / M08 / M09 判定「某个用户能看到哪些项目」，
 * 从而把「需求 / 任务 / 缺陷」的可见性委托给项目可见性。
 *
 * <p><strong>为什么必须新增这个门面，而不是让调用方自己拼条件</strong>：
 *
 * <pre>
 * 数据范围        判定依据                              M07 能不能自己算
 * ALL             无条件                                 能
 * ORGANIZATION    project.organization_id IN (...)       需要读 M06 的表（禁止）
 * DEPARTMENT      project_member.department_id IN (...)  project_member 是 M06 的表
 * DEPARTMENT_AND_SUB  project_member.department_path LIKE ...  同上
 * SELF            我是项目成员 / 负责人 / 创建者            同上
 * </pre>
 *
 * <p>调用方（M07 等）拿不到 {@code project_member} 表，技术上<strong>无法</strong>
 * 自行实现这些维度。若各自实现，会出现<strong>两套可见性真相</strong>——
 * 同一个用户在项目页与需求页看到不同的范围，且两边各自都「正确」、都不报错。
 * 因此「数据范围 → 项目可见性」这一规则<strong>只有一处实现</strong>：
 * 本门面背后的 {@code ProjectVisibilityResolver}（与 M06 项目列表走的是同一条路径）。
 *
 * <p><strong>与 {@link ProjectQueryFacade} 的分工</strong>（看似矛盾，实为分工）：
 *
 * <table border="1">
 *   <caption>两个门面的调用形态</caption>
 *   <tr><th>门面</th><th>调用性质</th><th>是否做可见性过滤</th></tr>
 *   <tr><td>{@link ProjectQueryFacade}</td><td>内部调用（「这条需求属于哪个项目」）</td>
 *       <td>否——调用方可能没有项目权限，且事件处理等场景没有当前用户</td></tr>
 *   <tr><td>{@link ProjectVisibilityFacade}</td><td>用户请求（「当前用户能看到哪些项目」）</td>
 *       <td>是——这正是它的职责</td></tr>
 * </table>
 *
 * <p><strong>不缓存</strong>：可见范围随权限变更而变，缓存会让「权限变更后旧范围继续生效」。
 *
 * <p><strong>参数防御</strong>：{@code tenantId} / {@code userId} / {@code projectId}
 * 非正数、{@code limit} 非正数，一律抛
 * {@link ProjectApiErrorCode#API_DEPENDENCY_MISSING}——当作 0 或当作空结果会让调用方
 * 把「参数写错了」看成「这个用户看不到任何项目」，而这类问题不会有人报障。
 */
public interface ProjectVisibilityFacade {

    /**
     * 返回指定主体在租户内可见的项目范围。
     *
     * <p>这是项目可见性的唯一对外出口：M07 / M08 / M09 不得自行实现数据范围解析。
     *
     * <p>结果是<strong>状态无关</strong>的：它回答「能看见哪些项目」，
     * 与项目是否已归档无关（归档项目仍可读，只是默认不进列表）。
     * 调用方若需要「只看进行中的项目」，自行叠加状态条件。
     *
     * @param tenantId 租户标识，必须为正数
     * @param userId   当前用户标识，必须为正数
     * @param limit    项目 id 集合的上限（防止大租户下 IN 列表爆炸），必须为正数；
     *                 超出上限时 {@link VisibleProjects#truncated()} 为 {@code true}
     * @return 可见范围描述
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    VisibleProjects visibleProjects(long tenantId, long userId, int limit);

    /**
     * 单个项目是否对指定主体可见。
     *
     * <p>供「项目内」路径使用：先判定一次可见性（不可见 → 404，不泄露项目存在性），
     * 再查该项目的从属数据，无需重复叠加可见性条件。
     *
     * @param tenantId  租户标识，必须为正数
     * @param userId    当前用户标识，必须为正数
     * @param projectId 项目标识，必须为正数
     * @return 可见返回 {@code true}；项目不存在、或存在但不在可见范围内，均返回 {@code false}
     * @throws com.nexora.core.common.exception.NexoraException 参数非法
     */
    boolean isProjectVisible(long tenantId, long userId, long projectId);
}
