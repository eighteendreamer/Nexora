package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 投递 Provider（{@code 02-domain-model.md} §一 第 5 条：回答「通过谁发」）。
 *
 * <h2>⚠️⚠️ 它是<u>高危</u>配置 —— 改它等于改投递目标</h2>
 * <p>把 SMTP 指向攻击者的服务器，就能收到本平台发出的<strong>所有邮件</strong>。
 * 因此 {@code 04} §2.5 的两个写端点是<strong>高危</strong>，必须走二次确认。
 *
 * <h2>⚠️ 不存凭据（{@code 02} §四 第 4 条）</h2>
 * <p>{@link ProviderConfig} 只存「凭据的<strong>引用</strong>」（密钥管理里的键名）
 * 与<strong>非敏感</strong>配置。⚠️ 这条不变式由<strong>反射扫字段名</strong>的守卫守着
 * （{@code 02} §七 第 5 条）—— 因为「未来有人加一个 {@code apiKey} 字段」
 * <strong>不会被任何行为测试发现</strong>。
 *
 * <h2>⚠️ {@code IN_APP} 不该有 Provider</h2>
 * <p>站内信读写的是本模块自己的库，<strong>不经过任何外部服务</strong>
 * （{@link NotificationChannel#requiresProvider()}）。
 * 为它配一个 Provider 会是一条<strong>永远不会被读到的死配置</strong> ——
 * 而「死配置」比「缺配置」更难发现（它看起来是配好的）。
 *
 * <p>⚠️ 库层的 {@code ck_notification_provider_channel} <strong>允许</strong> {@code IN_APP}
 * （它是四个渠道的通用枚举校验）—— 本聚合<strong>比库层更严</strong>，
 * 这是可以的（<strong>反向</strong>才危险：库层比领域层严会让「领域层通过、写库失败」）。
 */
public class NotificationProvider {

    /** Provider 编码上限，与库层 {@code code varchar(64)} 一致。 */
    public static final int CODE_MAX_LENGTH = 64;

    /**
     * {@code WEBHOOK} 渠道在 {@code config} 里放目标 URL 的键名。
     *
     * <p>⚠️ 它<strong>只在</strong> {@code WEBHOOK} 渠道有意义 ——
     * 别的渠道的 {@code settings} 里出现 {@code url} 键不会被当成目标。
     */
    public static final String WEBHOOK_URL_KEY = "url";

    /** Provider 标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 渠道。**不可变** —— 换渠道 = 换一个 Provider（编码在租户内按渠道唯一）。 */
    private final NotificationChannel channel;

    /** 编码（租户 + 渠道内唯一）。**不可变**。 */
    private final String code;

    /** 配置（**不含凭据**）。 */
    private ProviderConfig config;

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
     * 是否已配置凭据（<strong>只有这个布尔，没有凭据本身</strong>）。
     *
     * <p>⚠️ 密文存在 {@code notification_provider.encrypted_secret}，<strong>不进聚合</strong>
     * （{@code ProviderConfig} 的分量被守卫钉死为两个）。聚合只知道「有没有」——
     * 界面与「可用」判定只需要这个，而「知道有没有」不等于「拿着它」。
     */
    private boolean hasSecret;

    /**
     * 新建一个 Provider（默认启用）。
     *
     * @param tenantId 租户标识（&gt; 0）
     * @param channel  渠道（<strong>不得为 {@code IN_APP}</strong>）
     * @param code     编码
     * @param config   配置
     * @param operator 操作人
     * @param now      时刻
     * @throws NexoraException 租户非正、渠道为 {@code IN_APP}、编码为空或超长
     */
    public NotificationProvider(
            long tenantId,
            NotificationChannel channel,
            String code,
            ProviderConfig config,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        Objects.requireNonNull(channel, "渠道不可为空");
        requireExternalChannel(channel);
        this.tenantId = tenantId;
        this.channel = channel;
        this.code = requireCode(code);
        this.config = Objects.requireNonNull(config, "配置不可为 null（无配置时用空配置）");
        requireWebhookTarget(channel, this.config);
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
     * @param id        标识
     * @param tenantId  租户标识
     * @param channel   渠道
     * @param code      编码
     * @param config    配置
     * @param enabled   是否启用
     * @param createdBy 创建人
     * @param createdAt 创建时刻
     * @param updatedBy 更新人
     * @param updatedAt 更新时刻
     * @param version   乐观锁版本
     * @param hasSecret 是否已配置凭据（密文不进来，只进来「有没有」）
     * @return 聚合
     */
    public static NotificationProvider restore(
            Long id,
            long tenantId,
            NotificationChannel channel,
            String code,
            ProviderConfig config,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version,
            boolean hasSecret) {
        requireTenant(tenantId);
        NotificationProvider provider =
                new NotificationProvider(tenantId, channel, code, config, createdBy, createdAt);
        provider.id = id;
        provider.enabled = enabled;
        provider.updatedBy = updatedBy;
        provider.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        provider.version = version;
        provider.hasSecret = hasSecret;
        return provider;
    }

    /**
     * 是否已配置凭据。
     *
     * @return 已配置时返回 {@code true}
     */
    public boolean hasSecret() {
        return hasSecret;
    }

    /**
     * 标记凭据状态（<strong>只改这个布尔</strong>，不携带任何凭据材料）。
     *
     * <p>⚠️ 写路径用它把「刚写进去的密文」反映到返回的聚合上，
     * 免得调用方为了回显一个 {@code hasSecret} 再查一次库。
     *
     * @param configured 是否已配置
     */
    public void markSecret(boolean configured) {
        this.hasSecret = configured;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新配置。
     *
     * <p>⚠️ <strong>不改渠道与编码</strong> —— 它们是本 Provider 的身份
     * （{@code uk_notification_provider_code} 在 {@code (tenant_id, channel, code)} 上）。
     * <strong>换身份 = 新建一个。</strong>
     *
     * @param config   新配置
     * @param operator 操作人
     * @param now      时刻
     */
    public void update(ProviderConfig config, String operator, Instant now) {
        ProviderConfig next = Objects.requireNonNull(config, "配置不可为 null");
        requireWebhookTarget(channel, next);
        this.config = next;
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
     * 渠道。
     *
     * @return 渠道
     */
    public NotificationChannel channel() {
        return channel;
    }

    /**
     * 编码。
     *
     * @return 编码
     */
    public String code() {
        return code;
    }

    /**
     * 配置。
     *
     * @return 配置
     */
    public ProviderConfig config() {
        return config;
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
     * 校验渠道必须经过外部服务。
     *
     * @param channel 渠道
     */
    private static void requireExternalChannel(NotificationChannel channel) {
        if (!channel.requiresProvider()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED,
                    channel + " 不经过 Provider，不应配置（那会是一条永远不会被读到的死配置）");
        }
    }

    /**
     * 校验 {@code WEBHOOK} 渠道必须配了合法的目标 URL。
     *
     * <p>⚠️ 与 {@link #requireExternalChannel} 同一条理由：没有 URL 的 Webhook Provider
     * 是<strong>永远不会成功投递</strong>的死配置 —— 而它看起来是配好的。
     *
     * <p>⚠️ 这里用 {@link WebhookUrl} 校验<strong>第 1 道闸</strong>（形状：https / 无凭据 / ≤512）——
     * 第 2 道闸（解析后校验 IP）在发送适配器里，因为它需要 DNS（{@code 02} §四 第 3 条）。
     *
     * @param channel 渠道
     * @param config  配置
     * @throws NexoraException 是 Webhook 渠道但 URL 缺失或非法
     */
    private static void requireWebhookTarget(NotificationChannel channel, ProviderConfig config) {
        if (channel != NotificationChannel.WEBHOOK) {
            return;
        }
        String raw = config.settings().get(WEBHOOK_URL_KEY);
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_WEBHOOK_URL_INVALID,
                    "Webhook Provider 必须在 config 里配 " + WEBHOOK_URL_KEY + "（否则是一条注定失败的死配置）");
        }
        // ⚠️ 构造即校验：非 https / 带用户名密码 / 超长都会在这里抛 400
        new WebhookUrl(raw);
    }

    /**
     * 校验编码。
     *
     * @param code 编码
     * @return 去空白后的编码
     */
    private static String requireCode(String code) {
        if (code == null || code.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID, "Provider 编码不可为空");
        }
        String trimmed = code.trim();
        if (trimmed.length() > CODE_MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "Provider 编码不能超过 " + CODE_MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }
}
