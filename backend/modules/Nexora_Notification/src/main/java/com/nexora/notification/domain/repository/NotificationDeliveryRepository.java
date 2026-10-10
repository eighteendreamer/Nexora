package com.nexora.notification.domain.repository;

import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.NotificationDelivery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 投递仓储（{@code 03-database-design.md} §五）。
 *
 * <h2>⚠️ 并发控制靠「条件更新」，不靠乐观锁</h2>
 * <p>{@code notification_delivery} <strong>没有 {@code version} 列</strong>（{@code V2000}）——
 * 它的并发点是「<strong>两个投递任务同时领取同一条</strong>」，而那个问题
 * <strong>不是</strong>「谁先写谁赢」，而是「<strong>只能有一个人领到</strong>」。
 *
 * <p>因此 {@link #updateIfStatus} 把「期望的当前状态」放进 {@code WHERE}：
 * <pre>
 * UPDATE ... SET status = ?, attempt_count = ? ... WHERE id = ? AND status = ?
 * </pre>
 * ⚠️ 影响行数为 0 = <strong>有人先领走了</strong> → 调用方<strong>跳过</strong>（不是报错）。
 * 这与 {@code 09-test-plan} 用例 34（「并发领取只有一条成功，影响行数合计 = 1」）同源。
 *
 * <h2>⚠️ 两个扫描方法刻意不带 {@code tenantId}</h2>
 * <p>定时任务是<strong>平台维护</strong>，要跨全部租户扫（{@code 01} D108）。
 * ⚠️ 因此它们<strong>只返回候选</strong>，调用方拿到的聚合里<strong>带着 {@code tenantId}</strong>，
 * 后续更新仍然按租户收敛。
 */
public interface NotificationDeliveryRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       投递标识
     * @return 投递，不存在时为空
     */
    Optional<NotificationDelivery> findById(long tenantId, long id);

    /**
     * 查一条通知的<strong>全部</strong>投递行。
     *
     * <p>⚠️ {@code Notification.recomputeStatus} 需要它 ——
     * 而那条不变式（{@code status} 等于投递行的重算结果）要求这里<strong>不遗漏</strong>。
     *
     * @param tenantId       租户标识
     * @param notificationId 通知标识
     * @return 投递行（按 id 升序）
     */
    List<NotificationDelivery> listByNotification(long tenantId, long notificationId);

    /**
     * 扫描待投递（定时任务用，<strong>跨租户</strong>）。
     *
     * <p>⚠️ 走 {@code idx_notification_delivery_pending} <strong>部分索引</strong>
     * （{@code WHERE status IN ('PENDING','SENDING')}）—— 已送达的行会持续增长。
     *
     * @param limit 单批上限
     * @return 候选（按 id 升序）
     */
    List<NotificationDelivery> findClaimable(int limit);

    /**
     * 扫描卡住的 {@code SENDING}（定时任务用，<strong>跨租户</strong>）。
     *
     * <p>⚠️⚠️ <strong>{@code before} 必须早于「最慢的 provider 超时」</strong> ——
     * 否则「正在发」的行会被回收，然后<strong>再发一次</strong>
     * （这正是 {@code 01} D103 要避免的重复发送，{@code 09-test-plan} §九 第 6 条）。
     *
     * @param before 截止时刻（{@code updated_at < before}）
     * @param limit  单批上限
     * @return 候选（按 id 升序）
     */
    List<NotificationDelivery> findStuckSending(Instant before, int limit);

    /**
     * 插入并<strong>回填数据库生成的主键</strong>（{@code MEMORY.md} 2.11）。
     *
     * @param delivery 新投递（{@code id} 为 {@code null}）
     * @return 带主键的投递
     */
    NotificationDelivery insert(NotificationDelivery delivery);

    /**
     * <strong>条件更新</strong>：只在数据库里的状态仍等于 {@code expectedStatus} 时才生效。
     *
     * <p>⚠️ 返回 {@code false} 表示<strong>有人先改了</strong>（并发领取 / 重复扫描）——
     * 那是<strong>正常结果</strong>，调用方应当<strong>跳过</strong>而不是报错。
     *
     * <p>⚠️ 用「状态」而不是「版本号」做条件：本表没有 {@code version} 列，
     * 而状态机已经保证了「合法的下一步只有一种」，因此状态本身就是足够的并发条件。
     *
     * @param delivery       带新状态与新 {@code attemptCount} 的投递
     * @param expectedStatus 期望的<strong>当前</strong>状态（即流转前的那一个）
     * @return 是否更新成功（影响行数为 1）
     */
    boolean updateIfStatus(NotificationDelivery delivery, DeliveryStatus expectedStatus);

    /**
     * 清理超过保留期的投递日志（定时任务用，<strong>跨租户</strong>）。
     *
     * <p>⚠️ 判据是 <strong>{@code updated_at < before}</strong>，不是 {@code created_at} ——
     * 重试会刷新 {@code updated_at}，而<strong>一条一直在重试的行不该因为「创建得早」被删掉</strong>
     * （{@code 03-database-design} §4.3）。
     *
     * @param before 截止时刻
     * @param limit  单批上限
     * @return 删除的行数
     */
    int deleteOlderThan(Instant before, int limit);
}
