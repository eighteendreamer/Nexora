package com.nexora.core.common.failure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ConnectException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code TD-6} 共享机制的守卫。
 *
 * <h2>⚠️ 为什么这个类值得单独测</h2>
 * <p>它被两个模块的「连接失败归类」共用，而那两处的结果会直接决定**给用户看什么错误**：
 * 「认证失败」要用户改凭据、「主机密钥变了」是**安全事件**、
 * 「连不上」要去看机器 —— 归错类会让用户去查错的方向。
 *
 * <p>而它的行为**极容易在无声中改变**：提示词顺序、大小写、{@code null} 消息 ——
 * 任何一处变化都不会让编译失败，只会让分类结果悄悄偏移。
 */
@DisplayName("TD-6：按消息提示词归类的共享机制")
class FailureHintMatcherTest {

    /** 测试用的小枚举（刻意不复用任何模块的枚举 —— 本类不该依赖它们）。 */
    private enum Reason { REFUSED, TIMEOUT, OTHER }

    private static final List<FailureHintMatcher.Rule<Reason>> RULES = List.of(
            new FailureHintMatcher.Rule<>(List.of("connection refused"), Reason.REFUSED),
            new FailureHintMatcher.Rule<>(List.of("timed out", "timeout"), Reason.TIMEOUT));

    @Test
    @DisplayName("大小写不敏感：消息与提示词的大小写互不影响")
    void 大小写不敏感() {
        assertThat(FailureHintMatcher.firstMatch(
                        new ConnectException("Connection REFUSED by peer"), RULES))
                .contains(Reason.REFUSED);
        assertThat(FailureHintMatcher.matchesAny(
                        new IOException("Connection Refused"), "CONNECTION REFUSED"))
                .isTrue();
    }

    @Test
    @DisplayName("⚠️ 顺序即优先级：同时命中两条规则时取**先声明**的那条")
    void 顺序即优先级() {
        // 这条消息同时包含 "connection refused" 与 "timeout"
        IOException both = new IOException("connection refused: connect timeout");
        assertThat(FailureHintMatcher.firstMatch(both, RULES))
                .as("规则表第一条是 REFUSED —— 改顺序会静默改变归类")
                .contains(Reason.REFUSED);
        // 反过来声明，结果就反过来
        List<FailureHintMatcher.Rule<Reason>> reversed = List.of(
                new FailureHintMatcher.Rule<>(List.of("timeout"), Reason.TIMEOUT),
                new FailureHintMatcher.Rule<>(List.of("connection refused"), Reason.REFUSED));
        assertThat(FailureHintMatcher.firstMatch(both, reversed)).contains(Reason.TIMEOUT);
    }

    @Test
    @DisplayName("都不命中返回空（兜底值由调用方给，本类不替它决定）")
    void 不命中返回空() {
        assertThat(FailureHintMatcher.firstMatch(new IOException("boom"), RULES)).isEmpty();
        assertThat(FailureHintMatcher.matchesAny(new IOException("boom"), "timeout")).isFalse();
    }

    @Test
    @DisplayName("⚠️ 消息为 null 时按空串处理，不抛异常")
    void 消息为空不抛异常() {
        assertThat(FailureHintMatcher.firstMatch(new IOException((String) null), RULES)).isEmpty();
        assertThat(FailureHintMatcher.matchesAny(new IOException((String) null), "timeout")).isFalse();
    }

    @Test
    @DisplayName("⚠️ 空提示词的规则在构造期就被拒（否则它永远不命中，且没人会发现）")
    void 空提示词被拒() {
        assertThatThrownBy(() -> new FailureHintMatcher.Rule<Reason>(List.of(), Reason.OTHER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("提示词");
    }

    @Test
    @DisplayName("只看传入异常自己的消息，不遍历 cause 链")
    void 不遍历cause链() {
        // ⚠️ 这条钉的是**刻意的取舍**：遍历链会改变既有行为，而那种改变不会让任何测试变红。
        IOException wrapped = new IOException("外层包装文案", new IOException("connection refused"));
        assertThat(FailureHintMatcher.firstMatch(wrapped, RULES))
                .as("内层消息不参与匹配 —— 要遍历链必须由调用方显式做，并写明理由")
                .isEmpty();
    }
}
