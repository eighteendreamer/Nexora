package com.nexora.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.notification.domain.event.NotificationCompletedEvent;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link NotificationDeliveryProcessor} 的单元测试（{@code 09-test-plan} §3.3 用例 33/36/37/38）。
 *
 * <h2>⚠️ 本类验证的是「状态迁移 + 重算 + 发事件的<u>次数</u>」</h2>
 * <p>用例 31/34（provider 调用时库里已是 {@code SENDING}、并发领取只有一条成功）
 * <strong>需要真实数据库</strong> —— 它们是集成测试的落点（{@code 09} §4.3）。
 * ⚠️ 在这里用桩仓储<strong>测不出</strong>「条件更新的影响行数」（{@code MEMORY.md} 2.2）。
 */
@DisplayName("NotificationDeliveryProcessor（09-test-plan §3.3 用例 33/36/37/38）")
@ExtendWith(MockitoExtension.class)
class NotificationDeliveryProcessorTest {

    private static final long TENANT = 9_921_201L;
    private static final long NOTIFICATION_ID = 5_001L;
    private static final long DELIVERY_ID = 6_001L;
    private static final long RECIPIENT = 7_700_001L;
    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");
    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationDeliveryRepository deliveryRepository;

    @Mock
    private NotificationWriteSupport writeSupport;

    private NotificationDeliveryProcessor processor;

    @BeforeEach
    void 准备() {
        processor = new NotificationDeliveryProcessor(
                notificationRepository, deliveryRepository, writeSupport);
    }

    // ═════════════════════════════════════════════════════════════
    // claim
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("claim（PENDING → SENDING）")
    class 认领 {

