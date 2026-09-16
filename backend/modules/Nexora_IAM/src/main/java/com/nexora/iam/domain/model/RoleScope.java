package com.nexora.iam.domain.model;

/**
 * 角色作用域（三级）。
 *
 * <p>对应 {@code 02-domain-model.md} §3.2 与 {@code 05-permission-matrix.md} §3.1：
 * <pre>
 * 平台级  ── PLATFORM_ADMIN                       跨租户
 * 租户级  ── TENANT_OWNER / TENANT_ADMIN / TENANT_MEMBER
 * 企业级  ── ORG_OWNER / ORG_ADMIN / ORG_MEMBER
 * </pre>
 *
 * <p>{@link #level()} 表达「作用域高度」，供两条不变式使用：
 * <ul>
 *   <li>角色继承：父角色作用域不得高于子角色，否则子角色借继承获得越级权限；</li>
 *   <li>权限授予：权限点的级别不得高于角色作用域允许的上限。</li>
 * </ul>
 */
public enum RoleScope {

    /** 企业级：只在某个企业内生效。 */
    ORGANIZATION(1),

    /** 租户级：在整个租户内生效，可跨企业。 */
    TENANT(2),

    /** 平台级：跨租户，平台运营方使用。 */
    PLATFORM(3);

    private final int level;

    RoleScope(int level) {
        this.level = level;
    }

    /**
     * 作用域高度。
     *
     * @return 数值越大作用域越高
     */
    public int level() {
        return level;
    }

    /**
     * 判断本作用域是否不低于给定作用域。
     *
     * @param other 对比对象
     * @return 本作用域高度大于等于对方返回 {@code true}
     */
    public boolean covers(RoleScope other) {
        return other != null && this.level >= other.level;
    }
}
