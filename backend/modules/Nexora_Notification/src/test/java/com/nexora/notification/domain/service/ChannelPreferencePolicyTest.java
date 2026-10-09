package com.nexora.notification.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.PreferenceCategory;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ChannelPreferencePolicy}（{@code 09-test-plan.md} 用例 39–40 的领域侧）。
 *
 * <p>⚠️ 核心规则：<strong>没有行 = 默认开启</strong> ——
 * 反过来会让「新加一个渠道」使所有老用户默认收不到通知。
 */
class ChannelPreferencePolicyTest {

    private static final long TENANT = 9920001L;
    private static final long USER = 100L;
    private static final Instant NOW = Instant.parse("2026-10-09T05:00:00Z");
    private static final PreferenceCategory TASK = new PreferenceCategory("task");
    private static final PreferenceCategory SYSTEM = new PreferenceCategory("system");

    /**
     * 造一条偏好行。
     *
     * @param channel 渠道
     * @param category 分类
     * @param enabled 是否接收
     * @return 偏好行
     */
    private static NotificationPreference pref(
            NotificationChannel channel, PreferenceCategory category, boolean enabled) {
        return new NotificationPreference(TENANT, USER, channel, category, enabled, "u1", NOW);
    }

    @Test
    @DisplayName("⚠️⚠️ 没有偏好行 → **全部允许**（默认开启，不是关闭）")
    void 无偏好即默认开启() {
        List<NotificationChannel> candidates =
                List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP, NotificationChannel.WEBHOOK);

        List<NotificationChannel> allowed =
                ChannelPreferencePolicy.allowedChannels(List.of(), candidates, TASK);

        assertThat(allowed).containsExactlyElementsOf(candidates);
    }

    @Test
    @DisplayName("明确关闭某渠道 → 它被筛掉，其余保留")
    void 明确关闭被筛掉() {
        List<NotificationPreference> preferences = List.of(pref(NotificationChannel.EMAIL, TASK, false));
        List<NotificationChannel> candidates =
                List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP);

        List<NotificationChannel> allowed =
                ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK);

        assertThat(allowed).containsExactly(NotificationChannel.IN_APP);
    }

    @Test
    @DisplayName("⚠️ 分类不匹配 → 那条偏好**不生效**（关掉 task 的邮件不影响 system 的邮件）")
    void 分类不匹配不生效() {
        // 关掉 task 分类的邮件
        List<NotificationPreference> preferences = List.of(pref(NotificationChannel.EMAIL, TASK, false));
        List<NotificationChannel> candidates = List.of(NotificationChannel.EMAIL);

        assertThat(ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK)).isEmpty();
        assertThat(ChannelPreferencePolicy.allowedChannels(preferences, candidates, SYSTEM))
                .as("system 分类没有偏好行 → 默认开启")
                .containsExactly(NotificationChannel.EMAIL);
    }

    @Test
    @DisplayName("⚠️ 渠道不匹配 → 那条偏好不生效")
    void 渠道不匹配不生效() {
        List<NotificationPreference> preferences = List.of(pref(NotificationChannel.EMAIL, TASK, false));
        List<NotificationChannel> candidates = List.of(NotificationChannel.SMS);

        assertThat(ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK))
                .containsExactly(NotificationChannel.SMS);
    }

    @Test
    @DisplayName("明确开启 → 保留")
    void 明确开启保留() {
        List<NotificationPreference> preferences = List.of(pref(NotificationChannel.EMAIL, TASK, true));

        assertThat(
                        ChannelPreferencePolicy.allowedChannels(
                                preferences, List.of(NotificationChannel.EMAIL), TASK))
                .containsExactly(NotificationChannel.EMAIL);
    }

    @Test
    @DisplayName("⚠️ 保持入参顺序（让投递行的创建顺序与工作流配置一致）")
    void 保持入参顺序() {
        List<NotificationChannel> candidates =
                List.of(NotificationChannel.WEBHOOK, NotificationChannel.EMAIL, NotificationChannel.IN_APP);

        List<NotificationChannel> allowed =
                ChannelPreferencePolicy.allowedChannels(List.of(), candidates, TASK);

        assertThat(allowed)
                .containsExactly(
                        NotificationChannel.WEBHOOK, NotificationChannel.EMAIL, NotificationChannel.IN_APP);
    }

    @Test
    @DisplayName("⚠️ 全部被关掉 → 返回空清单（调用方据此得到 suppressedCount = 候选数）")
    void 全部被关掉() {
        List<NotificationPreference> preferences =
                List.of(
                        pref(NotificationChannel.EMAIL, TASK, false),
                        pref(NotificationChannel.IN_APP, TASK, false));
        List<NotificationChannel> candidates =
                List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP);

        List<NotificationChannel> allowed =
                ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK);

        assertThat(allowed).isEmpty();
        assertThat(candidates.size() - allowed.size())
                .as("suppressedCount 由调用方这样算出来")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("⚠️ 同一组合出现多行（历史数据）→ 任一行允许即允许（与「无行 = 允许」同向）")
    void 多行时任一允许即允许() {
        List<NotificationPreference> preferences =
                List.of(
                        pref(NotificationChannel.EMAIL, TASK, false),
                        pref(NotificationChannel.EMAIL, TASK, true));

        assertThat(
                        ChannelPreferencePolicy.allowedChannels(
                                preferences, List.of(NotificationChannel.EMAIL), TASK))
                .containsExactly(NotificationChannel.EMAIL);
    }

    @Test
    @DisplayName("⚠️ 空候选清单 → 返回空（不抛）")
    void 空候选() {
        assertThat(ChannelPreferencePolicy.allowedChannels(List.of(), List.of(), TASK)).isEmpty();
    }

    @Test
    @DisplayName("⚠️ null 入参被拒（不是静默当成空）")
    void 空入参被拒() {
        assertThatThrownBy(
                        () -> ChannelPreferencePolicy.allowedChannels(null, List.of(), TASK))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () ->
                                ChannelPreferencePolicy.allowedChannels(
                                        List.of(), List.of(NotificationChannel.EMAIL), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("⚠️ 它不做 I/O：只吃已加载好的偏好行（判定纯函数）")
    void 纯函数() {
        // 同一个输入两次调用结果一致 —— 没有隐藏状态
        List<NotificationPreference> preferences = List.of(pref(NotificationChannel.EMAIL, TASK, false));
        List<NotificationChannel> candidates = List.of(NotificationChannel.EMAIL);

        assertThat(ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK))
                .isEqualTo(ChannelPreferencePolicy.allowedChannels(preferences, candidates, TASK));
    }
}
