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
     * 按部门子树过滤（物化路径前缀）：{@code department_path LIKE '/5/%'}。
     *
     * <p><strong>当前不产出此模式</strong>：{@code department_path} 的填充依赖 M02 提供
     * 部门物化路径，而 {@code EmployeeSnapshot} 只给部门 id（查证结论 Q4）。
     * 保留该枚举值是为了让「补上 path 之后」不需要改契约。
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
