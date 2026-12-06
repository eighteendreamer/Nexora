package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.query.ServerListView;
import java.time.Instant;
import java.util.List;

/**
 * 服务器列表项响应（{@code 04-api-contract.md} §2.2）。
 *
 * <h2>⚠️ 不含凭据内容</h2>
 * <p>只有 {@code credentialId} 与 {@code credentialName}（名称是给人看的，不是秘密）。
 *
 * @param id                  服务器标识
 * @param name                名称
 * @param host                地址
 * @param port                SSH 端口
 * @param sshUser             SSH 用户名
 * @param environment         环境
 * @param onlineStatus        在线状态
 * @param lastSeenAt          最近心跳，可为 {@code null}
 * @param groupId             分组标识，可为 {@code null}
 * @param groupName           分组名，可为 {@code null}
 * @param credentialId        凭据标识，可为 {@code null}
 * @param credentialName      凭据名，可为 {@code null}
 * @param tagIds              标签标识
 * @param hostKeyFingerprint  主机密钥指纹，可为 {@code null}
 * @param version             乐观锁版本
 * @param updatedAt           更新时间
 * @param privateIp           内网 IP，可为 {@code null}
 * @param cloudProvider       云厂商，可为 {@code null}
 * @param region              地域，可为 {@code null}
 * @param ownerName           负责人，可为 {@code null}
 */
public record ServerSummaryResponse(
        long id,
        String name,
        String host,
        int port,
        String sshUser,
        String environment,
        String onlineStatus,
        Instant lastSeenAt,
        Long groupId,
        String groupName,
        Long credentialId,
        String credentialName,
        List<Long> tagIds,
        String hostKeyFingerprint,
        long version,
        Instant updatedAt,
        String privateIp,
        String cloudProvider,
        String region,
        String ownerName) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerSummaryResponse from(ServerListView view) {
        return new ServerSummaryResponse(
                view.id(), view.name(), view.host(), view.port(), view.sshUser(),
                view.environment(), view.onlineStatus(), view.lastSeenAt(),
                view.groupId(), view.groupName(), view.credentialId(), view.credentialName(),
                view.tagIds(), view.hostKeyFingerprint(), view.version(), view.updatedAt(),
                view.privateIp(), view.cloudProvider(), view.region(), view.ownerName());
    }
}
