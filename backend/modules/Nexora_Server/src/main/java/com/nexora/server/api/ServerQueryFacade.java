package com.nexora.server.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 服务器查询门面（<strong>M10 对外唯一的读契约</strong>）。
 *
 * <p>消费方：M11 Resource、M12 Monitor、M13 Log、M15 Deployment。
 * <strong>当前调用方为零</strong>（那四个模块都未交付）——
 * 因此契约测试是主要的替代质量保证。
 *
 * <h2>⚠️ 本门面<u>不提供</u>任何「取凭据」的方法</h2>
 * <p>见 {@link ServerSnapshot} 的说明：
 * 跨模块给「能做某件事的能力」，而不是给「做那件事的原料」。
 *
 * <h2>⚠️ 所有方法显式带 {@code tenantId}</h2>
 * <p>与仓储同源：不提供「不带租户」的重载 ——
 * 跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。
 */
public interface ServerQueryFacade {

    /**
     * 按标识查（带租户过滤，不含已软删除的）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 快照，不存在时为空
     */
    Optional<ServerSnapshot> findById(long tenantId, long serverId);

    /**
     * 批量按标识查（避免 N+1）。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 快照列表（缺失的标识被忽略）
     */
    List<ServerSnapshot> findByIds(long tenantId, Collection<Long> serverIds);

    /**
     * 统计租户下的服务器数。
     *
     * @param tenantId 租户标识
     * @return 服务器数
     */
    long countByTenant(long tenantId);

    /**
     * 判断某台服务器是否在线。
     *
     * <p>⚠️ 单独提供这个方法（而不是让消费方读 {@code onlineStatus} 再比较）
     * 是为了让「什么算在线」这个判断<strong>只有一处实现</strong>。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return {@code true} 仅当服务器存在且状态是 {@code ONLINE}
     */
    boolean isOnline(long tenantId, long serverId);
}
