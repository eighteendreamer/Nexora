package com.nexora.notification.domain.port;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 端口类型（{@code 09-test-plan.md} §3.4 与 §五 的端口形状）。
 *
 * <p>⚠️ 这一组测的是<strong>端口的契约</strong>而不是适配器 ——
 * 它保证「适配器拿到的入参一定是合法的」，从而让每个渠道的实现
 * 不必各自再校验一遍（那是同一规则的三份实现）。
 */
class NotificationPortTypesTest {

    @Test
    @DisplayName("RenderedMessage：EMAIL / SMS 必须有地址")
    void 需要地址的渠道() {
        RenderedMessage email =
                new RenderedMessage(NotificationChannel.EMAIL, "a@example.com", "标题", "正文");
        assertThat(email.recipient()).isEqualTo("a@example.com");

        RenderedMessage sms =
                new RenderedMessage(NotificationChannel.SMS, "13800000000", "标题", "正文");
        assertThat(sms.recipient()).isEqualTo("13800000000");
    }

    @ParameterizedTest
    @DisplayName("⚠️ EMAIL / SMS 缺地址被拒（这个错误不该等到 SMTP 才暴露）")
    @EnumSource(value = NotificationChannel.class, names = {"EMAIL", "SMS"})
    void 缺地址被拒(NotificationChannel channel) {
        assertThatThrownBy(() -> new RenderedMessage(channel, null, "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RenderedMessage(channel, "   ", "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("⚠️ WEBHOOK 的 recipient 必须为 null（目标在 Provider 配置里）")
    void webhook无收件地址() {
        RenderedMessage webhook = new RenderedMessage(NotificationChannel.WEBHOOK, null, "标题", "正文");
        assertThat(webhook.recipient()).isNull();

        // 给了地址说明调用方搞错了「目标是谁」
        assertThatThrownBy(
                        () -> new RenderedMessage(NotificationChannel.WEBHOOK, "https://h/x", "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Provider 配置");
    }

    @Test
    @DisplayName("⚠️ IN_APP 不该走到端口（它读写本模块自己的库）")
    void 站内信不走端口() {
        assertThatThrownBy(() -> new RenderedMessage(NotificationChannel.IN_APP, null, "标题", "正文"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不经过投递端口");
    }

    @Test
    @DisplayName("⚠️ 标题 / 正文为 null 被拒")
    void 内容不可为空() {
        assertThatThrownBy(
                        () -> new RenderedMessage(NotificationChannel.EMAIL, "a@b.c", null, "正文"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(
                        () -> new RenderedMessage(NotificationChannel.EMAIL, "a@b.c", "标题", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("⚠️ 载荷里**没有** recipientUserId（少一个字段就少一个可能进日志的 PII）")
    void 载荷不含用户标识() {
        List<String> components =
                java.util.Arrays.stream(RenderedMessage.class.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getName)
                        .toList();

        assertThat(components).containsExactlyInAnyOrder("channel", "recipient", "title", "body");
        assertThat(components).noneMatch(name -> name.toLowerCase().contains("user"));
    }

    @Test
    @DisplayName("DeliveryResult：三个工厂 + 成功/失败语义")
    void 结果工厂() {
        assertThat(DeliveryResult.ok(DeliveryOutcome.of("250", "ok")).success()).isTrue();
        assertThat(DeliveryResult.failed(DeliveryOutcome.of("550", "no")).success()).isFalse();
        assertThat(DeliveryResult.unavailable("connect timeout").success()).isFalse();
        assertThat(DeliveryResult.unavailable("connect timeout").outcome().code())
                .isEqualTo(DeliveryResult.UNAVAILABLE_CODE);
    }

    @Test
    @DisplayName("⚠️ 结果为 null 被拒（无结果时要用 DeliveryOutcome.none()）")
    void 结果不可为空() {
        assertThatThrownBy(() -> new DeliveryResult(true, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("⚠️ 端口**只有一个语义** —— 三个渠道共用一个（01 D101）")
    void 端口只有一个方法() {
        java.lang.reflect.Method[] declared = NotificationSender.class.getDeclaredMethods();

        // ⚠️ 2026-10-31（O-49）起有两个**重载**：三参（带凭据密文，生产路径）与
        //    两参（默认方法，转发成 `secret = none()`）。
        //    这条守卫的本意是「**不要拆成三个端口**」（拆了编排要复制三遍），
        //    而不是「方法数必须等于 1」—— 所以判据改成「名字只有一个」+「只有一个抽象方法」。
        assertThat(java.util.Arrays.stream(declared).map(java.lang.reflect.Method::getName).distinct())
                .as("拆成三个端口会让重试/记账编排复制三遍")
                .containsExactly("send");

        assertThat(java.util.Arrays.stream(declared).filter(java.lang.reflect.Method::isDefault).count())
                .as("恰好一个默认方法（两参重载）—— 它存在的唯一理由是兼容"
                        + "「不需要凭据的调用点」，生产路径必须走三参")
                .isEqualTo(1);

        assertThat(java.util.Arrays.stream(declared).filter(m -> !m.isDefault()).count())
                .as("恰好一个抽象方法 —— 实现方只需要实现这一个，语义没被拆开")
                .isEqualTo(1);
    }
}
