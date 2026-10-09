package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 用户的通知偏好（{@code 02-domain-model.md} §一 第 6 条：回答「这个人愿不愿意收」）。
 *
 * <h2>⚠️ 按<u>用户</u>而不是按租户（{@code 00-scope} D5）</h2>
 * <p>「要不要给我发邮件」是个人的事 —— 租户级会让「A 关掉了」变成
 * 「<strong>全租户都收不到</strong>」。
 *
 * <h2>⚠️ 一行 = 一个（渠道 × 分类）组合，粒度是「<u>精确匹配</u>」</h2>
 * <p>不匹配的行<strong>不代表关闭</strong> —— 见 {@link ChannelPreferencePolicy}：
 * <strong>没有行 = 默认开启</strong>。⚠️ 反过来（没行 = 关闭）会让
 * 「新加一个渠道」使所有老用户默认收不到通知。
 *
 * <h2>⚠️ 分类来自模板码的第一段</h2>
 * <p>{@link TemplateCode#category()} —— 因此「关掉 task 类的邮件」是一条
 * {@code (EMAIL, task)} 的偏好，而不是「关掉所有 task.xxx 的邮件」的枚举。
 */
public class NotificationPreference {

    /** 偏好标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 用户账号 id。**不可变**。 */
    private final long userId;

    /** 渠道。**不可变**。 */
    private final NotificationChannel channel;

    /** 分类。**不可变**。 */
    private final PreferenceCategory category;

    /** 是否接收。 */
    private boolean enabled;

    /** 创建人 / 创建时刻 / 更新人 / 更新时刻。 */
    private final String createdBy;
    private final Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一条偏好。
     *
     * @param tenantId 租户标识（&gt; 0）
     * @param userId   用户账号 id（&gt; 0）
     * @param channel  渠道
     * @param category 分类
     * @param enabled  是否接收
     * @param operator 操作人
     * @param now      时刻
     * @throws NexoraException 租户或用户非正
     */
    public NotificationPreference(
            long tenantId,
            long userId,
            NotificationChannel channel,
            PreferenceCategory category,
            boolean enabled,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        requireUser(userId);
        this.tenantId = tenantId;
        this.userId = userId;
        this.channel = Objects.requireNonNull(channel, "渠道不可为空");
        this.category = Objects.requireNonNull(category, "分类不可为空");
        this.enabled = enabled;
        this.createdBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedBy = operator;
        this.updatedAt = now;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * @param id        标识
     * @param tenantId  租户标识
     * @param userId    用户账号 id
     * @param channel   渠道
     * @param category  分类
     * @param enabled   是否接收
     * @param createdBy 创建人
     * @param createdAt 创建时刻
     * @param updatedBy 更新人
     * @param updatedAt 更新时刻
     * @param version   乐观锁版本
     * @return 聚合
     */
    public static NotificationPreference restore(
            Long id,
            long tenantId,
            long userId,
            NotificationChannel channel,
            PreferenceCategory category,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        requireTenant(tenantId);
        requireUser(userId);
        NotificationPreference preference =
                new NotificationPreference(
                        tenantId, userId, channel, category, enabled, createdBy, createdAt);
        preference.id = id;
        preference.updatedBy = updatedBy;
        preference.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        preference.version = version;
        return preference;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 变更「是否接收」（幂等）。
     *
     * <p>⚠️ 与 {@code NotificationWorkflow.update} 的「整体替换」不同：
     * 偏好的<strong>一行</strong>就是一个组合，改它就是改这一行。
     * 整体替换发生在<strong>接口层</strong>（{@code 04} §3.5：{@code PUT} 提交完整清单）。
     *
     * @param enabled  是否接收
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean changeEnabled(boolean enabled, String operator, Instant now) {
        if (this.enabled == enabled) {
            return false;
        }
        this.enabled = enabled;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 是否命中给定的（渠道 × 分类）。
     *
     * @param otherChannel  渠道
     * @param otherCategory 分类
     * @return 完全一致时返回 {@code true}
     */
    public boolean matches(NotificationChannel otherChannel, PreferenceCategory otherCategory) {
        return channel == otherChannel && category.equals(otherCategory);
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 标识。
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
     * 用户账号 id。
     *
     * @return 账号 id
     */
    public long userId() {
        return userId;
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
     * 分类。
     *
     * @return 分类
     */
    public PreferenceCategory category() {
        return category;
    }

    /**
     * 是否接收。
     *
     * @return 接收返回 {@code true}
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
     * 校验用户。
     *
     * @param userId 用户账号 id
     */
    private static void requireUser(long userId) {
        if (userId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "用户账号必须为正数，实际：" + userId);
        }
    }
}
