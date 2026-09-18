package com.nexora.iam.infrastructure;

import com.nexora.core.security.PermissionChecker;
import com.nexora.core.security.RequiresPermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * {@code @RequiresPermission} 拦截器。
 *
 * <p>把声明式权限注解接到 {@link PermissionChecker} 上，是「业务模块声明权限点、
 * IAM 统一判定」这条链路（{@code 01-module-design.md} §3.3）的最后一环。
 *
 * <p>解析顺序：方法上的注解优先于类上的注解（方法级更具体）。
 *
 * <p><strong>默认启用</strong>：由 {@code nexora.iam.permission-enforcement-enabled}
 * 控制，默认 {@code true}；关闭只用于排障。它运行在 {@link AuthenticationInterceptor}
 * 之后——未登录由后者以 401 拦下，到这里的一定是有会话的主体，
 * 因此本拦截器只需回答「有没有这个权限点」（无则 403）。
 */
public class RequiresPermissionInterceptor implements HandlerInterceptor {

    private final PermissionChecker permissionChecker;

    public RequiresPermissionInterceptor(PermissionChecker permissionChecker) {
        this.permissionChecker = permissionChecker;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RequiresPermission annotation = resolveAnnotation(handlerMethod);
        if (annotation == null || annotation.value().length == 0) {
            return true;
        }
        String[] permissions = annotation.value();

        if (annotation.logical() == RequiresPermission.Logical.OR) {
            if (Arrays.stream(permissions).anyMatch(permissionChecker::hasPermission)) {
                return true;
            }
            // 走 require 以复用统一的拒绝路径与审计埋点；把整组权限记进审计更利于排障
            permissionChecker.require(String.join(" | ", permissions));
            return true;
        }

        for (String permission : permissions) {
            permissionChecker.require(permission);
        }
        return true;
    }

    private RequiresPermission resolveAnnotation(HandlerMethod handlerMethod) {
        RequiresPermission onMethod =
                AnnotatedElementUtils.findMergedAnnotation(
                        handlerMethod.getMethod(), RequiresPermission.class);
        if (onMethod != null) {
            return onMethod;
        }
        return AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getBeanType(), RequiresPermission.class);
    }
}
