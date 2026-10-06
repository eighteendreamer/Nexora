package com.nexora.server.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.model.ServerGroup;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerGroupRepository;
import com.nexora.server.domain.repository.ServerRepository;
import org.springframework.stereotype.Component;

/**
 * 服务器访问守卫（<strong>租户上下文与操作人的唯一来源</strong>）。
 *
 * <h2>⚠️ 可见性只有两层</h2>
 * <p>{@code 01-module-design.md} §2.8：**租户**（本类）+ **权限点**
 * （由 {@code @RequiresPermission} 在 Web 层拦）。
 * <p>原设计稿还有第 ③ 层「服务器组范围」，**编码阶段删掉了** ——
 * 三份设计文档里两份不支持它（`03-database-design` 没有那张表、
 * `05-permission-matrix` 没有组级权限点），且 §20 的 22 项业务里没有「按组授权」。
 *
 * <h2>⚠️ 租户标识只从 {@link TenantContext} 取</h2>
 * <p><strong>绝不从请求参数取</strong> —— 那会让「改一个参数就能读别人的服务器」
 * 成为可能，而这类越权<strong>不会报错</strong>。
 *
 * <h2>⚠️ 本类不做权限判定</h2>
 * <p>权限点由 Web 层的 {@code @RequiresPermission} 拦。
 * 本类只回答「这台服务器在这个租户里存在吗」——
 * 把它与权限判定混在一起会让「403 还是 404」变得不可预测。
 */
@Component("serverAccessGuard")
public class ServerAccessGuard {

    private final ServerRepository serverRepository;
    private final ServerGroupRepository serverGroupRepository;
    private final ServerCredentialRepository serverCredentialRepository;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param serverRepository           服务器仓储
     * @param serverGroupRepository      分组仓储
     * @param serverCredentialRepository 凭据仓储
     * @param operatorResolver           操作人解析器
     */
    public ServerAccessGuard(
            ServerRepository serverRepository,
            ServerGroupRepository serverGroupRepository,
            ServerCredentialRepository serverCredentialRepository,
            CurrentOperatorResolver operatorResolver) {
        this.serverRepository = serverRepository;
        this.serverGroupRepository = serverGroupRepository;
        this.serverCredentialRepository = serverCredentialRepository;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 当前租户标识。
     *
     * <p>⚠️ 从 {@link TenantContext} 取 —— 它由租户过滤器在请求入口写入。
     * 缺失时 {@link TenantContext#requireId()} 抛错（不是静默返回 0）。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人。
     *
     * @return 操作人登录名；匿名时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }

    /**
     * 取服务器，不存在时抛 404。
     *
     * @param serverId 服务器标识
     * @return 服务器
     * @throws NexoraException 不存在（含「存在但不属于本租户」）
     */
    public Server requireServer(long serverId) {
        return serverRepository.findById(tenantId(), serverId)
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_NOT_FOUND, "服务器不存在：" + serverId));
    }

    /**
     * 取服务器（**允许不存在**）。
     *
     * @param serverId 服务器标识
     * @return 服务器，不存在时为空
     */
    public java.util.Optional<Server> findServer(long serverId) {
        return serverRepository.findById(tenantId(), serverId);
    }

    /**
     * 取分组，不存在时抛 400。
     *
     * @param groupId 分组标识
     * @return 分组
     * @throws NexoraException 不存在
     */
    public ServerGroup requireGroup(long groupId) {
        return serverGroupRepository.findById(tenantId(), groupId)
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_GROUP_NOT_FOUND, "服务器分组不存在：" + groupId));
    }

    /**
     * 取凭据，不存在时抛 400。
     *
     * @param credentialId 凭据标识
     * @return 凭据
     * @throws NexoraException 不存在
     */
    public ServerCredential requireCredential(long credentialId) {
        return serverCredentialRepository.findById(tenantId(), credentialId)
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_CREDENTIAL_NOT_FOUND,
                        "凭据不存在：" + credentialId));
    }

    /**
     * 校验服务器已配置凭据。
     *
     * <p>用途：连接测试 / 命令执行 / 终端 —— 未配凭据的服务器
     * <strong>无法连接</strong>，提前拒绝比等 SSH 报「认证失败」好。
     *
     * @param server 服务器
     * @throws NexoraException 未配置凭据
     */
    public void requireCredentialConfigured(Server server) {
        if (!server.hasCredential()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_NOT_FOUND,
                    "服务器「" + server.name().value() + "」尚未配置凭据，无法连接");
        }
    }
}
