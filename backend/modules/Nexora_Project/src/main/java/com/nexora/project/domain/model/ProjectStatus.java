package com.nexora.project.domain.model;

/**
 * 项目生命周期状态。
 *
 * <p><strong>为什么只有两态</strong>（而 §16 的「项目状态」看起来像要多态）：
 *
 * <table border="1">
 *   <caption>被否决的候选状态</caption>
 *   <tr><th>候选</th><th>为什么不做</th></tr>
 *   <tr><td>{@code PLANNED}</td>
 *       <td>与 {@code ACTIVE} 的区别是「有没有开始」，而这可以由 {@code startDate} 推导；
 *           多一个状态就多一组状态迁移要测</td></tr>
 *   <tr><td>{@code COMPLETED}</td>
 *       <td>「完成」由里程碑与任务决定（在 M08），不是项目自己的属性；
 *           用 {@code ARCHIVED} 表达「不再推进」更准确</td></tr>
 *   <tr><td>{@code SUSPENDED}</td>
 *       <td>与 {@code ARCHIVED} 的区别是「会不会恢复」，用 {@code ARCHIVED} + 恢复归档覆盖</td></tr>
 *   <tr><td>自定义状态</td>
 *       <td>M04 的 {@code sys_custom_status} 只有定义、没有 Facade、没有取值存储
 *           （决策 D7），第一阶段不做</td></tr>
 * </table>
 */
public enum ProjectStatus {

    /** 进行中：可读写。 */
    ACTIVE,

    /**
     * 已归档：<strong>内容只读</strong>，成员 / 迭代 / 里程碑仍可查看，且可恢复。
     *
     * <p>归档是<strong>可逆的</strong>（决策 D24）：误归档是常见操作，
     * 不可逆会把「误操作」变成「必须找 DBA」；而恢复归档不带来数据风险，
     * 它只是把只读改回可写。
     */
    ARCHIVED;

    /**
     * 是否处于「内容只读」状态。
     *
     * @return 已归档返回 {@code true}
     */
    public boolean readOnly() {
        return this == ARCHIVED;
    }
}
