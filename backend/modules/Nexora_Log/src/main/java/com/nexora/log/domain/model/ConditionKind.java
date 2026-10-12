package com.nexora.log.domain.model;

/**
 * 规则条件类型（{@code 02-domain-model.md} §5.1）。
 *
 * <p>⚠️ 与 {@code pattern} **恰好匹配**（{@code 02} §5.2 不变式 1）：
 * {@code VOLUME} 必须<strong>没有</strong> pattern，{@code KEYWORD} / {@code REGEX}
 * 必须<strong>有</strong> pattern —— 库层（{@code ck_log_rule_shape}）与领域构造器各守一道。
 */
public enum ConditionKind {

    /** 关键字命中（行过滤：包含，{@code |=}）。 */
    KEYWORD,

    /** 正则命中（行过滤：{@code |~}；pattern 必须**可编译**——存进去会让每轮评估都崩）。 */
    REGEX,

    /** 纯行数（窗口内日志条数 ≥ 阈值即命中；与内容无关——用于「日志突然变多」这类信号）。 */
    VOLUME
}
