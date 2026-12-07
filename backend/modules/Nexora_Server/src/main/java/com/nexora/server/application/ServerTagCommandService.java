package com.nexora.server.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.application.command.CreateServerTagCommand;
import com.nexora.server.application.command.DeleteServerTagCommand;
import com.nexora.server.application.command.UpdateServerTagCommand;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.ServerTag;
import com.nexora.server.domain.repository.ServerTagRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器标签命令服务。
 *
 * <h2>⚠️ 标签<u>没有</u>乐观锁</h2>
 * <p>库层的 {@code server_tag} 表<strong>没有 {@code version} 列</strong> ——
 * 标签是简单的配置实体（名字 + 颜色 + 排序），
 * 而「两个人同时改一个标签名」的后果是「后写的生效」，
 * 不会造成数据损坏（与服务器的 {@code version} 场景不同）。
 * <p>因此本类的命令<strong>不带 {@code version}</strong>。
 *
 * <h2>⚠️ 删除会级联删关联行</h2>
 * <p>与 M06 的「删标签不动 M09 的引用」刻意不同：
 * 本模块的标签与关联<strong>都在 M10 内部</strong>，
 * 因此库层的 {@code ON DELETE CASCADE} 会一并删除关联 ——
 * <strong>不会留下悬空引用</strong>。
 */
@Service("serverTagCommandService")
public class ServerTagCommandService {

    private final ServerAccessGuard guard;
    private final ServerTagRepository tagRepository;
    private final ServerWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param guard          访问守卫
     * @param tagRepository  标签仓储
     * @param writeSupport   写支撑
     */
    public ServerTagCommandService(
            ServerAccessGuard guard,
            ServerTagRepository tagRepository,
            ServerWriteSupport writeSupport) {
        this.guard = guard;
        this.tagRepository = tagRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建标签。
     *
     * @param command 命令
     * @return 落库后的标签
     * @throws NexoraException 名称重复 / 颜色格式非法
     */
    @Transactional
    public ServerTag create(CreateServerTagCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        if (tagRepository.existsByName(tenantId, command.name(), null)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_NAME_DUPLICATED,
                    "同租户下已存在同名标签：" + command.name());
        }
        ServerTag tag = new ServerTag(
                tenantId,
                command.name(),
                command.color(),
                command.sortOrder() == null ? 0 : command.sortOrder());
        ServerTag saved = tagRepository.insert(tag);
        writeSupport.audit(requireId(saved), "server.tag.create", false,
                "name=" + saved.name());
        return saved;
    }

    /**
     * 更新标签。
     *
     * @param command 命令
     * @return 落库后的标签
     * @throws NexoraException 不存在 / 名称重复 / 颜色格式非法
     */
    @Transactional
    public ServerTag update(UpdateServerTagCommand command) {
        long tenantId = guard.tenantId();
        ServerTag tag = tagRepository.findById(tenantId, command.tagId())
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_TAG_NOT_FOUND, "服务器标签不存在：" + command.tagId()));

        if (command.name() != null
                && tagRepository.existsByName(tenantId, command.name(), tag.id())) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_NAME_DUPLICATED,
                    "同租户下已存在同名标签：" + command.name());
        }

        String nextName = command.name() == null ? tag.name() : command.name();
        // ⚠️ 颜色：`null` 表示「不改」；**空串**表示「清空」
        //    与 description 的 clearXxx 不同 —— 颜色的「空」是**合法的业务状态**
        //    （标签可以没有颜色），因此不需要额外的 clear 标志。
        String nextColor = command.color() == null ? tag.color() : command.color();

        // ⚠️ 在**同一个聚合实例上**改完所有字段，再落库**一次**
        //    第一版这里调了两次 update（第一次的 ServerTag 还没有 id），
        //    且 sortOrder 根本没被应用 —— 已修正。
        tag.update(nextName, nextColor);
        if (command.sortOrder() != null) {
            tag.reorder(command.sortOrder());
        }
        ServerTag persisted = tagRepository.update(tag);
        writeSupport.audit(requireId(persisted), "server.tag.update", false,
                "name=" + persisted.name());
        return persisted;
    }

    /**
     * 删除标签（**级联删关联行**）。
     *
     * @param command 命令
     * @throws NexoraException 不存在 / 未确认
     */
    @Transactional
    public void delete(DeleteServerTagCommand command) {
        long tenantId = guard.tenantId();
        CommandSupport.requireConfirmed(command.confirmed(), "删除服务器标签");
        ServerTag tag = tagRepository.findById(tenantId, command.tagId())
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_TAG_NOT_FOUND, "服务器标签不存在：" + command.tagId()));

        tagRepository.delete(tenantId, command.tagId());
        writeSupport.audit(command.tagId(), "server.tag.delete", true, "name=" + tag.name());
    }

    /**
     * 取聚合的标识（**落库后必非空**）。
     *
     * @param tag 标签
     * @return 标识
     * @throws NexoraException 标识为空（说明仓储的 insert 没回填主键）
     */
    private static long requireId(ServerTag tag) {
        if (tag.id() == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_NOT_FOUND,
                    "标签落库后没有标识 —— 仓储的 insert 必须回填主键");
        }
        return tag.id();
    }
}
