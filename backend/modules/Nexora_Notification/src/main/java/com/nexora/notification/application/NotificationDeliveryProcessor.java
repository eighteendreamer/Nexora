package com.nexora.notification.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.event.NotificationCompletedEvent;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 投递的状态迁移（{@code 01-module-design} D102 的第 ④⑤ 步里<strong>「记账」那一半</strong>）。
 *
 * <h2>⚠️⚠️ 三个方法各自是一个<u>独立事务</u>，这不是巧合</h2>
 * <pre>
 * claim()   ← 事务 1：PENDING → SENDING（**必须先提交**）
 *   ↓（外部调用，不在任何事务里 —— 见 {@link NotificationDeliverySender}）
 * record()  ← 事务 2：SENDING → DELIVERED / PENDING / FAILED + 重算通知状态
 * recycle() ← 独立事务：超时的 SENDING → PENDING
 * </pre>
 * <p>⚠️ 若「标记」与「发送」在同一个事务里，进程崩溃会让标记<strong>回滚</strong> →
 * 下次扫描<strong>再发一次</strong>。这正是 D103 用「先记账」换来的<strong>至多一次</strong>语义。
 *
 * <h2>⚠️ 并发领取靠<u>条件更新</u>，不是乐观锁</h2>
 * <p>{@code notification_delivery} <strong>没有 {@code version} 列</strong> ——
 * 把「期望的当前状态」放进 {@code WHERE}（{@code updateIfStatus}）：
 * <strong>影响 0 行 = 有人先领走了 → 安静跳过，不是报错</strong>
 * （{@code MEMORY.md} 4.15：并发点是「只能有一个人领到」，不是「谁先写谁赢」）。
 *
 * <h2>⚠️ 重算与事件</h2>
 * <p>{@code recomputeStatus} 只在<strong>「非终态 → 终态」</strong>那一次返回 {@code true} ——
 * 因此 {@code CompletedEvent} <strong>恰好发一次</strong>（{@code 06} §6.2）。
 * ⚠️ 让调用方自己判断「之前是不是终态」会是<strong>第二份</strong>「什么算终态」的实现。
 */
