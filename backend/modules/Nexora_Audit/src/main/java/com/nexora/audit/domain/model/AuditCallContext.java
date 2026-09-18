package com.nexora.audit.domain.model;

/**
 * 调用侧运行期上下文（落库时用于补全审计记录）。
 *
 * <p>由基础设施层在调用 {@code AuditEventPublisher#publish} 的那一刻采集，
 * 交给领域层的归一服务使用。**刻意是纯数据**：不含任何 Web 类型
 * （{@code HttpServletRequest} / {@code RequestContextHolder}），
 * 否则领域层就被绑在 Servlet 上了。
 *
 * <p><strong>{@code insideHttpRequest} 为什么必须存在</strong>：
 * 它区分 {@link ActorType#SYSTEM} 与 {@link ActorType#ANONYMOUS}——
 * 两者都没有操作人，但一个是「应用自己做的」，一个是「有人以未认证身份访问」。
 * 只有知道「当前有没有 HTTP 请求」，才能把这两类分开。
 *
 * @param sessionOperatorId 会话中的操作人（{@code CurrentOperatorResolver} 的结果，
 *                          未登录时是占位值 {@code anonymous}）
 * @param insideHttpRequest 当前线程是否处于 HTTP 请求处理中
 * @param clientIp          客户端 IP，非 HTTP 触发为空
 * @param userAgent         User-Agent，非 HTTP 触发为空
 * @param traceId           链路标识，可为空
 */
public record AuditCallContext(
        String sessionOperatorId,
        boolean insideHttpRequest,
        ClientIp clientIp,
        String userAgent,
        String traceId) {

    /** 非 HTTP 场景（启动初始化器、定时任务、异步订阅者）的上下文。 */
    public static final AuditCallContext NON_HTTP =
            new AuditCallContext(null, false, null, null, null);
}
