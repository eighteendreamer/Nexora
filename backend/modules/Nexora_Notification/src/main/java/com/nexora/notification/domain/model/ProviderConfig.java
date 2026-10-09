package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 投递 Provider 的配置（{@code 02-domain-model.md} §四 第 4 条）。
 *
 * <h2>⚠️⚠️ 它<u>没有、也不得有</u>凭据字段</h2>
 * <p>本记录的分量<strong>恰好是两个</strong>：{@link #settings}（非敏感配置）与
 * {@link #credentialRef}（<strong>凭据的引用</strong>，即密钥管理里的键名）。
 *
 * <p>⚠️ 这条约束<strong>不能靠行为测试守</strong> ——
 * 「未来有人往本类里加一个 {@code apiKey} 字段」<strong>不会被任何行为测试发现</strong>，
 * 而它会<strong>不报错地</strong>把凭据写进数据库。
 * 因此守卫测试用<strong>反射扫字段名</strong>（{@code 02} §七 第 5 条）。
 *
 * <p>库层同源：{@code ck_notification_provider_config_no_secret}
 * （{@code config} 不得含 {@code password}/{@code secret}/{@code apiKey}/{@code api_key}/{@code token} 键）。
 * ⚠️ 库层那条是<strong>兜底</strong>，真正的守卫在 Java 侧（{@link #FORBIDDEN_KEYS}）。
 *
 * <h2>⚠️ 两层落库形状</h2>
 * <ul>
 *   <li>{@link #settings} ↔ {@code notification_provider.config}（{@code jsonb}）；</li>
 *   <li>{@link #credentialRef} ↔ {@code notification_provider.credential_ref}
 *       （⚠️ <strong>2026-10-09 补的独立列</strong>，见 {@code 03-database-design} §2.1 ——
 *       原稿只有 {@code config}，会让键名塞进 jsonb 的保留键）。</li>
 * </ul>
 *
 * @param settings      非敏感配置（如 SMTP 主机与端口）；不可为 {@code null}，可为空表
 * @param credentialRef 凭据在密钥管理里的<strong>键名</strong>；可为 {@code null}
 *                      （{@code IN_APP} 这类渠道不需要凭据）
 */
public record ProviderConfig(Map<String, String> settings, String credentialRef) {

    /**
     * 禁止出现在 {@link #settings} 里的键（小写比较）。
     *
     * <p>⚠️ 与库层 {@code ck_notification_provider_config_no_secret} 的清单<strong>同源</strong> ——
     * 库层是兜底，这里是主守卫。⚠️ 两处都要有：只做库层则错误信息不友好，
     * 只做 Java 则绕过仓储的写入拦不住（{@code MEMORY.md} 2.3 的「缺一层有盲区」）。
     */
    public static final Set<String> FORBIDDEN_KEYS =
            Set.of("password", "secret", "apikey", "api_key", "token");

    /** {@code credentialRef} 的最大长度，与库层 {@code varchar(256)} 一致。 */
    public static final int CREDENTIAL_REF_MAX_LENGTH = 256;

    /**
     * 构造并校验。
     *
     * @param settings      非敏感配置
     * @param credentialRef 凭据的键名，可为 {@code null}
     * @throws NexoraException 配置含凭据键，或 {@code credentialRef} 为空白/超长
     */
    public ProviderConfig {
        Objects.requireNonNull(settings, "配置不可为 null（不需要配置时传空表）");
        // ① 拒绝「看起来像凭据」的键
        for (String key : settings.keySet()) {
            if (key == null) {
                throw rejected("配置的键不可为 null");
            }
            if (FORBIDDEN_KEYS.contains(key.trim().toLowerCase(java.util.Locale.ROOT))) {
                throw rejected("配置里不得出现凭据字段：" + key);
            }
        }
        // ② credentialRef 要么为 null，要么非空白
        if (credentialRef != null) {
            String trimmed = credentialRef.trim();
            if (trimmed.isEmpty()) {
                // ⚠️ 空串会让「没配」与「配了个空的」无法区分（与库层 CHECK 同一条理由）
                throw rejected("credentialRef 不可为空白（不需要凭据时传 null）");
            }
            if (trimmed.length() > CREDENTIAL_REF_MAX_LENGTH) {
                throw rejected("credentialRef 不能超过 " + CREDENTIAL_REF_MAX_LENGTH + " 个字符");
            }
            credentialRef = trimmed;
        }
        // ③ 防御性不可变（调用方之后改原 Map 不会影响本对象）
        settings = Map.copyOf(new LinkedHashMap<>(settings));
    }

    /**
     * 空配置（无任何设置、无凭据引用）。
     *
     * @return 空配置
     */
    public static ProviderConfig empty() {
        return new ProviderConfig(Map.of(), null);
    }

    /**
     * 是否需要凭据。
     *
     * @return {@code credentialRef} 非空时返回 {@code true}
     */
    public boolean hasCredentialRef() {
        return credentialRef != null;
    }

    /**
     * 构造一个「含凭据字段」的拒绝异常。
     *
     * @param reason 原因
     * @return 异常
     */
    private static NexoraException rejected(String reason) {
        return new NexoraException(NotificationErrorCode.NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED, reason);
    }
}
