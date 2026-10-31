package com.nexora.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.iam.api.IamQueryFacade;
import com.nexora.iam.api.UserSnapshot;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.NotificationSender;
import com.nexora.notification.domain.port.RenderedMessage;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link NotificationDeliverySender} 的单元测试（{@code 09-test-plan} §3.3 用例 41/42/43）。
 *
 * <h2>⚠️ 本类验证的是「收件人从哪来」与「失败时不发错人」</h2>
 * <p>用例 41（In-App 不经过端口）、42（收件人是 id，邮箱只在投递那一刻取）、
 * 43（IAM 不可用 → 投递失败）。
 */
@DisplayName("NotificationDeliverySender（09-test-plan §3.3 用例 41/42/43）")
@ExtendWith(MockitoExtension.class)
class NotificationDeliverySenderTest {

    private static final long TENANT = 9_921_301L;
    private static final long NOTIFICATION_ID = 5_101L;
    private static final long DELIVERY_ID = 6_101L;
    private static final long RECIPIENT = 7_700_101L;
    /** Provider 的库内标识（⚠️ 桩必须带 id，否则「按 id 取凭据」会 NPE）。 */
    private static final long PROVIDER_ID = 8_101L;
    /** 凭据密文（桩里的形态：`v1:` + base64）。 */
    private static final String CIPHERTEXT = "v1:YWJj";
    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");
    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationProviderRepository providerRepository;

    @Mock
    private ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;

    @Mock
    private IamQueryFacade iamQueryFacade;

    @Mock
    private NotificationSender sender;

    private NotificationDeliverySender deliverySender;

