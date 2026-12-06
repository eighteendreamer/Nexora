package com.nexora.server.application.query;

import java.time.Instant;
import java.util.List;

/**
 * 服务器列表项读模型（{@code 04-api-contract.md} §2.2）。
 *
 * <h2>⚠️ 与 {@code api.ServerSnapshot} 的分工</h2>
 * <table border="1">
 *   <caption>两个读模型的用途</caption>
 *   <tr><th>类型</th><th>给谁</th><th>含什么</th></tr>
 *   <tr><td>{@code api.ServerSnapshot}</td><td><strong>其它模块</strong></td>
 *       <td>只含它们需要的字段（**不含凭据**）</td></tr>
 *   <tr><td>本类型</td><td><strong>本模块的界面</strong></td>
 *       <td>多含显示需要的字段（分组名 / 凭据名 / 标签 / 指纹）</td></tr>
 * </table>
 *
 * <p><strong>为什么不共用一个</strong>：界面上要显示「凭据名称」与「分组名称」——
 * 那需要 JOIN 或二次查询；而其它模块<strong>不需要</strong>这些。
 * 共用一个会让每个跨模块调用都白算一次 JOIN。
 *
 * <p>⚠️ <strong>但两者都不含凭据内容</strong> —— 那是 §57 的硬约束。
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
public record ServerListView(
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
     * 兼容旧构造器（不含资产元数据）。
     *
     * @param id                 服务器标识
     * @param name               名称
     * @param host               地址
     * @param port               端口
     * @param sshUser            SSH 用户
     * @param environment        环境
     * @param onlineStatus       在线状态
     * @param lastSeenAt         最近心跳
     * @param groupId            分组标识
     * @param groupName          分组名
     * @param credentialId       凭据标识
     * @param credentialName     凭据名
     * @param tagIds             标签标识
     * @param hostKeyFingerprint 主机密钥指纹
     * @param version            乐观锁版本
     * @param updatedAt          更新时间
     */
    @SuppressWarnings("ParameterNumber")
    public ServerListView(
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
            Instant updatedAt) {
        this(id, name, host, port, sshUser, environment, onlineStatus, lastSeenAt,
                groupId, groupName, credentialId, credentialName, tagIds, hostKeyFingerprint,
                version, updatedAt, null, null, null, null);
    }
}
