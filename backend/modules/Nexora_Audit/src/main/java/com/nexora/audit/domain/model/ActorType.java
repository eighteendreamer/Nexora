package com.nexora.audit.domain.model;

/**
 * 操作主体类型。
 *
 * <p>审计必须能回答「这个动作是<strong>人</strong>做的还是<strong>系统 / Agent</strong>做的」
 * （实施文档 §40 定义了 Agent 架构，且明确「不要让 Agent 承担业务规则」）。
 *
 * <p><strong>为什么要区分 {@link #SYSTEM} 与 {@link #ANONYMOUS}</strong>：
 * 两者都没有操作人，但安全含义完全不同——
 * {@code SYSTEM} 是「应用自己做的」（启动初始化器、定时任务），
 * {@code ANONYMOUS} 是「有人以未认证身份访问」（登录失败、权限拒绝且未登录）。
 * 把后者记成前者，等于把「有人在敲门」写成「门自己响了一下」。
 */
public enum ActorType {

    /** 有登录态的人。 */
    USER,

    /** 无登录态，但在应用进程内（启动初始化器、定时任务、内部调用）。 */
    SYSTEM,

    /** 来自 Agent 通道（实施文档 §40）。
     *
     * <p>标识必须取自<strong>网关侧认证结果</strong>，不能采信 Agent 自报的 id
     * （Agent 运行在被管理服务器上，属不可信环境）。
     * 第一阶段该取值「已定义但未启用」——M10 Server 未交付。 */
    AGENT,

    /** 无登录态且无法归类（登录失败、未登录的权限拒绝）。 */
    ANONYMOUS
}
