package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 一条通知（{@code 02-domain-model.md} §二）。
 *
 * <h2>⚠️ 与 {@link NotificationDelivery} 是<u>两个</u>聚合</h2>
 * <ul>
 *   <li>生命周期不同 —— 一条通知可以<strong>同时</strong>有 Email（成功）与 Webhook（失败）；</li>
 *   <li>⚠️ <strong>事务边界不同</strong>：本聚合在一次请求里落库；
 *       {@link NotificationDelivery} 在<strong>定时任务</strong>里被反复更新（{@code 01} D102）。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ {@code status} 是派生但物化的状态 —— 只有 {@link #recomputeStatus} 能改它</h2>
 * <p>没有 {@code setStatus}：给一个「设置状态」的方法，调用方就会用它，
 * 而它的值<strong>完全由投递行决定</strong>（{@code 02} §3.1）。
 *
 * <blockquote>
 * ⚠️ <strong>「不给这个方法」比「给了但约定不用」可靠</strong>（{@code MEMORY.md} 1.12）。
 * </blockquote>
 *
 * <h2>⚠️ 正文是渲染后的<u>快照</u>（{@code 02} §2.3）</h2>
 * <p>模板会被编辑 —— 若只存模板码 + 变量，「昨天那条长什么样」就<strong>不可复现</strong>了。
 *
 * <h2>⚠️ 收件人是账号 id，不是邮箱/手机号（{@code 02} §2.2）</h2>
 * <p>邮箱会变；快照会让历史通知指向<strong>已属于别人的旧地址</strong>。
 * 本模块<strong>不做 PII 的第二份存储</strong>。
 */
public class Notification {

    /** 标题上限，与库层 {@code title varchar(256)} 一致。 */
    public static final int TITLE_MAX_LENGTH = 256;

    /** 渲染后正文上限，与库层 {@code ck_notification_body_length} 一致。 */
    public static final int BODY_MAX_LENGTH = 4000;

    /** 未替换的占位符前缀（聚合必须拦住它，{@code 02} §2.4 第 4 条）。 */
    private static final String PLACEHOLDER_PREFIX = "${";

    /** 通知标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 收件人账号 id。**不可变**。 */
    private final long recipientUserId;

    /** 模板码。**不可变**（正文已快照，改模板码会让「当时用的是哪个模板」失真）。 */
    private final TemplateCode templateCode;

    /** 渲染后的标题快照。**不可变**。 */
    private final String title;

    /** 渲染后的正文快照。**不可变**。 */
    private final String body;

    /** 汇总状态。**只能通过 {@link #recomputeStatus} 改变**。 */
    private NotificationStatus status;

    /** 被用户偏好拦掉的渠道数（{@code 02} §3.4）。 */
    private int suppressedCount;

    /** 已读时刻；未读为 {@code null}。 */
    private Instant readAt;

    /** 创建人。 */
    private final String createdBy;

    /** 创建时刻。 */
    private final Instant createdAt;

    /** 最后更新时刻。 */
    private Instant updatedAt;

    /** 最后更新人。 */
    private String updatedBy;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一条通知（{@code PENDING}）。
     *
     * @param tenantId        租户标识（&gt; 0）
     * @param recipientUserId 收件人账号 id（&gt; 0）
     * @param templateCode    模板码
     * @param title           渲染后的标题
     * @param body            渲染后的正文
     * @param operator        创建人
     * @param now             创建时刻
     * @throws NexoraException 租户/收件人非正、标题或正文为空、正文超长或残留占位符
     */
    public Notification(
            long tenantId,
            long recipientUserId,
            TemplateCode templateCode,
            String title,
            String body,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        requireRecipient(recipientUserId);

        this.tenantId = tenantId;
        this.recipientUserId = recipientUserId;
        this.templateCode = Objects.requireNonNull(templateCode, "模板码不可为空");
        this.title = requireTitle(title);
        this.body = requireBody(body);
        this.createdBy = Objects.requireNonNull(operator, "创建人不可为空");
        this.createdAt = Objects.requireNonNull(now, "创建时刻不可为空");
        this.updatedAt = now;
        this.updatedBy = operator;
        this.status = NotificationStatus.PENDING;
        this.suppressedCount = 0;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * <p>⚠️ <strong>不做业务校验</strong>（除了形状）—— 库里的行是「已经发生过的事实」，
     * 用它来校验只会让「历史数据不合新规则」变成启动失败。
     * 形状仍然校验，因为形状不合的行说明<strong>有人绕过领域层写了库</strong>。
     *
     * @param id              通知标识
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @param templateCode    模板码
     * @param title           标题快照
     * @param body            正文快照
     * @param status          汇总状态
     * @param suppressedCount 被拦掉的渠道数
     * @param readAt          已读时刻，可为 {@code null}
     * @param createdBy       创建人
     * @param createdAt       创建时刻
     * @param updatedBy       更新人
     * @param updatedAt       更新时刻
     * @param version         乐观锁版本
     * @return 聚合
     */
    public static Notification restore(
            Long id,
            long tenantId,
            long recipientUserId,
            TemplateCode templateCode,
            String title,
            String body,
            NotificationStatus status,
            int suppressedCount,
            Instant readAt,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        requireTenant(tenantId);
        requireRecipient(recipientUserId);

        Notification notification =
                new Notification(
                        tenantId, recipientUserId, templateCode, title, body, createdBy, createdAt);
        notification.id = id;
        notification.status = Objects.requireNonNull(status, "状态不可为空");
        notification.suppressedCount = requireSuppressedCount(suppressedCount);
        notification.readAt = readAt;
        notification.updatedBy = updatedBy;
        notification.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        notification.version = version;
        return notification;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 按投递行整体重算 {@code status}（<strong>唯一能改状态的入口</strong>）。
     *
     * <p>⚠️ 返回值是「<strong>是否发生了终态迁移</strong>」——
     * 编排层据此决定<strong>要不要发 {@code NotificationCompletedEvent}</strong>
     * （{@code 06-event-contract} §6.2：重算可能发生多次，<strong>只有第一次到终态才发</strong>）。
     *
     * <h2>⚠️ 为什么内部可能走两步（{@code PENDING → DELIVERING → 终态}）</h2>
     * <p>若投递行已经存在（任务已建行）而本聚合还没重算过，此时 {@code status} 仍是
     * {@code PENDING}。而 {@code PENDING → PARTIAL} / {@code PENDING → FAILED} 是
     * <strong>状态机的非法边</strong>（{@code 02} §3.3 的跳步）。
     * <p>⚠️ 但那不是「跳步」—— 投递确实发生过，只是<strong>还没被记账</strong>。
     * 因此本方法先补记 {@code DELIVERING}，再迁到终态。
     *
     * <h2>⚠️ 什么时候可以调用</h2>
     * <ul>
     *   <li>✅ <strong>发送时</strong>（投递行刚建好、都还是 {@code PENDING}）——
     *       此时目标状态仍是 {@code PENDING}，<strong>不会推动状态</strong>，
     *       但会把 {@code suppressedCount} 写进去
     *       （⚠️ <strong>部分被拦</strong>正是那个字段要回答的场景，见 §3.4）；</li>
     *   <li>✅ 投递行到达终态时（定时任务）；</li>
     *   <li>✅ 确认无投递行需要投时（全部渠道被偏好拦掉）。</li>
     * </ul>
     *
     * @param deliveries      本通知的全部投递行（<strong>可为空</strong>）
     * @param suppressedCount 被偏好拦掉的渠道数（&ge; 0）
     * @return <strong>是否从非终态变为终态</strong>
     * @throws NexoraException 流转非法（说明投递行与状态不自洽）
     */
    public boolean recomputeStatus(List<NotificationDelivery> deliveries, int suppressedCount) {
        Objects.requireNonNull(deliveries, "投递行清单不可为空");
        requireSuppressedCount(suppressedCount);

        // ⚠️ 已到终态：不重算、不发事件（06 §6.2）
        if (status.isTerminal()) {
            return false;
        }

        NotificationStatus target = resolveTarget(deliveries, suppressedCount);
        this.suppressedCount = suppressedCount;
        if (target == status) {
            this.updatedAt = Instant.now();
            return false;
        }

        // ⚠️ 投递行已存在但状态仍是 PENDING，且目标是**终态** → 先补记 DELIVERING
        //    （否则 PENDING → PARTIAL/FAILED 会撞上状态机的「跳步」非法边）。
        //    ⚠️ 目标本身就是 DELIVERING 时**不需要**这一步 —— 下面的
        //    `requireTransitionTo(target)` 会一次走完；否则会多出一次
        //    `DELIVERING → DELIVERING` 自转换（非法）。
        if (status == NotificationStatus.PENDING
                && !deliveries.isEmpty()
                && target != NotificationStatus.DELIVERING) {
            status.requireTransitionTo(NotificationStatus.DELIVERING);
            status = NotificationStatus.DELIVERING;
        }

        status.requireTransitionTo(target);
        status = target;
        this.updatedAt = Instant.now();
        return target.isTerminal();
    }

    /**
     * 标记已读（幂等）。
     *
     * <p>⚠️ 重复标记<strong>不报错</strong>（接口是幂等的）——
     * 界面上的「点一下」可能因为网络重试到达两次。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>（已读时返回 {@code false}）
     */
    public boolean markRead(String operator, Instant now) {
        Objects.requireNonNull(operator, "操作人不可为空");
        Objects.requireNonNull(now, "时刻不可为空");
        if (readAt != null) {
            return false;
        }
        this.readAt = now;
        this.updatedBy = operator;
        this.updatedAt = now;
        return true;
    }

    // ── 派生查询 ─────────────────────────────────────────────────

    /**
     * 是否已读。
     *
     * @return 已读返回 {@code true}
     */
    public boolean read() {
        return readAt != null;
    }

    /**
     * 是否所有渠道都被偏好拦掉（即「无人接收」）。
     *
     * <p>⚠️ 它<strong>不等于</strong>「用户收到了」—— 只是「本模块处理完毕」。
     *
     * @return {@code suppressedCount > 0} 且没有任何投递行时返回 {@code true}
     */
    public boolean fullySuppressed() {
        return suppressedCount > 0 && status == NotificationStatus.DELIVERED;
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 通知标识。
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
     * 收件人账号 id。
     *
     * @return 账号 id
     */
    public long recipientUserId() {
        return recipientUserId;
    }

    /**
     * 模板码。
     *
     * @return 模板码
     */
    public TemplateCode templateCode() {
        return templateCode;
    }

    /**
     * 标题快照。
     *
     * @return 标题
     */
    public String title() {
        return title;
    }

    /**
     * 正文快照。
     *
     * @return 正文
     */
    public String body() {
        return body;
    }

    /**
     * 汇总状态。
     *
     * @return 状态
     */
    public NotificationStatus status() {
        return status;
    }

    /**
     * 被偏好拦掉的渠道数。
     *
     * @return 数量
     */
    public int suppressedCount() {
        return suppressedCount;
    }

    /**
     * 已读时刻。
     *
     * @return 时刻，未读为 {@code null}
     */
    public Instant readAt() {
        return readAt;
    }

    /**
     * 创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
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
     * 更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
    }

    /**
     * 更新时刻。
     *
     * @return 时刻
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }

    // ── 私有校验 ─────────────────────────────────────────────────

    /**
     * 计算目标状态。
     *
     * @param deliveries      投递行
     * @param suppressedCount 被拦数
     * @return 目标状态
     */
    private static NotificationStatus resolveTarget(
            List<NotificationDelivery> deliveries, int suppressedCount) {
        // ⚠️⚠️ O-50：**被偏好拦掉的行不参与状态判定**。
        //    它们既不是「送达」也不是「失败」—— 它们根本不该被尝试。
        //    若不剔除：① 全渠道被拦 → `delivered == 0` → 通知变成 FAILED，
        //    用户什么也没做错却看到「投递失败」；② 部分被拦 → PARTIAL，
        //    把用户自己的偏好说成「部分失败」。
        List<NotificationDelivery> attempted =
                deliveries.stream().filter(delivery -> !delivery.suppressed()).toList();
        if (attempted.isEmpty()) {
            // ⚠️ 一行都**没被真正尝试**（全被拦，或本来就没有行）：
            //    只有「确实有渠道被拦」才谈得上「处理完毕」；否则任务还没跑，保持 PENDING
            return suppressedCount > 0
                    ? NotificationStatus.DELIVERED
                    : NotificationStatus.PENDING;
        }
        deliveries = attempted;
        // ⚠️⚠️ **一条都还没开始投** → 保持 PENDING（§3.1 的 `DELIVERING` 判据是「**有投递开始**」）。
        //    刚建好投递行、尚未开投时返回 DELIVERING 是**提前**的：
        //    界面会显示「投递中」，而实际一次尝试都没发生。
        //    ⚠️ 这一条还决定了 `suppressedCount` 能不能在发送时被写进去
        //    （见 NotificationDispatchService：它必须在「不推动状态」的前提下重算一次）。
        //
        // ⚠️⚠️ **「是否已开始」不能只看当前状态！**
        //    失败后会**回退到 PENDING**（`DeliveryStatus.nextAfterFailure`），
        //    于是「所有行都是 PENDING」在**重试期间**同样成立 ——
        //    只按状态判定会让通知从 `DELIVERING` **回退**到 `PENDING`，
        //    而那是一次非法转换（`DELIVERING → PENDING` 不在 §3.3 的合法边里）→
        //    **每一次重试都抛异常**。
        //    ⭐ 判据：**「曾经离开过 PENDING」无法从当前状态看出来，
        //    而 `attemptCount > 0` 才是它的<u>持久证据</u>**。
        boolean started =
                deliveries.stream()
                        .anyMatch(
                                delivery ->
                                        delivery.status() != DeliveryStatus.PENDING
                                                || delivery.attemptCount() > 0);
        if (!started) {
            return NotificationStatus.PENDING;
        }
        boolean allTerminal = deliveries.stream().allMatch(delivery -> delivery.status().isTerminal());
        if (!allTerminal) {
            return NotificationStatus.DELIVERING;
        }
        long delivered =
                deliveries.stream().filter(d -> d.status() == DeliveryStatus.DELIVERED).count();
        if (delivered == deliveries.size()) {
            return NotificationStatus.DELIVERED;
        }
        return delivered == 0 ? NotificationStatus.FAILED : NotificationStatus.PARTIAL;
    }

    /**
     * 校验租户。
     *
     * @param tenantId 租户标识
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "租户标识必须为正数，实际：" + tenantId);
        }
    }

    /**
     * 校验收件人。
     *
     * @param recipientUserId 收件人账号 id
     */
    private static void requireRecipient(long recipientUserId) {
        if (recipientUserId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "收件人账号必须为正数，实际：" + recipientUserId);
        }
    }

    /**
     * 校验被拦数。
     *
     * @param suppressedCount 数量
     * @return 原值
     */
    private static int requireSuppressedCount(int suppressedCount) {
        if (suppressedCount < 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "被拦掉的渠道数不可为负，实际：" + suppressedCount);
        }
        return suppressedCount;
    }

    /**
     * 校验标题。
     *
     * @param title 标题
     * @return 去首尾空白后的标题
     */
    private static String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID, "通知标题不可为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > TITLE_MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "通知标题不能超过 " + TITLE_MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }

    /**
     * 校验正文（<strong>含「不得残留占位符」</strong>）。
     *
     * <p>⚠️ 与 {@code TemplateRenderer} 的「未声明变量原样保留」<strong>不矛盾</strong>：
     * 渲染器不报错是为了让本方法给出<strong>可读的 400</strong>，
     * 而不是让用户收到「尊敬的 ${name}」（{@code 02} §2.4）。
     *
     * @param body 正文
     * @return 去首尾空白后的正文
     */
    private static String requireBody(String body) {
        if (body == null || body.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID, "通知正文不可为空");
        }
        String trimmed = body.trim();
        if (trimmed.length() > BODY_MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_BODY_TOO_LONG,
                    "通知正文不能超过 " + BODY_MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        if (trimmed.contains(PLACEHOLDER_PREFIX)) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_VARIABLE_MISSING,
                    "渲染后的正文仍含未替换的占位符（${）—— 请检查传入的变量");
        }
        return trimmed;
    }
}
