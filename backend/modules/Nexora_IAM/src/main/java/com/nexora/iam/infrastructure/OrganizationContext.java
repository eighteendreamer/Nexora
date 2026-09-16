package com.nexora.iam.infrastructure;

/**
 * 企业上下文。
 *
 * <p>权限判定需要「当前请求作用在哪个企业」——三级作用域里的企业级（
 * {@code ORGANIZATION}）角色只在对应企业下生效
 * （见 {@code 02-domain-model.md} §6 与 {@code 05-permission-matrix.md} §5）。
 *
 * <p>与 {@code Nexora_Core.TenantContext} 同构：由 Web 层拦截器写入、业务代码只读。
 * 之所以放在本模块而不是 Core：企业上下文目前只有权限判定一个消费方，
 * 过早下沉到 Core 会变成「没人用的平台概念」；等 M06/M11 等模块也需要时再上提。
 *
 * <p><strong>缺省值为 0 表示「无企业上下文」</strong>：此时企业级角色一律不生效，
 * 只有平台级与租户级角色参与判定——这是刻意的保守语义，避免在拿不到企业维度的接口上
 * 误放行企业级权限。
 */
public final class OrganizationContext {

    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private OrganizationContext() {
    }

    /**
     * 绑定当前线程的企业标识。
     *
     * @param organizationId 企业标识
     */
    public static void set(long organizationId) {
        HOLDER.set(organizationId);
    }

    /**
     * 获取当前企业标识。
     *
     * @return 企业标识；未绑定时返回 {@code 0}，表示无企业上下文
     */
    public static long get() {
        Long value = HOLDER.get();
        return value == null ? 0L : value;
    }

    /** 清理当前线程绑定，避免线程复用导致串企业。 */
    public static void clear() {
        HOLDER.remove();
    }
}
