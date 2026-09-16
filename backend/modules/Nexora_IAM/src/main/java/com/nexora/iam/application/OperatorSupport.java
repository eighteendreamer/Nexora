package com.nexora.iam.application;

import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import java.util.Collection;
import java.util.Set;

/**
 * 操作人与授权上限支撑。
 *
 * <p>承载两件与具体业务无关、但在多个命令服务里重复出现的事：
 * <ol>
 *   <li>把「操作人标识」解析成可用的用户标识——M01/M02 的口径是
 *       未登录时为 {@code anonymous}，此时无法解析；</li>
 *   <li>执行<strong>授权上限</strong>校验（决策 D31）：
 *       任何主体都不能授出自己不具备的权限点。</li>
 * </ol>
 *
 * <p>未登录时<strong>跳过</strong>上限校验而不是放行：真实请求在到达这里之前
 * 已被 {@code RequiresPermissionInterceptor} 拦截（未登录即 {@code UNAUTHORIZED}），
 * 因此这条分支只会在系统内部调用（如事件驱动的自动分配）中出现。
 */
final class OperatorSupport {

    private OperatorSupport() {
    }

    /**
     * 解析操作人标识为数值用户标识。
     *
     * @param operatorId 操作人标识
     * @return 用户标识；非数值（如 {@code anonymous} / {@code system}）时返回 {@code null}
     */
    static Long parseUserId(String operatorId) {
        if (operatorId == null || operatorId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(operatorId.trim());
        } catch (NumberFormatException expected) {
            // 非数值操作人（anonymous / system）不是错误，只是没有可校验的权限上限
            return null;
        }
    }

    /**
     * 断言操作人没有授出自己不具备的权限点。
     *
     * @param resolver   有效权限解析器
     * @param policy     权限授予策略
     * @param tenantId   租户标识
     * @param operatorId 操作人标识
     * @param codes      待授出的权限点
     */
    static void assertWithinCeiling(
            EffectivePermissionResolver resolver,
            PermissionGrantPolicy policy,
            long tenantId,
            String operatorId,
            Collection<PermissionCode> codes) {
        Long operatorUserId = parseUserId(operatorId);
        if (operatorUserId == null || codes == null || codes.isEmpty()) {
            return;
        }
        Set<String> operatorPermissions = resolver.resolve(tenantId, operatorUserId, 0L);
        policy.assertWithinCeiling(operatorPermissions, codes);
    }
}
