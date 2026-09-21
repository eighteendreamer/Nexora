package com.nexora.requirement.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementStatus;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 需求状态机（<strong>唯一实现</strong>）。
 *
 * <p>与 {@code 02-domain-model.md} §3.2 的流转表<strong>逐行对应</strong>，
 * 决策 D39：用<strong>平铺的 {@code Set<Transition>}</strong> 而不是
 * {@code Map<Status, Set<Status>>}——一张平铺的边集更容易与文档表格对照
 * （表格的每一行就是这里的一个元素）。
 *
 * <pre>
 *  #   from          to            action
 *  1   DRAFT       → SUBMITTED     submit
 *  2   SUBMITTED   → REVIEWING     start-review
 *  3   SUBMITTED   → APPROVED      approve      （跳过 REVIEWING，例外一）
 *  4   SUBMITTED   → REJECTED      reject       （跳过 REVIEWING，例外二）
 *  5   REVIEWING   → APPROVED      approve
 *  6   REVIEWING   → REJECTED      reject
 *  7   REJECTED    → SUBMITTED     resubmit
 *  8   APPROVED    → IN_PROGRESS   start
 *  9   IN_PROGRESS → DONE          complete
 * 10   DONE        → IN_PROGRESS   reopen（二次确认）
 * 11   六态        → CANCELLED     cancel（二次确认，可 cascadeCancel）
 * </pre>
 *
 * <p><strong>表中没有的组合一律拒绝</strong>
 * （{@link RequirementErrorCode#REQUIREMENT_STATUS_TRANSITION_INVALID}，409）。
 *
 * <p><strong>为什么允许 {@code SUBMITTED → APPROVED} 跳过 {@code REVIEWING}</strong>：
 * {@code REVIEWING} 表达的是「评审人已接单，正在看」——它是一个<strong>过程状态</strong>，
 * 不是必经过的关卡。小团队里「提交即批准」是常态，强制经过会产生大量「瞬间穿过」的
 * 中间态记录。这与 M05 的教训<strong>不冲突</strong>：M05 的问题是「跳步能让
 * 『没校验就删了』生效」，而这里跳过的只是一个过程状态，<strong>所有校验
 * （四眼原则、驳回理由必填）仍然执行</strong>。判据是：跳步后是否还有未执行的校验。
 *
 * <p><strong>与聚合的关系</strong>：{@link com.nexora.requirement.domain.model.Requirement}
 * 的每个流转方法<strong>先</strong>调用本类校验、<strong>再</strong>产生副作用
 * （决策 D8）。聚合内部持有一个静态实例（见聚合的类注释），因为领域对象必须能在
 * 没有任何注入的情况下自校验——它是「新增的命令服务忘了调用 Policy」时的最后一道防线。
 * 本类无状态，因此两个实例的行为完全一致。
 */
public class RequirementStatusPolicy {

    /**
     * 合法流转边集（<strong>唯一可信来源</strong>）。
     *
     * <p>{@code action} 是附带的说明，<strong>不参与相等性</strong>（见 {@link Transition}）。
     */
    private static final Set<Transition> ALLOWED = Set.of(
            new Transition(RequirementStatus.DRAFT, RequirementStatus.SUBMITTED, "submit"),
            new Transition(RequirementStatus.SUBMITTED, RequirementStatus.REVIEWING, "start-review"),
            new Transition(RequirementStatus.SUBMITTED, RequirementStatus.APPROVED, "approve"),
            new Transition(RequirementStatus.SUBMITTED, RequirementStatus.REJECTED, "reject"),
            new Transition(RequirementStatus.REVIEWING, RequirementStatus.APPROVED, "approve"),
            new Transition(RequirementStatus.REVIEWING, RequirementStatus.REJECTED, "reject"),
            new Transition(RequirementStatus.REJECTED, RequirementStatus.SUBMITTED, "resubmit"),
            new Transition(RequirementStatus.APPROVED, RequirementStatus.IN_PROGRESS, "start"),
            new Transition(RequirementStatus.IN_PROGRESS, RequirementStatus.DONE, "complete"),
            new Transition(RequirementStatus.DONE, RequirementStatus.IN_PROGRESS, "reopen"),
            new Transition(RequirementStatus.DRAFT, RequirementStatus.CANCELLED, "cancel"),
            new Transition(RequirementStatus.SUBMITTED, RequirementStatus.CANCELLED, "cancel"),
            new Transition(RequirementStatus.REVIEWING, RequirementStatus.CANCELLED, "cancel"),
            new Transition(RequirementStatus.REJECTED, RequirementStatus.CANCELLED, "cancel"),
            new Transition(RequirementStatus.APPROVED, RequirementStatus.CANCELLED, "cancel"),
            new Transition(RequirementStatus.IN_PROGRESS, RequirementStatus.CANCELLED, "cancel"));

    /**
     * 一条合法的状态流转。
     *
     * <p><strong>{@code equals} / {@code hashCode} 必须只按 {@code (from, to)} 实现</strong>
     * ——这是一个<strong>真实的实现陷阱</strong>：record 的默认相等性<strong>包含</strong>
     * {@code action}，因此 {@code ALLOWED.contains(new Transition(from, to, null))}
     * 会<strong>永远返回 {@code false}</strong>，于是
     * {@link #requireTransition(RequirementStatus, RequirementStatus)}
     * 会拒绝<strong>所有</strong>流转。失败方向指向更严（不会越权），但功能完全不可用，
     * 且错误信息是「不允许从 DRAFT 流转到 SUBMITTED」，看起来像流转表配错了——
     * <strong>这类缺陷的排查成本极高</strong>，因此必须显式重写。
     *
     * @param from   起始状态
     * @param to     目标状态
     * @param action 动作名（仅作说明，不参与相等性）
     */
    public record Transition(RequirementStatus from, RequirementStatus to, String action) {

        /**
         * 只按 {@code (from, to)} 比较——{@code action} 是附带的说明。
         *
         * @param other 比较对象
         * @return 起止状态都相同返回 {@code true}
         */
        @Override
        public boolean equals(Object other) {
            return other instanceof Transition that
                    && from == that.from && to == that.to;
        }

        /**
         * 与 {@link #equals(Object)} 保持一致（只取起止状态）。
         *
         * @return 哈希值
         */
        @Override
        public int hashCode() {
            return Objects.hash(from, to);
        }
    }

    /**
     * 校验流转合法，返回目标状态。
     *
     * <p><strong>本方法只做校验，不产生任何副作用</strong>——调用方必须在
     * 校验通过<strong>之后</strong>才改状态（「先校验状态，再产生副作用」，决策 D8）。
     * 返回目标状态是为了让调用点写成
     * {@code this.status = policy.requireTransition(this.status, target)}，
     * 从而不可能出现「校验通过但改成了别的状态」。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @return {@code to}
     * @throws NexoraException 流转不在 {@link #ALLOWED} 里
     */
    public RequirementStatus requireTransition(RequirementStatus from, RequirementStatus to) {
        if (!isAllowed(from, to)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "不允许从 " + from + " 流转到 " + to);
        }
        return to;
    }

    /**
     * 流转是否合法（不抛异常的形态）。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @return 合法返回 {@code true}
     */
    public boolean isAllowed(RequirementStatus from, RequirementStatus to) {
        return from != null && to != null && ALLOWED.contains(new Transition(from, to, null));
    }

    /**
     * 某状态下允许的动作清单（<strong>唯一的动作清单来源</strong>）。
     *
     * <p>供 {@code GET /api/v1/requirements/{id}} 的响应带 {@code allowedActions}，
     * 前端直接用它渲染按钮、<strong>不判断状态</strong>。若前端自己维护一份流转表，
     * 就会与后端漂移（M06 已就「菜单与路由守卫必须同源」立过规矩）。
     *
     * @param status 当前状态
     * @return 允许的动作名集合
     */
    public Set<String> allowedActions(RequirementStatus status) {
        return ALLOWED.stream()
                .filter(t -> t.from() == status)
                .map(Transition::action)
                .collect(Collectors.toUnmodifiableSet());
    }
}
