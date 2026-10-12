package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 连接参数（**键白名单**）—— 注入面的第二道闸（{@code 01} D103）。
 *
 * <p>⚠️⚠️ 本值对象存在的全部理由：**JDBC URL 的参数段是攻击面**
 * （{@code autoDeserialize} 一类参数 + 恶意服务端 = 反序列化 RCE，
 * BlackHat EU 2019 / CVE-2022-44645——{@code 08} §3.1）。
 * 因此参数**不是**自由的键值对：键必须在白名单内、值逐键校验；
 * URL 构造器只从本对象取参数（{@code 01} D103：绝不接受用户传整条 URL）。
 *
 * <p>白名单四键（v1）：
 * <ul>
 *   <li>{@code sslmode} —— PG：{@code disable / allow / prefer / require / verify-ca / verify-full}；</li>
 *   <li>{@code useSsl} —— MySQL 家族：{@code true / false}（MariaDB 驱动的开关）；</li>
 *   <li>{@code connectTimeout} —— 建连超时（秒，1–120）；</li>
 *   <li>{@code allowPublicKeyRetrieval} —— MySQL 8 明文 + caching_sha2 的**实测必需项**
 *       （E2：不设时 RSA 握手直接失败）；它是「受控默认」：由服务端按 SSL 档位决定
 *       （{@code 01} D103），用户一般不需要直接设置。</li>
 * </ul>
 *
 * <p>⚠️ 库层同源：{@code ck_database_connection_params_object}（必须是 JSON 对象）——
 * <strong>键白名单在应用层</strong>（PG 的 CHECK 不能用子查询，{@code 03} §三 已对账）。
 *
 * @param values 参数键值（不可变；键已过白名单）
 */
public record ConnectionParams(Map<String, String> values) {

    /** 白名单（恰好四个键——{@code 09} 有「恰好」守卫）。 */
    private static final Set<String> ALLOWED_KEYS =
            Set.of("sslmode", "useSsl", "connectTimeout", "allowPublicKeyRetrieval");

    private static final Set<String> PG_SSL_MODES =
            Set.of("disable", "allow", "prefer", "require", "verify-ca", "verify-full");

    private static final int CONNECT_TIMEOUT_MIN_SECONDS = 1;
    private static final int CONNECT_TIMEOUT_MAX_SECONDS = 120;

    /**
     * 构造并校验（键白名单 + 值逐键校验）。
     *
     * @param values 参数键值（{@code null} 视为空）
     * @throws NexoraException 键不在白名单 / 值非法
     */
    public ConnectionParams {
        Map<String, String> normalized = new LinkedHashMap<>();
        if (values != null) {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                if (key == null || !ALLOWED_KEYS.contains(key)) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            "不支持的连接参数：" + key + "（白名单：sslmode / useSsl / connectTimeout / allowPublicKeyRetrieval）");
                }
                if (value == null || value.isBlank()) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            "连接参数 " + key + " 的值不能为空");
                }
                normalized.put(key, validateValue(key, value.trim()));
            }
        }
        // 保持插入顺序（JSON 输出确定）；不可变
        values = Collections.unmodifiableMap(normalized);
    }

    /** 空参数集。 */
    public static ConnectionParams empty() {
        return new ConnectionParams(Map.of());
    }

    /**
     * 取一个参数。
     *
     * @param key 键（调用方保证在白名单内）
     * @return 值（可空 = 未设置）
     */
    public Optional<String> get(String key) {
        return Optional.ofNullable(values.get(key));
    }

    /** 是否为空（URL 构造器的快捷判断）。 */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    private static String validateValue(String key, String value) {
        return switch (key) {
            case "sslmode" -> {
                if (!PG_SSL_MODES.contains(value)) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            "sslmode 取值非法（" + value + "），允许：disable / allow / prefer / require / verify-ca / verify-full");
                }
                yield value;
            }
            case "useSsl", "allowPublicKeyRetrieval" -> {
                if (!"true".equals(value) && !"false".equals(value)) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            key + " 必须是 true 或 false，实际：" + value);
                }
                yield value;
            }
            case "connectTimeout" -> {
                int seconds;
                try {
                    seconds = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            "connectTimeout 必须是整数秒，实际：" + value);
                }
                if (seconds < CONNECT_TIMEOUT_MIN_SECONDS || seconds > CONNECT_TIMEOUT_MAX_SECONDS) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                            "connectTimeout 必须在 " + CONNECT_TIMEOUT_MIN_SECONDS + "–"
                                    + CONNECT_TIMEOUT_MAX_SECONDS + " 秒之间，实际：" + seconds);
                }
                yield Integer.toString(seconds);
            }
            default -> throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "不支持的连接参数：" + key);
        };
    }
}
