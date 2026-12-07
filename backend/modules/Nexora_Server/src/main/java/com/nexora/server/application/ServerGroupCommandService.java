package com.nexora.server.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.application.command.CreateServerGroupCommand;
import com.nexora.server.application.command.DeleteServerGroupCommand;
import com.nexora.server.application.command.UpdateServerGroupCommand;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.ServerGroup;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.repository.ServerGroupRepository;
import com.nexora.server.domain.repository.ServerRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器分组命令服务。
 *
 * <h2>⚠️ 删除是物理删除，但有<u>前置条件</u></h2>
 * <p>「组内有服务器则拒删」这条规则<strong>在聚合里</strong>
 * （{@code ServerGroup.requireRemovable}），数据由本类提供。
 * <p>为什么不靠库层的外键：外键<strong>会</strong>拦住悬空引用，
 * 但它报的是「外键约束冲突」—— 对用户不可读。
 * <p>而「先查再删」这个动作如果<strong>只写在应用层</strong>，
 * 它就变成一条<strong>可被绕过的约定</strong>。因此规则在聚合里强制。
 */
@Service("serverGroupCommandService")
public class ServerGroupCommandService {

    private final ServerAccessGuard guard;
    private final ServerGroupRepository groupRepository;
    private final ServerRepository serverRepository;
    private final ServerWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param guard            访问守卫
     * @param groupRepository  分组仓储
     * @param serverRepository 服务器仓储（查组内服务器用）
     * @param writeSupport     写支撑
     */
    public ServerGroupCommandService(
            ServerAccessGuard guard,
            ServerGroupRepository groupRepository,
            ServerRepository serverRepository,
            ServerWriteSupport writeSupport) {
        this.guard = guard;
        this.groupRepository = groupRepository;
        this.serverRepository = serverRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建分组。
     *
     * @param command 命令
     * @return 落库后的分组
     * @throws NexoraException 名称重复 / 名称非法
     */
    @Transactional
    public ServerGroup create(CreateServerGroupCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        if (groupRepository.existsByName(tenantId, command.name(), null)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NAME_DUPLICATED,
                    "同租户下已存在同名分组：" + command.name());
        }
        ServerGroup group = new ServerGroup(
                tenantId,
                new ServerName(command.name()),
                command.description(),
                command.sortOrder() == null ? 0 : command.sortOrder());
        ServerGroup saved = groupRepository.insert(group);
        writeSupport.audit(requireId(saved), "server.group.create", false,
                "name=" + saved.name().value());
        return saved;
    }

    /**
     * 更新分组。
     *
     * @param command 命令
     * @return 落库后的分组
     * @throws NexoraException 不存在 / 版本冲突 / 名称重复
     */
    @Transactional
    public ServerGroup update(UpdateServerGroupCommand command) {
        long tenantId = guard.tenantId();
        ServerGroup group = guard.requireGroup(command.groupId());
        writeSupport.requireVersion(command.version(), group.version(), "");

        if (command.name() != null
                && groupRepository.existsByName(tenantId, command.name(), group.id())) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NAME_DUPLICATED,
                    "同租户下已存在同名分组：" + command.name());
        }

        String nextName = command.name() == null ? group.name().value() : command.name();
        String nextDescription = Boolean.TRUE.equals(command.clearDescription())
                ? null
                : (command.description() == null ? group.description() : command.description());
        group.update(new ServerName(nextName), nextDescription);
        if (command.sortOrder() != null) {
            group.reorder(command.sortOrder());
        }

        ServerGroup saved = groupRepository
                .updateWithVersion(group)
                .orElseThrow(writeSupport::concurrent);
        writeSupport.audit(requireId(saved), "server.group.update", false,
                "name=" + saved.name().value());
        return saved;
    }

    /**
     * 删除分组（**组内有服务器时被拒**）。
     *
     * @param command 命令
     * @throws NexoraException 不存在 / 未确认 / 组内非空 / 版本冲突
     */
    @Transactional
    public void delete(DeleteServerGroupCommand command) {
        long tenantId = guard.tenantId();
        CommandSupport.requireConfirmed(command.confirmed(), "删除服务器分组");

        ServerGroup group = guard.requireGroup(command.groupId());
        writeSupport.requireVersion(command.version(), group.version(), "");

        // ⚠️ 前置检查：组内服务器（**返回名字** —— 错误信息要列出它们）
        List<String> names = serverRepository.findNamesByGroupId(tenantId, command.groupId());
        // 规则在聚合里强制（数据从外面给）
        group.requireRemovable(names);

        if (!groupRepository.delete(tenantId, command.groupId(), command.version())) {
            throw writeSupport.concurrent(group.version(), "");
        }
        writeSupport.audit(command.groupId(), "server.group.delete", true,
                "name=" + group.name().value());
    }

    /**
     * 取聚合的标识（**落库后必非空**）。
     *
     * @param group 分组
     * @return 标识
     * @throws NexoraException 标识为空（说明仓储的 insert 没回填主键）
     */
    private static long requireId(ServerGroup group) {
        if (group.id() == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_FOUND,
                    "分组落库后没有标识 —— 仓储的 insert 必须回填主键");
        }
        return group.id();
    }
}
