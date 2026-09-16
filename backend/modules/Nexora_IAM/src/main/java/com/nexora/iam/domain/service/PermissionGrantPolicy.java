package com.nexora.iam.domain.service;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;

/**
 * 权限授予策略。
 *
 * <p>对应 {@code 02-domain-model.md} §12 与 {@code 05-permission-matrix.md} §4。
 * 两条约束都必须显式校验：
 * <ol>
 *   <li><strong>权限点必须已注册</strong>：权限点是代码契约，未注册的编码
 *       说明对应模块未交付或已下线，授予它等于授出一个永远不会被判定的权限；</li>
 *   <li><strong>授权上限</strong>：任何主体都不能把<strong>自己不具备的权限点</strong>
 *       通过角色授予他人（决策 D31）。缺了这条，一个企业管理员就能给自己造一个
 *       比自己权限更高的角色再授回自己，形成提权闭环。</li>
 * </ol>
 */
public class PermissionGrantPolicy {

    /** 归属平台级的资源前缀：平台运营方的能力。 */
    private static final Set<String> PLATFORM_RESOURCES = Set.of("platform", "system");

    /** 归属租户级的资源前缀：租户生命周期与租户内的身份治理。 */
    private static final Set<String> TENANT_RESOURCES = Set.of("tenant", "iam");

    private final PermissionRepository permissionRepository;

    public PermissionGrantPolicy(PermissionRepository permissionRepository) {
        this.permissionRepository = Objects.requireNonNull(permissionRepository, "权限点仓储不能为空");
    }

    /**
     * 断言这些权限点可以授予该角色。
     *
     * @param role 目标角色
     * @param codes 待授予的权限点
     * @throws NexoraException 权限点未注册，或超出角色作用域允许范围
     */
    public void assertGrantable(Role role, Collection<PermissionCode> codes) {
        Objects.requireNonNull(role, "角色不能为空");
        if (codes == null || codes.isEmpty()) {
            return;
        }
        for (PermissionCode code : codes) {
            if (!permissionRepository.existsByCode(code)) {
                throw new NexoraException(
                        IamErrorCode.IAM_PERMISSION_NOT_FOUND,
                        "权限点 " + code.value() + " 尚未注册，不能授予角色 "
                                + role.getCode().value());
            }
            RoleScope required = scopeOf(code);
            if (!role.getScope().covers(required)) {
                throw new NexoraException(
                        IamErrorCode.IAM_PERMISSION_SCOPE_VIOLATION,
                        "权限点 " + code.value() + " 属于 " + required + " 级，超出角色 "
                                + role.getCode().value() + "（" + role.getScope()
                                + "）允许的范围");
            }
        }
    }

    /**
     * 断言操作人没有授出自己不具备的权限点（授权上限）。
     *
     * @param operatorPermissions 操作人当前的有效权限点集合
     * @param codes               待授出的权限点
     * @throws NexoraException 超出操作人自身的权限上限
     */
    public void assertWithinCeiling(
            Collection<String> operatorPermissions, Collection<PermissionCode> codes) {
        if (codes == null || codes.isEmpty()) {
            return;
        }
        Set<String> ceiling =
                operatorPermissions == null ? Set.of() : Set.copyOf(operatorPermissions);
        for (PermissionCode code : codes) {
            if (!ceiling.contains(code.value())) {
                throw new NexoraException(
                        ErrorCode.FORBIDDEN,
                        "不能授出自己没有的权限点：" + code.value());
            }
        }
    }

    /**
     * 判定权限点所属的作用域级别。
     *
     * <p>权限点编码里没有级别字段，级别由<strong>资源前缀</strong>决定：
     * 平台级资源（{@code platform} / {@code system}）、租户级资源
     * （{@code tenant} / {@code iam}）、其余一律视为企业级业务能力。
     * 规则集中在此处，避免各调用方各写一份分类逻辑。
     *
     * @param code 权限编码
     * @return 该权限点要求的最低角色作用域
     */
    public static RoleScope scopeOf(PermissionCode code) {
        String resource = code.resource();
        if (PLATFORM_RESOURCES.contains(resource)) {
            return RoleScope.PLATFORM;
        }
        if (TENANT_RESOURCES.contains(resource)) {
            return RoleScope.TENANT;
        }
        return RoleScope.ORGANIZATION;
    }
}
