package com.nexora.iam.infrastructure;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.security.PermissionChecker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * IAM 模块 Web 层装配。
 *
 * <p>注册五类拦截器：
 * <ol>
 *   <li>{@link ModuleGuardInterceptor}——模块启停守卫，路径限定本模块 API；</li>
 *   <li>{@link OrganizationContextInterceptor}——企业上下文解析，路径为
 *       {@code /api/v1/**}：权限判定可能发生在任何模块的接口上，而企业维度体现在
 *       M02 的 URL 里，因此必须全前缀生效；它只在路径命中
 *       {@code /organizations/{id}} 时才写入上下文，对其它路径无副作用；</li>
 *   <li>{@link TenantContextInterceptor}——租户上下文解析，路径为
 *       {@code /api/v1/**}：租户是所有业务数据的隔离维度，任何模块的接口都读它，
 *       因此必须全前缀生效；它<strong>优先从会话推导</strong>租户（O-1），
 *       会话中无租户时才回落 {@code X-Tenant-Id} 请求头（登录接口与过渡期需要），
 *       两者都没有时保持「无租户上下文」；</li>
 *   <li>{@link AuthenticationInterceptor}——登录态校验（第一步），未登录一律 401；</li>
 *   <li>{@link RequiresPermissionInterceptor}——权限点校验（第二步），无权限一律 403。</li>
 * </ol>
 *
 * <p><strong>为什么租户拦截器在登录态拦截器之前</strong>：租户上下文是权限判定的
 * 输入之一（{@code PermissionCheckerImpl} 用 {@code TenantContext.requireId()}），
 * 排在它之后会让「有租户才能判权限」变成「判权限时没有租户」。
 * 登录接口本身<strong>不</strong>被租户拦截器排除：登录名在租户内唯一，
 * 会话建立之前同样需要租户（O-1 下它是唯一还需要请求头的接口）。
 *
 * <p><strong>为什么分成两步</strong>：401（登录态）与 403（权限点）是两类不同的故障。
 * 合并成一步时，一个「调用失败」既可能是令牌没传对、也可能是角色没配对，
 * 排障要同时怀疑两条链路。分开后每类失败都能直接定位，且可独立开关。
 *
 * <p><strong>两步都必须开启才是安全状态</strong>：只开权限点校验的话，
 * 未标注 {@code @RequiresPermission} 的接口（如 {@code /auth/me}、租户上下文接口）
 * 仍会对未登录请求开放。因此两者的默认值都是 {@code true}，
 * 关闭开关只应用于排障，不应出现在生产配置里。
 *
 * <p><strong>白名单</strong>（{@link #PUBLIC_ENDPOINTS}）：登录接口与存活探针在
 * 建立会话之前就必须可访问，漏放行会让系统直接不可用。健康检查
 * （{@code /actuator/**}）与 OpenAPI 文档（{@code /v3/api-docs}、{@code /swagger-ui}）
 * 不在 {@code /api/v1/**} 前缀下，本拦截器天然不覆盖它们。
 */
@Configuration(proxyBeanMethods = false)
public class IamWebConfiguration implements WebMvcConfigurer {

    /**
     * 无需登录即可访问的接口。
     *
     * <p>刻意用完整路径而不是前缀通配：白名单是安全边界，多写一个通配符就可能
     * 把整段 API 放开，而这种放宽不会报错、只会静默生效。
     *
     * <p>⚠️ **M14 补充（2026-10-13）**：CI/CD 的 webhook 是**唯一无会话路径**
     * （{@code Nexora_CICD/04} §3.4——按 token 鉴权：SHA-256 哈希点查 +
     * 恒 202 不暴露原因）。它的路径带两个**动态段**（provider / token），
     * 因此这里用两段通配 {@code /*}{@code /*}——范围恰好是 webhooks 子树的
     * 两段路径（该子树下没有别的端点；鉴权与「不泄露」语义在控制器内实现）。
     * ⚠️ 这是全平台唯一一处两段通配——再出现第二处时应当先讨论
     * 「是否该给模块一个自己的白名单贡献机制」，而不是继续加通配。
     */
    private static final String[] PUBLIC_ENDPOINTS = {
        "/api/v1/iam/auth/login", // 登录：会话正是在这里建立
        "/api/v1/platform/ping", // 存活探针：验证服务可用性不应要求身份
        "/api/v1/ci/webhooks/*/*", // M14：外部 webhook（token 即鉴权——无会话）
    };

    private final ModuleRegistry moduleRegistry;
    private final PermissionChecker permissionChecker;
    private final boolean authenticationRequired;
    private final boolean permissionEnforcementEnabled;

    public IamWebConfiguration(
            ModuleRegistry moduleRegistry,
            PermissionChecker permissionChecker,
            @Value("${nexora.iam.authentication-required:true}") boolean authenticationRequired,
            @Value("${nexora.iam.permission-enforcement-enabled:true}")
                    boolean permissionEnforcementEnabled) {
        this.moduleRegistry = moduleRegistry;
        this.permissionChecker = permissionChecker;
        this.authenticationRequired = authenticationRequired;
        this.permissionEnforcementEnabled = permissionEnforcementEnabled;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("iam", moduleRegistry))
                .addPathPatterns("/api/v1/iam/**");

        registry.addInterceptor(new OrganizationContextInterceptor())
                .addPathPatterns("/api/v1/**");

        // 租户上下文必须先于登录态与权限点写入：两者都依赖它（O-18 的根因即此处缺失）
        registry.addInterceptor(new TenantContextInterceptor())
                .addPathPatterns("/api/v1/**");

        // 顺序即优先级：先判登录态（401），再判权限点（403）
        if (authenticationRequired) {
            registry.addInterceptor(new AuthenticationInterceptor())
                    .addPathPatterns("/api/v1/**")
                    .excludePathPatterns(PUBLIC_ENDPOINTS);
        }

        if (permissionEnforcementEnabled) {
            registry.addInterceptor(new RequiresPermissionInterceptor(permissionChecker))
                    .addPathPatterns("/api/v1/**");
        }
    }
}
