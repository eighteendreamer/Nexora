package com.nexora.log.domain.model;

/**
 * 告警级别（{@code 02-domain-model.md} §5.1）。
 *
 * <p>⚠️ 与 M12 的 {@code AlertSeverity} **同名且值集合相同** —— 但那是 M12 的类型，
 * 本模块**自己一份**（模块边界：跨模块共享类型要经 {@code api}，而它不在 api 里）。
 * 值集合一致是**刻意的**：界面上两个模块的「级别」用同一套语言。
 */
public enum AlertSeverity {

    /** 警告。 */
    WARNING,

    /** 严重。 */
    CRITICAL
}
