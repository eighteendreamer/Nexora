package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import java.util.List;
import java.util.Optional;

/**
 * 用户-角色分配仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}。
 *
 * <p>本仓储承载权限判定<strong>热路径</strong>的查询
 * （{@link #findByUser(long, long)}），对应索引
 * {@code idx_iam_user_role_user}（{@code 03-database-design.md} §5）。
 * 所有方法都带 {@code tenantId}：关联表自身带租户，防止跨租户串联。
 */
public interface UserRoleRepository {

    /**
     * 保存分配（新增）。
     *
     * @param userRole 分配
     * @return 保存后的分配，已回填主键
     */
    UserRole save(UserRole userRole);

    /**
     * 按主键查询分配。
     *
     * @param tenantId 租户标识
     * @param id       分配标识
     * @return 分配，不存在时为空
     */
    Optional<UserRole> findById(long tenantId, long id);

    /**
     * 查询用户在租户下的全部分配（权限判定热路径）。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 分配列表
     */
    List<UserRole> findByUser(long tenantId, long userId);

    /**
     * 按作用域查询用户的分配。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param scope    作用域类型
     * @param scopeId  作用域标识
     * @return 分配列表
     */
    List<UserRole> findByUserAndScope(long tenantId, long userId, RoleScope scope, long scopeId);

    /**
     * 判断三元组是否已存在。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param roleId   角色标识
     * @param scopeId  作用域标识
     * @return 已存在返回 {@code true}
     */
    boolean existsByUserAndRole(long tenantId, long userId, long roleId, long scopeId);

    /**
     * 统计引用某角色的分配数。删除角色前用它校验引用完整性。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 分配数
     */
    long countByRole(long tenantId, long roleId);

    /**
     * 删除分配。
     *
     * @param tenantId 租户标识
     * @param id       分配标识
     */
    void delete(long tenantId, long id);
}
