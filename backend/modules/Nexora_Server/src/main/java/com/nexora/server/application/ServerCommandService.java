package com.nexora.server.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.application.command.CreateServerCommand;
import com.nexora.server.application.command.DeleteServerCommand;
import com.nexora.server.application.command.UpdateServerCommand;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.event.ServerDeletedEvent;
import com.nexora.server.domain.event.ServerRegisteredEvent;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerEnvironment;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.repository.ServerTagLinkRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器命令服务（登记 / 更新 / 删除 / 绑定凭据 / 改分组）。
 *
 * <h2>⚠️ 顺序固定：持久化 → 发事件 → 写审计</h2>
 * <p>与 {@code 06-event-contract.md} §3.4 逐字一致。
 * <p>若先发事件，订阅方可能在数据还没落库时就收到了通知 ——
 * 于是它处理了一条<strong>不存在</strong>的服务器。
 *
 * <h2>⚠️ 本类<u>不做</u>权限判定</h2>
 * <p>权限点由 Web 层的 {@code @RequiresPermission} 拦；
 * 租户与操作人由 {@link ServerAccessGuard} 给。
 * 三层各司其职，混在一起会让「403 还是 404」不可预测。
 */
@Service("serverCommandService")
public class ServerCommandService {

    private final ServerAccessGuard guard;
    private final ServerRepository serverRepository;
    private final ServerTagLinkRepository tagLinkRepository;
    private final ServerWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param guard             访问守卫
     * @param serverRepository  服务器仓储
     * @param tagLinkRepository 标签关联仓储
     * @param writeSupport      写支撑
     */
    public ServerCommandService(
            ServerAccessGuard guard,
            ServerRepository serverRepository,
            ServerTagLinkRepository tagLinkRepository,
            ServerWriteSupport writeSupport) {
        this.guard = guard;
        this.serverRepository = serverRepository;
        this.tagLinkRepository = tagLinkRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 登记服务器。
     *
     * <p><strong>顺序</strong>：① 校验外键 → ② 查重名 → ③ 落库 →
     * ④ 写标签关联 → ⑤ 发事件 → ⑥ 写审计。
     * <p>⚠️ <strong>第 ④ 步必须在落库之后</strong> ——
     * 标签关联需要服务器的标识，而它由数据库生成。
     * 这也是「{@code insert} 必须回填主键」的又一处依赖。
     *
     * @param command 命令
     * @return 落库后的服务器
     * @throws NexoraException 名称重复 / 外键不存在 / 地址非法
     */
    @Transactional
    public Server create(CreateServerCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());

        // ① 外键校验（先于落库 —— 让错误信息可读，而不是等库层的外键约束报错）
        if (command.credentialId() != null) {
            guard.requireCredential(command.credentialId());
        }
        if (command.groupId() != null) {
            guard.requireGroup(command.groupId());
        }
        // ② 重名（库层 uk_server_name 是最终防线，这里给可读错误）
        if (serverRepository.existsByName(tenantId, command.name(), null)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NAME_DUPLICATED,
                    "同租户下已存在同名服务器：" + command.name());
        }

        // ③ 构造聚合（值对象在构造器里校验地址 / 用户 / 端口）
        Server server = new Server(
                tenantId,
                new ServerName(command.name()),
                new HostAddress(command.host()),
                SshPort.orDefault(command.port()),
                new SshUser(command.sshUser()),
                command.environment() == null ? ServerEnvironment.DEV : command.environment(),
                command.description());
        server.assignCredential(command.credentialId());
        server.assignGroup(command.groupId());
        server.updateMetadata(
                command.privateIp(), command.cloudProvider(), command.region(), command.ownerName());
        Server saved = serverRepository.insert(server);
        long serverId = requireId(saved);

        // ④ 标签关联（需要服务器的标识）
        if (command.tagIds() != null && !command.tagIds().isEmpty()) {
            tagLinkRepository.replaceForServer(tenantId, serverId, command.tagIds());
        }

