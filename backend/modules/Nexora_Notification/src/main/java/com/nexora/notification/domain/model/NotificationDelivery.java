package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 一条通知在<strong>某个渠道上</strong>的投递记录（{@code 02-domain-model.md} §3.2）。
 *
 * <p>它同时承担两个角色：<strong>投递日志</strong>（发了几次、为什么没成）与
 * <strong>重试状态</strong>（{@code 01} D102/D106）。
 *
 * <h2>⚠️⚠️ {@code SENDING} 是「已记账、正在发」（{@code 01} D103）—— 幂等的关键</h2>
 * <p>投递前先 {@link #claim}（置 {@code SENDING} + {@code attemptCount + 1}），
 * <strong>再</strong>调 provider。进程在「已发出、未标记」之间崩溃时，
 * 下次扫描会看到 {@code SENDING} —— 由 {@link #recycle}（超时回收）或人工处理，
 * <strong>而不是再发一次</strong>。
 *
 * <blockquote>
 * ⚠️ <strong>不可逆的副作用要「先记账后执行」</strong>：发信不可逆（收件人已看到）
 * → 宁可<strong>漏发</strong>（可补），不可<strong>重复发送</strong>（无法撤销）。
 * </blockquote>
 *
 * <h2>⚠️ 状态机全在领域层（{@code 03} §三）</h2>
 * <p>库层 CHECK <strong>看不到旧值</strong> —— {@code DELIVERED → SENDING} 这种回退
 * 在库层<strong>拦不住</strong>（已实测）。转换由 {@link DeliveryStatus#requireTransitionTo} 管。
 */
public class NotificationDelivery {

    /** 默认重试上限，与库层 {@code max_attempts int NOT NULL DEFAULT 3} 一致。 */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;

    /** 投递标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 所属通知标识。**不可变**。 */
    private final long notificationId;

    /** 渠道。**不可变**。 */
    private final NotificationChannel channel;

    /** Provider 编码，可为 {@code null}（{@code IN_APP} 不经过 Provider）。 */
    private final String providerCode;

    /** 状态。**只能通过下面四个领域方法改变**。 */
    private DeliveryStatus status;

    /** 已尝试次数。 */
    private int attemptCount;

    /** 重试上限。**不可变**（改了它会让「已经失败过几次」失去意义）。 */
    private final int maxAttempts;

    /** 最后一次的结果。 */
    private DeliveryOutcome outcome;

    /**
     * 被偏好拦掉的原因编码：<strong>收件人关掉了这个渠道</strong>（O-50）。
     *
     * <p>⚠️ 它<strong>不是</strong> {@code outcome_code}（<strong>供应商</strong>返回了什么）。
     * 混用会写出「响应码 = 偏好关闭」这种自相矛盾的投递日志，
     * 并让「按响应码统计失败率」把<strong>用户的选择</strong>算成故障。
     *
     * <p>⚠️ 常量放在<strong>领域层</strong>而不是派发服务：它是「投递行为什么没发」的
     * <strong>领域词表</strong>，而域层测试不该反向依赖应用层。
     */
    public static final String SUPPRESS_REASON_PREFERENCE_OFF = "PREFERENCE_OFF";

    /**
     * 被偏好拦掉的原因（O-50）；只有 {@code SUPPRESSED} 行才有值。
     *
     * <p>⚠️ <strong>不复用 {@code outcome} 的两个分量</strong>：那两个字段的语义是
     * 「<em>供应商</em>返回了什么」（{@code 02} §四 第 5 条）。把
     * {@code PREFERENCE_OFF} 塞进 {@code outcome_code} 会让投递日志里出现
     * 「供应商响应码 = 偏好关闭」这种自相矛盾的记录，也会让「按响应码统计失败率」
     * 把用户的选择算成故障。
     *
     * <p>⚠️ <strong>不是 {@code final}</strong>：{@code restore} 与工厂方法要写它，
     * 而 {@code restore} 是静态的（与 {@code outcome} 同一处理方式）。
     */
    private String suppressedReason;

    /** 送达时刻；未送达为 {@code null}。 */
    private Instant deliveredAt;

    /** 创建时刻。 */
    private final Instant createdAt;

    /** 更新时刻。 */
    private Instant updatedAt;

    /**
     * 新建一条投递（{@code PENDING}，{@code attemptCount = 0}）。
     *
     * @param tenantId       租户标识（&gt; 0）
     * @param notificationId 所属通知标识（&gt; 0）
     * @param channel        渠道
     * @param providerCode   Provider 编码，可为 {@code null}
     * @param maxAttempts    重试上限（&gt; 0）
     * @param now            创建时刻
     * @throws NexoraException 租户/通知非正、上限非正，或渠道与 Provider 不匹配
     */
    public NotificationDelivery(
            long tenantId,
            long notificationId,
            NotificationChannel channel,
            String providerCode,
            int maxAttempts,
            Instant now) {
        requireTenant(tenantId);
        requireNotification(notificationId);
        Objects.requireNonNull(channel, "渠道不可为空");
        requireProviderCodeShape(channel, providerCode);
        requireMaxAttempts(maxAttempts);

        this.tenantId = tenantId;
        this.notificationId = notificationId;
        this.channel = channel;
        this.providerCode = providerCode;
        this.maxAttempts = maxAttempts;
        this.createdAt = Objects.requireNonNull(now, "创建时刻不可为空");
        this.updatedAt = now;
        this.status = DeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.outcome = DeliveryOutcome.none();
        this.suppressedReason = null;
    }

    /**
     * 新建一条<strong>被偏好拦掉</strong>的投递行（{@code SUPPRESSED}，O-50）。
     *
     * <p>⚠️ <strong>为什么要有这一行</strong>：投递日志的用途就是回答「为什么没发」。
     * 不建行的话，「用户说没收到」在数据里<strong>查不到任何原因</strong> ——
     * 短列表与「系统里本来就没有」在界面上完全一样（本仓反复出现的那类形态）。
     *
     * <p>⚠️ 它<strong>不是</strong>「投递失败」：{@code attemptCount = 0}、
     * 无 {@code outcome}、无 {@code deliveredAt}。把它记成 {@code FAILED}
     * 会把用户自己的选择算进失败率与告警。
     *
     * @param tenantId       租户标识（&gt; 0）
     * @param notificationId 所属通知标识（&gt; 0）
     * @param channel        渠道
     * @param reason         拦掉的原因编码（非空，如 {@code PREFERENCE_OFF}）
     * @param now            创建时刻
     * @return 投递行（{@code SUPPRESSED}）
     * @throws NexoraException 租户/通知非正，或原因为空
     */
    public static NotificationDelivery suppressed(
            long tenantId,
            long notificationId,
            NotificationChannel channel,
            String reason,
            Instant now) {
        NotificationDelivery delivery = new NotificationDelivery(
                tenantId, notificationId, channel, null, DEFAULT_MAX_ATTEMPTS, now);
        delivery.status = DeliveryStatus.SUPPRESSED;
        delivery.suppressedReason = requireSuppressedReason(reason);
        return delivery;
    }

    /**
     * 从持久化状态还原。
     *
     * <p>⚠️ <strong>不做业务校验</strong>（除了形状）—— 见 {@code Notification.restore} 的同一条理由。
     *
     * @param id            投递标识
     * @param tenantId      租户标识
     * @param notificationId 所属通知标识
     * @param channel       渠道
     * @param providerCode  Provider 编码，可为 {@code null}
     * @param status        状态
     * @param attemptCount  已尝试次数
     * @param maxAttempts   重试上限
     * @param outcome          最后一次的结果，可为 {@code null}
     * @param suppressedReason 被偏好拦掉的原因，可为 {@code null}（仅 {@code SUPPRESSED} 行有值）
     * @param deliveredAt      送达时刻，可为 {@code null}
     * @param createdAt        创建时刻
     * @param updatedAt        更新时刻
     * @return 聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static NotificationDelivery restore(
            Long id,
            long tenantId,
            long notificationId,
            NotificationChannel channel,
            String providerCode,
            DeliveryStatus status,
            int attemptCount,
            int maxAttempts,
            DeliveryOutcome outcome,
            String suppressedReason,
            Instant deliveredAt,
            Instant createdAt,
            Instant updatedAt) {
        requireTenant(tenantId);
        requireNotification(notificationId);
        Objects.requireNonNull(channel, "渠道不可为空");
        requireProviderCodeShape(channel, providerCode);
        requireMaxAttempts(maxAttempts);

        NotificationDelivery delivery =
                new NotificationDelivery(
                        tenantId, notificationId, channel, providerCode, maxAttempts, createdAt);
        delivery.id = id;
        delivery.status = Objects.requireNonNull(status, "状态不可为空");
        delivery.attemptCount = requireAttemptCount(attemptCount, maxAttempts);
        delivery.outcome = outcome == null ? DeliveryOutcome.none() : outcome;
        // ⚠️ 库层用布尔等值约束钉住「status = SUPPRESSED ⟺ suppressed_reason IS NOT NULL」，
        //    这里只做形状校验（不做业务校验，与 restore 的其余部分一致）。
        delivery.suppressedReason =
                delivery.status == DeliveryStatus.SUPPRESSED
                        ? requireSuppressedReason(suppressedReason)
                        : null;
        delivery.deliveredAt = deliveredAt;
        delivery.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        return delivery;
    }

    // ── 领域方法（**只有这四个能改状态**）────────────────────────

    /**
     * 领取投递：{@code PENDING → SENDING}，且 {@code attemptCount + 1}。
     *
     * <p>⚠️ <strong>本方法必须在调用 provider <u>之前</u>执行</strong>（{@code 01} D103）。
     *
     * <p>⚠️ 库层 {@code ck_..._sending_shape}（{@code SENDING ⟹ attempt_count ≥ 1}）
     * 与本方法<strong>同向</strong>：递增发生在置 {@code SENDING} 的同一处。
     *
     * @param now 时刻
     * @throws NexoraException 当前状态不是 {@code PENDING}（含「已达上限」）
     */
    public void claim(Instant now) {
        Objects.requireNonNull(now, "时刻不可为空");
        status.requireTransitionTo(DeliveryStatus.SENDING);
        // ⚠️ 已达上限时不允许再领取 —— 否则「重试上限」形同虚设
        if (attemptCount >= maxAttempts) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "已达重试上限（" + maxAttempts + "），不再自动重试；人工重发请新建一条投递");
        }
        this.attemptCount = attemptCount + 1;
        this.status = DeliveryStatus.SENDING;
        this.updatedAt = now;
    }

    /**
     * 投递成功：{@code SENDING → DELIVERED}。
     *
     * @param outcome 结果（可为 {@code null}，视为「无结果」）
     * @param now     时刻
     * @throws NexoraException 当前状态不是 {@code SENDING}
     */
    public void succeed(DeliveryOutcome outcome, Instant now) {
        Objects.requireNonNull(now, "时刻不可为空");
        status.requireTransitionTo(DeliveryStatus.DELIVERED);
        this.status = DeliveryStatus.DELIVERED;
        this.outcome = outcome == null ? DeliveryOutcome.none() : outcome;
        this.deliveredAt = now;
        this.updatedAt = now;
    }

    /**
     * 投递失败：{@code SENDING → PENDING}（重试）或 {@code → FAILED}（用尽次数）。
     *
     * <p>⚠️ 去向由 {@link DeliveryStatus#nextAfterFailure} 决定 ——
     * <strong>重试上限规则只有一份实现</strong>。
     *
     * @param outcome 结果（可为 {@code null}）
     * @param now     时刻
     * @return <strong>是否用尽了尝试次数</strong>（即是否成为终态 {@code FAILED}）
     * @throws NexoraException 当前状态不是 {@code SENDING}
     */
    public boolean fail(DeliveryOutcome outcome, Instant now) {
        Objects.requireNonNull(now, "时刻不可为空");
        DeliveryStatus target = status.nextAfterFailure(attemptCount, maxAttempts);
        status.requireTransitionTo(target);
        this.status = target;
        this.outcome = outcome == null ? DeliveryOutcome.none() : outcome;
        this.updatedAt = now;
        // ⚠️ FAILED 时 deliveredAt 必须保持 null（库层 ck_..._not_delivered_shape）
        return target == DeliveryStatus.FAILED;
    }

    /**
     * 超时回收：{@code SENDING → PENDING}。
     *
     * <p>⚠️ 它是 {@code 01} D103「先标 {@code SENDING} 再发」的<strong>恢复路径</strong> ——
     * 进程在「已记账、未发出」之间崩溃后，本行会一直停在 {@code SENDING}；
     * 由定时任务把<strong>超过阈值</strong>的 {@code SENDING} 放回 {@code PENDING}。
     *
     * <p>⚠️⚠️ <strong>阈值必须大于最慢的 provider 超时</strong> ——
     * 否则「正在发」的行会被回收，然后<strong>再发一次</strong>
     * （这正是 D103 要避免的重复发送，见 {@code 09-test-plan} §九 第 6 条）。
     *
     * @param now 时刻
     * @throws NexoraException 当前状态不是 {@code SENDING}
     */
    public void recycle(Instant now) {
        Objects.requireNonNull(now, "时刻不可为空");
        status.requireTransitionTo(DeliveryStatus.PENDING);
        this.status = DeliveryStatus.PENDING;
        this.updatedAt = now;
    }

    // ── 派生查询 ─────────────────────────────────────────────────

    /**
     * 是否可以再次领取。
     *
     * @return {@code PENDING} 且未达上限时返回 {@code true}
     */
    public boolean claimable() {
        return status == DeliveryStatus.PENDING && attemptCount < maxAttempts;
    }

    /**
     * 是否卡在 {@code SENDING}（供定时任务判断要不要回收）。
     *
     * @return 状态为 {@code SENDING} 时返回 {@code true}
     */
    public boolean sending() {
        return status == DeliveryStatus.SENDING;
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 投递标识。
     *
     * @return 标识，新建时为 {@code null}
     */
    public Long id() {
        return id;
    }

    /**
     * 租户标识。
     *
     * @return 租户
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 所属通知标识。
     *
     * @return 通知标识
     */
    public long notificationId() {
        return notificationId;
    }

    /**
     * 渠道。
     *
     * @return 渠道
     */
    public NotificationChannel channel() {
        return channel;
    }

    /**
     * Provider 编码。
     *
     * @return 编码，可为 {@code null}
     */
    public String providerCode() {
        return providerCode;
    }

    /**
     * 状态。
     *
     * @return 状态
     */
    public DeliveryStatus status() {
        return status;
    }

    /**
     * 已尝试次数。
     *
     * @return 次数
     */
    public int attemptCount() {
        return attemptCount;
    }

    /**
     * 重试上限。
     *
     * @return 上限
     */
    public int maxAttempts() {
        return maxAttempts;
    }

    /**
     * 最后一次的结果。
     *
     * @return 结果
     */
    public DeliveryOutcome outcome() {
        return outcome;
    }

    /**
     * 被偏好拦掉的原因（O-50）。
     *
     * @return 原因编码；非 {@code SUPPRESSED} 行为 {@code null}
     */
    public String suppressedReason() {
        return suppressedReason;
    }

    /**
     * 是否「被偏好拦掉、从未尝试投递」。
     *
     * @return {@code SUPPRESSED} 返回 {@code true}
     */
    public boolean suppressed() {
        return status == DeliveryStatus.SUPPRESSED;
    }

    /**
     * 送达时刻。
     *
     * @return 时刻，未送达为 {@code null}
     */
    public Instant deliveredAt() {
        return deliveredAt;
    }

    /**
     * 创建时刻。
     *
     * @return 时刻
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 更新时刻。
     *
     * @return 时刻
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    // ── 私有校验 ─────────────────────────────────────────────────

    /**
     * 校验租户。
     *
     * @param tenantId 租户标识
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "租户标识必须为正数，实际：" + tenantId);
        }
    }

    /**
     * 校验所属通知。
     *
     * @param notificationId 通知标识
     */
    private static void requireNotification(long notificationId) {
        if (notificationId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "所属通知必须为正数，实际：" + notificationId);
        }
    }

    /**
     * 校验重试上限。
     *
     * @param maxAttempts 上限
     */
    private static void requireMaxAttempts(int maxAttempts) {
        if (maxAttempts <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "重试上限必须为正数，实际：" + maxAttempts);
        }
    }

    /**
     * 校验「被拦原因」非空。
     *
     * <p>⚠️ 与库层 {@code ck_notification_delivery_suppressed_reason} 同向：
     * {@code status = 'SUPPRESSED'} <strong>⟺</strong> {@code suppressed_reason IS NOT NULL}。
     * 没有原因的 {@code SUPPRESSED} 行等于「查不到为什么没发」——
     * 那正是建这一行要解决的问题。
     *
     * @param reason 原因编码
     * @return 原值（去首尾空白后）
     */
    private static String requireSuppressedReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "SUPPRESSED 投递必须有原因（否则「为什么没发」查不到）");
        }
        return reason.trim();
    }

    /**
     * 校验已尝试次数在合法范围。
     *
     * @param attemptCount 次数
     * @param maxAttempts  上限
     * @return 原值
     */
    private static int requireAttemptCount(int attemptCount, int maxAttempts) {
        if (attemptCount < 0 || attemptCount > maxAttempts) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "已尝试次数必须在 0.." + maxAttempts + " 之内，实际：" + attemptCount);
        }
        return attemptCount;
    }

    /**
     * 校验渠道与 Provider 编码是否匹配。
     *
     * <p>⚠️ 与库层 {@code ck_notification_delivery_channel} 是同一条纪律的另一半：
     * 库层管「渠道取值在四个之内」，本方法管「{@code IN_APP} 不该有 Provider」。
     *
     * @param channel      渠道
     * @param providerCode Provider 编码
     */
    private static void requireProviderCodeShape(
            NotificationChannel channel, String providerCode) {
        if (!channel.requiresProvider() && providerCode != null) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    channel + " 不经过 Provider，不应有 providerCode");
        }
        if (providerCode != null && providerCode.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "providerCode 不可为空白（没有时传 null）");
        }
    }
}
