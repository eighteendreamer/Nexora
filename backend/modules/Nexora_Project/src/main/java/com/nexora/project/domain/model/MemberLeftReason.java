package com.nexora.project.domain.model;

/**
 * 成员离开项目的原因。
 *
 * <p>取值与库层 {@code ck_project_member_left_reason} 一致。
 *
 * <p><strong>为什么要区分原因而不是统一写「已移除」</strong>：三种原因对应的
 * 后续动作与审计口径都不同——
 *
 * <table border="1">
 *   <caption>三种离开原因</caption>
 *   <tr><th>取值</th><th>来源</th><th>审计</th></tr>
 *   <tr><td>{@code RESIGNED}</td>
 *       <td>M02 的 {@code EmployeeResignedEvent} 触发的回收</td>
 *       <td><strong>不记</strong>：起因（员工离职）已在 M02 的审计里，
 *           M06 再记一条会产生「因果相同的两条记录」</td></tr>
 *   <tr><td>{@code REMOVED}</td>
 *       <td>人工移除</td>
 *       <td><strong>记</strong>（{@code project.member.remove}，高危 + 二次确认）</td></tr>
 *   <tr><td>{@code DISABLED}</td>
 *       <td>账号被停用导致的成员失效</td>
 *       <td><strong>不记</strong>：禁用是临时措施，M06 第一阶段<strong>不回收</strong>
 *           禁用员工的成员身份（决策 D36）——保留取值是为了将来若改变策略时无需改库</td></tr>
 * </table>
 *
 * <p><strong>与事件里的 {@code reason} 不是同一套取值</strong>：
 * {@code ProjectMemberRemovedEvent.reason} 用 {@code MANUAL} / {@code RESIGNED}
 * 表达「是人工移除还是系统派生」，粒度更粗（它面向通知订阅方，不面向库表）。
 * 两者刻意不合并：一个描述「存储事实」，一个描述「通知语义」。
 */
public enum MemberLeftReason {

    /** 员工离职（M02 事件驱动）。 */
    RESIGNED,

    /** 被人工移除。 */
    REMOVED,

    /** 账号被停用导致的失效（第一阶段不使用，见类注释）。 */
    DISABLED
}
