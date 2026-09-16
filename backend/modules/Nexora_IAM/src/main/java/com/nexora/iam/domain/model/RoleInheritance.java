package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.Objects;

/**
 * 角色继承关联。
 *
 * <p>对应 {@code 02-domain-model.md} §7.3。子角色继承父角色的全部权限点，
 * 关系构成 DAG。
 *
 * <p><strong>成环必须显式防护</strong>：成环不会立即报错，而是让权限展开
 * 陷入死循环或静默返回错误集合——与 M02 的部门树成环同类问题，是本模块
 * 最容易出静默错误的地方。数据库只能防自环（{@code ck_iam_role_inheritance_no_self}），
 * 间接成环（A→B→A）由领域服务 {@code RoleInheritancePolicy} 校验。
 *
 * @param id           主键
 * @param tenantId     归属租户
 * @param childRoleId  子角色
 * @param parentRoleId 父角色
 */
public record RoleInheritance(Long id, Long tenantId, Long childRoleId, Long parentRoleId) {

    public RoleInheritance {
        Objects.requireNonNull(tenantId, "租户标识不能为空");
        Objects.requireNonNull(childRoleId, "子角色标识不能为空");
        Objects.requireNonNull(parentRoleId, "父角色标识不能为空");
        if (childRoleId.equals(parentRoleId)) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_INHERITANCE_CYCLE,
                    "角色 " + childRoleId + " 不能继承自身");
        }
    }

    /**
     * 构造继承关联。
     *
     * @param tenantId     租户标识
     * @param childRoleId  子角色标识
     * @param parentRoleId 父角色标识
     * @return 角色继承关联
     * @throws NexoraException 自环
     */
    public static RoleInheritance of(long tenantId, long childRoleId, long parentRoleId) {
        return new RoleInheritance(null, tenantId, childRoleId, parentRoleId);
    }
}
