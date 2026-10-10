package com.nexora.notification.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.application.NotificationDeliveryProcessor;
import com.nexora.notification.application.NotificationDeliverySender;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 投递派发任务（{@code 01-module-design} D102 的第 ④⑤ 步 + D103 + D108）。
 *
 * <h2>⚠️⚠️ 它是「通知真的发出去」的<u>唯一</u>落点</h2>
 * <p>{@code NotificationDispatchService} 只把投递行落成 {@code PENDING} ——
 * <strong>发出去</strong>这件事<strong>必须</strong>由本任务完成。
 *
 * <h2>⚠️⚠️ 一个 {@code @Scheduled} 方法扫三件事（D108：一个任务，不是三个）</h2>
 * <ol>
 *   <li><strong>回收</strong>卡住的 {@code SENDING}（D103 的恢复路径）；</li>
 *   <li><strong>投递</strong> {@code PENDING}（新投递 + 待重试）；</li>
 *   <li><strong>清理</strong>超过保留期的投递日志。</li>
 * </ol>
 * <p>⚠️ 三件事的<strong>执行者、锁、失败处理完全一样</strong> ——
 * 拆成三个任务会让「谁跑清理」这个问题在 M19 上出现过一次
 * （{@code 09-test-plan} §八 至今挂着那个缺口）。<strong>本模块不复制那个缺口。</strong>
 *
 * <h2>⚠️⚠️ 顺序：先回收、再投递</h2>
 * <p>反过来的话，上一轮崩溃留下的 {@code SENDING} 要<strong>等下一轮</strong>才被回收，
 * 而那正是「卡住的行永远晚一个周期」的来源。
 *
 * <h2>⚠️ 每一步的顺序都不可交换</h2>
 * <pre>
 * claim（独立事务，**先提交**）→ send（无事务，外部调用）→ record（独立事务）
 * </pre>
 * <p>⚠️ 这个顺序是 D103「先记账后执行」的<strong>唯一</strong>实现：
 * 发信不可逆，因此宁可<strong>漏发</strong>（可重试）不可<strong>重复发送</strong>（无法撤销）。
 *
 * <h2>⚠️ 单实例假设（{@code 01} D108）</h2>
 * <p>多实例部署时<strong>需要分布式锁</strong> —— 第一阶段单实例。
 * ⚠️ 但「重复投递」在单实例下也<strong>不会</strong>发生：条件更新保证同一条投递
 * 只能被认领一次（{@code MEMORY.md} 4.15）。
 */
