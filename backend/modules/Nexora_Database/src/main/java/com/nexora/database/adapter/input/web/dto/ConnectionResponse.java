package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.application.ConnectionView;
import java.time.Instant;
import java.util.Map;

/**
 * 连接读模型响应（{@code 04} §3.1 —— 列表 / 详情 / 创建与修改共用）。
 *
 * <h2>⚠️ 形状即防线（{@code 01} D113）</h2>
 * <p>本 DTO 里<strong>根本不存在</strong> {@code encryptedSecret} / {@code keyVersion} /
 * 驱动类名 / 完整 JDBC URL——凭据子对象<strong>只有</strong> {@code username} + {@code rotationNo}。
 * 「不存在」比「置空」强：置空靠每个装配点自觉，没有的字段靠类型系统保证。
 *
 * @param id          连接标识
 * @param name        名称
 * @param kind        家族
 * @param host        主机
 * @param port        端口
 * @param databaseName 默认库（可空）
 * @param params      连接参数
 * @param serverId    服务器引用（可空）
 * @param serverName  服务器名（M10 不可用 → {@code null}，降级）
 * @param credential  凭据摘要（**只有账号名与轮换计数**）
 * @param status      状态
 * @param version     乐观锁版本
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
public record ConnectionResponse(
        long id,
        String name,
        String kind,
        String host,
        int port,
        String databaseName,
        Map<String, String> params,
        Long serverId,
        String serverName,
        Long projectId,
        CredentialSummary credential,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 凭据摘要（⚠️ 只有两个字段——见类注释）。
     *
     * @param username   账号名（不是秘密）
     * @param rotationNo 轮换计数
     */
    public record CredentialSummary(String username, int rotationNo) {
    }

    /**
     * 由读模型装配。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ConnectionResponse from(ConnectionView view) {
        return new ConnectionResponse(
                view.id(),
                view.name(),
                view.kind().name(),
                view.host(),
                view.port(),
                view.databaseName(),
                view.params().values(),
                view.serverId(),
                view.serverName(),
                view.projectId(),
                new CredentialSummary(view.credentialUsername(), view.credentialRotationNo()),
                view.status().name(),
                view.version(),
                view.createdAt(),
                view.updatedAt());
    }
}
