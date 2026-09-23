package com.nexora.task.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.TaskActor;

/**
 * 任务访问策略：项目角色与治理者的判定（<strong>唯一实现</strong>）。
 *
 * <p><strong>本类不做可见性判定</strong>——可见性由 M06 的
 * {@code ProjectVisibilityFacade} 决定。本类只回答
 * 「在一个<strong>已经可见</strong>的项目里，这个人能不能做这件事」。
 *
 * <p><strong>治理者规则继承自 M06</strong>（M06 的决策 D78）：
 * 数据范围为 {@code ALL} 的调用方在项目内等同 {@code OWNER}。
 * 唯一的例外是四眼原则（{@link TaskVerificationPolicy}）——
 * 治理者<strong>不豁免</strong>内控规则；项目只读（归档）
 * <strong>也不豁免</strong>（归档是「项目级冻结」，与谁在看无关）。
 *
 * <p><strong>执行顺序不可调换</strong>（{@code 02-domain-model.md} §3.4 的 8 步）：
 * 权限点 → <strong>可见性</strong> → 项目只读 → <strong>项目角色（本类）</strong> → 状态机。
 * 角色判定必须排在可见性<strong>之后</strong>：否则会泄露「这个任务存在」
 * （非成员会收到「角色不足」而不是 404）。
 *
 * <p><strong>未知项目角色值一律当作 {@code NONE}</strong>（fail-closed）：
 * 转换点是 {@link ProjectRole#fromContractValue(String)}。
 */
public class TaskAccessPolicy {

    /**
     * 断言操作人在项目内的角色不低于要求（治理者恒通过）。
     *
     * @param actor    操作人
     * @param required 要求的最低角色
     * @throws NexoraException 角色不足
     */
    public void requireAtLeast(TaskActor actor, ProjectRole required) {
        if (canActAs(actor, required)) {
            return;
        }
        throw new NexoraException(
                TaskErrorCode.TASK_PERMISSION_DENIED,
                "需要项目角色 " + required + "，当前为 " + actor.projectRole()
                        + "（治理者标记：" + actor.governor() + "）");
    }

    /**
     * 是否具备指定级别（<strong>不抛异常</strong>的形态）。
     *
     * <p>治理者恒为 {@code true}：否则会有两处死锁——租户管理员看得见、改不了；
     * 以及唯一负责人离职后任务无人能管（与 M06 的 {@code ProjectAccessContext}
     * 同一论证）。
     *
     * @param actor    操作人
     * @param required 要求的最低角色
     * @return 具备返回 {@code true}
     */
    public boolean canActAs(TaskActor actor, ProjectRole required) {
        return actor.governor() || actor.projectRole().atLeast(required);
    }

    /**
     * 断言操作人至少是项目成员（任务的所有写操作的下限）。
     *
     * @param actor 操作人
     * @throws NexoraException 角色不足
     */
    public void requireMember(TaskActor actor) {
        requireAtLeast(actor, ProjectRole.MEMBER);
    }
}
