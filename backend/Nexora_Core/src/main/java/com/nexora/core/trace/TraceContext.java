package com.nexora.core.trace;

import org.slf4j.MDC;

/**
 * 请求链路追踪上下文。
 *
 * <p>用于在日志与统一响应中携带 traceId（实施文档 §10、§44）。
 * 由 {@link TraceIdFilter} 在请求进入时写入，请求结束时清理。
 */
public final class TraceContext {

    /** 请求/响应头名称。 */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /** MDC 中的键名，日志配置可通过 %X{traceId} 输出。 */
    public static final String MDC_KEY = "traceId";

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceContext() {
    }

    /**
     * 绑定当前线程的 traceId。
     *
     * @param traceId 链路标识，不应为 {@code null}
     */
    public static void set(String traceId) {
        HOLDER.set(traceId);
        MDC.put(MDC_KEY, traceId);
    }

    /**
     * 获取当前线程绑定的 traceId。
     *
     * @return traceId，未绑定时返回 {@code null}
     */
    public static String get() {
        return HOLDER.get();
    }

    /**
     * 获取当前 traceId，保证非空，便于直接写入响应体。
     *
     * @return traceId；未绑定时返回空字符串
     */
    public static String currentTraceId() {
        String traceId = HOLDER.get();
        return traceId == null ? "" : traceId;
    }

    /** 清理当前线程的绑定，必须在请求结束时调用，避免线程复用导致串号。 */
    public static void clear() {
        HOLDER.remove();
        MDC.remove(MDC_KEY);
    }
}
