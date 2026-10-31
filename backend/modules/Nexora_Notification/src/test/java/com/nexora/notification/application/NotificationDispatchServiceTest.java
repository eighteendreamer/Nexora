package com.nexora.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.domain.event.NotificationCreatedEvent;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.PreferenceCategory;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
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
import org.springframework.context.ApplicationEventPublisher;

/**
 * 编排服务的单元测试（{@code 09-test-plan.md} §4.3 的流程部分 + §3.3 用例 39/40）。
 *
 * <h2>⚠️ 本测试用<u>桩</u>仓储</h2>
 * <p>它验证的是<strong>编排</strong>（顺序、渠道过滤、发不发事件、失败时留不留数据），
 * <strong>不是</strong>「投递真的能发出去」—— 后者需要真实渠道，
 * 而那一条<strong>如实登记为未覆盖</strong>（{@code 09} §八 第 1/2 条）。
 *
 * <h2>⚠️ 最要紧的一组断言：「失败时一行都不落库」</h2>
 * <p>模板不存在 / 变量缺失 / 渠道没配 Provider —— 这三类都必须在
 * <strong>插入通知行之前</strong>发现。否则会留下
 * <strong>「通知落了库、但一个投递行都没有」</strong>的半成品，
 * 而它会<strong>永远停在 {@code PENDING}，且看起来是正常的</strong>。
 */
@ExtendWith(MockitoExtension.class)
class NotificationDispatchServiceTest {

    private static final long TENANT = 9_920_001L;
    private static final long USER = 100L;
    private static final long NOTIFICATION_ID = 501L;
    private static final TemplateCode CODE = new TemplateCode("task.assigned");
    private static final Instant NOW = Instant.parse("2026-10-09T06:00:00Z");

    @Mock
    private NotificationTemplateRepository templateRepository;

    @Mock
    private NotificationWorkflowRepository workflowRepository;

    @Mock
    private NotificationProviderRepository providerRepository;

    @Mock
    private NotificationPreferenceRepository preferenceRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationDeliveryRepository deliveryRepository;

    @Mock
    private AuditEventPublisher auditPublisher;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private NotificationDispatchService service;

