package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 系统参数变更事件。
 *
 * <p>订阅方：本模块（失效缓存）、M05 Audit。
 *
 * <p><strong>载荷刻意不含配置值</strong>（{@code 06-event-contract.md} §2.1）：
 * 系统参数里可能有第三方 API Key、SMTP 密码，事件会被日志与审计链路记录，
 * 带上值就等于泄露（实施文档 §57）。需要值的一方走 {@code SystemConfigFacade} 读取——
 * 那里有掩码与权限校验。
 *
 * <p>{@code origin} 必须进载荷：缓存失效逻辑需要知道被改的是「租户覆盖」还是
 * 「平台默认」——改平台默认要失效<strong>所有租户</strong>的相关缓存，
 * 只失效一个租户会留下脏数据，而受影响最多的恰恰是继承平台默认的那群租户。
 *
 * <p>{@code origin} 用字符串而不是 {@code com.nexora.core.config.ConfigOrigin} 枚举：
 * 本包是对外导出的集成契约（{@code @NamedInterface("events")}），
 * 载荷保持「只由 JDK 类型构成」才能让订阅方在不依赖任何平台类型的前提下反序列化，
 * 也让事件的 JSON 形态不会随枚举重构而变。取值见 {@code TENANT} / {@code PLATFORM_DEFAULT}。
 *
 * @param tenantId   租户标识，{@code 0} 表示平台默认
 * @param key        配置键
 * @param origin     取值来源：{@code TENANT} / {@code PLATFORM_DEFAULT}
 * @param occurredAt 发生时间
 */
public record ConfigChangedEvent(long tenantId, String key, String origin, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @param origin   取值来源
     * @return 系统参数变更事件
     */
    public static ConfigChangedEvent of(long tenantId, String key, String origin) {
        return new ConfigChangedEvent(tenantId, key, origin, Instant.now());
    }
}
