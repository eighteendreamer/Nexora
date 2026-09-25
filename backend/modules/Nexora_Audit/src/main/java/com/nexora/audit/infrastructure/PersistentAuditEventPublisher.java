package com.nexora.audit.infrastructure;

import cn.dev33.satoken.exception.SaTokenException;
import com.nexora.audit.application.AuditCommandService;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.ClientIp;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.trace.TraceContext;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计发布端口的持久化实现（M05 落库入口）。
 *
 * <p>它把 Core 的 {@link AuditEventPublisher} 端口接到
 * {@link AuditCommandService}（独立事务 + 降级）上，并补全事件里没有的运行期信息：
 * 会话操作人、客户端 IP、User-Agent、traceId（{@code 01-module-design.md} §5.3、§5.4）。
 *
 * <p><strong>为什么必须存在</strong>：{@code CommandSupport.audit(...)} 是各模块写审计的
 * 唯一入口，而 {@code AuditCommandService} 只是落库能力本身——两者之间没有连接时，
 * 全平台的审计会退化成「只打日志」，{@code audit.audit_log} 一条都不会有，
 * 且<strong>不会有任何报错</strong>。Core 用 {@code @ConditionalOnMissingBean} 注册了
 * 日志兜底实现，本类就是那个「让兜底让位」的实现。
 *
 * <p><strong>上下文采集的位置</strong>：设计稿规划了一个 {@code AuditContextFilter} +
 * ThreadLocal。这里改用 Spring 的 {@link RequestContextHolder}：两者在
 * {@code DispatcherServlet} 线程内等价，但前者需要额外的 Filter 注册与 finally 清理，
 * 且清理漏掉时会串线程数据——而本模块的读侧只需要「当前请求」这一件事。
 * 非 HTTP 场景（定时任务、启动初始化器、事件订阅者）下 {@code RequestContextHolder} 为空，
 * 此时 IP / UA 为 {@code null} 是<strong>正常情况</strong>，不是采集失败。
 *
 * <p><strong>为什么标 {@code @Primary}</strong>：Core 的兜底 Bean 用
 * {@code @ConditionalOnMissingBean} 注册，正常情况下会因本类已注册而让位；
 * 万一容器里同时存在两个 {@code AuditEventPublisher}，注入点必须能确定性地拿到落库实现
 * ——审计写进日志而不是数据库，是不会报错的静默失效。
 */
@Component
@Primary
public class PersistentAuditEventPublisher implements AuditEventPublisher {

    private static final Logger log = LoggerFactory.getLogger("NEXORA_AUDIT");

    private static final String HEADER_USER_AGENT = "User-Agent";

    private static final String HEADER_FORWARDED_FOR = "X-Forwarded-For";

    private final AuditCommandService commandService;

    private final AuditSettings settings;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造发布器。
     *
     * @param commandService   审计写入用例（独立事务 + 降级）
     * @param settings         本模块配置（提供可信代理列表）
     * @param operatorResolver 会话操作人解析
     */
    public PersistentAuditEventPublisher(
            AuditCommandService commandService,
            AuditSettings settings,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.settings = settings;
        this.operatorResolver = operatorResolver;
    }

    @Override
    public void publish(AuditEvent event) {
        if (event == null) {
            return;
        }
        try {
            commandService.record(event, currentContext());
        } catch (DataAccessException | TransactionException ex) {
            // record 内部只降级「落库失败」；数据库完全不可用时连事务都开不出来，
            // 那一层还没进入。publish 的契约是「不得抛异常影响主流程」，这里兜住
            log.error(
                    "审计写入事务创建失败，已降级（业务不受影响）：action={} tenantId={} 原因={}",
                    event.action(),
                    event.tenantId(),
                    ex.getMessage());
        }
    }

    /**
     * 采集当前调用上下文。
     *
     * @return 调用上下文；非 HTTP 线程返回「进程内」形态
     */
    private AuditCallContext currentContext() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return new AuditCallContext(null, false, null, null, TraceContext.get());
        }
        HttpServletRequest request = servletAttributes.getRequest();
        return new AuditCallContext(
                sessionOperatorId(),
                true,
                resolveClientIp(request),
                request.getHeader(HEADER_USER_AGENT),
                TraceContext.get());
    }

    /**
     * 解析会话操作人。
     *
     * <p>解析不到登录态时返回 {@code null}（而不是抛异常）：归一服务会据此把主体归为
     * {@code ANONYMOUS}（请求内未登录）或 {@code SYSTEM}（进程内），
     * 与「不编造操作人」的约定一致。
     *
     * @return 操作人标识；无登录态返回 {@code null}
     */
    private String sessionOperatorId() {
        try {
            return operatorResolver.resolve();
        } catch (SaTokenException ex) {
            // 非标准请求线程上可能没有 Sa-Token 上下文；这不该让审计写入失败
            return null;
        }
    }

    /**
     * 解析客户端 IP。
     *
     * <p>{@code X-Forwarded-For} 只在其来源是<strong>已配置的可信反向代理</strong>时才采信：
     * 直接取 XFF 首项等于让客户端伪造来源 IP，而伪造出来的 IP 会进审计——比没有 IP 更糟。
     *
     * @param request 当前请求
     * @return 客户端 IP；非法或缺失时为空
     */
    private ClientIp resolveClientIp(HttpServletRequest request) {
        String candidate = request.getRemoteAddr();
        if (isTrustedProxy(candidate)) {
            String forwarded = request.getHeader(HEADER_FORWARDED_FOR);
            if (forwarded != null && !forwarded.isBlank()) {
                candidate = forwarded.split(",")[0].trim();
            }
        }
        return ClientIp.parse(candidate).orElse(null);
    }

    private boolean isTrustedProxy(String address) {
        return address != null && settings.trustedProxies().contains(address);
    }
}
