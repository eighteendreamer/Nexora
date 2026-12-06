package com.nexora.monitor.domain.model;

/**
 * 告警历史事件类型（与 {@code V1203} 的 {@code ck_alert_event_type} 一致）。
 */
public enum AlertEventType {

    /** 告警触发（进入 FIRING）。 */
    FIRED,

    /** 告警恢复（进入 RESOLVED）。 */
    RESOLVED,

    /** 人工确认「我看到了」。 */
    ACKNOWLEDGED,

    /** 人工设置静默期。 */
    SILENCED
}
