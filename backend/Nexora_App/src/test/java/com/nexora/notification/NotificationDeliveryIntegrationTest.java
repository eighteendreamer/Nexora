package com.nexora.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.iam.domain.model.Email;
import com.nexora.iam.domain.model.Phone;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.application.NotificationDispatchService;
import com.nexora.notification.domain.event.NotificationCompletedEvent;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.NotificationSender;
import com.nexora.notification.domain.port.RenderedMessage;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.infrastructure.NotificationDispatchJob;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * M20 <strong>投递链路的端到端</strong>（{@code 09-test-plan.md} §4.3 用例 106–118）。
 *
 * <h2>⚠️⚠️ 本类<u>刻意不加</u> {@code @Transactional}</h2>
 * <p>D103 的「<strong>先提交 {@code SENDING}、再调外部服务</strong>」需要<strong>真实的事务边界</strong>。
 * 若用例包在一个事务里，{@code claim()} 的 {@code @Transactional} 会<strong>加入</strong>它 ——
 * 于是「标记」在「发送」时<strong>并未提交</strong>，
 * 「崩溃后不重复发送」这条<strong>根本测不出来</strong>（假绿，{@code MEMORY.md} 2.4 ①）。
 *
 * <p>代价是要自己清理数据（{@code @AfterEach}，顺序「先子后父」）。
 *
 * <h2>⚠️⚠️ 为什么用<u>桩发送器</u>而不是真实的 SMTP</h2>
 * <p>真实的 SMTP 往返由 {@code SmtpChannelTransportTest}（GreenMail）单独验证 ——
 * 这里要验的是<strong>编排与持久化</strong>（认领 → 调用 → 记账 → 重算 → 事件 → 清理），
 * 换成真 SMTP 只会让用例依赖外部端口与网络时序。
 *
 * <p>⚠️ 历史上这里还挡着一条<strong>平台缺口</strong>：{@code notification_provider.credential_ref}
 * 只是「密钥管理里的键名」，而平台没有那个存储 ⇒ EMAIL 永远发不出去。
 * <strong>O-49（2026-10-31）已解除</strong>：凭据改成 {@code encrypted_secret} 密文列，
 * 由 {@code SecretCipher} 加密、投递时解密。本类的桩发送器只做记账，不碰凭据。
 */
@DisplayName("M20 投递链路端到端（09-test-plan §4.3 用例 106–118）")
@RecordApplicationEvents
class NotificationDeliveryIntegrationTest extends AbstractIntegrationTest {

    /** 测试租户。 */
    private static final long TENANT = 9_921_501L;

    /** 一个必定不存在的投递标识。 */
    private static final long MISSING_ID = 999_999_999L;

    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");

    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    /** 收件人的邮箱（每个用例唯一，避免跨用例串味）。 */
    private String recipientEmail;

    /** 收件人的账号 id。 */
    private long recipientUserId;

    @Autowired
    private RecordingSender sender;

    @Autowired
    private NotificationDispatchService dispatchService;

    @Autowired
    private NotificationDispatchJob job;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationDeliveryRepository deliveryRepository;

    @Autowired
    private NotificationTemplateRepository templateRepository;

    @Autowired
    private NotificationProviderRepository providerRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 用桩发送器替换真实适配器。
     *
     * <p>⚠️ {@code @Primary}：{@code NotificationSenderAdapter} 也是一个 {@code NotificationSender} bean，
     * 而 {@code NotificationDeliverySender} 按类型注入 —— 没有 {@code @Primary} 会歧义。
     */
    @TestConfiguration
    static class 桩发送器配置 {

        /**
         * 记录型的桩发送器。
         *
         * @return 桩
         */
        @Bean
        @Primary
        RecordingSender recordingSender() {
            return new RecordingSender();
        }
    }

    @BeforeEach
    void 准备() {
        sender.reset();
        recipientUserId = 建收件人();
        建模板(CODE, "任务已分配", "「${taskName}」已分配给你");
        建Provider();
    }

