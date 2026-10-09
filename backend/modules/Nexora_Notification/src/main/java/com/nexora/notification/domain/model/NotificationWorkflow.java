package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 通知工作流（{@code 02-domain-model.md} §一 第 4 条：什么事件 → 用哪个模板 → 发哪些渠道）。
 *
 * <h2>⚠️ 它的身份是<u>事件码</u>，不是 id</h2>
 * <p>{@code uk_notification_workflow_event} 在 {@code (tenant_id, event_code)} 上 ——
 * 一个事件<strong>只应有一个</strong>工作流。因此 {@code 04} §2.4 的端点是
 * {@code PUT /notification-workflows/{eventCode}}（<strong>upsert</strong>），
 * 而不是 {@code POST} + id —— 用 id 会让「同一个事件建两条」在 API 上<strong>看起来合法</strong>。
 *
 * <h2>⚠️⚠️ 渠道列表不得有重复</h2>
 * <p>重复的渠道会让<strong>同一条通知被发两次</strong>（两条投递行，各自独立重试）。
 * ⚠️ 库层的 {@code ck_..._channels_valid}（{@code channels <@ ARRAY[...]}）
 * <strong>管不了重复</strong> —— 数组包含只保证「取值都在集合里」。
 * 因此这条不变式<strong>只在领域层</strong>，且必须有单测（{@code 09} §3.3）。
 *
 * <h2>⚠️ 渠道列表用数组而不是子表（{@code V2000} 的注释）</h2>
 * <p>它是<strong>一个整体</strong>（要么全用要么全改），没有「单独改一个渠道」的语义 ——
 * 而且「整体替换」让「取消勾选」有明确语义。
 */
public class NotificationWorkflow {

    /** 工作流标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 事件码（<strong>本聚合的身份</strong>）。**不可变** —— 改身份 = 新建一个工作流。 */
    private final EventCode eventCode;

    /** 指向的模板码。 */
    private TemplateCode templateCode;

    /** 渠道列表（**非空、无重复**）。 */
    private List<NotificationChannel> channels;

    /** 是否启用。 */
    private boolean enabled;

    /** 创建人 / 创建时刻 / 更新人 / 更新时刻。 */
    private final String createdBy;
    private final Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一个工作流（默认启用）。
     *
     * @param tenantId     租户标识（&gt; 0）
     * @param eventCode    事件码
     * @param templateCode 模板码
     * @param channels     渠道列表（非空、无重复）
     * @param operator     操作人
     * @param now          时刻
     * @throws NexoraException 租户非正、渠道为空或有重复
     */
    public NotificationWorkflow(
            long tenantId,
            EventCode eventCode,
            TemplateCode templateCode,
            List<NotificationChannel> channels,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.eventCode = Objects.requireNonNull(eventCode, "事件码不可为空");
        this.templateCode = Objects.requireNonNull(templateCode, "模板码不可为空");
        this.channels = requireChannels(channels);
        this.createdBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedBy = operator;
        this.updatedAt = now;
        this.enabled = true;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * @param id           工作流标识
     * @param tenantId     租户标识
     * @param eventCode    事件码
     * @param templateCode 模板码
     * @param channels     渠道列表
     * @param enabled      是否启用
     * @param createdBy    创建人
     * @param createdAt    创建时刻
     * @param updatedBy    更新人
     * @param updatedAt    更新时刻
     * @param version      乐观锁版本
     * @return 聚合
     */
    public static NotificationWorkflow restore(
            Long id,
            long tenantId,
            EventCode eventCode,
            TemplateCode templateCode,
            List<NotificationChannel> channels,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        requireTenant(tenantId);
        NotificationWorkflow workflow =
                new NotificationWorkflow(
                        tenantId, eventCode, templateCode, channels, createdBy, createdAt);
        workflow.id = id;
        workflow.enabled = enabled;
        workflow.updatedBy = updatedBy;
        workflow.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        workflow.version = version;
        return workflow;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新模板与渠道（<strong>整体替换</strong>）。
     *
     * <p>⚠️ <strong>不提供「单独改一个渠道」</strong>：那会让「取消勾选」与
     * 「没这条」无法区分（与 {@code 04} §2.6 的偏好整体替换同一条理由）。
     *
     * @param templateCode 新模板码
     * @param channels     新渠道列表（非空、无重复）
     * @param operator     操作人
     * @param now          时刻
     * @throws NexoraException 渠道为空或有重复
     */
    public void update(
            TemplateCode templateCode, List<NotificationChannel> channels, String operator, Instant now) {
        this.templateCode = Objects.requireNonNull(templateCode, "模板码不可为空");
        this.channels = requireChannels(channels);
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
    }

    /**
     * 停用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean disable(String operator, Instant now) {
        if (!enabled) {
            return false;
        }
        this.enabled = false;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 启用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean enable(String operator, Instant now) {
        if (enabled) {
            return false;
        }
        this.enabled = true;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 要求本工作流可用于发送。
     *
     * @throws NexoraException 已停用
     */
    public void requireEnabled() {
        if (!enabled) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_DISABLED,
                    "工作流已停用，不能用于发送：" + eventCode.value());
        }
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 工作流标识。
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
     * 事件码。
     *
     * @return 事件码
     */
    public EventCode eventCode() {
        return eventCode;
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
     * 渠道列表（<strong>不可变副本</strong>）。
     *
     * @return 渠道列表
     */
    public List<NotificationChannel> channels() {
        return channels;
    }

    /**
     * 是否启用。
     *
     * @return 启用返回 {@code true}
     */
    public boolean enabled() {
        return enabled;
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
     * 校验渠道列表：非空、无 {@code null}、<strong>无重复</strong>。
     *
     * <p>⚠️ 库层的 {@code channels <@ ARRAY[...]} <strong>管不了重复</strong> ——
     * 这条不变式只有领域层守着，因此必须有单测。
     *
     * @param channels 渠道列表
     * @return 不可变副本
     * @throws NexoraException 为空、含 {@code null} 或含重复
     */
    private static List<NotificationChannel> requireChannels(List<NotificationChannel> channels) {
        Objects.requireNonNull(channels, "渠道列表不可为 null（至少一个渠道）");
        if (channels.isEmpty()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "工作流至少要有一个渠道");
        }
        if (channels.stream().anyMatch(Objects::isNull)) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "渠道列表不可含空值");
        }
        if (channels.stream().distinct().count() != channels.size()) {
            // ⚠️ 重复的渠道会让**同一条通知被发两次**（两条投递行，各自独立重试）
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED,
                    "渠道列表不可有重复（会导致重复发送）：" + channels);
        }
        return List.copyOf(channels);
    }
}
