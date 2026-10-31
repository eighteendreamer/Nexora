package com.nexora.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.application.NotificationDeliveryProcessor;
import com.nexora.notification.application.NotificationDeliverySender;
import com.nexora.notification.domain.NotificationErrorCode;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * {@link NotificationDispatchJob} 的单元测试（{@code 09-test-plan} §3.3 用例 33/34 的编排部分）。
 *
 * <h2>⚠️ 本类验证的是「编排顺序」与「单条失败不拖垮整轮」</h2>
 * <p>用例 31（provider 调用时库里已是 {@code SENDING}）需要<strong>真实数据库与独立事务</strong> ——
 * 桩仓储测不出「另一个连接看不看得见」（{@code MEMORY.md} 2.4 第 ① 条）。
 * 那一条是集成测试的落点（{@code 09} §4.3 用例 112/113）。
 */
@DisplayName("NotificationDispatchJob（D102 ④⑤ + D103 + D108）")
@ExtendWith(MockitoExtension.class)
class NotificationDispatchJobTest {

    private static final long TENANT = 9_921_401L;
    private static final long NOTIFICATION_ID = 5_201L;
    private static final long DELIVERY_ID = 6_201L;
    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");

    @Mock
    private NotificationDeliveryRepository deliveryRepository;

    @Mock
    private NotificationDeliveryProcessor processor;

    @Mock
    private NotificationDeliverySender sender;

    @Nested
    @DisplayName("编排顺序")
    class 顺序 {

        @Test
        @DisplayName("⚠️⚠️ claim → send → record 的顺序不可交换（D103「先记账后执行」）")
        void 先认领再发送最后记账() {
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of(pending()));
            when(processor.claim(TENANT, DELIVERY_ID)).thenReturn(Optional.of(sending()));
            when(sender.send(any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            // ⚠️ 发信不可逆 —— 认领必须**先**提交，否则崩溃会重复发送
            InOrder order = inOrder(processor, sender);
            order.verify(processor).claim(TENANT, DELIVERY_ID);
            order.verify(sender).send(any());
            order.verify(processor).record(eq(TENANT), eq(DELIVERY_ID), any());
        }

        @Test
        @DisplayName("⚠️⚠️ 先回收卡住的 SENDING，再投递 PENDING（反了会让卡住的行晚一个周期）")
        void 先回收再投递() {
            when(deliveryRepository.findStuckSending(any(), anyInt())).thenReturn(List.of(sending()));
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of());

            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            InOrder order = inOrder(deliveryRepository);
            order.verify(deliveryRepository).findStuckSending(any(), anyInt());
            order.verify(deliveryRepository).findClaimable(anyInt());
        }

        @Test
        @DisplayName("⚠️ 回收阈值必须大于最慢的 provider 超时（否则「正在发」的会被回收 → 重复发送）")
        void 回收阈值大于provider超时() {
            // SMTP 与 Webhook 各 5 秒（见两个 ChannelTransport 的 TIMEOUT）
            assertThat(NotificationDispatchJob.SENDING_TIMEOUT)
                    .as("阈值必须显著大于 provider 超时")
                    .isGreaterThan(Duration.ofSeconds(30));

            ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);
            when(deliveryRepository.findStuckSending(before.capture(), anyInt()))
                    .thenReturn(List.of());
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of());

            Instant started = Instant.now();
            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            assertThat(before.getValue())
                    .as("阈值 = now - SENDING_TIMEOUT")
                    .isAfter(started.minus(NotificationDispatchJob.SENDING_TIMEOUT).minusSeconds(5))
                    .isBefore(started.minus(NotificationDispatchJob.SENDING_TIMEOUT).plusSeconds(5));
        }
    }

    @Nested
    @DisplayName("健壮性")
    class 健壮性 {

        @Test
        @DisplayName("⚠️⚠️ 被别处领走（claim 返回空）→ <u>不</u>调用 provider")
        void 未领到不发送() {
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of(pending()));
            when(processor.claim(TENANT, DELIVERY_ID)).thenReturn(Optional.empty());

            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            verify(sender, never()).send(any());
        }

        @Test
        @DisplayName("⚠️ 一条失败不拖垮整轮（后面的照常处理）")
        void 单条失败不影响后续() {
            NotificationDelivery first = pending(6_201L);
            NotificationDelivery second = pending(6_202L);
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of(first, second));
            when(processor.claim(TENANT, 6_201L))
                    .thenThrow(
                            new NexoraException(
                                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                                    "模拟失败"));
            when(processor.claim(TENANT, 6_202L)).thenReturn(Optional.of(sending(6_202L)));
            when(sender.send(any())).thenReturn(DeliveryResult.ok(DeliveryOutcome.none()));

            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            // ⚠️ 第二条仍然被处理
            verify(processor).claim(TENANT, 6_202L);
            verify(sender).send(any());
        }

        @Test
        @DisplayName("⚠️ 清理用「保留期之前」的时刻")
        void 清理用保留期之前() {
            ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);
            when(deliveryRepository.findStuckSending(any(), anyInt())).thenReturn(List.of());
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of());
            when(deliveryRepository.deleteOlderThan(before.capture(), anyInt())).thenReturn(0);

            Instant started = Instant.now();
            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            assertThat(before.getValue())
                    .isAfter(started.minus(NotificationDispatchJob.DELIVERY_RETENTION).minusSeconds(5))
                    .isBefore(started.minus(NotificationDispatchJob.DELIVERY_RETENTION).plusSeconds(5));
        }

        @Test
        @DisplayName("⚠️ 没有待办时不查通知表、不发事件")
        void 无待办时安静() {
            when(deliveryRepository.findStuckSending(any(), anyInt())).thenReturn(List.of());
            when(deliveryRepository.findClaimable(anyInt())).thenReturn(List.of());

            new NotificationDispatchJob(deliveryRepository, processor, sender).run();

            verify(processor, never()).record(anyLong(), anyLong(), any());
            verify(sender, never()).send(any());
        }
    }

    @Nested
    @DisplayName("结构守卫（用例 167/170）")
    class 结构 {

        @Test
        @DisplayName("⚠️⚠️ 用例 167：{@code @Scheduled} 方法<u>恰好</u>一个（D108：一个任务，不是三个）")
        void 恰好一个调度方法() {
            List<Method> scheduled =
                    Arrays.stream(NotificationDispatchJob.class.getDeclaredMethods())
                            .filter(method -> method.isAnnotationPresent(Scheduled.class))
                            .toList();

            // ⚠️ 三个待办（回收 / 投递 / 清理）的执行者、锁、失败处理完全一样 ——
            //    拆成三个任务会让「谁跑清理」这个问题在 M19 上出现过一次
            assertThat(scheduled).hasSize(1);
        }

        @Test
        @DisplayName("⚠️ 用例 170：保留期是 30 天（与 03-database-design §六 一致）")
        void 保留期与文档一致() {
            assertThat(NotificationDispatchJob.DELIVERY_RETENTION).isEqualTo(Duration.ofDays(30));
        }
    }

    private static NotificationDelivery pending() {
        return pending(DELIVERY_ID);
    }

    private static NotificationDelivery pending(long id) {
        return NotificationDelivery.restore(
                id, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.PENDING, 0, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                null, null, null, AT, AT);
    }

    private static NotificationDelivery sending() {
        return sending(DELIVERY_ID);
    }

    private static NotificationDelivery sending(long id) {
        return NotificationDelivery.restore(
                id, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                DeliveryStatus.SENDING, 1, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                null, null, null, AT, AT);
    }

}
