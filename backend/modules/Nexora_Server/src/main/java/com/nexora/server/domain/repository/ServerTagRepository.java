package com.nexora.server.domain.repository;

import com.nexora.server.domain.model.ServerTag;
import java.util.List;
import java.util.Optional;

/**
 * 服务器标签仓储（<strong>独立于 M06 的 {@code project_label}</strong> —— {@code 00-scope.md} D6）。
 */
public interface ServerTagRepository {

    /**
     * 按标识查。
     *
     * @param tenantId 租户标识
     * @param id       标签标识
     * @return 标签，不存在时为空
     */
    Optional<ServerTag> findById(long tenantId, long id);

    /**
     * 查全部（按 {@code sortOrder} 排序）。
     *
     * @param tenantId 租户标识
     * @return 标签列表
     */
    List<ServerTag> findAll(long tenantId);

    /**
     * 新增。
     *
     * @param tag 标签
     * @return 落库后的标签（<strong>含生成的主键</strong>）
     */
    ServerTag insert(ServerTag tag);

    /**
     * 更新。
     *
     * @param tag 标签
     * @return 落库后的标签
     */
    ServerTag update(ServerTag tag);

    /**
     * 物理删除。
     *
     * <p>⚠️ 关联行由库层的 {@code ON DELETE CASCADE} 一并删除 ——
     * 这与 M06 的「删标签时不动 M09 的引用」<strong>不同</strong>：
     * 本模块的标签与关联都在同一模块内，因此可以级联。
     *
     * @param tenantId 租户标识
     * @param id       标签标识
     */
    void delete(long tenantId, long id);

    /**
     * 名称是否已存在。
     *
     * @param tenantId  租户标识
     * @param name      名称
     * @param excludeId 排除的标识
     * @return {@code true} 表示已存在
     */
    boolean existsByName(long tenantId, String name, Long excludeId);
}
