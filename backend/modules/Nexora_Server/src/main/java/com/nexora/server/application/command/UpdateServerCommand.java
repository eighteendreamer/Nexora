package com.nexora.server.application.command;

import com.nexora.server.domain.model.ServerEnvironment;

/**
 * 更新服务器的命令（对应 {@code PATCH /api/v1/servers/{serverId}}）。
 *
 * <h2>⚠️ {@code PATCH} 语义：{@code null} 是「不改」，不是「清空」</h2>
 * <p>JSON 里「字段缺失」与「字段为 {@code null}」在反序列化后<strong>无法区分</strong>，
 * 因此本模块与 M09 同形：用<strong>显式的 {@code clearXxx} 标志</strong>表达「清空」。
 *
 * <table border="1">
 *   <caption>三个分支</caption>
 *   <tr><th>用户动作</th><th>命令里的形态</th></tr>
 *   <tr><td>没动描述</td><td>{@code description = null} 且 {@code clearDescription = false}</td></tr>
 *   <tr><td>把描述改成别的文字</td><td>{@code description = "新文字"}</td></tr>
 *   <tr><td>把描述清空</td><td>{@code clearDescription = true}</td></tr>
 * </table>
 *
 * <p><strong>写错的后果</strong>（两者都不报错）：
 * 把「没动」当成「清空」→ 用户只改名称，描述被<strong>静默删掉</strong>；
 * 把「清空」当成「没动」→ 用户删掉描述后保存，描述<strong>又回来了</strong>。
 *
 * <h2>⚠️ 改 {@code host} 会重置主机密钥信任</h2>
 * <p>见 {@code 02-domain-model.md} §2 的 {@code changeHost}：
 * 新地址的指纹大概率不同，而<strong>沿用旧指纹去连一个新地址，
 * 等于跳过了主机密钥校验</strong>。
 *
 * <h2>⚠️ 命令里<u>没有</u> {@code onlineStatus}</h2>
 * <p>它是观测结果 —— 只能被心跳改。
 *
 * @param serverId         服务器标识
 * @param version          乐观锁版本
 * @param name             新名称，{@code null} 表示不改
 * @param host             新地址，{@code null} 表示不改
 * @param port             新端口，{@code null} 表示不改
 * @param sshUser          新 SSH 用户，{@code null} 表示不改
 * @param credentialId     新凭据标识，{@code null} 表示不改
 * @param clearCredential  是否解绑凭据
 * @param groupId          新分组标识，{@code null} 表示不改
 * @param clearGroup       是否清空分组（回到「未分组」）
 * @param environment      新环境，{@code null} 表示不改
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
public record UpdateServerCommand(
        long serverId,
        long version,
        String name,
        String host,
        Integer port,
        String sshUser,
        Long credentialId,
        Boolean clearCredential,
        Long groupId,
        Boolean clearGroup,
        ServerEnvironment environment,
        String description,
        Boolean clearDescription,
        String privateIp,
        Boolean clearPrivateIp,
        String cloudProvider,
        Boolean clearCloudProvider,
        String region,
        Boolean clearRegion,
        String ownerName,
        Boolean clearOwnerName) {

    /**
     * 兼容旧构造器（不含资产元数据）。
     *
     * @param serverId         服务器标识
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
    public UpdateServerCommand(
            long serverId,
            long version,
            String name,
            String host,
            Integer port,
            String sshUser,
            Long credentialId,
            Boolean clearCredential,
            Long groupId,
            Boolean clearGroup,
            ServerEnvironment environment,
            String description,
            Boolean clearDescription) {
        this(serverId, version, name, host, port, sshUser, credentialId, clearCredential,
                groupId, clearGroup, environment, description, clearDescription,
                null, null, null, null, null, null, null, null);
    }
}
