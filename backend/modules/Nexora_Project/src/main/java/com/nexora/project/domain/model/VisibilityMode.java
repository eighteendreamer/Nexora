package com.nexora.project.domain.model;

/**
 * 项目可见性模式。
 *
 * <p>由 M03 的数据范围快照（{@code DataScopeSnapshot.dataScopeType}）翻译而来，
 * 翻译规则只有一处实现：{@link com.nexora.project.domain.service.ProjectVisibilityResolver}。
 *
 * <p><strong>为什么是值对象而不是「拼一个 SQL 片段」</strong>：值对象可以被单元测试
 * 直接断言，而 SQL 片段只能靠集成测试。可见性判定的错误是<strong>越权读取</strong>，
 * 必须能在最快的测试层被发现。
 */
public enum VisibilityMode {

    /** 本租户全部项目：无附加条件。 */
    ALL,

    /** 按项目归属企业过滤：{@code project.organization_id IN (...)}。 */
    ORGANIZATION,

    /** 按成员所属部门过滤（精确部门）：{@code EXISTS (project_member ...)}。 */
    DEPARTMENT,

    /**
     * 按部门子树过滤（物化路径前缀）：{@code department_path LIKE '/1/5/%'}。
     *
     * <p><strong>路径前缀以 {@code /} 结尾是正确性前提</strong>（决策 D82）：
     * {@code '/1/5'} 会同时命中 {@code '/1/5/'} 与 {@code '/1/50/'}，
     * 后者是<strong>跨部门越权</strong>。尾斜杠在
     * {@link ProjectVisibility} 的构造器里强制，调用方不必自己记得补。
     *
     * <p>本模式由 {@code ProjectVisibilityResolver} 在数据范围为
     * {@code DEPARTMENT_AND_SUB} 且根部门的物化路径可得时产出；路径拿不到时
     * 退化为 {@link #DEPARTMENT}（可见性收窄，不会越权）。
     */
    DEPARTMENT_PATH,

    /** 按本人过滤：我是成员、我负责、或我创建。 */
    SELF,

    /**
     * 不可见任何项目：{@code 1 = 0}。
     *
     * <p><strong>失败方向永远指向这里</strong>：拿不到数据范围（用户不存在）、
     * 部门范围声明为空集合，都归为 {@code NONE}——宁可让用户看不到，
     * 也不能让用户看到不该看的。
     */
    NONE
}
