package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.infrastructure.TenantContextInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * {@link TenantContextInterceptor} 的行为单元测试。
 *
 * <p>端到端用例（{@link TenantContextInterceptorIntegrationTest}）证明「接线通了」，
 * 本类把拦截器的约定逐条钉死——它们都是<strong>看不到的</strong>语义，
 * 一旦被改坏不会有任何接口报错：
 * <ol>
 *   <li>请求头写入上下文（无会话时的回落路径）；</li>
 *   <li>请求结束清理（残留即跨租户泄露）；</li>
 *   <li>缺头不抛异常、非法头抛 {@code TENANT_REQUIRED} 且不写入半成品；</li>
 *   <li>请求结束恢复进入前的绑定，不误伤非 HTTP 链路。</li>
 * </ol>
 *
 * <p><strong>本类为什么只覆盖回落路径</strong>：它是纯单元测试，没有 Spring、
 * 没有 Sa-Token 的 Web 上下文，因此 {@code TenantSession.current()} 恒返回
 * {@code null}，拦截器走的是「会话无租户 → 读请求头」的回落分支。
 * 「会话优先」这条主路径由 {@link TenantFromSessionIntegrationTest} 走 HTTP 覆盖
 * ——那里才有真实会话，也才验证得了「伪造头不能覆盖会话」。
 */
class TenantContextInterceptorTest {

    private final TenantContextInterceptor interceptor = new TenantContextInterceptor();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Object handler = new Object();

    @AfterEach
    void 清理上下文() {
        TenantContext.clear();
    }

    private void 带租户请求头(String value) {
        request.addHeader(TenantContextInterceptor.TENANT_HEADER, value);
    }

    @Test
    @DisplayName("请求头写入租户上下文")
    void 请求头写入上下文() throws Exception {
        带租户请求头("42");

        assertThat(interceptor.preHandle(request, response, handler)).isTrue();
        assertThat(TenantContext.get()).isEqualTo("42");
        assertThat(TenantContext.requireId()).isEqualTo(42L);
    }

    @Test
    @DisplayName("请求头两端空白被规范化，不改变语义")
    void 请求头空白被规范化() throws Exception {
        带租户请求头(" 42 ");

        interceptor.preHandle(request, response, handler);

        assertThat(TenantContext.requireId()).isEqualTo(42L);
    }

    @Test
    @DisplayName("请求结束后清理：本请求写入的租户不会残留给下一个请求")
    void 请求结束后清理() throws Exception {
        带租户请求头("42");
        interceptor.preHandle(request, response, handler);

        interceptor.afterCompletion(request, response, handler, null);

        // Tomcat 会复用线程：留着不清，下一个请求就会以「上一个租户」的身份读写数据
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    @DisplayName("缺请求头：不抛异常，保持无租户上下文")
    void 缺请求头不抛异常() throws Exception {
        assertThat(interceptor.preHandle(request, response, handler)).isTrue();
        assertThat(TenantContext.get()).isNull();

        interceptor.afterCompletion(request, response, handler, null);
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    @DisplayName("空白请求头等同缺失：不抛异常")
    void 空白请求头等同缺失() throws Exception {
        带租户请求头("   ");

        assertThat(interceptor.preHandle(request, response, handler)).isTrue();
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    @DisplayName("请求头格式非法抛 TENANT_REQUIRED，且不写入上下文")
    void 请求头格式非法抛异常() {
        带租户请求头("not-a-number");

        NexoraException ex = catchThrowableOfType(
                () -> interceptor.preHandle(request, response, handler), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TENANT_REQUIRED);
        // 抛错发生在写入之前：线程上不会留下一个「非法但非空」的租户
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    @DisplayName("不覆盖非 HTTP 链路的绑定：请求结束后恢复进入前的值")
    void 恢复进入前的绑定() throws Exception {
        // 模拟非 HTTP 链路在同一线程上的绑定（启动期引导、测试夹具直接调服务层）
        TenantContext.set("7");
        带租户请求头("42");

        interceptor.preHandle(request, response, handler);
        assertThat(TenantContext.get()).as("请求期间以请求头为准").isEqualTo("42");

        interceptor.afterCompletion(request, response, handler, null);
        assertThat(TenantContext.get()).as("请求结束恢复进入前的值").isEqualTo("7");
    }
}
