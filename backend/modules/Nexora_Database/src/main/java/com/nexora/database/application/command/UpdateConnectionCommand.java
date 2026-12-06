package com.nexora.database.application.command;

import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.DatabaseKind;
import java.util.Map;

/**
 * 修改数据库连接的命令（{@code PATCH /database/connections/{id}}，{@code 04} §3.3）。
 *
 * <h2>⚠️ PATCH 语义：{@code null} 是「不改」，不是「清空」</h2>
 * <p>JSON 里「字段缺失」与「字段为 {@code null}」反序列化后<strong>无法区分</strong>，
 * 因此与 M10 的 {@code UpdateServerCommand} 同形：用<strong>显式的 {@code clearXxx} 标志</strong>
 * 表达「清空」。写错的后果（两者都不报错）：把「没动」当「清空」→ 用户改个名字，
 * 默认库被<strong>静默删掉</strong>。
 *
 * <h2>⚠️ 凭据字段「成对」规则（{@code 04} §3.3）</h2>
 * <p>{@code username} 与 {@code password} <strong>要么都给、要么都不给</strong>——
 * 只给其一 → 400（半对更新会产生「账号换了密码没换」这种<strong>不报错的错</strong>）。
 * 成对给 = <strong>替换凭据</strong>（{@code rotationNo + 1}）。
 *
 * @param name              新名称，{@code null} 表示不改
 * @param status            新状态（ENABLED / DISABLED），{@code null} 表示不改（启停幂等）
 * @param host              新主机，{@code null} 表示不改
 * @param port              新端口，{@code null} 表示不改
 * @param databaseName      新默认库，{@code null} 表示不改
 * @param clearDatabaseName 是否清空默认库（「改成不指定」需要「删除」与「未提供」两个信号）
 * @param params            新连接参数（整体替换），{@code null} 表示不改
 * @param serverId          新服务器引用，{@code null} 表示不改
 * @param clearServer       是否解绑服务器引用
 * @param username          新账号名（与 {@code password} 成对），{@code null} 表示不轮换
 * @param password          新明文密码（与 {@code username} 成对），{@code null} 表示不轮换
 * @param kind              ⚠️ 仅用于「不可变」校验：给了且与当前不同 → 400
 *                          {@code DATABASE_CONNECTION_KIND_IMMUTABLE}（显式拒绝，不是静默忽略）
 * @param version           乐观锁版本（必填 —— 缺省由服务层判 409 而不是静默覆盖）
 * @param confirmed         二次确认（高危 —— 缺省由服务层判 428，不是 400）
 */
public record UpdateConnectionCommand(
        String name,
        ConnectionStatus status,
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
        DatabaseKind kind,
        Long version,
        Boolean confirmed) {

    /** 兼容旧签名的十四参构造。 */
    public UpdateConnectionCommand(
            String name,
            ConnectionStatus status,
            String host,
            Integer port,
            String databaseName,
            Boolean clearDatabaseName,
            Map<String, String> params,
            Long serverId,
            Boolean clearServer,
            String username,
            String password,
            DatabaseKind kind,
            Long version,
            Boolean confirmed) {
        this(
                name, status, host, port, databaseName, clearDatabaseName, params,
                serverId, clearServer, null, null, username, password, kind, version, confirmed);
    }
}
