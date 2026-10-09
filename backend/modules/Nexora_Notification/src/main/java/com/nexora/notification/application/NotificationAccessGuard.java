package com.nexora.notification.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import org.springframework.stereotype.Component;

/**
 * 上下文守卫（{@code 01-module-design.md} §一）。
 *
 * <p>与 M07/M08/M11/M19 的 {@code *AccessGuard} 同形。
 *
 * <h2>⚠️⚠️ {@link #requireUserId()} 是收件箱跨用户防线的<u>第一道</u></h2>
 * <p>收件箱的五个端点<strong>没有权限点</strong>（{@code 04} §1.1）——
 * 「只能看自己的」这件事靠两处：
 * <ol>
 *   <li><strong>本方法</strong>：拿到一个<strong>类型正确的</strong>当前用户 id
 *       （拿不到就是 401，而不是拿 {@code "anonymous"} 去查库）；</li>
 *   <li><strong>仓储的 SQL 条件</strong>：{@code recipient_user_id = ?}
 *       （{@code NotificationRepositoryImpl} 里那 4 行独立的条件）。</li>
 * </ol>
 * ⚠️ 两处<strong>缺一不可</strong>：少了第 1 处会拿一个错的 id 去查（查不到、静默为空）；
 * 少了第 2 处则<strong>任何人能读全租户的通知</strong>。
 *
 * <h2>⚠️ 为什么不用 {@code CurrentOperatorResolver.resolve()}</h2>
 * <p>它返回<strong>字符串</strong>，未登录时是 {@code "anonymous"} ——
 * 那是给审计用的形态，<strong>不能</strong>当数据库过滤条件。
 * 因此走 Core 的 {@code userId()}（类型正确，且未登录时为空）。
 */
@Component
public class NotificationAccessGuard {

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public NotificationAccessGuard(CurrentOperatorResolver operatorResolver) {
        this.operatorResolver = operatorResolver;
    }

    /**
     * 当前租户。
     *
     * @return 租户标识
     * @throws NexoraException 缺少租户上下文
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前登录用户的<strong>账号 id</strong>。
     *
     * @return 账号 id
     * @throws NexoraException 未登录（<strong>401</strong>，不是 400/500）
     */
    public long requireUserId() {
        return operatorResolver
                .userId()
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        ErrorCode.UNAUTHORIZED,
                                        "未登录或登录已失效，无法确定「我的收件箱」是谁的"));
    }

    /**
     * 当前操作人（供审计）。
     *
     * @return 操作人标识；未登录时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }
}
