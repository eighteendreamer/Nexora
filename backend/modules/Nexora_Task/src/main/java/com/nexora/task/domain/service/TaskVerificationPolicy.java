package com.nexora.task.domain.service;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;

/**
 * 四眼原则（<strong>唯一实现</strong>）：不能确认修复自己负责的缺陷。
 *
 * <p>「确认修复」的全部意义是「<strong>别人验证过</strong>」。若负责人能自验，
 * 验证环节就退化为一个形式化的点击。
 *
 * <table border="1">
 *   <caption>适用与不适用</caption>
 *   <tr><th>项</th><th>内容</th></tr>
 *   <tr><td>适用动作</td><td>{@code verify}（<strong>不含</strong> {@code complete}——
 *       完成自己的任务是正常的）</td></tr>
 *   <tr><td>治理者是否豁免</td><td><strong>不豁免</strong>
 *       （{@code 02-domain-model.md} §3.5）。四眼原则是<strong>内控规则</strong>，
 *       不是权限规则——治理者能接管「无人负责的项目」，
 *       但不能替别人自验缺陷</td></tr>
 * </table>
 *
 * <p><strong>与 M07 的差异</strong>：M07 的 {@code RequirementReviewPolicy} 比的是
 * 「创建者 vs 操作人」（{@code createdByEmployeeId}）；M08 比的是
 * 「<strong>负责人 vs 确认人</strong>」（{@code assigneeEmployeeId} vs
 * {@code verifiedByEmployeeId}）。原因：缺陷的「谁做的」是<strong>负责人</strong>，
 * 而报告人（{@code reporterEmployeeId}）是「谁发现的」——自验的定义是
 * 「修的人自己确认修好了」。
 *
 * <p><strong>无法判定时放行</strong>（负责人没有员工档案，或确认人没有员工档案）：
 * 此时无法判定「是不是同一个人」，放行是唯一选择。
 *
 * <p><strong>可配置</strong>：配置项
 * {@code nexora.task.verification.require-distinct-verifier}（默认 {@code true}）。
 * 设成 {@code false} 时<strong>整条规则关闭</strong>——但那会让内控失效，
 * 因此默认值必须是 {@code true}，且本类不做「按项目开关」的细分
 * （细分会带来「某些项目悄悄不校验」的静默风险）。
 */
public class TaskVerificationPolicy {

    /** 默认要求「确认人 ≠ 负责人」。 */
    public static final boolean DEFAULT_REQUIRE_DISTINCT_VERIFIER = true;

    private final boolean requireDistinctVerifier;

    /**
     * 用配置值构造策略。
     *
     * @param requireDistinctVerifier 是否要求确认人与负责人不同
     */
    public TaskVerificationPolicy(boolean requireDistinctVerifier) {
        this.requireDistinctVerifier = requireDistinctVerifier;
    }

    /**
     * 默认构造（{@code requireDistinctVerifier = true}）。
     */
    public TaskVerificationPolicy() {
        this(DEFAULT_REQUIRE_DISTINCT_VERIFIER);
    }

    /**
     * 校验「当前确认人可以确认修复这条缺陷」。
     *
     * <p><strong>必须在任何副作用之前调用</strong>：若在改状态 / 写变更记录之后才校验，
     * 校验失败时那些副作用已经发生。
     *
     * @param task               缺陷任务
     * @param verifierEmployeeId 确认人的员工标识
     * @param actor              操作人（供错误信息与审计）
     * @throws NexoraException 违反四眼原则，或未指定确认人
     */
    public void requireCanVerify(Task task, Long verifierEmployeeId, TaskActor actor) {
        if (verifierEmployeeId == null) {
            // 库层 ck_task_verified_consistency 要求 VERIFIED 时 verified_by 非空，
            // 因此在领域层就拦下，而不是撞上库层 CHECK 后报「约束违反」
            throw new NexoraException(ErrorCode.BAD_REQUEST, "确认修复必须指定确认人");
        }
        if (!requireDistinctVerifier) {
            return;
        }
        Long assignee = task.assigneeEmployeeId();
        if (assignee == null) {
            // 没有负责人 → 无法判定「是不是同一个人」→ 放行
            return;
        }
        if (assignee.equals(verifierEmployeeId)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERIFY_SAME_AS_ASSIGNEE,
                    "不能确认修复自己负责的缺陷（负责人：员工 " + assignee + "）");
        }
    }

    /**
     * 是否要求确认人与负责人不同（供详情响应展示与测试断言）。
     *
     * @return 要求时返回 {@code true}
     */
    public boolean requireDistinctVerifier() {
        return requireDistinctVerifier;
    }
}