@Service
public class NotificationDeliveryProcessor {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryProcessor.class);

    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final NotificationWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param notificationRepository 通知仓储
     * @param deliveryRepository     投递仓储
     * @param writeSupport           写支持（事件发布的唯一落点）
     */
    public NotificationDeliveryProcessor(
            NotificationRepository notificationRepository,
            NotificationDeliveryRepository deliveryRepository,
            NotificationWriteSupport writeSupport) {
        this.notificationRepository = notificationRepository;
        this.deliveryRepository = deliveryRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 认领一条投递（{@code PENDING → SENDING}，{@code attempt_count + 1}）。
     *
     * <p>⚠️ <strong>本方法返回之后事务就提交了</strong> —— 调用方才能去调外部服务。
     *
     * @param tenantId   租户
     * @param deliveryId 投递标识
     * @return 已认领的投递行；<strong>已被别人领走 / 不可领取时为空</strong>
     */
    @Transactional
    public Optional<NotificationDelivery> claim(long tenantId, long deliveryId) {
        NotificationDelivery delivery = deliveryRepository.findById(tenantId, deliveryId).orElse(null);
        if (delivery == null || !delivery.claimable()) {
            return Optional.empty();
        }
        try {
            delivery.claim(Instant.now());
        } catch (NexoraException ex) {
            // 已达重试上限（findClaimable 已过滤，这里是防御）
            log.warn("投递 {} 无法认领：{}", deliveryId, ex.getMessage());
            return Optional.empty();
        }
        if (!deliveryRepository.updateIfStatus(delivery, DeliveryStatus.PENDING)) {
            // ⚠️ 影响 0 行 = 有人先领走了 → **安静跳过**（不是错误）
            return Optional.empty();
        }
        return Optional.of(delivery);
    }

    /**
     * 记录一次投递的结果，并重算通知状态。
     *
     * @param tenantId   租户
     * @param deliveryId 投递标识
     * @param result     投递结果
     */
    @Transactional
    public void record(long tenantId, long deliveryId, DeliveryResult result) {
        NotificationDelivery delivery = deliveryRepository.findById(tenantId, deliveryId).orElse(null);
        if (delivery == null || !delivery.sending()) {
            // ⚠️ 不是 SENDING 说明它已经被处理过（或被人回收）→ 不覆盖别人的结论
            log.warn("投递 {} 不在 SENDING 状态，跳过记账", deliveryId);
            return;
        }
        Instant now = Instant.now();
        if (result.success()) {
            delivery.succeed(result.outcome(), now);
        } else {
            // ⚠️ 去向（重试 / 终态）由 DeliveryStatus.nextAfterFailure 决定 —— 上限规则只有一份实现
            delivery.fail(result.outcome(), now);
        }
        if (!deliveryRepository.updateIfStatus(delivery, DeliveryStatus.SENDING)) {
            log.warn("投递 {} 的记账没有生效（状态已被改动）", deliveryId);
            return;
        }
        recompute(tenantId, delivery.notificationId());
    }

    /**
     * 回收一条卡住的投递（{@code SENDING → PENDING}，D103 的恢复路径）。
     *
     * <p>⚠️ <strong>调用方必须保证阈值大于最慢的 provider 超时</strong> ——
     * 否则「正在发」的行会被回收，然后<strong>再发一次</strong>
     * （{@code 09-test-plan} §九 第 6 条）。
     *
     * @param tenantId   租户
     * @param deliveryId 投递标识
     * @return 是否真的回收了
     */
    @Transactional
    public boolean recycle(long tenantId, long deliveryId) {
        NotificationDelivery delivery = deliveryRepository.findById(tenantId, deliveryId).orElse(null);
        if (delivery == null || !delivery.sending()) {
            return false;
        }
        delivery.recycle(Instant.now());
        return deliveryRepository.updateIfStatus(delivery, DeliveryStatus.SENDING);
    }

    /**
     * 由<strong>全部投递行</strong>重算通知状态；到终态时发一次 {@code CompletedEvent}。
     *
     * @param tenantId       租户
     * @param notificationId 通知标识
     */
    private void recompute(long tenantId, long notificationId) {
        Notification notification =
                notificationRepository.findById(tenantId, notificationId).orElse(null);
        if (notification == null) {
            log.warn("重算跳过：通知 {} 不存在", notificationId);
            return;
        }
        List<NotificationDelivery> deliveries =
                deliveryRepository.listByNotification(tenantId, notificationId);
        boolean terminal = notification.recomputeStatus(deliveries, notification.suppressedCount());
        if (!terminal) {
            return;
        }
        // ⚠️ 乐观锁：并发的两次重算里只有一次能写入 —— 另一次**不该**发事件
        notificationRepository
                .updateWithVersion(notification)
                .ifPresentOrElse(
                        saved -> publishCompleted(saved, deliveries),
                        () -> log.warn("通知 {} 的重算未写入（版本冲突，另一次重算已生效）", notificationId));
    }

    /**
     * 发 {@code CompletedEvent}（{@code 06} §3.2 的载荷）。
     *
     * @param notification 已写入终态的通知
     * @param deliveries   全部投递行
     */
    private void publishCompleted(Notification notification, List<NotificationDelivery> deliveries) {
        int deliveredCount =
                (int) deliveries.stream().filter(d -> d.status() == DeliveryStatus.DELIVERED).count();
        int failedCount =
                (int) deliveries.stream().filter(d -> d.status() == DeliveryStatus.FAILED).count();
        writeSupport.publish(
                List.of(
                        NotificationCompletedEvent.of(
                                notification.tenantId(),
                                notification.id(),
                                notification.status().name(),
                                deliveredCount,
                                failedCount,
                                notification.suppressedCount(),
                                Instant.now())));
    }
}