    @BeforeEach
    void 准备() {
        deliverySender = new NotificationDeliverySender(
                notificationRepository, providerRepository, iamQueryFacadeProvider, sender);
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 41：In-App 不经过端口
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️ 用例 41：IN_APP <u>不调</u> provider.send（它读写的都是本模块自己的库）")
    void inApp不经过端口() {
        when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                .thenReturn(Optional.of(notification()));

        DeliveryResult result = deliverySender.send(delivery(NotificationChannel.IN_APP, null));

        assertThat(result.success()).isTrue();
        verify(sender, never()).send(any(), any(), any());
        // ⚠️ 也不该去查 IAM —— In-App 的收件人就是账号本身
        verify(iamQueryFacadeProvider, never()).getIfAvailable();
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 42：收件人地址在投递那一刻从 IAM 取
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("收件人解析（用例 42）")
    class 收件人 {

        @Test
        @DisplayName("⚠️ EMAIL：收件人 = IAM 里的邮箱（不是通知行里的字段）")
        void 邮件取IAM邮箱() {
            stubNotification();
            stubProvider(NotificationChannel.EMAIL, "smtp-1");
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user("zhangsan@example.com", "13800000000")));
            when(sender.send(any(), any(), any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1"));

            assertThat(capturedMessage().recipient()).isEqualTo("zhangsan@example.com");
            assertThat(capturedMessage().channel()).isEqualTo(NotificationChannel.EMAIL);
        }

        @Test
        @DisplayName("⚠️ SMS：收件人 = IAM 里的手机号")
        void 短信取IAM手机号() {
            stubNotification();
            stubProvider(NotificationChannel.SMS, "sms-1");
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user("zhangsan@example.com", "13800000000")));
            when(sender.send(any(), any(), any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            deliverySender.send(delivery(NotificationChannel.SMS, "sms-1"));

            assertThat(capturedMessage().recipient()).isEqualTo("13800000000");
        }

        @Test
        @DisplayName("⚠️ WEBHOOK：收件人必须为 null（目标在 Provider 配置里，不是「这个人」的属性）")
        void webhook收件人为空() {
            stubNotification();
            stubProvider(NotificationChannel.WEBHOOK, "hook-1");
            when(sender.send(any(), any(), any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            deliverySender.send(delivery(NotificationChannel.WEBHOOK, "hook-1"));

            assertThat(capturedMessage().recipient()).isNull();
            // ⚠️ Webhook 不该去查 IAM —— 它不发给「人」
            verify(iamQueryFacadeProvider, never()).getIfAvailable();
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 43：IAM 不可用 → 投递<u>失败</u>（宁可失败也不发错人）")
        void IAM不可用时失败() {
            stubNotification();
            // IAM 模块被禁用 → getIfAvailable 返回 null
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(null);

            DeliveryResult result = deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1"));

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code())
                    .isEqualTo(NotificationDeliverySender.CODE_RECIPIENT_UNRESOLVED);
            verify(sender, never()).send(any(), any(), any());
        }

        @Test
        @DisplayName("⚠️ 用例 43：用户不存在 → 投递失败（不是发到空地址）")
        void 用户不存在时失败() {
            stubNotification();
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT)).thenReturn(Optional.empty());

            DeliveryResult result = deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1"));

            assertThat(result.success()).isFalse();
            verify(sender, never()).send(any(), any(), any());
        }

        @Test
        @DisplayName("⚠️ 用户没配邮箱 → 投递失败")
        void 邮箱为空时失败() {
            stubNotification();
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user(null, "13800000000")));

            assertThat(deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1")).success())
                    .isFalse();
            verify(sender, never()).send(any(), any(), any());
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 配置取回
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Provider 配置取回")
    class 配置 {

        @Test
        @DisplayName("⚠️⚠️ 按<u>投递行里记的编码</u>取配置，不是「当前可用的那一条」")
        void 按投递行的编码取配置() {
            stubNotification();
            stubProvider(NotificationChannel.EMAIL, "smtp-old");
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user("a@b.com", "13800000000")));
            when(sender.send(any(), any(), any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-old"));

            // ⚠️ 用 findByCode 而不是 findUsableByChannel ——
            //    后者会返回「现在可用的那一条」，而换了 Provider 之后
            //    历史待重试的投递会发到**新的目标**上（不报错）
            verify(providerRepository).findByCode(TENANT, NotificationChannel.EMAIL, "smtp-old");
            verify(providerRepository, never()).findUsableByChannel(anyLong(), any());
        }

        @Test
        @DisplayName("⚠️ O-49：凭据<u>密文</u>随配置送到端口（聚合只带 hasSecret，不带材料）")
        void 凭据送到端口() {
            stubNotification();
            stubProvider(NotificationChannel.EMAIL, "smtp-1");
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user("a@b.com", "13800000000")));
            when(sender.send(any(), any(), any()))
                    .thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1"));

            ArgumentCaptor<ProviderSecret> captor = ArgumentCaptor.forClass(ProviderSecret.class);
            verify(sender).send(any(), any(), captor.capture());
            // ⚠️ 送到端口的是**密文**（带版本前缀），不是明文
            assertThat(captor.getValue().configured()).isTrue();
            assertThat(captor.getValue().ciphertext()).isEqualTo(CIPHERTEXT).startsWith("v1:");
            // ⚠️ 有人打了条日志 / 断言失败打印了对象，都不能带出密文
            assertThat(captor.getValue().toString()).doesNotContain(CIPHERTEXT);
        }

        @Test
        @DisplayName("Provider 不存在 → 投递失败")
        void provider不存在时失败() {
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification()));
            when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(iamQueryFacade);
            when(iamQueryFacade.findUser(TENANT, RECIPIENT))
                    .thenReturn(Optional.of(user("a@b.com", "13800000000")));
            when(providerRepository.findByCode(TENANT, NotificationChannel.EMAIL, "gone"))
                    .thenReturn(Optional.empty());

            DeliveryResult result = deliverySender.send(delivery(NotificationChannel.EMAIL, "gone"));

            assertThat(result.success()).isFalse();
            verify(sender, never()).send(any(), any(), any());
        }
    }

    @Test
    @DisplayName("通知行不存在 → 投递失败（不抛异常）")
    void 通知不存在时失败() {
        when(notificationRepository.findById(TENANT, NOTIFICATION_ID)).thenReturn(Optional.empty());

        DeliveryResult result = deliverySender.send(delivery(NotificationChannel.EMAIL, "smtp-1"));

        assertThat(result.success()).isFalse();
        assertThat(result.outcome().code())
                .isEqualTo(NotificationDeliverySender.CODE_NOTIFICATION_MISSING);
    }

    // ═════════════════════════════════════════════════════════════
    // 夹具
    // ═════════════════════════════════════════════════════════════

    /**
     * 只桩通知行。
     *
     * <p>⚠️ <strong>刻意与 {@link #stubProvider} 分开</strong> ——
     * 合在一起会让「在解析收件人时就失败」的用例（IAM 不可用 / 用户不存在 / 邮箱为空）
     * 留下一个<strong>用不到的桩</strong>，而 Mockito 的严格模式会因此报
     * {@code UnnecessaryStubbing}（那是真信号：那些用例<strong>不该</strong>走到 Provider）。
     */
    private void stubNotification() {
        when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                .thenReturn(Optional.of(notification()));
    }

    /**
     * 桩一个 Provider（⚠️ WEBHOOK 必须配 {@code url}，否则构造器直接拒 —— 死配置）。
     *
     * @param channel 渠道
     * @param code    编码
     */
    private void stubProvider(NotificationChannel channel, String code) {
        Map<String, String> settings =
                channel == NotificationChannel.WEBHOOK
                        ? Map.of("url", "https://example.com/hook")
                        : Map.of("host", "h");
        when(providerRepository.findByCode(TENANT, channel, code))
                .thenReturn(
                        Optional.of(
                                NotificationProvider.restore(
                                        PROVIDER_ID, TENANT, channel, code,
                                        new ProviderConfig(settings, "ref"), true,
                                        "it", AT, "it", AT, 0L, true)));
        // ⚠️ 凭据**单独**取（聚合只带 `hasSecret` 标志位）。
        //    这里与 findByCode 一起桩：凡走到 Provider 的用例都必然取凭据，
        //    而「解析收件人时就失败」的用例根本不调 stubProvider（见方法注释）。
        when(providerRepository.findSecret(TENANT, PROVIDER_ID))
                .thenReturn(ProviderSecret.ofNullable(CIPHERTEXT));
    }

    private RenderedMessage capturedMessage() {
        ArgumentCaptor<RenderedMessage> captor = ArgumentCaptor.forClass(RenderedMessage.class);
        verify(sender).send(captor.capture(), any(), any());
        return captor.getValue();
    }

    private static NotificationDelivery delivery(NotificationChannel channel, String providerCode) {
        return NotificationDelivery.restore(
                DELIVERY_ID, TENANT, NOTIFICATION_ID, channel, providerCode,
                DeliveryStatus.SENDING, 1, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                null, null, null, AT, AT);
    }

    private static Notification notification() {
        return Notification.restore(
                NOTIFICATION_ID, TENANT, RECIPIENT, CODE, "任务已分配", "「登录优化」已分配给你",
                NotificationStatus.DELIVERING, 0, null, "u1", AT, "u1", AT, 0L);
    }

    private static UserSnapshot user(String email, String phone) {
        return new UserSnapshot(RECIPIENT, TENANT, "zhangsan", "张三", email, phone, "ACTIVE", true, null);
    }
}
