package com.nexora.server.application.command;

import com.nexora.server.domain.model.ServerEnvironment;
import java.util.List;

/**
 * 登记服务器的命令（对应 {@code POST /api/v1/servers}）。
 *
 * <h2>⚠️ 新服务器恒为 {@code UNKNOWN}</h2>
 * <p>命令里<strong>没有 {@code onlineStatus}</strong> ——
 * 「在线状态」是<strong>观测结果</strong>，不是用户能设的（{@code 00-scope.md} §1.4）。
 * 允许客户端传它会让「谁能改在线状态」成为一个荒谬的权限问题。
 *
 * <h2>⚠️ {@code credentialId} 可为 {@code null}</h2>
 * <p>「先登记机器、后配凭据」是真实用法（比如机器还没建好）。
 * 未配凭据的服务器<strong>无法连接</strong>，但<strong>可以登记</strong>。
 *
 * @param name         名称（租户内唯一）
 * @param host         地址（IPv4 / IPv6 / 域名）
 * @param port         SSH 端口，可为 {@code null}（默认 22）
 * @param sshUser      SSH 用户名
 * @param credentialId 凭据标识，可为 {@code null}
 * @param groupId      分组标识，可为 {@code null}
 * @param environment  环境，可为 {@code null}（默认 {@code DEV}）
 * @param description   描述，可为 {@code null}
 * @param tagIds        标签标识，可为 {@code null} 或空
 * @param privateIp     内网 IP，可为 {@code null}
 * @param cloudProvider 云厂商，可为 {@code null}
 * @param region        地域，可为 {@code null}
 * @param ownerName     负责人，可为 {@code null}
 */
public record CreateServerCommand(
        String name,
        String host,
        Integer port,
        String sshUser,
        Long credentialId,
        Long groupId,
        ServerEnvironment environment,
        String description,
        List<Long> tagIds,
        String privateIp,
        String cloudProvider,
        String region,
        String ownerName) {

    /**
     * 兼容旧构造器（不含资产元数据）。
     *
     * @param name         名称
     * @param host         地址
     * @param port         端口
     * @param sshUser      SSH 用户
     * @param credentialId 凭据标识
     * @param groupId      分组标识
     * @param environment  环境
     * @param description  描述
     * @param tagIds       标签标识
     */
    @SuppressWarnings("ParameterNumber")
    public CreateServerCommand(
            String name,
            String host,
            Integer port,
            String sshUser,
            Long credentialId,
            Long groupId,
            ServerEnvironment environment,
            String description,
            List<Long> tagIds) {
        this(name, host, port, sshUser, credentialId, groupId, environment, description, tagIds,
                null, null, null, null);
    }
}
