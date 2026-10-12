package com.nexora.database.domain.model;

import java.util.Objects;

/**
 * 数据库访问规格 —— 「打开一次连接」所需的全部信息（{@code 01} §一 的 {@code DatabaseAccessPort} 入参）。
 *
 * <p>⚠️⚠️ {@code plainPassword} 是**唯一持有明文的领域类型**，它的生命周期：
 * 服务层在 {@code SecretCipher.decrypt} 之后当场构造 → 传入端口 → 连接建立后随 GC 消失
 * （{@code 01} D107：不缓存；解密只发生在执行连接那一瞬）。
 *
 * <p>⚠️ 因此本 record **重写 {@code toString}（令牌打码）**——record 默认的 toString
 * 会把密码拼进去，任何一次「顺手 log 一下」都会违反 §57（Secrets 不进日志）。
 *
 * @param kind          家族
 * @param host          主机
 * @param port          端口
 * @param databaseName  默认库（可空）
 * @param params        连接参数（白名单）
 * @param username      账号
 * @param plainPassword 明文密码（⚠️ 生命周期最短的字段——见类注释）
 */
public record DatabaseAccessSpec(
        DatabaseKind kind,
        HostName host,
        PortNumber port,
        DatabaseName databaseName,
        ConnectionParams params,
        String username,
        String plainPassword) {

    /** 构造并校验。 */
    public DatabaseAccessSpec {
        Objects.requireNonNull(kind, "家族不能为空");
        Objects.requireNonNull(host, "主机不能为空");
        Objects.requireNonNull(port, "端口不能为空");
        params = params == null ? ConnectionParams.empty() : params;
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("账号不能为空");
        }
        if (plainPassword == null) {
            throw new IllegalArgumentException("密码不能为空");
        }
    }

    /**
     * ⚠️ 打码的 toString（**绝不**输出明文）——「没配 toString 的 record」是 §57 的静默违例面。
     *
     * @return 打码表示
     */
    @Override
    public String toString() {
        return "DatabaseAccessSpec[kind=" + kind
                + ", host=" + host + ", port=" + port
                + ", databaseName=" + databaseName
                + ", params=" + params
                + ", username=" + username
                + ", plainPassword=***]";
    }
}
