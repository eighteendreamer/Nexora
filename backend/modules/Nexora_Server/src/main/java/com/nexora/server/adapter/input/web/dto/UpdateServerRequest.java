package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.command.UpdateServerCommand;
import com.nexora.server.domain.model.ServerEnvironment;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 更新服务器的请求体（{@code PATCH /api/v1/servers/{serverId}}）。
 *
 * <h2>⚠️ {@code PATCH} 语义：{@code null} 是「不改」，不是「清空」</h2>
 * <p>要清空一个字段必须显式传 {@code clearXxx = true}。
 *
 * @param version            乐观锁版本（**必填**）
 * @param name               新名称，{@code null} 表示不改
 * @param host               新地址，{@code null} 表示不改
 * @param port               新端口，{@code null} 表示不改
 * @param sshUser            新用户，{@code null} 表示不改
 * @param credentialId       新凭据标识，{@code null} 表示不改
 * @param clearCredential    是否解绑凭据
 * @param groupId            新分组标识，{@code null} 表示不改
 * @param clearGroup         是否清空分组
 * @param environment        新环境，{@code null} 表示不改
 * @param description        新描述，{@code null} 表示不改
 * @param clearDescription   是否清空描述
 * @param privateIp          新内网 IP，{@code null} 表示不改
 * @param clearPrivateIp     是否清空内网 IP
 * @param cloudProvider      新云厂商，{@code null} 表示不改
 * @param clearCloudProvider 是否清空云厂商
 * @param region             新地域，{@code null} 表示不改
 * @param clearRegion        是否清空地域
 * @param ownerName          新负责人，{@code null} 表示不改
 * @param clearOwnerName     是否清空负责人
 */
public record UpdateServerRequest(
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version,
        @Size(max = 128, message = "服务器名称不能超过 128 个字符")
        String name,
        @Size(max = 253, message = "服务器地址不能超过 253 个字符")
        String host,
        Integer port,
        @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
        String sshUser,
        Long credentialId,
        Boolean clearCredential,
        Long groupId,
        Boolean clearGroup,
        String environment,
        @Size(max = 2000, message = "描述不能超过 2000 个字符")
        String description,
        Boolean clearDescription,
        @Size(max = 64, message = "内网 IP 不能超过 64 个字符")
        String privateIp,
        Boolean clearPrivateIp,
        @Size(max = 64, message = "云厂商不能超过 64 个字符")
        String cloudProvider,
        Boolean clearCloudProvider,
        @Size(max = 64, message = "地域不能超过 64 个字符")
        String region,
        Boolean clearRegion,
        @Size(max = 64, message = "负责人不能超过 64 个字符")
        String ownerName,
        Boolean clearOwnerName) {

    /**
     * 兼容旧构造器（不含资产元数据）。
     *
     * @param version          乐观锁版本
     * @param name             新名称
     * @param host             新地址
     * @param port             新端口
     * @param sshUser          新用户
     * @param credentialId     新凭据标识
     * @param clearCredential  是否解绑凭据
     * @param groupId          新分组标识
     * @param clearGroup       是否清空分组
     * @param environment      新环境
     * @param description      新描述
     * @param clearDescription 是否清空描述
     */
    @SuppressWarnings("ParameterNumber")
    public UpdateServerRequest(
            Long version,
            String name,
            String host,
            Integer port,
            String sshUser,
            Long credentialId,
            Boolean clearCredential,
            Long groupId,
            Boolean clearGroup,
            String environment,
            String description,
            Boolean clearDescription) {
        this(version, name, host, port, sshUser, credentialId, clearCredential,
                groupId, clearGroup, environment, description, clearDescription,
                null, null, null, null, null, null, null, null);
    }

    /**
     * 转为应用层更新命令。
     *
     * @param serverId          服务器标识
     * @param parsedEnvironment 解析后的环境枚举
     * @return 更新命令
     */
    public UpdateServerCommand toCommand(long serverId, ServerEnvironment parsedEnvironment) {
        return new UpdateServerCommand(
                serverId, version, name, host, port, sshUser,
                credentialId, clearCredential, groupId, clearGroup,
                parsedEnvironment, description, clearDescription,
                privateIp, clearPrivateIp, cloudProvider, clearCloudProvider,
                region, clearRegion, ownerName, clearOwnerName);
    }
}
