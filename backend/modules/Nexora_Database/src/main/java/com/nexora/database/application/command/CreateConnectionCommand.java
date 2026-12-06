package com.nexora.database.application.command;

import com.nexora.database.domain.model.DatabaseKind;
import java.util.Map;

/**
 * 新建数据库连接的命令（{@code 04} §3.2）。
 *
 * <p>⚠️ 新建**必须带凭据**（{@code username} + {@code password} 同事务建两行 ——
 * 连接的 {@code credential_id} 与凭据的 {@code connection_id} 互相非空引用；
 * 创建顺序见 {@code ConnectionCommandService#create} 的注释）。
 *
 * <p>⚠️ 前端<strong>永不</strong>传：JDBC URL、驱动类名（{@code 01} D103/D113）——
 * 本命令里根本没有那些字段（形状即防线）。
 *
 * @param name         连接名（租户内唯一）
 * @param kind         数据库家族（枚举白名单；创建后不可改）
 * @param host         主机（值对象层禁 {@code ?} / {@code /} / 空白）
 * @param port         端口
 * @param databaseName 默认库（可空：PG 空=连默认库）
 * @param params       连接参数（键白名单在 {@code ConnectionParams}）
 * @param serverId     服务器引用（可空 —— 仅标注「连接来自哪台机」）
 * @param username     凭据账号（必填）
 * @param password     明文密码（必填；本模块唯一接收明文的一站，经 SecretCipher 加密后即丢）
 * @param confirmed    二次确认（高危 —— 缺省由服务层判 428，不是 400）
 */
public record CreateConnectionCommand(
        String name,
        DatabaseKind kind,
        String host,
        Integer port,
        String databaseName,
        Map<String, String> params,
        Long serverId,
        Long projectId,
        String username,
        String password,
        Boolean confirmed) {

    /** 兼容旧签名的十参构造。 */
    public CreateConnectionCommand(
            String name,
            DatabaseKind kind,
            String host,
            Integer port,
            String databaseName,
            Map<String, String> params,
            Long serverId,
            String username,
            String password,
            Boolean confirmed) {
        this(name, kind, host, port, databaseName, params, serverId, null, username, password, confirmed);
    }
}
