package com.nexora.core.common.failure;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * 「按异常消息里的提示词归类」的共享机制（{@code TD-6}）。
 *
 * <h2>⚠️⚠️ 它只共享<b>机制</b>，不共享<b>词汇表</b></h2>
 * <p>各模块对「连接失败」的分类**不是同一个概念**：
 * <ul>
 *   <li>{@code Nexora_Server} 的 {@code ConnectionProbeResult.FailureReason} —— <b>只有失败</b>
 *       （{@code CONNECTION_REFUSED} / {@code DNS_FAILURE} / {@code HOST_KEY_REJECTED} …）；</li>
 *   <li>{@code Nexora_Database} 的 {@code ConnectionProbeResult.Conclusion} —— <b>含成功态</b>
 *       （{@code CONNECTED} / {@code DATABASE_NOT_FOUND} / {@code TLS_FAILED} …）。</li>
 * </ul>
 * <p>两者取值**交集只有 2 个**，合并成一个类型会造出「半数取值永远为空」的类。
 * 所以这里**不替任何模块决定枚举**，只提供两件完全相同的事：
 * <ol>
 *   <li>{@link #matchesAny}：消息里是否出现任一提示词（大小写不敏感、{@code null} 安全）；</li>
 *   <li>{@link #firstMatch}：按**固定顺序**取第一个命中的规则。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么顺序必须显式</h2>
 * <p>提示词之间天然重叠（{@code "timeout"} 与 {@code "connection timed out"}、
 * {@code "auth"} 与 {@code "authentication failed"}）→ <b>谁先判谁赢</b>。
 * 把顺序写成 {@link List} 的次序，读代码的人一眼能看出优先级；
 * 若改成散落的 {@code if}，加一条规则时很容易插错位置而**不报错**。
 *
 * <h2>⚠️ 为什么只看 {@code getMessage()}，不遍历 cause 链</h2>
 * <p>遍历链会改变既有行为（外层消息常是包装文案、内层才是驱动原文），
 * 而这类改动**不会让任何测试变红**——它只是让分类结果悄悄变化。
 * → 本类刻意只读传入异常自身的消息；要遍历链，由调用方自己决定并写明。
 *
 * <p><b>「按消息措辞分类」本身是脆弱的</b>（依赖驱动与数据库版本的文案）——
 * 所以各实现的正确顺序都是「异常类型 / 错误码 / SQLState <b>优先</b>，消息措辞<b>兜底</b>」。
 */
public final class FailureHintMatcher {

    private FailureHintMatcher() {
    }

    /**
     * 一条分类规则：命中任一提示词 → 得出 {@code outcome}。
     *
     * @param hints   提示词（**按需小写**，本类会统一转小写比较）
     * @param outcome 命中后的归类结果
     * @param <T>     结果类型（各模块自己的枚举）
     */
    public record Rule<T>(List<String> hints, T outcome) {

        /**
         * 构造并做基本校验。
         *
         * @param hints   提示词
         * @param outcome 结果
         */
        public Rule {
            Objects.requireNonNull(hints, "提示词不能为空");
            Objects.requireNonNull(outcome, "归类结果不能为空");
            if (hints.isEmpty()) {
                // ⚠️ 空提示词的规则永远不命中 —— 那多半是写错了（漏填），而不是「故意不命中」
                throw new IllegalArgumentException("规则至少要有一个提示词");
            }
        }
    }

    /**
     * 消息里是否出现任一提示词（大小写不敏感）。
     *
     * @param error 异常（{@code getMessage()} 为 {@code null} 时视为空串）
     * @param hints 提示词
     * @return 命中返回 {@code true}
     */
    public static boolean matchesAny(Throwable error, String... hints) {
        Objects.requireNonNull(error, "异常不能为空");
        String message = lowerCaseMessage(error);
        for (String hint : hints) {
            if (message.contains(hint.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按顺序取第一个命中的规则。
     *
     * @param error 异常
     * @param rules 规则（**顺序即优先级**）
     * @param <T>   结果类型
     * @return 命中结果；都不命中返回空（由调用方给兜底值）
     */
    public static <T> Optional<T> firstMatch(Throwable error, List<Rule<T>> rules) {
        Objects.requireNonNull(error, "异常不能为空");
        String message = lowerCaseMessage(error);
        for (Rule<T> rule : rules) {
            for (String hint : rule.hints()) {
                if (message.contains(hint.toLowerCase(Locale.ROOT))) {
                    return Optional.of(rule.outcome());
                }
            }
        }
        return Optional.empty();
    }

    /**
     * 取小写化的消息（{@code null} 安全）。
     *
     * @param error 异常
     * @return 小写消息，无消息时为空串
     */
    private static String lowerCaseMessage(Throwable error) {
        String message = error.getMessage();
        return message == null ? "" : message.toLowerCase(Locale.ROOT);
    }
}