    /**
     * 清理本用例的数据。
     *
     * <p>⚠️ 顺序「先子后父」：{@code notification_delivery} → {@code notification}
     * （有复合外键），顺序错会在 {@code @AfterEach} 报外键错 → 整类 ERROR
     * （{@code MEMORY.md} 2.10）。
     */
    @AfterEach
    void 清理() {
        for (String table :
                List.of(
                        "notification_delivery",
                        "notification",
                        "notification_preference",
                        "notification_provider",
                        "notification_workflow",
                        "notification_template")) {
            jdbcTemplate.update("DELETE FROM platform." + table + " WHERE tenant_id = ?", TENANT);
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 106–109：端到端与渠道
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️⚠️ 用例 106：端到端 —— 发送 → 派发 → 发送器收到<u>渲染后</u>的正文")
    void 端到端投递() {
        Notification sent = 发送(NotificationChannel.EMAIL);

        job.run();

        List<RenderedMessage> messages = sender.messagesTo(recipientEmail);
        assertThat(messages).as("收件人必须恰好收到一次").hasSize(1);
        RenderedMessage message = messages.get(0);
        assertThat(message.title()).isEqualTo("任务已分配");
        assertThat(message.body())
                .as("⚠️ 正文是**渲染后**的快照 —— 变量已被替换")
                .isEqualTo("「登录优化」已分配给你");

        assertThat(deliveryRepository.listByNotification(TENANT, sent.id()))
                .singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(DeliveryStatus.DELIVERED));
        assertThat(notificationRepository.findById(TENANT, sent.id()).orElseThrow().status())
                .isEqualTo(NotificationStatus.DELIVERED);
    }

    @Test
    @DisplayName("⚠️ 用例 107：正文是<u>快照</u> —— 投递后改模板，通知里的字不变")
    void 正文是快照() {
        Notification sent = 发送(NotificationChannel.EMAIL);
        job.run();

        // 改模板（标题与正文都改）
        NotificationTemplate template = templateRepository.findByCode(TENANT, CODE).orElseThrow();
        template.update("新的标题", "新的正文", "it", AT);
        templateRepository.updateWithVersion(template);

        Notification reloaded = notificationRepository.findById(TENANT, sent.id()).orElseThrow();
        assertThat(reloaded.title()).isEqualTo("任务已分配");
        assertThat(reloaded.body()).isEqualTo("「登录优化」已分配给你");
    }

    @Test
    @DisplayName("⚠️ 用例 108：IN_APP <u>不</u>经过发送器，但收件箱里查得到")
    void inApp不经过发送器() {
        Notification sent = 发送(NotificationChannel.IN_APP);

        job.run();

        assertThat(sender.messagesTo(recipientEmail)).as("站内信不该出站").isEmpty();
        assertThat(notificationRepository.countUnread(TENANT, recipientUserId)).isEqualTo(1);
        assertThat(deliveryRepository.listByNotification(TENANT, sent.id()))
                .singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(DeliveryStatus.DELIVERED));
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 110–113：重试与幂等
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️⚠️ 用例 110：第一次失败、第二次成功 → attemptCount = 2，最终 DELIVERED")
    void 重试后成功() {
        Notification sent = 发送(NotificationChannel.EMAIL);
        sender.failNext();

        job.run();

        NotificationDelivery afterFirst = 唯一投递(sent.id());
        assertThat(afterFirst.status())
                .as("⚠️ 还有重试余量 → 回到 PENDING（可再领）")
                .isEqualTo(DeliveryStatus.PENDING);
        assertThat(afterFirst.attemptCount()).isEqualTo(1);

        job.run();

        NotificationDelivery afterSecond = 唯一投递(sent.id());
        assertThat(afterSecond.status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(afterSecond.attemptCount()).isEqualTo(2);
        assertThat(sender.messagesTo(recipientEmail)).hasSize(2);
    }

    @Test
    @DisplayName("⚠️⚠️ 用例 111：一直失败 → 用尽次数后 FAILED，且<u>不再</u>重试")
    void 用尽次数后不再重试() {
        Notification sent = 发送(NotificationChannel.EMAIL);
        sender.alwaysFail();

        // 上限是 3（NotificationDelivery.DEFAULT_MAX_ATTEMPTS）
        for (int i = 0; i < 4; i++) {
            job.run();
        }

        NotificationDelivery delivery = 唯一投递(sent.id());
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.attemptCount()).isEqualTo(NotificationDelivery.DEFAULT_MAX_ATTEMPTS);
        assertThat(sender.callCount())
                .as("⚠️ 第 4 轮不该再发（已达上限）")
                .isEqualTo(NotificationDelivery.DEFAULT_MAX_ATTEMPTS);
    }

    @Test
    @DisplayName("⚠️⚠️ 用例 112：崩溃恢复 —— 卡住的 SENDING（旧 updated_at）被回收后投递成功")
    void 崩溃恢复() {
        Notification sent = 发送(NotificationChannel.EMAIL);
        // ⚠️ 手工造「已记账、未发出就崩了」的行：SENDING + 很久以前的 updated_at
        //    （attempt_count 必须 ≥ 1 —— 库层 ck_..._sending_shape 会拦 0）
        jdbcTemplate.update(
                "UPDATE platform.notification_delivery SET status = 'SENDING', attempt_count = 1,"
                        + " updated_at = ? WHERE tenant_id = ? AND notification_id = ?",
                OffsetDateTime.ofInstant(Instant.now().minusSeconds(3600), ZoneOffset.UTC),
                TENANT,
                sent.id());

        job.run();

        NotificationDelivery delivery = 唯一投递(sent.id());
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(sender.messagesTo(recipientEmail)).hasSize(1);
    }

    @Test
    @DisplayName("⚠️⚠️ 用例 113：不重复发信 —— 成功后<u>再跑一次</u>派发，收件人仍然只收到一封（D103 的验收）")
    void 不重复发信() {
        Notification sent = 发送(NotificationChannel.EMAIL);

        job.run();
        job.run();
        job.run();

        assertThat(sender.messagesTo(recipientEmail))
                .as("⚠️ 这是 D103「先记账后执行」的验收标准")
                .hasSize(1);
        assertThat(唯一投递(sent.id()).status()).isEqualTo(DeliveryStatus.DELIVERED);
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 114–116：事件
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️⚠️ 用例 114：CompletedEvent <u>恰好</u>发一次（多跑几轮也不重复）")
    void 完成事件恰好一次(ApplicationEvents events) {
        发送(NotificationChannel.EMAIL);

        job.run();
        job.run();
        job.run();

        assertThat(events.stream(NotificationCompletedEvent.class).toList())
                .as("⚠️ 重算可能发生多次，但只有「非终态 → 终态」那一次发事件")
                .hasSize(1);
    }

    @Test
    @DisplayName("⚠️ 用例 115：CompletedEvent 的载荷带 deliveredCount / failedCount / suppressedCount")
    void 完成事件载荷(ApplicationEvents events) {
        发送(NotificationChannel.EMAIL);

        job.run();

        NotificationCompletedEvent event =
                events.stream(NotificationCompletedEvent.class).findFirst().orElseThrow();
        assertThat(event.outcome()).isEqualTo(NotificationCompletedEvent.OUTCOME_DELIVERED);
        assertThat(event.deliveredCount()).isEqualTo(1);
        assertThat(event.failedCount()).isZero();
        assertThat(event.suppressedCount()).isZero();
    }

    @Test
    @DisplayName("⚠️ 用例 116：CreatedEvent 的载荷<u>不含</u> title / body")
    void 创建事件不带正文(ApplicationEvents events) {
        发送(NotificationChannel.EMAIL);

        assertThat(events.stream(com.nexora.notification.domain.event.NotificationCreatedEvent.class).toList())
                .singleElement()
                .satisfies(
                        event -> {
                            assertThat(event.templateCode()).isEqualTo("task.assigned");
                            assertThat(event.recipientUserId()).isEqualTo(recipientUserId);
                        });
        // ⚠️ 记录类型没有 title/body 分量 —— 这一条由「编译期不存在该分量」保证，
        //    运行时再断言一次分量清单（防止有人后加）
        assertThat(
                        java.util.Arrays.stream(
                                        com.nexora.notification.domain.event.NotificationCreatedEvent.class
                                                .getRecordComponents())
                                .map(java.lang.reflect.RecordComponent::getName)
                                .toList())
                .doesNotContain("title", "body");
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 117：清理
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️ 用例 117：超过保留期的投递日志被删；保留期内的<u>不动</u>")
    void 清理超期日志() {
        Notification sent = 发送(NotificationChannel.IN_APP);
        job.run();
        long recentDeliveryId = 唯一投递(sent.id()).id();

        // 造一条「超期」的投递行（把它改成 40 天前，且已终态 —— 免得被当成待投递）
        jdbcTemplate.update(
                "UPDATE platform.notification_delivery SET updated_at = ? WHERE id = ?",
                OffsetDateTime.ofInstant(Instant.now().minusSeconds(40L * 24 * 3600), ZoneOffset.UTC),
                recentDeliveryId);
        // 再建一条「新的」（投递到另一个通知上）
        Notification fresh = 发送(NotificationChannel.IN_APP);
        job.run();
        long freshDeliveryId = 唯一投递(fresh.id()).id();

        job.run();

        assertThat(deliveryRepository.findById(TENANT, recentDeliveryId))
                .as("40 天前的行必须被清理")
                .isEmpty();
        assertThat(deliveryRepository.findById(TENANT, freshDeliveryId))
                .as("保留期内的行不该被动")
                .isPresent();
    }

    // ═════════════════════════════════════════════════════════════
    // 夹具
    // ═════════════════════════════════════════════════════════════

    /**
     * 发一条通知（走真实编排：落通知 + 落投递行）。
     *
     * @param channel 渠道
     * @return 通知
     */
    private Notification 发送(NotificationChannel channel) {
        return dispatchService.send(
                TENANT,
                "it",
                new NotificationRequest(
                        recipientUserId,
                        CODE.value(),
                        Map.of("taskName", "登录优化"),
                        List.of(channel.name())));
    }

    /**
     * 取某通知唯一的投递行。
     *
     * @param notificationId 通知标识
     * @return 投递行
     */
    private NotificationDelivery 唯一投递(long notificationId) {
        List<NotificationDelivery> deliveries =
                deliveryRepository.listByNotification(TENANT, notificationId);
        assertThat(deliveries).hasSize(1);
        return deliveries.get(0);
    }

    /**
     * 建一个带邮箱的收件人。
     *
     * @return 账号 id
     */
    private long 建收件人() {
        String username = "rcpt" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        recipientEmail = username + "@nexora.test";
        User user =
                User.create(
                        TENANT,
                        Username.of(username),
                        com.nexora.iam.domain.model.DisplayName.of("投递收件人"),
                        passwordEncoder.encode("Nexora@Test2026"),
                        Email.of(recipientEmail),
                        Phone.ofNullable(null),
                        "it");
        return userRepository.save(user).getId();
    }

    /**
     * 建模板。
     *
     * @param code  模板码
     * @param title 标题
     * @param body  正文
     */
    private void 建模板(TemplateCode code, String title, String body) {
        templateRepository.insert(new NotificationTemplate(TENANT, code, title, body, "it", AT));
    }

    /**
     * 建一个 EMAIL Provider（<strong>带凭据密文</strong>）。
     *
     * <p>⚠️ {@code findUsableByChannel} 把「有凭据密文」当作「可用」的必要条件
     * （「没有凭据 = 配了也发不出去」）。O-49 起凭据是 {@code encrypted_secret} 列，
     * 由 {@code updateSecret} 单独写入（聚合不持有它）。
     */
    private void 建Provider() {
        NotificationProvider provider =
                providerRepository.insert(
                        new NotificationProvider(
                                TENANT,
                                NotificationChannel.EMAIL,
                                "smtp-1",
                                new ProviderConfig(
                                        Map.of("host", "127.0.0.1", "from", "noreply@nexora.test"),
                                        null),
                                "it",
                                AT));
        // ⚠️ 密文形态必须满足库层 `ck_notification_provider_secret_shape`（`^v[0-9]+:`）
        providerRepository.updateSecret(TENANT, provider.id(), "v1:integration-test");
    }

    /**
     * 记录型桩发送器。
     *
     * <p>⚠️ 按<strong>收件人</strong>过滤，而不是用全局计数 ——
     * 投递表的扫描是<strong>跨租户</strong>的（{@code findClaimable}），
     * 全局计数会把别的测试留下的行也算进来（假红/假绿）。
     */
    static class RecordingSender implements NotificationSender {

        private final List<RenderedMessage> messages = new ArrayList<>();
        private final AtomicInteger calls = new AtomicInteger();
        private volatile boolean failNext;
        private volatile boolean alwaysFail;

        @Override
        public DeliveryResult send(
                RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
            calls.incrementAndGet();
            synchronized (messages) {
                messages.add(message);
            }
            if (alwaysFail || failNext) {
                failNext = false;
                return DeliveryResult.failed(DeliveryOutcome.of("500", "模拟失败"));
            }
            return DeliveryResult.ok(DeliveryOutcome.none());
        }

        /**
         * 取发给某收件人的消息。
         *
         * @param recipient 收件地址
         * @return 消息清单
         */
        List<RenderedMessage> messagesTo(String recipient) {
            synchronized (messages) {
                return messages.stream().filter(m -> recipient.equals(m.recipient())).toList();
            }
        }

        /**
         * 总调用次数。
         *
         * @return 次数
         */
        int callCount() {
            return calls.get();
        }

        /** 下一次失败。 */
        void failNext() {
            this.failNext = true;
        }

        /** 一直失败。 */
        void alwaysFail() {
            this.alwaysFail = true;
        }

        /** 复位。 */
        void reset() {
            synchronized (messages) {
                messages.clear();
            }
            calls.set(0);
            failNext = false;
            alwaysFail = false;
        }
    }
}
