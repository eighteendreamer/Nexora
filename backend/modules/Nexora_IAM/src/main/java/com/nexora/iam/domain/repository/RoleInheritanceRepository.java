package com.nexora.iam.domain.repository;

import java.util.List;

/**
 * 角色继承仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}。
 * 关系构成 DAG，禁止成环：数据库只防自环，间接成环由
 * {@code RoleInheritancePolicy} 通过本仓储的祖先遍历校验。
 */
public interface RoleInheritanceRepository {

    /**
     * 建立继承关系。调用方必须先完成成环与作用域校验。
     *
     * @param tenantId     租户标识
     * @param childRoleId  子角色标识
     * @param parentRoleId 父角色标识
     */
    void save(long tenantId, long childRoleId, long parentRoleId);

    /**
     * 查询子角色的直接父角色。
     *
     * @param tenantId    租户标识
     * @param childRoleId 子角色标识
     * @return 父角色标识列表
     */
    List<Long> findParents(long tenantId, long childRoleId);

    /**
     * 查询父角色的直接子角色。
     *
     * @param tenantId     租户标识
     * @param parentRoleId 父角色标识
     * @return 子角色标识列表
     */
    List<Long> findChildren(long tenantId, long parentRoleId);

    /**
     * 解除继承关系。
     *
     * @param tenantId     租户标识
     * @param childRoleId  子角色标识
     * @param parentRoleId 父角色标识
     */
    void delete(long tenantId, long childRoleId, long parentRoleId);
}
