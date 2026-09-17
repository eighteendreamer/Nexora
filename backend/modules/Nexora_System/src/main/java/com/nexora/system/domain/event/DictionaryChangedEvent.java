package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 字典或字典项变更事件。
 *
 * <p>订阅方：本模块（失效缓存）、M05 Audit。
 *
 * <p>载荷只带 {@code tenantId} 与 {@code typeCode}，不带具体项：
 * 缓存失效的最小粒度就是「某租户的某字典类型」，逐项推送既无必要也会放大事件量。
 *
 * @param tenantId   租户标识，{@code 0} 表示平台内置
 * @param typeCode   字典类型编码
 * @param occurredAt 发生时间
 */
public record DictionaryChangedEvent(long tenantId, String typeCode, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @return 字典变更事件
     */
    public static DictionaryChangedEvent of(long tenantId, String typeCode) {
        return new DictionaryChangedEvent(tenantId, typeCode, Instant.now());
    }
}
