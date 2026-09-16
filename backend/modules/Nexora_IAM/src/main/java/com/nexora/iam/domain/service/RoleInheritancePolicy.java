package com.nexora.iam.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 角色继承策略。
 *
 * <p>对应 {@code 02-domain-model.md} §12。为什么是领域服务而不是聚合内方法：
 * 判断「建立这条继承会不会成环」需要遍历整条祖先链，跨越了单个聚合边界。
 *
 * <p><strong>两条不变式</strong>：
 * <ol>
 *   <li><strong>禁止成环</strong>。成环不会立即报错，而是让权限展开陷入死循环
 *       或静默返回错误集合——与 M02 部门树成环同类问题，是本模块最容易出
 *       静默错误的地方，必须显式前置校验。</li>
 *   <li><strong>父角色作用域不得高于子角色</strong>。子角色继承父角色的全部权限点，
 *       若父角色作用域更高（如子为 {@code ORG_*}、父为 {@code PLATFORM_ADMIN}），
 *       企业级角色就借继承拿到了平台权限，属越权。</li>
 * </ol>
 *
 * <p>注：{@code 02-domain-model.md} §7.3 把第 2 条写成「子角色作用域不得高于父角色」，
 * 但其括号示例「{@code ORG_*} 不能继承 {@code PLATFORM_ADMIN}」表达的是相反方向。
 * 本实现以示例与 {@code 09-test-plan.md} 的用例
 * （{@code RoleInheritance_企业角色继承平台角色应被拒绝}）为准。
 */
public class RoleInheritancePolicy {

    private final RoleInheritanceRepository roleInheritanceRepository;

    public RoleInheritancePolicy(RoleInheritanceRepository roleInheritanceRepository) {
        this.roleInheritanceRepository =
                Objects.requireNonNull(roleInheritanceRepository, "角色继承仓储不能为空");
    }

    /**
     * 断言子角色可以继承父角色。
     *
     * @param tenantId 租户标识
     * @param child    子角色
     * @param parent   父角色
     * @throws NexoraException 自环、间接成环或作用域越级
     */
    public void assertInheritable(long tenantId, Role child, Role parent) {
        Objects.requireNonNull(child, "子角色不能为空");
        Objects.requireNonNull(parent, "父角色不能为空");
        if (child.getId() == null || parent.getId() == null) {
            throw new IllegalStateException("角色尚未持久化，无法校验继承关系");
        }
        if (child.getId().equals(parent.getId())) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_INHERITANCE_CYCLE,
                    "角色 " + child.getCode().value() + " 不能继承自身");
        }
        if (parent.getScope().level() > child.getScope().level()) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                    "角色 " + child.getCode().value() + "（" + child.getScope()
                            + "）不能继承作用域更高的角色 "
                            + parent.getCode().value() + "（" + parent.getScope() + "）");
        }
        assertNoCycle(tenantId, child.getId(), parent.getId());
    }

    /**
     * 断言在 {@code parentRoleId} 之下不会与 {@code childRoleId} 构成环。
     *
     * <p>做法：从候选父角色出发向上遍历祖先链，若遇到子角色，说明子角色已是
     * 候选父角色的祖先，建立这条边就会成环。
     *
     * @param tenantId     租户标识
     * @param childRoleId  子角色标识
     * @param parentRoleId 候选父角色标识
     * @throws NexoraException 会成环
     */
    public void assertNoCycle(long tenantId, long childRoleId, long parentRoleId) {
        if (childRoleId == parentRoleId) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_INHERITANCE_CYCLE,
                    "角色 " + childRoleId + " 不能继承自身");
        }
        Deque<Long> pending = new ArrayDeque<>();
        Set<Long> visited = new LinkedHashSet<>();
        pending.add(parentRoleId);
        while (!pending.isEmpty()) {
            Long current = pending.poll();
            if (!visited.add(current)) {
                continue;
            }
            if (current == childRoleId) {
                throw new NexoraException(
                        IamErrorCode.IAM_ROLE_INHERITANCE_CYCLE,
                        "建立继承 " + childRoleId + " -> " + parentRoleId
                                + " 会使角色继承链成环");
            }
            pending.addAll(roleInheritanceRepository.findParents(tenantId, current));
        }
    }

    /**
     * 展开角色集合的祖先闭包（含自身）。
     *
     * <p>权限展开的核心步骤：用户直接持有的角色 + 其所有祖先角色。
     * 用访问集合去重，即使历史数据里已存在环，也不会陷入死循环——
     * 这是对「脏数据已在库中」的最后一道防线。
     *
     * @param tenantId 租户标识
     * @param roleIds  起始角色标识集合
     * @return 含自身与全部祖先的角色标识集合，顺序为发现顺序
     */
    public Set<Long> expandAncestors(long tenantId, Collection<Long> roleIds) {
        Set<Long> result = new LinkedHashSet<>();
        if (roleIds == null || roleIds.isEmpty()) {
            return result;
        }
        Deque<Long> pending = new ArrayDeque<>(roleIds);
        while (!pending.isEmpty()) {
            Long current = pending.poll();
            if (current == null || !result.add(current)) {
                continue;
            }
            pending.addAll(roleInheritanceRepository.findParents(tenantId, current));
        }
        return result;
    }
}
