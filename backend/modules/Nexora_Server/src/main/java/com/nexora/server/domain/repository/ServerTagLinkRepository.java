package com.nexora.server.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 服务器 ↔ 标签关联仓储（<strong>整组替换</strong>）。
 */
public interface ServerTagLinkRepository {

    /**
     * 查某服务器的标签标识。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 标签标识列表
     */
    List<Long> findTagIdsByServerId(long tenantId, long serverId);

    /**
     * 批量查多台服务器的标签（<strong>避免 N+1</strong>）。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 服务器标识 → 标签标识列表
     */
    Map<Long, List<Long>> findTagIdsByServerIds(long tenantId, Collection<Long> serverIds);

    /**
     * 整组替换某服务器的标签。
     *
     * <p>⚠️ <strong>先删后插，且必须在同一事务内</strong> ——
     * 「先插后删」会让 {@code uk_server_tag_link} 在两次调用之间
     * 出现重复键冲突。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param tagIds   目标标签标识（空表示清空）
     */
    void replaceForServer(long tenantId, long serverId, Collection<Long> tagIds);

    /**
     * 统计某标签被多少台服务器使用。
     *
     * @param tenantId 租户标识
     * @param tagId    标签标识
     * @return 使用数
     */
    long countByTagId(long tenantId, long tagId);
}
