package com.nexora.database.domain.model;

/**
 * 数据库家族 —— **驱动白名单就是本枚举**（{@code 00} D2）。
 *
 * <p>v1 两族：PostgreSQL / MySQL（MySQL 经 MariaDB Connector/J 连接 ——
 * 许可与实测依据见 {@code 00} D2）。新增家族 = 评估驱动许可 + 测试面，走设计变更
 * （{@code 00} §六 第 12 条）。
 *
 * <p>⚠️ {@code kind} 创建后**不可修改**（{@code 02} §3.3；请求改它 → 400
 * {@code DATABASE_CONNECTION_KIND_IMMUTABLE}，照 M12 的「类型不可变」先例）。
 */
public enum DatabaseKind {

    /** PostgreSQL（默认端口 5432；驱动 = 平台的既有依赖）。 */
    POSTGRESQL("PostgreSQL", 5432),

    /** MySQL 家族（默认端口 3306；驱动 = MariaDB Connector/J）。 */
    MYSQL("MySQL", 3306);

    private final String displayName;
    private final int defaultPort;

    DatabaseKind(String displayName, int defaultPort) {
        this.displayName = displayName;
        this.defaultPort = defaultPort;
    }

    /** 展示名（前端下拉与文案用）。 */
    public String displayName() {
        return displayName;
    }

    /** 默认端口（新建表单的预填值——用户可以改）。 */
    public int defaultPort() {
        return defaultPort;
    }
}
