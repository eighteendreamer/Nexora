package com.nexora.database.adapter.input.web.dto;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.application.command.UpdateConnectionCommand;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.DatabaseKind;
import java.util.Locale;
import java.util.Map;

/**
 * 修改连接的请求体（{@code PATCH}，{@code 04} §3.3）。
 *
 * <h2>⚠️ {@code null} = 「不改」；清空要用<u>显式的</u> {@code clearXxx} 标志</h2>
 * <p>JSON 里「字段缺失」与「字段为 {@code null}」反序列化后无法区分——
 * 把「没动」当「清空」会让用户改个名字就<strong>静默丢掉默认库</strong>（照 M10 的形状）。
 *
 * <h2>⚠️ 凭据字段「成对」（{@code 04} §3.3）</h2>
 * <p>{@code username} / {@code password} 要么都给、要么都不给——只给其一 → 400。
 *
 * @param name              新名称（可空 = 不改）
 * @param status            新状态原文（{@code ENABLED} / {@code DISABLED}；可空 = 不改）
 * @param host              新主机（可空 = 不改）
 * @param port              新端口（可空 = 不改）
 * @param databaseName      新默认库（可空 = 不改）
 * @param clearDatabaseName 是否清空默认库
 * @param params            新连接参数（整体替换；可空 = 不改）
 * @param serverId          新服务器引用（可空 = 不改）
 * @param clearServer       是否解绑服务器
 * @param username          新账号名（与 {@code password} 成对）
 * @param password          新明文密码（与 {@code username} 成对）
 * @param kind              仅用于「不可变」校验（给了且不同 → 400）
 * @param version           乐观锁版本（必填）
 * @param confirmed         二次确认
 */
public record UpdateConnectionRequest(
        String name,
        String status,
        String host,
        Integer port,
        String databaseName,
        Boolean clearDatabaseName,
        Map<String, String> params,
        Long serverId,
        Boolean clearServer,
        Long projectId,
        Boolean clearProject,
        String username,
        String password,
        String kind,
        Long version,
        Boolean confirmed) {

    /** 兼容旧签名的十四参构造。 */
    public UpdateConnectionRequest(
            String name,
            String status,
            String host,
            Integer port,
            String databaseName,
            Boolean clearDatabaseName,
            Map<String, String> params,
            Long serverId,
            Boolean clearServer,
            String username,
            String password,
            String kind,
            Long version,
            Boolean confirmed) {
        this(
                name, status, host, port, databaseName, clearDatabaseName, params,
                serverId, clearServer, null, null, username, password, kind, version, confirmed);
    }

    /**
     * 转命令。
     *
     * @return 命令
     */
    public UpdateConnectionCommand toCommand() {
        return new UpdateConnectionCommand(
                name, parseStatus(status), host, port, databaseName, clearDatabaseName, params,
                serverId, clearServer, projectId, clearProject, username, password, parseKind(kind),
                version, confirmed);
    }

    /**
     * 解析状态。
     *
     * @param raw 原文（可空）
     * @return 枚举（可空）
     */
    private static ConnectionStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ConnectionStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "状态只能是 ENABLED / DISABLED：" + raw);
        }
    }

    /**
     * 解析家族（仅不可变校验用）。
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
            throw new NexoraException(ErrorCode.BAD_REQUEST, "数据库类型只能是 POSTGRESQL / MYSQL：" + raw);
        }
    }
}