        @Test
        @DisplayName("⚠️ 认领成功：attempt +1 且条件更新的期望值是 PENDING")
        void 认领成功() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(pending(0)));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.PENDING))).thenReturn(true);

            Optional<NotificationDelivery> claimed = processor.claim(TENANT, DELIVERY_ID);

            assertThat(claimed).isPresent();
            assertThat(claimed.get().status()).isEqualTo(DeliveryStatus.SENDING);
            assertThat(claimed.get().attemptCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️⚠️ 条件更新返回 false（有人先领走了）→ 空，且<u>不</u>报错")
        void 被别人领走时安静跳过() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(pending(0)));
            // 影响 0 行 = 另一个线程已经把它改成 SENDING 了
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.PENDING))).thenReturn(false);

            assertThat(processor.claim(TENANT, DELIVERY_ID)).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 已达重试上限 → 不可领取（否则「上限」形同虚设）")
        void 达上限不可领取() {
            NotificationDelivery exhausted = pending(NotificationDelivery.DEFAULT_MAX_ATTEMPTS);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(exhausted));

            assertThat(processor.claim(TENANT, DELIVERY_ID)).isEmpty();
            verify(deliveryRepository, never()).updateIfStatus(any(), any());
        }

        @Test
        @DisplayName("投递行不存在 → 空")
        void 不存在() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.empty());

            assertThat(processor.claim(TENANT, DELIVERY_ID)).isEmpty();
        }
    }

    // ═════════════════════════════════════════════════════════════
    // record + 重算（用例 36/37/38）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("record（记账 + 重算 + 事件）")
    class 记账 {

        @Test
        @DisplayName("⚠️⚠️ 用例 36/38：最后一个渠道成功 → 通知 DELIVERED，事件<u>恰好</u>发一次")
        void 全部成功后到终态并发一次事件() {
            NotificationDelivery sending = sending(1);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERING)));
            when(deliveryRepository.listByNotification(TENANT, NOTIFICATION_ID))
                    .thenReturn(List.of(delivered(1)));
            when(notificationRepository.updateWithVersion(any()))
                    .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));

            processor.record(TENANT, DELIVERY_ID, DeliveryResult.ok(DeliveryOutcome.none()));

            List<Object> events = publishedEvents();
            assertThat(events).hasSize(1);
            NotificationCompletedEvent event = (NotificationCompletedEvent) events.get(0);
            assertThat(event.outcome()).isEqualTo(NotificationCompletedEvent.OUTCOME_DELIVERED);
            assertThat(event.deliveredCount()).isEqualTo(1);
            assertThat(event.failedCount()).isZero();
        }

        @Test
        @DisplayName("⚠️ 用例 37：仍是 DELIVERING（还有渠道在投）→ <u>不</u>发事件")
        void 未到终态不发事件() {
            NotificationDelivery sending = sending(1);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERING)));
            // 一个成功、另一个还在 PENDING
            when(deliveryRepository.listByNotification(TENANT, NOTIFICATION_ID))
                    .thenReturn(List.of(delivered(1), pending(0)));

            processor.record(TENANT, DELIVERY_ID, DeliveryResult.ok(DeliveryOutcome.none()));

            verify(writeSupport, never()).publish(any());
            verify(notificationRepository, never()).updateWithVersion(any());
        }

        @Test
        @DisplayName("⚠️ 用例 38：已到终态时再记一次 → 重算返回 false，事件<u>不</u>再发")
        void 已终态不重复发事件() {
            NotificationDelivery sending = sending(1);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERED)));

            processor.record(TENANT, DELIVERY_ID, DeliveryResult.ok(DeliveryOutcome.none()));

            verify(writeSupport, never()).publish(any());
        }

        @Test
        @DisplayName("⚠️ 重试仍有余量：失败后回到 PENDING，且<u>不</u>发事件")
        void 失败后可重试() {
            NotificationDelivery sending = sending(1);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERING)));
            when(deliveryRepository.listByNotification(TENANT, NOTIFICATION_ID))
                    .thenReturn(List.of(pending(1)));

            processor.record(
                    TENANT, DELIVERY_ID, DeliveryResult.failed(DeliveryOutcome.of("500", "boom")));

            // ⚠️ 1 < 3 → 回到 PENDING（可再领）
            verify(deliveryRepository).updateIfStatus(any(), eq(DeliveryStatus.SENDING));
            verify(writeSupport, never()).publish(any());
        }

        @Test
        @DisplayName("⚠️ 用例 36：用尽次数 → 通知 FAILED，事件带 failedCount")
        void 用尽次数到FAILED() {
            // attempt = max 的 SENDING
            NotificationDelivery sending = sending(NotificationDelivery.DEFAULT_MAX_ATTEMPTS);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERING)));
            when(deliveryRepository.listByNotification(TENANT, NOTIFICATION_ID))
                    .thenReturn(List.of(failed(NotificationDelivery.DEFAULT_MAX_ATTEMPTS)));
            when(notificationRepository.updateWithVersion(any()))
                    .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));

            processor.record(
                    TENANT, DELIVERY_ID, DeliveryResult.failed(DeliveryOutcome.of("500", "boom")));

            NotificationCompletedEvent event = (NotificationCompletedEvent) publishedEvents().get(0);
            assertThat(event.outcome()).isEqualTo(NotificationCompletedEvent.OUTCOME_FAILED);
            assertThat(event.failedCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 不是 SENDING（已被别处处理）→ 不覆盖别人的结论")
        void 非SENDING时不记账() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(pending(0)));

            processor.record(TENANT, DELIVERY_ID, DeliveryResult.ok(DeliveryOutcome.none()));

            verify(deliveryRepository, never()).updateIfStatus(any(), any());
            verify(writeSupport, never()).publish(any());
        }

        @Test
        @DisplayName("⚠️ 乐观锁冲突（并发的两次重算）→ <u>不</u>发事件")
        void 版本冲突时不发事件() {
            NotificationDelivery sending = sending(1);
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);
            when(notificationRepository.findById(TENANT, NOTIFICATION_ID))
                    .thenReturn(Optional.of(notification(NotificationStatus.DELIVERING)));
            when(deliveryRepository.listByNotification(TENANT, NOTIFICATION_ID))
                    .thenReturn(List.of(delivered(1)));
            // ⚠️ 另一次重算已经写入了 → 这次拿到空
            when(notificationRepository.updateWithVersion(any())).thenReturn(Optional.empty());

            processor.record(TENANT, DELIVERY_ID, DeliveryResult.ok(DeliveryOutcome.none()));

            verify(writeSupport, never()).publish(any());
        }
    }

    // ═════════════════════════════════════════════════════════════
    // recycle（用例 33）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("recycle（D103 的恢复路径）")
    class 回收 {

        @Test
        @DisplayName("⚠️ 用例 33：卡住的 SENDING → PENDING")
        void 回收卡住的行() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending(1)));
            when(deliveryRepository.updateIfStatus(any(), eq(DeliveryStatus.SENDING))).thenReturn(true);

            assertThat(processor.recycle(TENANT, DELIVERY_ID)).isTrue();
        }

        @Test
        @DisplayName("⚠️ 已不在 SENDING（已被处理）→ 不动它")
        void 非SENDING不回收() {
            when(deliveryRepository.findById(TENANT, DELIVERY_ID)).thenReturn(Optional.of(pending(0)));

            assertThat(processor.recycle(TENANT, DELIVERY_ID)).isFalse();
            verify(deliveryRepository, never()).updateIfStatus(any(), any());
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 夹具
    // ═════════════════════════════════════════════════════════════

    private static NotificationDelivery pending(int attemptCount) {
        return NotificationDelivery.restore(
                DELIVERY_ID, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.PENDING, attemptCount, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                null, null, null, AT, AT);
    }

    private static NotificationDelivery sending(int attemptCount) {
        return NotificationDelivery.restore(
                DELIVERY_ID, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.SENDING, attemptCount, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                null, null, null, AT, AT);
    }

    private static NotificationDelivery delivered(int attemptCount) {
        return NotificationDelivery.restore(
                DELIVERY_ID, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.DELIVERED, attemptCount, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                DeliveryOutcome.none(), null, AT, AT, AT);
    }

    private static NotificationDelivery failed(int attemptCount) {
        return NotificationDelivery.restore(
                DELIVERY_ID, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.FAILED, attemptCount, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                DeliveryOutcome.of("500", "boom"), null, null, AT, AT);
    }

    private static Notification notification(NotificationStatus status) {
        return Notification.restore(
                NOTIFICATION_ID, TENANT, RECIPIENT, CODE, "任务已分配", "正文", status, 0, null,
                "u1", AT, "u1", AT, 0L);
    }

    /**
     * 取出 {@code publish} 收到的那个事件清单。
     *
     * @return 事件清单
     */
    @SuppressWarnings("unchecked")
    private List<Object> publishedEvents() {
        ArgumentCaptor<List<Object>> captor = ArgumentCaptor.forClass(List.class);
        verify(writeSupport, times(1)).publish(captor.capture());
        return captor.getValue();
    }
}
