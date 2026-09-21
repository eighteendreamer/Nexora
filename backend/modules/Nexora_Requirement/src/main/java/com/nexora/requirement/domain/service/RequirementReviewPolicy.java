package com.nexora.requirement.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;

/**
 * 四眼原则（<strong>唯一实现</strong>）：需求创建者不能批准 / 驳回自己创建的需求。
 *
 * <p>需求评审的全部意义是「<strong>别人看过</strong>」。若创建者能自批，
 * 评审环节就退化为一个形式化的点击。
 *
 * <table border="1">
 *   <caption>适用与不适用</caption>
 *   <tr><th>项</th><th>内容</th></tr>
 *   <tr><td>适用动作</td><td>{@code approve} / {@code reject}
 *       （<strong>不含</strong> {@code submit} / {@code start-review}——它们不是「批准」）</td></tr>
 *   <tr><td>治理者是否豁免</td><td><strong>不豁免</strong>（{@code 01-module-design.md} §4.7）。
 *       四眼原则是<strong>内控规则</strong>，不是权限规则——治理者能接管「无人负责的项目」，
 *       但不能替别人自批需求</td></tr>
 *   <tr><td>豁免判定在哪</td><td><strong>不在本类</strong>，在命令服务：因为「创建者是否已离职」
 *       需要查 M02。本类只回答「是不是同一个人」</td></tr>
 * </table>
 *
 * <p><strong>无法判定时放行</strong>（创建者没有员工档案，或操作人没有员工档案）：
 * 此时无法判定「他是不是创建者」，放行是唯一选择；但审计里已记
 * {@code highRisk = true}（{@code 02-domain-model.md} §3.4）。
 *
 * <p><strong>唯一例外通道是「治理者代批」</strong>（{@code 02-domain-model.md} §3.5）：
 * 三者全部满足时（治理者 + 创建者<strong>已离职</strong> + {@code confirmed = true}）
 * 才允许自批。它<strong>不在本类实现</strong>——命令服务判断后走另一条命令路径
 * （{@code approveAsGovernor}），而不是在本类里开一个 {@code allowSelfReview} 开关
 * （后者会让调用方有机会误传）。
 *
 * <p><strong>「创建者已离职」的判定必须写对</strong>：M02 的
 * {@code EmployeeSnapshot.status} 取值是
 * {@code PENDING / ACTIVE / RESIGNED / DISABLED}——<strong>没有 {@code INACTIVE}</strong>，
 * 且<strong>没有 {@code resigned} 字段</strong>（只有 {@code resignedAt} 与 {@code active}）。
 * 写成 {@code "INACTIVE"} 会<strong>永远为 false</strong>，导致例外通道永不触发、
 * 需求被永久卡在评审环节且无任何报错（10-open-questions.md §6 E2 已查证）。
 * 由于 {@code status} 是 {@code String} 而非枚举，<strong>编译器帮不上忙</strong>。
 */
public class RequirementReviewPolicy {

    /**
     * 校验「当前操作人可以评审（批准 / 驳回）这条需求」。
     *
     * <p><strong>必须在任何副作用之前调用</strong>（决策 D8）：若在改状态 / 写变更记录
     * 之后才校验，校验失败时那些副作用已经发生（若事务边界写错就会落库）。
     *
     * @param requirement 需求
     * @param actor       操作人
     * @throws NexoraException 违反四眼原则
     */
    public void requireCanReview(Requirement requirement, RequirementActor actor) {
        Long creatorEmployeeId = requirement.createdByEmployeeId();
        if (creatorEmployeeId == null) {
            // 创建者无法判定（没有员工档案，例如平台管理员代建）→ 放行
            return;
        }
        if (actor.employeeId() == null) {
            // 操作人没有员工档案 → 无法比对，放行
            return;
        }
        if (creatorEmployeeId.equals(actor.employeeId())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "不能评审自己创建的需求（创建者：员工 " + creatorEmployeeId + "）");
        }
    }

    /**
     * 创建者是否就是操作人（<strong>不抛异常</strong>的形态，供治理者代批路径判断）。
     *
     * <p>供命令服务决定「是否需要走代批通道」：只有「是创建者」时，
     * 「创建者已离职」这个条件才有意义。
     *
     * @param requirement 需求
     * @param actor       操作人
     * @return 两者员工标识都存在且相等时返回 {@code true}
     */
    public boolean isSelfReview(Requirement requirement, RequirementActor actor) {
        Long creatorEmployeeId = requirement.createdByEmployeeId();
        return creatorEmployeeId != null
                && actor.employeeId() != null
                && creatorEmployeeId.equals(actor.employeeId());
    }
}
