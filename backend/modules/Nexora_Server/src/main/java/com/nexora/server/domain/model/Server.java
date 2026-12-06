package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Instant;

/**
 * 服务器（本模块的主聚合）。
 *
 * <p>依据 {@code 02-domain-model.md} §二。
 *
 * <h2>⚠️ 设计要点 1：<u>没有</u> {@code setOnlineStatus()}</h2>
 * <p>只有 {@link #recordHeartbeat(Instant)} —— <strong>用类型强制，不是用校验强制</strong>。
 * <p>这样「谁能改在线状态」这个权限问题<strong>不存在</strong>：它只能被心跳改。
 * 与「{@code Server} 不做状态机」是同一取舍的两种表达
 * （{@code 00-scope.md} §1.4：「在线」是<strong>观测结果</strong>，不是流程）。
 *
 * <h2>⚠️ 设计要点 2：指纹<u>绝不静默更新</u></h2>
 * <p>{@link #observeHostKey(HostKeyFingerprint)} 只做<strong>比对</strong>，
 * 变更时<strong>抛错且不改字段</strong>；要改必须走
 * {@link #confirmHostKeyChange(HostKeyFingerprint, String, String)}。
 *
 * <p><strong>为什么这是本模块最要紧的一条</strong>：
 * 「自动接受变更」与「不校验」是<strong>等价的</strong> ——
 * MITM 只要在第二次连接时冒充即可。
 * TOFU（{@code accept-new}）的价值<strong>全部</strong>在「变更时拒绝」这一条上；
 * 把这一条去掉，剩下的部分（首次接受）<strong>恰恰是它不安全的那一半</strong>。
 *
 * <h2>⚠️ 设计要点 3：改 {@code host} 会<u>重置主机密钥信任</u></h2>
 * <p>见 {@link #changeHost(HostAddress, SshPort)}。
 * 沿用旧指纹去连一个新地址，等于<strong>跳过了主机密钥校验</strong>。
 */
public class Server {

    /** 描述上限。 */
    private static final int DESCRIPTION_MAX = 2000;

    /** 资产元数据字段长度上限。 */
    private static final int METADATA_MAX = 64;

    /** 标识。 */
    private Long id;

    /** 租户标识。 */
    private final long tenantId;

    /** 名称。 */
    private ServerName name;

    /** 地址。 */
    private HostAddress host;

    /** SSH 端口。 */
    private SshPort port;

    /** SSH 用户。 */
    private SshUser sshUser;

    /** 凭据标识，可为 {@code null}（**允许「先登记机器、后配凭据」**）。 */
    private Long credentialId;

    /** 分组标识，可为 {@code null}（未分组）。 */
    private Long groupId;

    /** 环境。 */
    private ServerEnvironment environment;

    /** 描述。 */
    private String description;

    /** 内网 IP。 */
    private String privateIp;

    /** 云厂商 / 机房来源。 */
    private String cloudProvider;

    /** 地域 / 可用区。 */
    private String region;

    /** 资产负责人。 */
    private String ownerName;

    /** 在线状态（**只能被心跳改**）。 */
    private OnlineStatus onlineStatus;

    /** 最近一次心跳时间。 */
    private Instant lastSeenAt;

    /** 主机密钥指纹，可为 {@code null}（尚未连接过）。 */
    private HostKeyFingerprint hostKey;

    /** OS 信息（jsonb 的字符串形式）。 */
    private String osInfo;

    /** 乐观锁版本。 */
    private long version;

    /** 创建时间。 */
    private final Instant createdAt;

    /** 更新时间。 */
    private Instant updatedAt;

    /** 删除时间，非 {@code null} 表示已软删除。 */
    private Instant deletedAt;

    /** 创建人（审计字段，领域层不据此做判定）。 */
    private String createdBy;

    /** 更新人（审计字段）。 */
    private String updatedBy;

