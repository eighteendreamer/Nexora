package com.nexora.server.application;

import com.nexora.server.application.query.ServerTagView;
import com.nexora.server.domain.model.ServerTag;
import com.nexora.server.domain.repository.ServerTagLinkRepository;
import com.nexora.server.domain.repository.ServerTagRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器标签查询服务。
 *
 * <p>⚠️ {@code serverCount} 是<strong>删除确认文案</strong>需要的 ——
 * 删一个标签会<strong>静默地改变多台服务器的标签集合</strong>，
 * 因此界面必须能告诉用户「会影响多少台」。
 */
@Service("serverTagQueryService")
public class ServerTagQueryService {

    private final ServerAccessGuard guard;
    private final ServerTagRepository tagRepository;
    private final ServerTagLinkRepository tagLinkRepository;

    /**
     * 构造。
     *
     * @param guard             访问守卫
     * @param tagRepository     标签仓储
     * @param tagLinkRepository 标签关联仓储（数使用数用）
     */
    public ServerTagQueryService(
            ServerAccessGuard guard,
            ServerTagRepository tagRepository,
            ServerTagLinkRepository tagLinkRepository) {
        this.guard = guard;
        this.tagRepository = tagRepository;
        this.tagLinkRepository = tagLinkRepository;
    }

    /**
     * 查全部标签。
     *
     * @return 标签列表（按 {@code sortOrder} 排序）
     */
    @Transactional(readOnly = true)
    public List<ServerTagView> list() {
        long tenantId = guard.tenantId();
        return tagRepository.findAll(tenantId).stream()
                .map(tag -> toView(tenantId, tag))
                .toList();
    }

    /**
     * 装配一个标签视图。
     *
     * @param tenantId 租户标识
     * @param tag      标签
     * @return 视图
     */
    private ServerTagView toView(long tenantId, ServerTag tag) {
        Long id = tag.id();
        long serverCount = id == null ? 0L : tagLinkRepository.countByTagId(tenantId, id);
        return new ServerTagView(
                id == null ? 0L : id,
                tag.name(),
                tag.color(),
                tag.sortOrder(),
                serverCount,
                tag.createdAt());
    }
}