    /**
     * 装配被测服务。
     *
     * <p>⚠️ {@code NotificationWriteSupport} 用<strong>真实实例</strong>
     * （只把两个发布器做成桩）—— 这样「审计真的写了、事件真的发了」才是被测到的。
     */
    @BeforeEach
    void setUp() {
        service =
                new NotificationDispatchService(
                        templateRepository,
                        workflowRepository,
                        providerRepository,
                        preferenceRepository,
                        notificationRepository,
                        deliveryRepository,
                        new NotificationWriteSupport(auditPublisher, eventPublisher));

        // ⚠️ 这三个是**共享的基础设施桩**（不是某个用例的行为）——
        //    用 lenient() 让「没走到它们」的用例（模板不存在等）不被判为 UnnecessaryStubbing。
        //    ⚠️ 而「这个用例有没有落库」由各用例自己的 `verify(..., never())` 断言 ——
        //    那才是真正的断言，不会因为 lenient 而变松。
        //
        // ⚠️ insert 要**回填主键**（模拟真实仓储），否则后续用 notification.id() 会 NPE
        lenient().when(notificationRepository.insert(any(Notification.class)))
                .thenAnswer(
                        invocation -> {
                            Notification input = invocation.getArgument(0);
                            return Notification.restore(
                                    NOTIFICATION_ID, input.tenantId(), input.recipientUserId(),
                                    input.templateCode(), input.title(), input.body(), input.status(),
                                    input.suppressedCount(), input.readAt(), input.createdBy(),
                                    input.createdAt(), input.updatedBy(), input.updatedAt(),
                                    input.version());
                        });
        lenient().when(notificationRepository.updateWithVersion(any(Notification.class)))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));
        lenient().when(deliveryRepository.insert(any(NotificationDelivery.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ── 夹具 ─────────────────────────────────────────────────────

    /**
     * 造一个模板。
     *
     * @return 模板
     */
    private static NotificationTemplate template() {
        return new NotificationTemplate(TENANT, CODE, "任务已分配", "「${taskName}」已分配给你", "it", NOW);
    }

    /**
     * 造一个工作流。
     *
     * @param channels 渠道
     * @return 工作流
     */
    private static NotificationWorkflow workflow(List<NotificationChannel> channels) {
        return new NotificationWorkflow(TENANT, new EventCode("task.assigned"), CODE, channels, "it", NOW);
    }

    /**
     * 造一个可用的 Provider。
     *
     * @param channel 渠道
     * @return Provider
     */
    private static NotificationProvider provider(NotificationChannel channel) {
        return new NotificationProvider(
                TENANT, channel, "smtp-1",
                new ProviderConfig(Map.of("host", "smtp.example.com"), "notification/smtp/main"),
                "it", NOW);
    }

    /**
     * 造一条偏好。
     *
     * @param channel  渠道
     * @param enabled  是否接收
     * @return 偏好
     */
    private static NotificationPreference pref(NotificationChannel channel, boolean enabled) {
        return new NotificationPreference(
                TENANT, USER, channel, new PreferenceCategory("task"), enabled, "it", NOW);
    }

    /**
     * 一个正常的请求。
     *
     * @param channels 显式渠道（空 = 按工作流）
     * @return 请求
     */
    private static NotificationRequest request(List<String> channels) {
        return new NotificationRequest(
                USER, "task.assigned", Map.of("taskName", "登录优化"), channels);
    }

    /**
     * 铺好「模板 + 工作流 + Provider + 无偏好」的常见前提。
     *
     * @param channels 工作流的渠道
     */
    private void givenHappyPath(List<NotificationChannel> channels) {
        when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
        when(workflowRepository.listByTemplateCode(TENANT, CODE))
                .thenReturn(List.of(workflow(channels)));
        when(preferenceRepository.listByUser(TENANT, USER)).thenReturn(List.of());
        // ⚠️ lenient：只用 IN_APP（不经过 Provider）或**全部被拦**的用例不会走到它
        lenient()
                .when(providerRepository.findUsableByChannel(eq(TENANT), any(NotificationChannel.class)))
                .thenAnswer(
                        invocation -> {
                            NotificationChannel channel = invocation.getArgument(1);
                            return channel.requiresProvider()
                                    ? Optional.of(provider(channel))
                                    : Optional.empty();
                        });
    }

    // ── 正常路径 ─────────────────────────────────────────────────

    @Nested
    @DisplayName("正常路径")
    class 正常路径 {

        @Test
        @DisplayName("模板 + 工作流 + 无偏好 → 落通知 + 每渠道一行投递 + **恰好一次**事件")
        void 正常发送() {
            givenHappyPath(List.of(NotificationChannel.IN_APP, NotificationChannel.EMAIL));

            Notification sent = service.send(TENANT, "u1", request(List.of()));

            assertThat(sent.id()).isEqualTo(NOTIFICATION_ID);
            assertThat(sent.status()).isEqualTo(NotificationStatus.PENDING);
            assertThat(sent.title()).isEqualTo("任务已分配");
            assertThat(sent.body()).as("正文已渲染").isEqualTo("「登录优化」已分配给你");

            ArgumentCaptor<NotificationDelivery> deliveries =
                    ArgumentCaptor.forClass(NotificationDelivery.class);
            verify(deliveryRepository, times(2)).insert(deliveries.capture());
            assertThat(deliveries.getAllValues())
                    .extracting(NotificationDelivery::channel)
                    .containsExactly(NotificationChannel.IN_APP, NotificationChannel.EMAIL);
            assertThat(deliveries.getAllValues().get(0).providerCode())
                    .as("IN_APP 不经过 Provider")
                    .isNull();
            assertThat(deliveries.getAllValues().get(1).providerCode()).isEqualTo("smtp-1");

            // ⚠️ 事件**恰好一次**
            verify(eventPublisher, times(1)).publishEvent(any(Object.class));
            verify(auditPublisher, times(1)).publish(any());
        }

        @Test
        @DisplayName("⚠️ 显式 channels 覆盖工作流（工作流甚至不被查询）")
        void 显式渠道覆盖工作流() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
            when(preferenceRepository.listByUser(TENANT, USER)).thenReturn(List.of());
            when(providerRepository.findUsableByChannel(eq(TENANT), any(NotificationChannel.class)))
                    .thenReturn(Optional.of(provider(NotificationChannel.EMAIL)));

            service.send(TENANT, "u1", request(List.of("EMAIL")));

            verify(workflowRepository, never()).listByTemplateCode(anyLong(), any());
            verify(deliveryRepository, times(1)).insert(any(NotificationDelivery.class));
        }

        @Test
        @DisplayName("⚠️ 显式 channels 里的**重复**被去重（重复会让同一条被发两次）")
        void 重复渠道去重() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
            when(preferenceRepository.listByUser(TENANT, USER)).thenReturn(List.of());
            when(providerRepository.findUsableByChannel(eq(TENANT), any(NotificationChannel.class)))
                    .thenReturn(Optional.of(provider(NotificationChannel.EMAIL)));

            service.send(TENANT, "u1", request(List.of("EMAIL", "email", " EMAIL ")));

            verify(deliveryRepository, times(1)).insert(any(NotificationDelivery.class));
        }

        @Test
        @DisplayName("⚠️ 事件的 record 分量**恰好**是那 5 个（**不含 title/body**）")
        void 事件载荷不含正文() {
            givenHappyPath(List.of(NotificationChannel.IN_APP));

            service.send(TENANT, "u1", request(List.of()));

            List<String> components =
                    Arrays.stream(NotificationCreatedEvent.class.getRecordComponents())
                            .map(java.lang.reflect.RecordComponent::getName)
                            .toList();
            assertThat(components)
                    .as("⚠️ 正文可能含业务敏感内容，而事件会被**持久化**（06 §3.1）")
                    .containsExactlyInAnyOrder(
                            "tenantId", "notificationId", "recipientUserId", "templateCode",
                            "createdAt")
                    .doesNotContain("title", "body");
        }
    }

    // ── 校验失败：**一行都不落库** ───────────────────────────────

    @Nested
    @DisplayName("⚠️ 校验失败时一行都不落库（否则会留下永远 PENDING 的半成品）")
    class 校验失败 {

        @Test
        @DisplayName("模板不存在 → 抛，且**不插通知、不插投递、不发事件**")
        void 模板不存在() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of())))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("模板不存在");

            verify(notificationRepository, never()).insert(any(Notification.class));
            verify(deliveryRepository, never()).insert(any(NotificationDelivery.class));
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("模板已停用 → 抛，且不落任何数据")
        void 模板停用() {
            NotificationTemplate disabled = template();
            disabled.disable("it", NOW);
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(disabled));

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of())))
                    .isInstanceOf(NexoraException.class);

            verify(notificationRepository, never()).insert(any(Notification.class));
        }

        @Test
        @DisplayName("⚠️⚠️ 变量缺失 → 抛，且**不落任何数据**（否则用户会收到带占位符的残句）")
        void 变量缺失() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));

            // 模板需要 ${taskName}，而这里不给
            NotificationRequest missing =
                    new NotificationRequest(USER, "task.assigned", Map.of(), List.of());

            assertThatThrownBy(() -> service.send(TENANT, "u1", missing))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("taskName");

            verify(notificationRepository, never()).insert(any(Notification.class));
            verify(deliveryRepository, never()).insert(any(NotificationDelivery.class));
        }

        @Test
        @DisplayName("⚠️⚠️ 渠道没配 Provider → 抛，且不落任何数据（**不静默丢掉一个渠道**）")
        void 渠道没配provider() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
            when(preferenceRepository.listByUser(TENANT, USER)).thenReturn(List.of());
            // EMAIL 没有可用 Provider
            when(providerRepository.findUsableByChannel(TENANT, NotificationChannel.EMAIL))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of("EMAIL"))))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("没有可用的 Provider");

            verify(notificationRepository, never()).insert(any(Notification.class));
        }

        @Test
        @DisplayName("⚠️ 省略 channels 但**没有**对应工作流 → 409（不猜）")
        void 没有工作流() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
            when(workflowRepository.listByTemplateCode(TENANT, CODE)).thenReturn(List.of());

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of())))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("没有对应的工作流");

            verify(notificationRepository, never()).insert(any(Notification.class));
        }

        @Test
        @DisplayName("⚠️⚠️ 省略 channels 但工作流**不唯一** → 409（返回 Optional 会变成「随机取一条」）")
        void 工作流不唯一() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));
            when(workflowRepository.listByTemplateCode(TENANT, CODE))
                    .thenReturn(
                            List.of(
                                    workflow(List.of(NotificationChannel.IN_APP)),
                                    new NotificationWorkflow(
                                            TENANT, new EventCode("task.reassigned"), CODE,
                                            List.of(NotificationChannel.EMAIL), "it", NOW)));

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of())))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不唯一");

            verify(notificationRepository, never()).insert(any(Notification.class));
        }

        @Test
        @DisplayName("⚠️ 渠道名非法 → 抛（400），且不落任何数据")
        void 渠道非法() {
            when(templateRepository.findByCode(TENANT, CODE)).thenReturn(Optional.of(template()));

            assertThatThrownBy(() -> service.send(TENANT, "u1", request(List.of("PUSH"))))
                    .isInstanceOf(NexoraException.class);

            verify(notificationRepository, never()).insert(any(Notification.class));
        }
    }

    // ── 偏好过滤 ─────────────────────────────────────────────────

    @Nested
    @DisplayName("偏好过滤（⚠️ 没有行 = 默认开启）")
    class 偏好过滤 {

        @Test
        @DisplayName("⚠️⚠️ 全部渠道被拦掉 → **每个渠道一条 SUPPRESSED 行** + DELIVERED + suppressedCount")
        void 全部被拦() {
            givenHappyPath(List.of(NotificationChannel.EMAIL, NotificationChannel.WEBHOOK));
            when(preferenceRepository.listByUser(TENANT, USER))
                    .thenReturn(
                            List.of(
                                    pref(NotificationChannel.EMAIL, false),
                                    pref(NotificationChannel.WEBHOOK, false)));

            Notification sent = service.send(TENANT, "u1", request(List.of()));

            // ⚠️ O-50：被拦的渠道**必须留一行**。不建行的话，「用户说没收到」
            //    在数据里查不到原因 —— 而这正是投递日志的用途。
            ArgumentCaptor<NotificationDelivery> inserted =
                    ArgumentCaptor.forClass(NotificationDelivery.class);
            verify(deliveryRepository, times(2)).insert(inserted.capture());
            assertThat(inserted.getAllValues())
                    .allSatisfy(
                            delivery -> {
                                assertThat(delivery.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
                                assertThat(delivery.attemptCount()).isZero();
                                assertThat(delivery.suppressedReason())
                                        .as("为什么没发 —— 必须能从数据里读出来")
                                        .isEqualTo(
                                                NotificationDispatchService
                                                        .SUPPRESS_REASON_PREFERENCE_OFF);
                                // ⚠️ 成对断言：原因**不能**塞进 outcome_code ——
                                //    那是「供应商返回了什么」，塞进去会写出
                                //    「响应码 = 偏好关闭」这种自相矛盾的记录
                                assertThat(delivery.outcome().code())
                                        .as("从未尝试过 → 没有供应商响应码")
                                        .isNotEqualTo(
                                                NotificationDispatchService
                                                        .SUPPRESS_REASON_PREFERENCE_OFF);
                            });
            assertThat(sent.status())
                    .as("⚠️ 被拦的行不参与状态判定 → 仍是「本模块处理完毕」（02 §3.4）")
                    .isEqualTo(NotificationStatus.DELIVERED);
            assertThat(sent.suppressedCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("部分被拦 → 未拦的渠道 PENDING + 被拦的渠道 SUPPRESSED，各一行")
        void 部分被拦() {
            givenHappyPath(List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP));
            when(preferenceRepository.listByUser(TENANT, USER))
                    .thenReturn(List.of(pref(NotificationChannel.EMAIL, false)));

            Notification sent = service.send(TENANT, "u1", request(List.of()));

            ArgumentCaptor<NotificationDelivery> inserted =
                    ArgumentCaptor.forClass(NotificationDelivery.class);
            verify(deliveryRepository, times(2)).insert(inserted.capture());

            // ⚠️ 按渠道取，不按插入顺序取 —— 顺序是实现细节，渠道才是判据
            NotificationDelivery email =
                    inserted.getAllValues().stream()
                            .filter(d -> d.channel() == NotificationChannel.EMAIL)
                            .findFirst()
                            .orElseThrow();
            NotificationDelivery inApp =
                    inserted.getAllValues().stream()
                            .filter(d -> d.channel() == NotificationChannel.IN_APP)
                            .findFirst()
                            .orElseThrow();

            assertThat(email.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
            assertThat(inApp.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(sent.suppressedCount()).isEqualTo(1);
            assertThat(sent.status()).as("还有要投的 → 保持 PENDING").isEqualTo(NotificationStatus.PENDING);
        }

        @Test
        @DisplayName("⚠️ 没有被拦 → 不触发 update（status 保持 PENDING，等定时任务）")
        void 没被拦不更新() {
            givenHappyPath(List.of(NotificationChannel.IN_APP));

            service.send(TENANT, "u1", request(List.of()));

            verify(notificationRepository, never()).updateWithVersion(any(Notification.class));
        }
    }
}
