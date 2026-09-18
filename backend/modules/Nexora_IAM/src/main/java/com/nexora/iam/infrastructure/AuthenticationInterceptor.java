package com.nexora.iam.infrastructure;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录态拦截器——权限拦截的<strong>第一步</strong>。
 *
 * <p>只判断「有没有有效会话」，不判断「有没有某个权限点」。两者分开的理由是排障：
 * 未登录返回 {@code 401 UNAUTHORIZED}，已登录但缺权限点返回 {@code 403 FORBIDDEN}
 * （由 {@link RequiresPermissionInterceptor} 产生）。若混在一步里，
 * 一个 403 既可能是令牌没传对、也可能是角色没配对，排查成本高得多。
 *
 * <p>判定身份<strong>只认会话</strong>（Sa-Token），不认任何请求头或请求体——
 * 那等于让调用方自报身份（AGENTS.md：默认不信任外部输入）。
 *
 * <p>白名单由装配方通过 {@code excludePathPatterns} 指定，见 {@link IamWebConfiguration}：
 * 登录接口与存活探针在拿到会话之前就必须可访问，漏放行会让系统直接不可用。
 *
 * <p>关闭方式：{@code nexora.iam.authentication-required=false}（仅供排障，生产不应关闭）。
 */
public class AuthenticationInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (StpUtil.getLoginIdDefaultNull() == null) {
            // 交给 GlobalExceptionHandler 统一转成 §45 的响应体与 401 状态码
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "未登录或登录已失效");
        }
        return true;
    }
}
