package com.nexora.log.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LogRule} 不变式单测（{@code 09} 用例 601–610）。
 */
class LogRuleTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    private static LogRule rule(ConditionKind kind, String pattern, int window, int threshold,
            int silence, List<String> channels) {
        return new LogRule(
                1L, "rule", 7L, kind, pattern, window, threshold, AlertSeverity.WARNING,
                silence, channels, "tester", NOW);
    }

    @Test
    @DisplayName("601：VOLUME ⇔ pattern 为空（双向）")
    void volume形状() {
        assertThat(rule(ConditionKind.VOLUME, null, 300, 1, 0, List.of("email"))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, "x", 300, 1, 0, List.of("email")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.KEYWORD, null, 300, 1, 0, List.of("email")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.KEYWORD, "  ", 300, 1, 0, List.of("email")))).isNotNull();
    }

    @Test
    @DisplayName("603：REGEX 必须可编译（存进去会让每轮评估都崩）")
    void 正则必须可编译() {
        assertThat(rule(ConditionKind.REGEX, "5\\d\\d", 300, 1, 0, List.of("email"))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.REGEX, "([unclosed", 300, 1, 0, List.of("email"))))
                .isNotNull();
    }

    @Test
    @DisplayName("604：pattern 长度 ≤ 512")
    void pattern超长() {
        assertThat(catchThrowable(() ->
                rule(ConditionKind.KEYWORD, "x".repeat(513), 300, 1, 0, List.of("email"))))
                .isNotNull();
    }

    @Test
    @DisplayName("605–607：window / threshold / silence 的边界")
    void 参数边界() {
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, null, 59, 1, 0, List.of("e")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, null, 3601, 1, 0, List.of("e")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, null, 300, 0, 0, List.of("e")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, null, 300, 1, -1, List.of("e")))).isNotNull();
        assertThat(catchThrowable(() ->
                rule(ConditionKind.VOLUME, null, 300, 1, 1441, List.of("e")))).isNotNull();
        // 边界值本身合法
        assertThat(rule(ConditionKind.VOLUME, null, 60, 1, 0, List.of("e"))).isNotNull();
        assertThat(rule(ConditionKind.VOLUME, null, 3600, 100000, 1440, List.of("e"))).isNotNull();
    }

    @Test
    @DisplayName("⚠️ 608：渠道非空、【拒绝】重复（库层拦不住 —— 应用层是唯一防线）")
    void 渠道校验() {
        assertThat(catchThrowable(() -> rule(ConditionKind.VOLUME, null, 300, 1, 0, List.of())))
                .isNotNull();
        assertThat(catchThrowable(() -> rule(
                ConditionKind.VOLUME, null, 300, 1, 0, List.of("email", "email")))).isNotNull();
        assertThat(catchThrowable(() -> rule(
                ConditionKind.VOLUME, null, 300, 1, 0, List.of("x".repeat(17))))).isNotNull();
        // 去空白后重复也算重复
        assertThat(catchThrowable(() -> rule(
                ConditionKind.VOLUME, null, 300, 1, 0, List.of(" email ", "email")))).isNotNull();
    }

    @Test
    @DisplayName("⚠️ update：KEYWORD→VOLUME 不带新 pattern → 被拒（按【结果】校验恰好匹配）")
    void 改类型按结果校验() {
        LogRule keyword = rule(ConditionKind.KEYWORD, "OOM", 300, 1, 0, List.of("email"));
        // 只改 kind 不改 pattern → 结果 = VOLUME 带 pattern → 拒
        assertThat(catchThrowable(() -> keyword.update(
                null, ConditionKind.VOLUME, null, null, null, null, null, null, null,
                "t", NOW))).isNotNull();
        // 同时清空 pattern（空串 = 清空）→ 合法
        keyword.update(null, ConditionKind.VOLUME, "", null, null, null, null, null, null,
                "t", NOW);
        assertThat(keyword.conditionKind()).isEqualTo(ConditionKind.VOLUME);
        assertThat(keyword.pattern()).isNull();
    }

    private static Throwable catchThrowable(Runnable runnable) {
        try {
            runnable.run();
            return null;
        } catch (RuntimeException ex) {
            return ex;
        }
    }
}
