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

    /** 写入和授权只允许使用本租户拥有的角色，不回落平台模板。 */
    Optional<Role> findOwnedById(long tenantId, long roleId);

    /**
     * 按租户与编码查询（含平台内置角色）。
     *
     * @param tenantId 租户标识
     * @param code     角色编码
     * @return 角色，不存在时为空
     */
    Optional<Role> findByCode(long tenantId, RoleCode code);

    /**
     * ⚠️ 查**本租户自己的**角色副本（不含平台模板回落）。
     *
     * <h2>为什么必须与 {@link #findByCode} 分开</h2>
     * <p>{@code findByCode} 的语义是「<b>可见的</b>角色」——查询范围是
     * {@code {本租户, 平台模板 0}}。当「本租户有自己的副本」且「平台也有模板」时，
     * 它会匹配到 <b>2 行</b>，返回哪一行是<b>实现细节</b>。
     *
     * <p>对「读」没问题（两者对租户都可见）；但对「<b>写</b>」是灾难：
     * 拿到模板行的 id 再按租户写授权，会往<b>模板角色</b>上插本租户的行 ——
     * 同一个角色被多个租户共享，比「403」更糟的越权面。
     *
     * <p>→ 「可见的」与「自己拥有的」是<b>两个不同的问题</b>，名字必须分开
     * （{@code MEMORY.md} 1.8②：形状相同 ≠ 概念相同）。
     *
     * @param tenantId 租户标识
     * @param code     角色编码
     * @return 本租户自己的副本（没有 → 空）
     */
    Optional<Role> findOwnedByCode(long tenantId, RoleCode code);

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