    /**
     * 新建服务器。
     *
     * @param tenantId    租户标识
     * @param name        名称
     * @param host        地址
     * @param port        端口
     * @param sshUser     SSH 用户
     * @param environment 环境
     * @param description 描述，可为 {@code null}
     * @throws NexoraException 参数不合法
     */
    public Server(
            long tenantId,
            ServerName name,
            HostAddress host,
            SshPort port,
            SshUser sshUser,
            ServerEnvironment environment,
            String description) {
        if (tenantId <= 0L) {
            throw new NexoraException(ServerErrorCode.SERVER_NOT_FOUND, "租户标识必须为正数");
        }
        this.tenantId = tenantId;
        this.name = requireName(name);
        this.host = requireHost(host);
        this.port = port == null ? SshPort.DEFAULT : port;
        this.sshUser = requireUser(sshUser);
        this.environment = environment == null ? ServerEnvironment.DEV : environment;
        this.description = normalizeDescription(description);
        // ⚠️ 新建时恒为 UNKNOWN —— 还没测过（见 OnlineStatus 的「未知 ≠ 否」）
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.version = 0L;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /**
     * 从持久化状态重建（仓储专用）。
     *
     * @param id           标识
     * @param tenantId     租户标识
     * @param name         名称
     * @param host         地址
     * @param port         端口
     * @param sshUser      SSH 用户
     * @param credentialId 凭据标识
     * @param groupId      分组标识
     * @param environment  环境
     * @param description  描述
     * @param onlineStatus 在线状态
     * @param lastSeenAt   最近心跳
     * @param hostKeyAlg   主机密钥算法
     * @param hostKeySha   主机密钥指纹
     * @param hostKeySeen  指纹首次见到时间
     * @param osInfo       OS 信息
     * @param version      乐观锁版本
     * @param createdAt    创建时间
     * @param updatedAt    更新时间
     * @param deletedAt    删除时间
     * @param createdBy    创建人
     * @param updatedBy    更新人
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Server restore(
            Long id, long tenantId, String name, String host, int port, String sshUser,
            Long credentialId, Long groupId, String environment, String description,
            String onlineStatus, Instant lastSeenAt,
            String hostKeyAlg, String hostKeySha, Instant hostKeySeen,
            String osInfo, long version, Instant createdAt, Instant updatedAt, Instant deletedAt,
            String createdBy, String updatedBy) {
        return restore(
                id, tenantId, name, host, port, sshUser,
                credentialId, groupId, environment, description,
                null, null, null, null,
                onlineStatus, lastSeenAt,
                hostKeyAlg, hostKeySha, hostKeySeen,
                osInfo, version, createdAt, updatedAt, deletedAt,
                createdBy, updatedBy);
    }

    /**
     * 从持久化状态重建（含企业级资产元数据，仓储专用）。
     *
     * @param id            标识
     * @param tenantId      租户标识
     * @param name          名称
     * @param host          地址
     * @param port          端口
     * @param sshUser       SSH 用户
     * @param credentialId  凭据标识
     * @param groupId       分组标识
     * @param environment   环境
     * @param description   描述
     * @param privateIp     内网 IP
     * @param cloudProvider 云厂商
     * @param region        地域
     * @param ownerName     负责人
     * @param onlineStatus  在线状态
     * @param lastSeenAt    最近心跳
     * @param hostKeyAlg    主机密钥算法
     * @param hostKeySha    主机密钥指纹
     * @param hostKeySeen   指纹首次见到时间
     * @param osInfo        OS 信息
     * @param version       乐观锁版本
     * @param createdAt     创建时间
     * @param updatedAt     更新时间
     * @param deletedAt     删除时间
     * @param createdBy     创建人
     * @param updatedBy     更新人
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Server restore(
            Long id, long tenantId, String name, String host, int port, String sshUser,
            Long credentialId, Long groupId, String environment, String description,
            String privateIp, String cloudProvider, String region, String ownerName,
            String onlineStatus, Instant lastSeenAt,
            String hostKeyAlg, String hostKeySha, Instant hostKeySeen,
            String osInfo, long version, Instant createdAt, Instant updatedAt, Instant deletedAt,
            String createdBy, String updatedBy) {
        Server server = new Server(
                tenantId, new ServerName(name), new HostAddress(host), new SshPort(port),
                new SshUser(sshUser), ServerEnvironment.fromCode(environment), description);
        server.id = id;
        server.credentialId = credentialId;
        server.groupId = groupId;
        server.privateIp = normalizeMetadata(privateIp, "内网 IP");
        server.cloudProvider = normalizeMetadata(cloudProvider, "云厂商");
        server.region = normalizeMetadata(region, "地域");
        server.ownerName = normalizeMetadata(ownerName, "负责人");
        server.onlineStatus = OnlineStatus.fromCode(onlineStatus);
        server.lastSeenAt = lastSeenAt;
        if (hostKeyAlg != null && hostKeySha != null && hostKeySeen != null) {
            server.hostKey = new HostKeyFingerprint(hostKeyAlg, hostKeySha, hostKeySeen);
        }
        server.osInfo = osInfo;
        server.version = version;
        server.updatedAt = updatedAt;
        server.deletedAt = deletedAt;
        server.createdBy = createdBy;
        server.updatedBy = updatedBy;
        return server;
    }

    // ────────────────────────────────────────────────────────────
    // 在线状态：**只能被心跳改**
    // ────────────────────────────────────────────────────────────

    /**
     * 记录一次心跳结果。
     *
     * <p>⚠️ <strong>这是改变在线状态的唯一入口</strong> ——
     * 没有 {@code setOnlineStatus()}。见类注释的设计要点 1。
     *
     * @param success 心跳是否成功
     * @param at      心跳时间
     */
    public void recordHeartbeat(boolean success, Instant at) {
        this.onlineStatus = success ? OnlineStatus.ONLINE : OnlineStatus.OFFLINE;
        this.lastSeenAt = at == null ? Instant.now() : at;
        this.updatedAt = Instant.now();
    }

    /**
     * 把在线状态打回「未知」。
     *
     * <p>用于：<strong>凭据轮换</strong>、<strong>改地址</strong>、
     * <strong>确认主机密钥变更</strong>。
     *
     * <p>⚠️ <strong>为什么不是 {@code OFFLINE}</strong>：
     * {@code OFFLINE} 是<strong>观测结论</strong>（「我连了，连不上」）；
     * 这些场景下我们<strong>还没连过</strong>，正确的状态是<strong>未知</strong>。
     * 显示 {@code OFFLINE} 会让用户以为「服务器挂了」。
     */
    public void invalidateOnlineStatus() {
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    // ────────────────────────────────────────────────────────────
    // 主机密钥：**绝不静默更新**
    // ────────────────────────────────────────────────────────────

    /**
     * 观察一次主机密钥（连接时调用）。
     *
     * <p><strong>三种结果</strong>：
     * <ol>
     *   <li>尚未记录过 → <strong>记录它</strong>（TOFU 的「首次接受」），返回 {@code false}；</li>
     *   <li>与已记录的<strong>相同</strong> → 什么都不做，返回 {@code false}；</li>
     *   <li>与已记录的<strong>不同</strong> → <strong>抛错，且不改任何字段</strong>。</li>
     * </ol>
     *
     * <p>⚠️ <strong>第 3 种情况是本模块最要紧的一条</strong>（类注释的设计要点 2）：
     * 若这里自动接受并覆盖，{@code accept-new} 就<strong>退化为「不校验」</strong>。
     * <p>而且<strong>心跳任务也不得调用 {@link #confirmHostKeyChange}</strong> ——
     * 它只标记 {@code OFFLINE} + 发安全事件。
     *
     * @param observed 观察到的主机密钥
     * @return {@code true} 表示这是<strong>首次</strong>记录
     * @throws NexoraException 指纹与已记录的不同
     */
    public boolean observeHostKey(HostKeyFingerprint observed) {
        if (observed == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "观察到的主机密钥为空");
        }
        if (this.hostKey == null) {
            this.hostKey = observed;
            this.updatedAt = Instant.now();
            return true;
        }
        if (!this.hostKey.matches(observed)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_CHANGED,
                    "服务器主机密钥已变更（原 " + this.hostKey.display()
                            + "，现 " + observed.display() + "），连接被拒绝");
        }
        return false;
    }

