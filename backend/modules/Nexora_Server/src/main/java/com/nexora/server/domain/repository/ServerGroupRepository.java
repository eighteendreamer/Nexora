package com.nexora.server.domain.repository;

import com.nexora.server.domain.model.ServerGroup;
import java.util.List;
import java.util.Optional;

/**
 * 服务器分组仓储（<strong>平铺，无层级</strong> —— {@code 00-scope.md} D5）。
 */
public interface ServerGroupRepository {

    /**
     * 按标识查。
     *
     * @param tenantId 租户标识
     * @param id       分组标识
     * @return 分组，不存在时为空
     */
    Optional<ServerGroup> findById(long tenantId, long id);

    /**
     * 查全部（按 {@code sortOrder} 排序）。
     *
     * @param tenantId 租户标识
     * @return 分组列表
     */
    List<ServerGroup> findAll(long tenantId);

    /**
     * 新增。
     *
     * @param group 分组
     * @return 落库后的分组（<strong>含生成的主键</strong>）
     */
    ServerGroup insert(ServerGroup group);

    /**
     * 乐观锁更新（{@code version} 从聚合自身读取）。
     *
     * @param group 分组
     * @return 落库后的分组；版本不匹配时为空
     */
    Optional<ServerGroup> updateWithVersion(ServerGroup group);

    /**
     * 物理删除。
     *
     * <p>⚠️ 调用方<strong>必须先用
     * {@link ServerRepository#findNamesByGroupId(long, long)} 检查组内为空</strong> ——
     * 库层<strong>没有</strong>「组非空则拒删」的外键约束
     * （{@code ON DELETE} 默认是 {@code NO ACTION}，但它拦的是
     * 「有服务器引用」而不是「业务上不该删」）。
     *
     * @param tenantId        租户标识
     * @param id              分组标识
     * @param expectedVersion 期望的版本
     * @return {@code true} 表示成功；{@code false} 表示版本不匹配
     */
    boolean delete(long tenantId, long id, long expectedVersion);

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
