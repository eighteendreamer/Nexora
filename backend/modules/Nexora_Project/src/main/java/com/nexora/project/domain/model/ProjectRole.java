package com.nexora.project.domain.model;

/**
 * 项目内角色。
 *
 * <p><strong>这不是 M03 的租户级角色</strong>，也不产生任何权限点
 * （见 {@code 01-module-design.md} §4.2）。它只表达「在这个项目里是谁」，
 * 其能力判定只有一处实现：{@link com.nexora.project.domain.service.ProjectMembershipPolicy}。
 *
 * <p>同一用户在不同项目里的角色互相独立：项目 A 是负责人不代表项目 B 也是。
 *
 * <p><strong>为什么是固定枚举而不是可配置的角色表</strong>（决策 D9，对 §16 实体清单的有意偏离）：
 * 一旦允许自定义项目角色，就必须回答「自定义角色能干什么」。答案只有两种——
 * 给它权限位（等于在 M03 之外再造一套权限定义）或给它无权限（自定义角色没有意义）。
 * 两个答案都不成立，所以问题本身不成立。
 */
public enum ProjectRole {

    /** 负责人：管理成员与设置、归档项目、管理迭代 / 里程碑 / 标签 / 视图。 */
    OWNER(3),

    /** 成员：查看全部内容、维护自己负责的内容与自定义字段取值。 */
    MEMBER(2),

    /** 观察者：只读。 */
    VIEWER(1);

    private final int level;

    ProjectRole(int level) {
        this.level = level;
    }

    /**
     * 等级越高权限越大。用于「至少负责人级别」这类比较。
     *
     * <p><strong>等级比较只有这一处实现</strong>：让「需要负责人」写成
     * {@code atLeast(OWNER)}，而不是散落各处的
     * {@code role == OWNER || role == MEMBER}——后者在新增角色时会漏改其中几处，
     * 而漏掉的那一处不会报错，只会表现为「某个入口忘了拦」。
     *
     * @param required 要求的最低角色
     * @return 本角色等级不低于要求时返回 {@code true}
     */
    public boolean atLeast(ProjectRole required) {
        return this.level >= required.level;
    }
}