    /**
     * 显式确认主机密钥变更（<strong>安全决策，需要权限点与审计</strong>）。
     *
     * <p>⚠️ 参数里的 {@code expectedFingerprint} 是<strong>防「无脑点确认」</strong>：
     * 服务端校验它与<strong>当前看到的</strong>指纹一致
     * （{@code 04-api-contract.md} §五）。
     *
     * @param observed            新的主机密钥
     * @param expectedFingerprint 用户在界面上粘贴的指纹（应与 {@code observed} 一致）
     * @param reason              变更原因（进审计）
     * @throws NexoraException 指纹不匹配 / 参数缺失
     */
    public void confirmHostKeyChange(
            HostKeyFingerprint observed, String expectedFingerprint, String reason) {
        if (observed == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥不能为空");
        }
        if (expectedFingerprint == null || expectedFingerprint.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_CHANGED,
                    "确认主机密钥变更时必须提供指纹（防止无脑确认）");
        }
        if (!observed.sha256().equals(stripPrefix(expectedFingerprint.trim()))) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_CHANGED,
                    "提供的指纹与当前观察到的不一致，拒绝确认");
        }
        if (reason == null || reason.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_CHANGED, "确认主机密钥变更必须说明原因");
        }
        this.hostKey = observed;
        // ⚠️ 变更后连接状态未知（还没用新指纹连过）
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    /**
     * 去掉用户粘贴时可能带的 {@code SHA256:} 前缀。
     *
     * @param value 指纹
     * @return 纯 Base64
     */
    private static String stripPrefix(String value) {
        return value.regionMatches(true, 0, "SHA256:", 0, 7) ? value.substring(7) : value;
    }

    // ────────────────────────────────────────────────────────────
    // 基本信息变更
    // ────────────────────────────────────────────────────────────

    /**
     * 改地址与端口。
     *
     * <p>⚠️ <strong>会清空主机密钥信任并把在线状态打回 {@code UNKNOWN}</strong>。
     * <p>理由：新地址的指纹大概率不同，
     * 而<strong>沿用旧指纹去连一个新地址，等于跳过了主机密钥校验</strong>。
     * <p>响应里带 {@code hostKeyReset: true} 让前端提示用户
     * （{@code 04-api-contract.md} §2.5）。
     *
     * @param newHost 新地址
     * @param newPort 新端口
     */
    public void changeHost(HostAddress newHost, SshPort newPort) {
        this.host = requireHost(newHost);
        this.port = newPort == null ? this.port : newPort;
        this.hostKey = null;
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    /**
     * 改名称。
     *
     * @param newName 新名称
     */
    public void rename(ServerName newName) {
        this.name = requireName(newName);
        this.updatedAt = Instant.now();
    }

    /**
     * 改 SSH 用户。
     *
     * <p>⚠️ <strong>不改主机密钥信任</strong>：用户变了但机器没变，
     * 指纹仍有效。但会把在线状态打回 {@code UNKNOWN}
     * （换用户后还没连过）。
     *
     * @param newUser 新用户
     */
    public void changeSshUser(SshUser newUser) {
        this.sshUser = requireUser(newUser);
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    /**
     * 绑定 / 解绑凭据。
     *
     * @param newCredentialId 凭据标识，{@code null} 表示解绑
     */
    public void assignCredential(Long newCredentialId) {
        this.credentialId = newCredentialId;
        this.onlineStatus = OnlineStatus.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    /**
     * 改分组。
     *
     * @param newGroupId 分组标识，{@code null} 表示未分组
     */
    public void assignGroup(Long newGroupId) {
        this.groupId = newGroupId;
        this.updatedAt = Instant.now();
    }

    /**
     * 改环境与描述。
     *
     * @param newEnvironment 新环境
     * @param newDescription 新描述
     */
    public void updateProfile(ServerEnvironment newEnvironment, String newDescription) {
        if (newEnvironment != null) {
            this.environment = newEnvironment;
        }
        this.description = normalizeDescription(newDescription);
        this.updatedAt = Instant.now();
    }

    /**
     * 更新资产元数据（内网 IP / 云厂商 / 地域 / 负责人）。
     *
     * @param newPrivateIp     内网 IP
     * @param newCloudProvider 云厂商
     * @param newRegion        地域
     * @param newOwnerName     负责人
     */
    public void updateMetadata(
            String newPrivateIp, String newCloudProvider, String newRegion, String newOwnerName) {
        this.privateIp = normalizeMetadata(newPrivateIp, "内网 IP");
        this.cloudProvider = normalizeMetadata(newCloudProvider, "云厂商");
        this.region = normalizeMetadata(newRegion, "地域");
        this.ownerName = normalizeMetadata(newOwnerName, "负责人");
        this.updatedAt = Instant.now();
    }

    /**
     * 更新 OS 信息（心跳时刷新）。
     *
     * @param newOsInfo OS 信息的 jsonb 字符串
     */
    public void updateOsInfo(String newOsInfo) {
        this.osInfo = newOsInfo;
        this.updatedAt = Instant.now();
    }

    /**
     * 软删除。
     *
     * @param at 删除时间
     */
    public void softDelete(Instant at) {
        this.deletedAt = at == null ? Instant.now() : at;
        this.updatedAt = this.deletedAt;
    }

    /**
     * 是否已删除。
     *
     * @return {@code true} 表示已软删除
     */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /**
     * 是否已配置凭据。
     *
     * <p>未配置凭据的服务器<strong>无法连接</strong>，
     * 界面据此提示「尚未配置凭据」。
     *
     * @return {@code true} 表示已配置
     */
    public boolean hasCredential() {
        return credentialId != null;
    }

    /**
     * 校验名称。
     *
     * @param name 名称
     * @return 名称
     */
    private static ServerName requireName(ServerName name) {
        if (name == null) {
            throw new NexoraException(ServerErrorCode.SERVER_NAME_REQUIRED, "服务器名称不能为空");
        }
        return name;
    }

    /**
     * 校验地址。
     *
     * @param host 地址
     * @return 地址
     */
    private static HostAddress requireHost(HostAddress host) {
        if (host == null) {
            throw new NexoraException(ServerErrorCode.SERVER_HOST_INVALID, "服务器地址不能为空");
        }
        return host;
    }

    /**
     * 校验用户。
     *
     * @param sshUser 用户
     * @return 用户
     */
    private static SshUser requireUser(SshUser sshUser) {
        if (sshUser == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_SSH_USER_INVALID, "SSH 用户名不能为空");
        }
        return sshUser;
    }

    /**
     * 归一化描述。
     *
     * @param description 描述
     * @return 归一化结果
     */
    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.length() > DESCRIPTION_MAX) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NAME_TOO_LONG,
                    "服务器描述不能超过 " + DESCRIPTION_MAX + " 个字符");
        }
        return trimmed;
    }

    /**
     * 归一化资产元数据字段。
     *
     * @param value 字段值
     * @param label 字段名
     * @return 归一化结果
     */
    private static String normalizeMetadata(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > METADATA_MAX) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NAME_TOO_LONG,
                    label + "不能超过 " + METADATA_MAX + " 个字符");
        }
        return trimmed;
    }

    // ────────────────────────────────────────────────────────────
    // 访问器
    // ────────────────────────────────────────────────────────────

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long id() {
        return id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 取名称。
     *
     * @return 名称
     */
    public ServerName name() {
        return name;
    }

    /**
     * 取地址。
     *
     * @return 地址
     */
    public HostAddress host() {
        return host;
    }

    /**
     * 取端口。
     *
     * @return 端口
     */
    public SshPort port() {
        return port;
    }

    /**
     * 取 SSH 用户。
     *
     * @return 用户
     */
    public SshUser sshUser() {
        return sshUser;
    }

    /**
     * 取凭据标识。
     *
     * @return 凭据标识，可能为 {@code null}
     */
    public Long credentialId() {
        return credentialId;
    }

    /**
     * 取分组标识。
     *
     * @return 分组标识，可能为 {@code null}
     */
    public Long groupId() {
        return groupId;
    }

    /**
     * 取环境。
     *
     * @return 环境
     */
    public ServerEnvironment environment() {
        return environment;
    }

    /**
     * 取描述。
     *
     * @return 描述
     */
    public String description() {
        return description;
    }

    /**
     * 取内网 IP。
     *
     * @return 内网 IP
     */
    public String privateIp() {
        return privateIp;
    }

    /**
     * 取云厂商。
     *
     * @return 云厂商
     */
    public String cloudProvider() {
        return cloudProvider;
    }

    /**
     * 取地域。
     *
     * @return 地域
     */
    public String region() {
        return region;
    }

    /**
     * 取负责人。
     *
     * @return 负责人
     */
    public String ownerName() {
        return ownerName;
    }

    /**
     * 取在线状态。
     *
     * @return 在线状态
     */
    public OnlineStatus onlineStatus() {
        return onlineStatus;
    }

    /**
     * 取最近心跳时间。
     *
     * @return 最近心跳时间，可能为 {@code null}
     */
    public Instant lastSeenAt() {
        return lastSeenAt;
    }

    /**
     * 取主机密钥。
     *
     * @return 主机密钥，可能为 {@code null}（尚未连接过）
     */
    public HostKeyFingerprint hostKey() {
        return hostKey;
    }

    /**
     * 取 OS 信息。
     *
     * @return OS 信息，可能为 {@code null}
     */
    public String osInfo() {
        return osInfo;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 取删除时间。
     *
     * @return 删除时间，可能为 {@code null}
     */
    public Instant deletedAt() {
        return deletedAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
    }
}
