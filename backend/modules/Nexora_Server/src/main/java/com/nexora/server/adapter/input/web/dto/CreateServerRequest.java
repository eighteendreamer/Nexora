package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.command.CreateServerCommand;
import com.nexora.server.domain.model.ServerEnvironment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 登记服务器的请求体（{@code POST /api/v1/servers}）。
 *
 * <p>⚠️ <strong>没有 {@code onlineStatus}</strong> —— 它是观测结果，不是用户能设的
 * （{@code 00-scope.md} §1.4）。
 *
 * @param name          名称（租户内唯一）
 * @param host          地址
 * @param port          SSH 端口，可为 {@code null}（默认 22）
 * @param sshUser       SSH 用户名
 * @param credentialId  凭据标识，可为 {@code null}
 * @param groupId       分组标识，可为 {@code null}
 * @param environment   环境（{@code DEV} / {@code STAGING} / {@code PROD}），可为 {@code null}
 * @param description   描述，可为 {@code null}
 * @param tagIds        标签标识，可为 {@code null}
 * @param privateIp     内网 IP，可为 {@code null}
 * @param cloudProvider 云厂商，可为 {@code null}
 * @param region        地域，可为 {@code null}
 * @param ownerName     负责人，可为 {@code null}
 */
public record CreateServerRequest(
        @NotBlank(message = "服务器名称不能为空")
        @Size(max = 128, message = "服务器名称不能超过 128 个字符")
        String name,

        @NotBlank(message = "服务器地址不能为空")
        @Size(max = 253, message = "服务器地址不能超过 253 个字符")
        String host,

        Integer port,

        @NotBlank(message = "SSH 用户名不能为空")
        @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
        String sshUser,

        Long credentialId,
        Long groupId,
        String environment,
        @Size(max = 2000, message = "描述不能超过 2000 个字符")
        String description,
        List<Long> tagIds,
        @Size(max = 64, message = "内网 IP 不能超过 64 个字符")
        String privateIp,
        @Size(max = 64, message = "云厂商不能超过 64 个字符")
        String cloudProvider,
        @Size(max = 64, message = "地域不能超过 64 个字符")
        String region,
        @Size(max = 64, message = "负责人不能超过 64 个字符")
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
    public CreateServerRequest(
            String name,
            String host,
            Integer port,
            String sshUser,
            Long credentialId,
            Long groupId,
            String environment,
            String description,
            List<Long> tagIds) {
        this(name, host, port, sshUser, credentialId, groupId, environment, description, tagIds,
                null, null, null, null);
    }

    /**
     * 转为应用层创建命令。
     *
     * @param parsedEnvironment 解析后的环境枚举
     * @param normalizedTagIds  去重后的标签列表
     * @return 创建命令
     */
    public CreateServerCommand toCommand(ServerEnvironment parsedEnvironment, List<Long> normalizedTagIds) {
        return new CreateServerCommand(
                name, host, port, sshUser, credentialId, groupId, parsedEnvironment,
                description, normalizedTagIds, privateIp, cloudProvider, region, ownerName);
    }
}
