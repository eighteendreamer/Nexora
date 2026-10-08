package com.nexora.storage.application;

import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import org.springframework.stereotype.Component;

/**
 * 可见性与上下文守卫（{@code 01-module-design.md} §一）。
 *
 * <h2>⚠️ 本模块的「可见性」只有一层：租户</h2>
 * <p>M06–M11 的守卫要处理「项目级 / 企业级」两层可见性，因为它们的资源挂在项目或企业下。
 * 而<strong>存储对象是租户级的</strong> —— 它<strong>不知道</strong>自己属于哪个需求 / 任务 / 用例
 * （{@code 00-scope} D3：归属归各模块的 {@code *_attachment} 表）。
 *
 * <p>⚠️ 因此本类<strong>刻意不提供</strong> {@code requireVisible(...)} 这类方法 ——
 * 它需要一个「对象属于谁」的判定，而那个信息<strong>不在本模块</strong>。
 * <p><strong>判据：不要为了让守卫「看起来和别的模块一样」而给它一个它判不了的方法。</strong>
 *
 * <p>剩下的两件事：<strong>取当前租户</strong>与<strong>取操作人</strong> ——
 * 它们都是「上下文」，各只有一处实现。
 */
@Component
public class StorageAccessGuard {

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param operatorResolver 操作人解析器（Core）
     */
    public StorageAccessGuard(CurrentOperatorResolver operatorResolver) {
        this.operatorResolver = operatorResolver;
    }

    /**
     * 当前租户标识。
     *
     * <p>⚠️ {@code TenantContext.requireId()} <strong>本身就返回 {@code long}</strong> ——
     * 不要写成 {@code Long.parseLong(TenantContext.requireId())}
     * （M11 的初稿那么写过，编译期就被拦下了）。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人。
     *
     * <p>⚠️ 未登录时返回 {@link CurrentOperatorResolver#ANONYMOUS}（{@code "anonymous"}），
     * <strong>不是</strong> {@code null} —— 因此调用方不必判空。
     *
     * @return 操作人
     */
    public String operator() {
        return operatorResolver.resolve();
    }
}
