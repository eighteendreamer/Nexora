package com.nexora.iam.domain.model;

import java.util.Objects;

/**
 * 权限点聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §4。主键是<strong>业务编码</strong>
 * （决策 D20）：权限点是被引用的对象（角色-权限、菜单-权限、代码里的注解），
 * 用稳定编码作主键可避免「自增 id 在不同环境不一致」导致的策略错配。
 *
 * <p><strong>平台级元数据</strong>（决策 D3）：{@code iam_permission} 不带
 * {@code tenant_id}。权限点是代码契约的一部分，由各业务模块声明、随发布更新，
 * 不由租户各自定义——否则会出现「同码不同义」的治理成本。
 *
 * @param code        权限编码，形如 {@code project:create}
 * @param resource    资源，如 {@code project}
 * @param action      动作，如 {@code create}
 * @param description 说明
 * @param highRisk    是否高危权限（实施文档 §15）
 */
public record Permission(
        PermissionCode code, String resource, String action, String description, boolean highRisk) {

    public Permission {
        Objects.requireNonNull(code, "权限编码不能为空");
        if (resource == null || resource.isBlank()) {
            throw new IllegalArgumentException("权限资源不能为空");
        }
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("权限动作不能为空");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("权限说明不能为空");
        }
    }

    /**
     * 由编码与说明注册一个权限点，资源与动作从编码推导。
     *
     * <p>推导而非手填：手填会出现「编码是 {@code project:create} 但资源写成
     * {@code server}」这类不一致，而权限点是要被长期引用的契约。
     *
     * @param code        权限编码
     * @param description 说明
     * @param highRisk    是否高危
     * @return 权限点
     */
    public static Permission of(PermissionCode code, String description, boolean highRisk) {
        String[] segments = code.value().split(":");
        String resource = segments[0];
        String action = segments[segments.length - 1];
        return new Permission(code, resource, action, description, highRisk);
    }

    /**
     * 由编码注册一个非高危权限点。
     *
     * @param code        权限编码
     * @param description 说明
     * @return 权限点
     */
    public static Permission of(PermissionCode code, String description) {
        return of(code, description, false);
    }

    /** @return 权限编码字符串。 */
    public String codeValue() {
        return code.value();
    }
}
