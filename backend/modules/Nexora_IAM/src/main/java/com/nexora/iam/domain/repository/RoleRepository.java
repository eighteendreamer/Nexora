package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 角色仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}。
 *
 * <p><strong>内置角色的可见性</strong>：7 个内置角色存放在
 * {@code tenant_id = 0}（平台保留，见 {@link Role#PLATFORM_TENANT_ID}），
 * 租户不各自复制一份。因此按标识/编码查询与列表查询的过滤条件是
 * {@code tenant_id IN (tenantId, 0)}——既能读到自己的自定义角色与平台内置角色，
 * 又读不到其它租户的角色。这是「内置角色是代码契约」这一取舍的落地点。
 */
public interface RoleRepository {

    /**
     * 保存角色（新增或更新）。
     *
     * @param role 角色聚合
     * @return 保存后的角色，已回填主键
     */
    Role save(Role role);

    /**
     * 按租户与主键查询（含平台内置角色）。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 角色，不存在或不属于该租户时为空
     */
    Optional<Role> findById(long tenantId, long roleId);

    /**
     * 按租户与编码查询（含平台内置角色）。
     *
     * @param tenantId 租户标识
     * @param code     角色编码
     * @return 角色，不存在时为空
     */
    Optional<Role> findByCode(long tenantId, RoleCode code);

    /**
     * 判断编码在租户内是否已被占用（含平台内置角色的编码）。
     *
     * @param tenantId 租户标识
     * @param code     角色编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, RoleCode code);

    /**
     * 查询租户可见的角色（自定义 + 平台内置）。
     *
     * @param tenantId 租户标识
     * @param scope    作用域筛选，为 {@code null} 表示不筛选
     * @return 角色列表
     */
    List<Role> findAll(long tenantId, RoleScope scope);

    /**
     * 按标识批量查询（含平台内置角色）。
     *
     * @param tenantId 租户标识
     * @param roleIds  角色标识集合
     * @return 角色列表，未命中的标识被忽略
     */
    List<Role> findByIds(long tenantId, Collection<Long> roleIds);

    /**
     * 删除角色。调用方必须先校验无用户引用且非内置角色。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     */
    void delete(long tenantId, long roleId);
}