@Component("notificationDispatchJob")
public class NotificationDispatchJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatchJob.class);

    /**
     * {@code SENDING} 的回收阈值。
     *
     * <p>⚠️⚠️ <strong>必须大于最慢的 provider 超时</strong>
     * （SMTP 与 Webhook 各 5 秒，见 {@code SmtpChannelTransport}/{@code WebhookChannelTransport}）——
     * 否则「正在发」的行会被回收，然后<strong>再发一次</strong>。
     * 取 2 分钟是为了留出重试与网络抖动的余量（{@code 09-test-plan} §九 第 6 条）。
     */
    static final Duration SENDING_TIMEOUT = Duration.ofMinutes(2);

    /**
     * 投递日志的保留期（{@code 03-database-design} §六 的清理依据）。
     *
     * <p>⚠️ 投递日志是<strong>排障与投诉排查</strong>用的，不是业务数据 ——
     * 30 天足够覆盖「用户说没收到」的追溯窗口，又不至于无限增长。
     * ⚠️ {@code 09-test-plan} 用例 170 断言本常量与文档一致。
     */
    static final Duration DELIVERY_RETENTION = Duration.ofDays(30);

    /** 每轮处理的条数上限（⚠️ 防止一次扫描把内存打满）。 */
    static final int BATCH_SIZE = 50;

    private final NotificationDeliveryRepository deliveryRepository;
    private final NotificationDeliveryProcessor processor;
    private final NotificationDeliverySender sender;

    /**
     * 构造。
     *
     * @param deliveryRepository 投递仓储（扫描）
     * @param processor          状态迁移（事务边界在这里）
     * @param sender             一次出站调用（无事务）
     */
    public NotificationDispatchJob(
            NotificationDeliveryRepository deliveryRepository,
            NotificationDeliveryProcessor processor,
            NotificationDeliverySender sender) {
        this.deliveryRepository = deliveryRepository;
        this.processor = processor;
        this.sender = sender;
    }

    /**
     * 一轮派发。
     *
     * <p>⚠️ 间隔与初始延迟都走配置（{@code AGENTS.md}：可管理参数不硬编码）。
     * ⚠️ 集成测试把初始延迟调得很长，避免任务在用例中途改动数据。
     */
    @Scheduled(
            fixedDelayString = "${nexora.notification.dispatch.interval-ms:60000}",
            initialDelayString = "${nexora.notification.dispatch.initial-delay-ms:30000}")
    public void run() {
        int recycled = recycleStuck();
        int delivered = deliverPending();
        int cleaned = cleanupOld();
        if (recycled + delivered + cleaned > 0) {
            // ⚠️ 只记条数 —— 收件人、正文、Provider 地址一律不进日志（02 §2.2）
            log.info("通知派发：回收 {} 条、投递 {} 条、清理 {} 条", recycled, delivered, cleaned);
        }
    }

    /**
     * 回收超时的 {@code SENDING}。
     *
     * @return 回收条数
     */
    private int recycleStuck() {
        Instant before = Instant.now().minus(SENDING_TIMEOUT);
        List<NotificationDelivery> stuck = deliveryRepository.findStuckSending(before, BATCH_SIZE);
        int recycled = 0;
        for (NotificationDelivery delivery : stuck) {
            if (guarded(
                    () -> processor.recycle(delivery.tenantId(), delivery.id()),
                    "回收投递 " + delivery.id())) {
                recycled++;
            }
        }
        return recycled;
    }

    /**
     * 投递全部可认领的 {@code PENDING}。
     *
     * @return 实际处理（认领成功）的条数
     */
    private int deliverPending() {
        List<NotificationDelivery> candidates = deliveryRepository.findClaimable(BATCH_SIZE);
        int delivered = 0;
        for (NotificationDelivery candidate : candidates) {
            if (deliverOne(candidate.tenantId(), candidate.id())) {
                delivered++;
            }
        }
        return delivered;
    }

    /**
     * 处理一条投递：认领 → 出站调用 → 记账。
     *
     * @param tenantId   租户
     * @param deliveryId 投递标识
     * @return 是否真的处理了（被别处领走时为 {@code false}）
     */
    private boolean deliverOne(long tenantId, long deliveryId) {
        // ── ① 认领（独立事务，**返回时已提交**）────────────────────────
        Optional<NotificationDelivery> claimed =
                guarded(() -> processor.claim(tenantId, deliveryId), "认领投递 " + deliveryId);
        if (claimed == null || claimed.isEmpty()) {
            return false;
        }
        NotificationDelivery delivery = claimed.get();

        // ── ② 出站调用（**不在任何事务里**）────────────────────────────
        DeliveryResult result = sender.send(delivery);

        // ── ③ 记账（独立事务）──────────────────────────────────────────
        guarded(
                () -> {
                    processor.record(tenantId, deliveryId, result);
                    return Boolean.TRUE;
                },
                "记录投递 " + deliveryId);
        return true;
    }

    /**
     * 清理超过保留期的投递日志。
     *
     * @return 清理条数
     */
    private int cleanupOld() {
        Instant before = Instant.now().minus(DELIVERY_RETENTION);
        Integer deleted =
                guarded(() -> deliveryRepository.deleteOlderThan(before, BATCH_SIZE), "清理投递日志");
        return deleted == null ? 0 : deleted;
    }

    /**
     * 单条失败不拖垮整轮。
     *
     * <p>⚠️ 只捕两类：<strong>领域异常</strong>（可预期）与 <strong>数据访问异常</strong>
     * （连接抖动）。其余异常让它穿出去 —— Spring 会记录它并<strong>继续调度</strong>，
     * 而吞掉一个未预期的异常会让真正的问题<strong>再也不出现</strong>
     * （{@code AGENTS.md}：禁止吞错；checkstyle 也禁止 {@code catch (Exception)}）。
     *
     * @param action 动作
     * @param what   描述（进日志）
     * @param <T>    返回值类型
     * @return 动作的返回值；失败时为 {@code null}
     */
    private static <T> T guarded(Action<T> action, String what) {
        try {
            return action.run();
        } catch (NexoraException | DataAccessException ex) {
            log.warn("{} 失败：{}", what, ex.getMessage());
            return null;
        }
    }

    /**
     * 可抛异常的取值动作。
     *
     * @param <T> 返回值类型
     */
    @FunctionalInterface
    private interface Action<T> {

        /**
         * 执行。
         *
         * @return 值
         */
        T run();
    }
}
