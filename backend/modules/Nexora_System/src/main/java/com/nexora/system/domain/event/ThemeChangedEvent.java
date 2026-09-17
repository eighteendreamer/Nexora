package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 主题变更事件。
 *
 * <p>对应 {@code 06-event-contract.md} §2「主题变更」。
 *
 * <p>订阅方：本模块（失效主题缓存）、前端（重新拉主题，后续经 SSE 推送）。
 *
 * <p><strong>载荷只有租户与编码，不带变量内容</strong>：订阅方关心的是「哪套主题变了」，
 * 需要内容的一方走接口重新读取——把变量塞进事件会让事件体积随主题复杂度增长，
 * 而事件会被日志与审计链路记录。
 *
 * <p>{@code tenantId = 0} 表示平台默认主题变更：按 {@code 06-event-contract.md} §5，
 * 缓存键里的租户维度就是 {@code 0}，因此不需要遍历租户失效。
 *
 * @param tenantId   租户标识，{@code 0} 表示平台默认
 * @param themeCode  主题编码
 * @param occurredAt 发生时间
 */
public record ThemeChangedEvent(long tenantId, String themeCode, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId  租户标识
     * @param themeCode 主题编码
     * @return 主题变更事件
     */
    public static ThemeChangedEvent of(long tenantId, String themeCode) {
        return new ThemeChangedEvent(tenantId, themeCode, Instant.now());
    }
}
