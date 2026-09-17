package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 自定义字段定义变更事件。
 *
 * <p>订阅方：M05 Audit（<strong>删定义会丢取值，必须留痕</strong>）。
 *
 * <p>{@code action} 字段是必须的（{@code 06-event-contract.md} §2.3）：
 * 「新增字段」与「删除字段」的风险完全不同——后者会连带删除该字段的<strong>所有取值</strong>。
 * M05 需要据此区分告警级别，管理界面也需要据此提示影响行数。
 * 没有这个字段，审计里只会看到一串「字段定义变更」，事故后无法还原到底丢了什么。
 *
 * @param tenantId   租户标识
 * @param entityType 挂载的业务对象类型
 * @param fieldId    字段标识
 * @param code       字段编码
 * @param action     动作：{@code CREATE} / {@code UPDATE} / {@code DELETE}
 * @param occurredAt 发生时间
 */
public record CustomFieldDefinitionChangedEvent(
        long tenantId,
        String entityType,
        long fieldId,
        String code,
        String action,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param fieldId    字段标识
     * @param code       字段编码
     * @param action     动作
     * @return 字段定义变更事件
     */
    public static CustomFieldDefinitionChangedEvent of(
            long tenantId, String entityType, long fieldId, String code, String action) {
        return new CustomFieldDefinitionChangedEvent(
                tenantId, entityType, fieldId, code, action, Instant.now());
    }
}
