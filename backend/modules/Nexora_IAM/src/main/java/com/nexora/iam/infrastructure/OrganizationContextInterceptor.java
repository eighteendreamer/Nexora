package com.nexora.iam.infrastructure;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 企业上下文拦截器。
 *
 * <p>企业维度在 M02 的契约里体现在 URL 上（{@code /api/v1/organizations/{organizationId}/...}，
 * 见 {@code Nexora_Organization/04-api-contract.md} §1.2「使双层隔离在 URL 上可见」）。
 * 本拦截器把该路径段解析进 {@link OrganizationContext}，供权限判定使用。
 *
 * <p>取不到时保持 {@code 0}（无企业上下文），此时企业级角色不参与判定——
 * 宁可少放行，也不要在拿不到企业维度的接口上误放行。
 *
 * <p>必须在 {@code afterCompletion} 清理，避免线程复用把企业上下文带给下一个请求。
 */
public class OrganizationContextInterceptor implements HandlerInterceptor {

    /** 匹配 {@code /api/v1/organizations/{id}} 及其子路径。 */
    private static final Pattern ORGANIZATION_PATH =
            Pattern.compile("^/api/v1/organizations/(\\d+)(/|$)");

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        Matcher matcher = ORGANIZATION_PATH.matcher(request.getRequestURI());
        if (matcher.find()) {
            OrganizationContext.set(Long.parseLong(matcher.group(1)));
        }
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        OrganizationContext.clear();
    }
}
