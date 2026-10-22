package com.nexora.core.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * {@link CurrentOperatorResolver} 在<strong>没有 HTTP 请求</strong>的线程里的行为。
 *
 * <h2>⚠️⚠️ 它守的是一次「通知永远发不出去」（2026-10-22 告警流水线实测）</h2>
 * <p>Sa-Token 的上下文<strong>依附于请求</strong>。定时任务（{@code @Scheduled}）与异步执行器
 * 里没有请求，此时 {@code StpUtil.getLoginIdDefaultNull()} <strong>不返回 null，而是抛</strong>
 * {@code SaTokenContextException: SaTokenContext 上下文尚未初始化}。
 *
 * <p>现场链条：M12 告警评估（定时任务）→ 该发通知了 →
 * {@code NotificationFacadeImpl.sendByEvent} → {@code resolve()} → 抛异常 →
 * <strong>整个求值循环被打断</strong> → 告警停在 FIRING 且 {@code notifiedAt} 为空，
 * <strong>下一轮也不会补发</strong>（不再是 {@code PENDING → FIRING} 的转换）。
 *
 * <p>⚠️ 判据是「有没有请求上下文」这一<strong>事实</strong>，而不是 catch 住 Sa-Token 的异常：
 * 后者会连带吞掉「请求里 token 解析失败」这类真问题（那本该是 401）。
 */
class CurrentOperatorResolverBackgroundTest {

    private final CurrentOperatorResolver resolver = new CurrentOperatorResolver();

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("⚠️ 后台线程（无请求上下文）→ anonymous，**不抛** SaTokenContextException")
    void 后台线程解析为匿名() {
        RequestContextHolder.resetRequestAttributes();

        // 修复前这里抛 SaTokenContextException，调用方（M20 sendByEvent）被打断
        assertThat(resolver.resolve()).isEqualTo(CurrentOperatorResolver.ANONYMOUS);
    }

    @Test
    @DisplayName("⚠️ 后台线程取当前用户 id → 空（不是抛异常）")
    void 后台线程取用户id为空() {
        RequestContextHolder.resetRequestAttributes();

        assertThat(resolver.userId()).isEmpty();
    }

    // ⚠️ 这里**不测**「有请求但没有登录态」：单测里塞一个 `ServletRequestAttributes`
    //    并不会初始化 Sa-Token 自己的上下文（那是它的 filter/interceptor 干的），
    //    所以 `StpUtil` 照样抛 `SaTokenContextException` —— 测出来的是**测试脚手架的假象**，
    //    不是被测行为。那条路径由集成测试（真登录 / 真 401）覆盖。
}
