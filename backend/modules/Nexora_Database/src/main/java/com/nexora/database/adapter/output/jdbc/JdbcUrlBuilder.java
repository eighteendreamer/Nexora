package com.nexora.database.adapter.output.jdbc;

import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import java.util.Optional;

/**
 * JDBC URL 构造器 —— ⚠️⚠️ **全平台唯一拼接 JDBC URL 的地方**（{@code 01} D103）。
 *
 * <h2>为什么它必须存在（而不是各处拼字符串）</h2>
 * <p>JDBC URL 的参数段是公开记载的攻击面：{@code autoDeserialize} 一类参数 + 恶意服务端
 * = 反序列化 RCE（BlackHat EU 2019；CVE-2022-44645 的 Linkis；{@code 08} §3.1）。
 * 我们的防御是**结构性**的：
 * <ul>
 *   <li>输入只有**结构化字段**（{@link DatabaseAccessSpec}）——**绝不接受用户传整条 URL**；</li>
 *   <li>参数只从 {@link ConnectionParams} 的**白名单**取（key 与值都已在值对象层校验过），
 *       本构造器**只做映射、不做放行判断**；</li>
 *   <li>host / databaseName 的形状已在值对象层禁掉 {@code ?} {@code /} 空白（
 *       {@code HostName}/{@code DatabaseName}）——本构造器加不进额外参数。</li>
 * </ul>
 *
 * <h2>⚠️ 两处「受控默认」（写明白，别当魔法）</h2>
 * <ol>
 *   <li>MySQL 家族的 {@code allowPublicKeyRetrieval}：**明文连接 + caching_sha2** 下不设它
 *       连不上（E2 实测：RSA 握手直接失败）。策略：显式设置了就听设置；没设且**没有要求 TLS**
 *       时默认补 {@code true}（否则等于交付一个连不上 MySQL 8 的功能）；
 *       要求了 TLS（{@code useSsl=true}）则**不补**（TLS 通道下不需要，也不该放开明文取键）；</li>
 *   <li>{@code connectTimeout}：随 {@link ConnectionParams} 白名单原样映射（秒 → 各驱动的参数名不同）。</li>
 * </ol>
 */
public final class JdbcUrlBuilder {

    private JdbcUrlBuilder() {
    }

    /**
     * 按规格构造 URL。
     *
     * @param spec 访问规格
     * @return JDBC URL（只含白名单参数）
     */
    public static String build(DatabaseAccessSpec spec) {
        return switch (spec.kind()) {
            case POSTGRESQL -> postgres(spec);
            case MYSQL -> mysql(spec);
        };
    }

    /** PostgreSQL：{@code jdbc:postgresql://host:port/db?sslmode=…&connectTimeout=…}。 */
    private static String postgres(DatabaseAccessSpec spec) {
        StringBuilder url = new StringBuilder("jdbc:postgresql://")
                .append(spec.host().value())
                .append(':')
                .append(spec.port().value())
                .append('/');
        if (spec.databaseName() != null) {
            url.append(spec.databaseName().value());
        }
        ConnectionParams params = spec.params();
        appendParam(url, params.get("sslmode").map(v -> "sslmode=" + v));
        appendParam(url, params.get("connectTimeout").map(v -> "connectTimeout=" + v));
        return url.toString();
    }

    /** MySQL 家族（MariaDB Connector/J）：{@code jdbc:mariadb://…}（含两处受控默认）。 */
    private static String mysql(DatabaseAccessSpec spec) {
        StringBuilder url = new StringBuilder("jdbc:mariadb://")
                .append(spec.host().value())
                .append(':')
                .append(spec.port().value())
                .append('/');
        if (spec.databaseName() != null) {
            url.append(spec.databaseName().value());
        }
        ConnectionParams params = spec.params();
        boolean tlsRequired = "true".equals(params.get("useSsl").orElse(null));
        appendParam(url, params.get("useSsl").map(v -> "useSsl=" + v));
        appendParam(url, params.get("connectTimeout").map(v -> "connectTimeout=" + v));
        // 受控默认：显式设置优先；未设置且未要求 TLS → 补 true（E2 实测的必需项）
        String keyRetrieval = params.get("allowPublicKeyRetrieval")
                .orElse(tlsRequired ? null : "true");
        appendParam(url, Optional.ofNullable(keyRetrieval)
                .map(v -> "allowPublicKeyRetrieval=" + v));
        return url.toString();
    }

    /** 追加一个参数（第一个参数用 {@code ?}，其余用 {@code &}）。 */
    private static void appendParam(StringBuilder url, Optional<String> kv) {
        kv.ifPresent(v -> url.append(url.indexOf("?") < 0 ? '?' : '&').append(v));
    }
}
