package com.nexora.server.api;

/**
 * 危险命令闸门门面（<strong>M10 对外的「命令判定」契约</strong>——M14 CI/CD 的承重墙）。
 *
 * <h2>⚠️ 为什么需要它（而不是让消费方注入 {@code CommandPolicy} bean）</h2>
 * <p>{@code 01-module-design.md} D102 要求 M14 用「<strong>同一份</strong>危险命令策略」判定
 * （不能各写一份——「策略同源」必须可断言）。但 {@code CommandPolicy} 位于本模块的
 * {@code domain.service} 包（<strong>模块内部</strong>）——按 AGENTS.md 的模块边界
 * （「模块只通过 Public API / Facade / Event / Adapter 通信」），
 * <strong>消费方不得直接 import 它</strong>。
 *
 * <p>因此本门面把判定<strong>暴露到 api 包</strong>：实现（{@code CommandGateFacadeImpl}）
 * 委托给<strong>平台唯一的 {@code nexoraCommandPolicy} 实例</strong>——
 * 「同一份策略」的事实由 M10 自己的测试断言（{@code CommandGateFacadeImplTest}），
 * 消费方拿到的永远是那份共享实例的判定结果。
 *
 * <h2>⚠️ 消费方的用法（M14 的语义映射）</h2>
 * <p>M14 的触发可能<strong>无人</strong>（webhook）——「按钮即确认」的假设不成立：
 * {@link GateVerdict#CONFIRM} 在 M14 的语义 = <strong>拒</strong>（fail-closed）。
 * 这是消费方<strong>自己的</strong>映射决定，本门面只如实报告判定。
 */
public interface CommandGateFacade {

    /**
     * 判定一条命令。
     *
     * @param commandText 命令原文（**必须与将要执行的完全一致**——判定的就是执行的东西）
     * @return 判定结果（永不返回 {@code null}）
     */
    CommandGateDecision decide(String commandText);

    /**
     * 判定结果（api 自包含：只用 JDK 类型 + 本包枚举）。
     *
     * @param ruleId 命中的规则 id（未命中为 {@code null}）
     * @param verdict 处置
     * @param reason 原因（人话——可直接进错误消息）
     */
    record CommandGateDecision(String ruleId, GateVerdict verdict, String reason) {
    }

    /** 处置（与内部 {@code PolicyMode} 同值——**字符串映射，不共享类型**）。 */
    enum GateVerdict {

        /** 放行。 */
        ALLOW,

        /** 需确认（M14 的映射：拒——触发可能无人）。 */
        CONFIRM,

        /** 拒绝（被收紧后的规则——fail-closed）。 */
        DENY
    }
}
