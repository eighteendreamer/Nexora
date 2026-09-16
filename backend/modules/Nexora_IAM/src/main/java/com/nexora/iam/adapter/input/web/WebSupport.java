package com.nexora.iam.adapter.input.web;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;

/**
 * IAM Web 层公共支撑。
 *
 * <p>集中两件每个控制器都要做的事，避免在 5 个控制器里各写一份：
 * <ol>
 *   <li>解析当前登录用户标识（数值型）；</li>
 *   <li>解析租户标识——登录接口在会话建立之前调用，拿不到 {@code TenantContext}，
 *       因此允许用 {@code X-Tenant-Id} 请求头指定。</li>
 * </ol>
 *
 * <p><strong>登录期的租户解析是设计文档未覆盖的细节</strong>：登录名在租户内唯一，
 * 因此登录必须先知道租户。设计稿的登录请求体只有 {@code username/password}
 * （{@code 04-api-contract.md} §2.1），故本实现用请求头承载租户，属需要评审补充的契约。
 */
final class WebSupport {

    /** 登录期租户解析用的请求头。 */
    static final String TENANT_HEADER = "X-Tenant-Id";

    private WebSupport() {
    }

    /**
     * 解析当前登录用户标识。
     *
     * @return 用户标识
     * @throws NexoraException 未登录或标识非法
     */
    static long currentUserId() {
        Object loginId = StpUtil.getLoginIdDefaultNull();
        if (loginId == null) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "未登录或登录已失效");
        }
        try {
            return Long.parseLong(String.valueOf(loginId));
        } catch (NumberFormatException ex) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "登录标识不是合法的主键");
        }
    }

    /**
     * 解析租户标识：优先取上下文，其次取请求头。
     *
     * @param request 当前请求
     * @return 租户标识
     * @throws NexoraException 两处都取不到时
     */
    static long resolveTenantId(HttpServletRequest request) {
        String fromContext = TenantContext.get();
        if (fromContext != null && !fromContext.isBlank()) {
            return parseTenantId(fromContext);
        }
        String fromHeader = request.getHeader(TENANT_HEADER);
        if (fromHeader == null || fromHeader.isBlank()) {
            throw new NexoraException(
                    ErrorCode.TENANT_REQUIRED,
                    "缺少租户上下文：请携带 " + TENANT_HEADER + " 请求头");
        }
        return parseTenantId(fromHeader);
    }

    private static long parseTenantId(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED, "租户标识不是合法的主键：" + raw);
        }
    }
}
