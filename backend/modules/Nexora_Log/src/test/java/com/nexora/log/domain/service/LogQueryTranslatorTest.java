package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.log.domain.model.LogQuery;
import com.nexora.log.domain.model.QueryWindow;
import com.nexora.log.domain.model.SearchDirection;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LogQueryTranslator} 单测（{@code 09} 用例 589–600 的核心落点）。
 */
class LogQueryTranslatorTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    private static LogQuery query(Long serverId, Long sourceId, String keyword, boolean regex,
            boolean caseSensitive) {
        return new LogQuery(serverId, sourceId, keyword, regex, caseSensitive,
                QueryWindow.of(NOW.minusSeconds(3600), NOW, 30, 168, NOW),
                LogQuery.DEFAULT_LIMIT, SearchDirection.BACKWARD, 0);
    }

    @Test
    @DisplayName("589/590：标签选择器（单个 / AND）")
    void 选择器() {
        assertThat(LogQueryTranslator.searchExpression(query(null, 7L, null, false, false)))
                .isEqualTo("{source_id=\"7\"}");
        assertThat(LogQueryTranslator.searchExpression(query(11L, 7L, null, false, false)))
                .isEqualTo("{server_id=\"11\", source_id=\"7\"}");
    }

    @Test
    @DisplayName("⚠️ 无标签过滤时用 kind 兜底（Loki 要求至少一个非空匹配）")
    void 选择器兜底() {
        assertThat(LogQueryTranslator.searchExpression(query(null, null, null, false, false)))
                .isEqualTo("{kind=~\"SYSTEMD|FILE|DOCKER\"}");
    }

    @Test
    @DisplayName("592/594：关键字（包含）+ 默认大小写不敏感 → 走 |~（|= 不支持 (?i)，实测）")
    void 关键字不敏感() {
        assertThat(LogQueryTranslator.searchExpression(
                query(11L, null, "OutOfMemory", false, false)))
                .isEqualTo("{server_id=\"11\"} |~ \"(?i)OutOfMemory\"");
    }

    @Test
    @DisplayName("594：caseSensitive=true → 回到 |= 字面包含（不需要 RE2 转义）")
    void 大小写敏感() {
        assertThat(LogQueryTranslator.searchExpression(
                query(11L, null, "OOM", false, true)))
                .isEqualTo("{server_id=\"11\"} |= \"OOM\"");
    }

    @Test
    @DisplayName("⚠️ 不敏感的字面量关键词要先做 RE2 元字符转义（Pattern.quote 不可用 —— RE2 无 \\Q\\E）")
    void 元字符转义() {
        // "version 1.2 (beta)" 里的 . 与 ( ) 都是 RE2 元字符 → 必须转义成字面量
        assertThat(LogQueryTranslator.searchExpression(
                query(null, 7L, "version 1.2 (beta)", false, false)))
                .isEqualTo("{source_id=\"7\"} |~ \"(?i)version 1\\\\.2 \\\\(beta\\\\)\"");
    }

    @Test
    @DisplayName("593：正则用 |~")
    void 正则() {
        assertThat(LogQueryTranslator.searchExpression(
                query(null, 7L, "timeout.*(500|502)", true, false)))
                .isEqualTo("{source_id=\"7\"} |~ \"(?i)timeout.*(500|502)\"");
    }

    @Test
    @DisplayName("⚠️ 600：转义 —— 双引号 / 反斜杠 / 控制字符")
    void 转义() {
        assertThat(LogQueryTranslator.searchExpression(
                query(null, 7L, "say \"hi\" \\ end", false, true)))
                .isEqualTo("{source_id=\"7\"} |= \"say \\\"hi\\\" \\\\ end\"");
        assertThat(LogQueryTranslator.escapeLogQlString("a\nb\tc"))
                .isEqualTo("a\\nb\\tc");
    }

    @Test
    @DisplayName("601/603：规则命中数表达式（VOLUME / KEYWORD (?i) / REGEX）")
    void 规则表达式() {
        var volume = com.nexora.log.domain.model.LogRule.restore(
                1L, 1L, "v", 7L, com.nexora.log.domain.model.ConditionKind.VOLUME, null,
                300, 3, com.nexora.log.domain.model.AlertSeverity.WARNING, 0,
                java.util.List.of("email"), true, 0L, "t", NOW, "t", NOW);
        assertThat(LogQueryTranslator.ruleCountExpression(volume))
                .isEqualTo("count_over_time({source_id=\"7\"}[300s])");

        var keyword = com.nexora.log.domain.model.LogRule.restore(
                2L, 1L, "k", 7L, com.nexora.log.domain.model.ConditionKind.KEYWORD, "OOM",
                60, 1, com.nexora.log.domain.model.AlertSeverity.CRITICAL, 30,
                java.util.List.of("email"), true, 0L, "t", NOW, "t", NOW);
        assertThat(LogQueryTranslator.ruleCountExpression(keyword))
                .isEqualTo("count_over_time({source_id=\"7\"} |~ \"(?i)OOM\"[60s])");

        var regex = com.nexora.log.domain.model.LogRule.restore(
                3L, 1L, "r", 7L, com.nexora.log.domain.model.ConditionKind.REGEX, "5\\d\\d",
                120, 2, com.nexora.log.domain.model.AlertSeverity.WARNING, 0,
                java.util.List.of("email"), true, 0L, "t", NOW, "t", NOW);
        assertThat(LogQueryTranslator.ruleCountExpression(regex))
                .isEqualTo("count_over_time({source_id=\"7\"} |~ \"5\\\\d\\\\d\"[120s])");
    }

    @Test
    @DisplayName("⚠️ 596–599：QueryWindow —— 保留期夹紧 / 超跨度 400 / to<from 400 / to 超 now 夹紧")
    void 区间判定() {
        Instant now = NOW;
        // 保留期夹紧：查「40 天前的那一小时」（区间在保留期外）→ from 被提到 30 天边界，窗口变空
        var outside = QueryWindow.of(
                now.minusSeconds(60L * 60 * 24 * 40), now.minusSeconds(60L * 60 * 24 * 40 - 3600),
                30, 168, now);
        assertThat(outside.from()).isEqualTo(now.minusSeconds(60L * 60 * 24 * 30));
        assertThat(outside.isEmpty()).isTrue();
        // 正常区间（保留期内、跨度内）→ 原样
        var normal = QueryWindow.of(now.minusSeconds(3600), now, 30, 168, now);
        assertThat(normal.from()).isEqualTo(now.minusSeconds(3600));
        assertThat(normal.isEmpty()).isFalse();
        // 超跨度 → 400
        assertThat(catchThrowable(() ->
                QueryWindow.of(now.minusSeconds(60L * 60 * 24 * 8), now, 30, 168, now)))
                .isNotNull();
        // to <= from → 400
        assertThat(catchThrowable(() -> QueryWindow.of(now, now, 30, 168, now))).isNotNull();
        // to 超 now → 夹紧到 now
        var future = QueryWindow.of(now.minusSeconds(3600), now.plusSeconds(9999), 30, 168, now);
        assertThat(future.to()).isEqualTo(now);
    }

    @Test
    @DisplayName("⚠️ 599：limit 由 LogQuery 夹紧到 [1, 1000]")
    void limit夹紧() {
        LogQuery over = new LogQuery(null, null, null, false, false,
                QueryWindow.of(NOW.minusSeconds(3600), NOW, 30, 168, NOW), 99999,
                SearchDirection.BACKWARD, 0);
        assertThat(over.limit()).isEqualTo(LogQuery.MAX_LIMIT);
        LogQuery under = new LogQuery(null, null, null, false, false,
                QueryWindow.of(NOW.minusSeconds(3600), NOW, 30, 168, NOW), 0,
                SearchDirection.BACKWARD, 0);
        assertThat(under.limit()).isEqualTo(1);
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