        // ⑤ 事件（载荷不含凭据）
        writeSupport.publish(List.of(ServerRegisteredEvent.of(
                tenantId, serverId, saved.name().value(), saved.host().value(),
                saved.port().value(), saved.environment().name())));
        // ⑥ 审计
        writeSupport.audit(serverId, "server.create", false,
                "name=" + saved.name().value() + ", env=" + saved.environment().name());
        return saved;
    }

    /**
     * 更新服务器（{@code PATCH} 语义，见 {@link UpdateServerCommand}）。
     *
     * @param command 命令
     * @return 落库后的服务器
     * @throws NexoraException 不存在 / 版本冲突 / 外键不存在 / 地址非法
     */
    @Transactional
    public Server update(UpdateServerCommand command) {
        long tenantId = guard.tenantId();
        Server server = guard.requireServer(command.serverId());
        writeSupport.requireVersion(server, command.version());

        // 外键校验
        if (command.credentialId() != null) {
            guard.requireCredential(command.credentialId());
        }
        if (command.groupId() != null) {
            guard.requireGroup(command.groupId());
        }
        // 改名要查重（排除自己）
        if (command.name() != null
                && serverRepository.existsByName(tenantId, command.name(), server.id())) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NAME_DUPLICATED,
                    "同租户下已存在同名服务器：" + command.name());
        }

        // ⚠️ 地址与端口一起改 —— 它们共同决定「连到哪里」
        if (command.host() != null || command.port() != null) {
            server.changeHost(
                    new HostAddress(command.host() == null ? server.host().value() : command.host()),
                    command.port() == null ? null : new SshPort(command.port()));
        }
        if (command.name() != null) {
            server.rename(new ServerName(command.name()));
        }
        if (command.sshUser() != null) {
            server.changeSshUser(new SshUser(command.sshUser()));
        }
        applyCredentialPatch(server, command);
        applyGroupPatch(server, command);
        if (command.environment() != null || command.description() != null
                || Boolean.TRUE.equals(command.clearDescription())) {
            server.updateProfile(
                    command.environment(),
                    Boolean.TRUE.equals(command.clearDescription()) ? null : command.description());
        }
        applyMetadataPatch(server, command);

        Server saved = writeSupport.persist(server, command.version(), List.of());
        writeSupport.audit(requireId(saved), "server.update", false, describePatch(command));
        return saved;
    }

    /**
     * 删除服务器（软删除，{@code PROD} 需二次确认）。
     *
     * @param command 命令
     * @throws NexoraException 不存在 / 未确认 / 版本冲突
     */
    @Transactional
    public void delete(DeleteServerCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        Server server = guard.requireServer(command.serverId());
        // ⚠️ 先校验版本，再要求确认 —— 顺序反了会让「拿着过期数据的人」
        //    先被要求确认一次，确认完再收到 409（白确认一次）
        writeSupport.requireVersion(server, command.version());

        // ⚠️ PROD 环境必须二次确认（02-domain-model 不变式 #5）
        //    前端确认框不是安全边界 —— 服务端必须自己判
        if (server.environment().isProduction()) {
            CommandSupport.requireConfirmed(command.confirmed(), "删除生产环境服务器");
        }

        Instant now = Instant.now();
        boolean deleted = serverRepository.softDelete(
                tenantId, command.serverId(), command.version(), now, operator);
        if (!deleted) {
            throw writeSupport.concurrent(server.version(), server.onlineStatus().name());
        }

        writeSupport.publish(List.of(ServerDeletedEvent.of(
                tenantId, command.serverId(), server.name().value())));
        writeSupport.audit(command.serverId(), "server.delete", true,
                "name=" + server.name().value() + ", env=" + server.environment().name());
    }

    /**
     * 绑定 / 解绑凭据。
     *
     * @param serverId     服务器标识
     * @param credentialId 凭据标识，{@code null} 表示解绑
     * @param version      乐观锁版本（**必填**；缺了是 400 而不是 409，见 ServerWriteSupport#requireVersion）
     * @return 落库后的服务器
     */
    @Transactional
    public Server assignCredential(long serverId, Long credentialId, Long version) {
        Server server = guard.requireServer(serverId);
        writeSupport.requireVersion(server, version);
        if (credentialId != null) {
            guard.requireCredential(credentialId);
        }
        server.assignCredential(credentialId);
        Server saved = writeSupport.persist(server, version, List.of());
        writeSupport.audit(serverId, "server.credential.assign", false,
                credentialId == null ? "credentialId=null" : "credentialId=" + credentialId);
        return saved;
    }

    /**
     * 改分组。
     *
     * @param serverId 服务器标识
     * @param groupId  分组标识，{@code null} 表示未分组
     * @param version  乐观锁版本（**必填**；缺了是 400 而不是 409，见 ServerWriteSupport#requireVersion）
     * @return 落库后的服务器
     */
    @Transactional
    public Server assignGroup(long serverId, Long groupId, Long version) {
        Server server = guard.requireServer(serverId);
        writeSupport.requireVersion(server, version);
        if (groupId != null) {
            guard.requireGroup(groupId);
        }
        server.assignGroup(groupId);
        Server saved = writeSupport.persist(server, version, List.of());
        writeSupport.audit(serverId, "server.group.assign", false,
                groupId == null ? "groupId=null" : "groupId=" + groupId);
        return saved;
    }

    /**
     * 整体替换某服务器的标签。
     *
     * @param serverId 服务器标识
     * @param tagIds   标签标识（空表示清空）
     */
    @Transactional
    public void replaceTags(long serverId, List<Long> tagIds) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        tagLinkRepository.replaceForServer(tenantId, serverId, tagIds == null ? List.of() : tagIds);
        writeSupport.audit(serverId, "server.tag.replace", false,
                "count=" + (tagIds == null ? 0 : tagIds.size()));
    }

    /**
     * 应用凭据的 {@code PATCH} 补丁（**三分支：不改 / 改 / 解绑**）。
     *
     * @param server  服务器（就地修改）
     * @param command 命令
     */
    private static void applyCredentialPatch(Server server, UpdateServerCommand command) {
        if (Boolean.TRUE.equals(command.clearCredential())) {
            server.assignCredential(null);
        } else if (command.credentialId() != null) {
            server.assignCredential(command.credentialId());
        }
    }

    /**
     * 应用分组的 {@code PATCH} 补丁（**三分支：不改 / 改 / 清空**）。
     *
     * @param server  服务器（就地修改）
     * @param command 命令
     */
    private static void applyGroupPatch(Server server, UpdateServerCommand command) {
        if (Boolean.TRUE.equals(command.clearGroup())) {
            server.assignGroup(null);
        } else if (command.groupId() != null) {
            server.assignGroup(command.groupId());
        }
    }

    /**
     * 应用资产元数据的 {@code PATCH} 补丁（**三分支：不改 / 改 / 清空**）。
     *
     * @param server  服务器
     * @param command 命令
     */
    private static void applyMetadataPatch(Server server, UpdateServerCommand command) {
        boolean touched = command.privateIp() != null || Boolean.TRUE.equals(command.clearPrivateIp())
                || command.cloudProvider() != null || Boolean.TRUE.equals(command.clearCloudProvider())
                || command.region() != null || Boolean.TRUE.equals(command.clearRegion())
                || command.ownerName() != null || Boolean.TRUE.equals(command.clearOwnerName());
        if (!touched) {
            return;
        }
        server.updateMetadata(
                resolveOptionalString(server.privateIp(), command.privateIp(), command.clearPrivateIp()),
                resolveOptionalString(
                        server.cloudProvider(), command.cloudProvider(), command.clearCloudProvider()),
                resolveOptionalString(server.region(), command.region(), command.clearRegion()),
                resolveOptionalString(server.ownerName(), command.ownerName(), command.clearOwnerName()));
    }

    /**
     * 解析可选字符串字段的三分支补丁值。
     *
     * @param current 当前值
     * @param next    新值
     * @param clear   是否清空
     * @return 解析后的值
     */
    private static String resolveOptionalString(String current, String next, Boolean clear) {
        if (Boolean.TRUE.equals(clear)) {
            return null;
        }
        return next != null ? next : current;
    }

    /**
     * 生成更新操作的审计明细（**只列改了哪些字段，不含值**）。
     *
     * <p>⚠️ 不含字段值：描述里可能有内部信息，而地址是**基础设施信息**。
     * 审计只需要「谁在什么时候改了哪些字段」。
     *
     * @param command 命令
     * @return 明细串
     */
    private static String describePatch(UpdateServerCommand command) {
        StringBuilder builder = new StringBuilder("fields=");
        appendIf(builder, command.name() != null, "name");
        appendIf(builder, command.host() != null, "host");
        appendIf(builder, command.port() != null, "port");
        appendIf(builder, command.sshUser() != null, "sshUser");
        appendIf(builder, command.credentialId() != null, "credential");
        appendIf(builder, Boolean.TRUE.equals(command.clearCredential()), "credential:clear");
        appendIf(builder, command.groupId() != null, "group");
        appendIf(builder, Boolean.TRUE.equals(command.clearGroup()), "group:clear");
        appendIf(builder, command.environment() != null, "environment");
        appendIf(builder, command.description() != null, "description");
        appendIf(builder, Boolean.TRUE.equals(command.clearDescription()), "description:clear");
        appendIf(builder, command.privateIp() != null, "privateIp");
        appendIf(builder, Boolean.TRUE.equals(command.clearPrivateIp()), "privateIp:clear");
        appendIf(builder, command.cloudProvider() != null, "cloudProvider");
        appendIf(builder, Boolean.TRUE.equals(command.clearCloudProvider()), "cloudProvider:clear");
        appendIf(builder, command.region() != null, "region");
        appendIf(builder, Boolean.TRUE.equals(command.clearRegion()), "region:clear");
        appendIf(builder, command.ownerName() != null, "ownerName");
        appendIf(builder, Boolean.TRUE.equals(command.clearOwnerName()), "ownerName:clear");
        return builder.toString();
    }

    /**
     * 条件追加一个字段名。
     *
     * @param builder 串构造器
     * @param condition 是否追加
     * @param name    字段名
     */
    private static void appendIf(StringBuilder builder, boolean condition, String name) {
        if (condition) {
            builder.append(name).append(',');
        }
    }

    /**
     * 取聚合的标识（**落库后必非空**）。
     *
     * @param server 服务器
     * @return 标识
     * @throws NexoraException 标识为空（说明仓储的 insert 没回填主键）
     */
    private static long requireId(Server server) {
        if (server.id() == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NOT_FOUND,
                    "服务器落库后没有标识 —— 仓储的 insert 必须回填主键");
        }
        return server.id();
    }
}
