package com.nexora.database.adapter.input.web.dto;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.application.command.CreateConnectionCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.DatabaseKind;
import java.util.Locale;
import java.util.Map;

/**
 * 新建连接的请求体（{@code 04} §3.2）。
 *
 * <h2>⚠️ 三处刻意的形状（照 M12/M13 的教训）</h2>
 * <ul>
 *   <li><strong>{@code kind} 是字符串</strong>（手工解析 → 可读的 400，而不是框架的枚举绑定报错）；</li>
 *   <li><strong>{@code username} / {@code password} 不加约束注解</strong>：
 *       「成对」与形状的判定归服务层/值对象（**单一可信实现**）——
 *       在这里再写一份就出现了第二套规则；</li>
 *   <li><strong>{@code confirmed} <u>不加</u> {@code @NotNull}</strong>：缺省应得 <strong>428</strong>
 *       而不是 400（两者对前端的含义不同）——判定交给 {@code CommandSupport.requireConfirmed}。</li>
 * </ul>
 *
 * <p>⚠️ 本请求里<strong>没有</strong> URL / 驱动类名 / 「已校验」标记的字段（{@code 01} D103/D113）。
 *
 * @param name         连接名
 * @param kind         家族原文（{@code POSTGRESQL} / {@code MYSQL}）
 * @param host         主机
 * @param port         端口
 * @param databaseName 默认库（可空）
 * @param params       连接参数（可空）
 * @param serverId     服务器引用（可空）
 * @param username     凭据账号（必填）
 * @param password     明文密码（必填）
 * @param confirmed    二次确认
 */
public record SaveConnectionRequest(
        String name,
        String kind,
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
    public SaveConnectionRequest(
            String name,
            String kind,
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

    /**
     * 转命令。
     *
     * @return 命令
     */
    public CreateConnectionCommand toCommand() {
        return new CreateConnectionCommand(
                name, parseKind(kind), host, port, databaseName, params, serverId, projectId,
                username, password, confirmed);
    }

    /**
     * 解析家族。
     *
     * @param raw 原文（可空）
     * @return 枚举（可空）
     */
    private static DatabaseKind parseKind(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return DatabaseKind.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                    "数据库类型只能是 POSTGRESQL / MYSQL：" + raw);
        }
    }
}
