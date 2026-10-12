package com.nexora.log.domain.repository;

import com.nexora.log.domain.model.LogSource;
import java.util.List;
import java.util.Optional;

/**
 * 日志源仓储。
 *
 * <p>⚠️ <strong>用户路径的方法全部带 {@code tenantId}</strong>（租户隔离）；
 * 仅 {@link #findAllEnabled()} 是<strong>定时任务的跨租户</strong>查询
 * （方法名里的 {@code AllEnabled} 就是它的警示牌 —— 照 M10
 * {@code findHeartbeatBatch} 的同一手法）。
 */
public interface LogSourceRepository {

    /**
     * 插入（返回**带数据库生成标识**的对象 —— 调用方拿它要能继续干活）。
     *
     * @param source 源（{@code id} 为空）
     * @return 落库后的源
     * @throws com.nexora.core.common.exception.NexoraException 名称重复（409
     *     {@code LOG_SOURCE_NAME_DUPLICATE}；由适配器翻译唯一约束冲突）
     */
    LogSource insert(LogSource source);

    /**
     * 按标识查（**带租户** —— 别人的源一律查不到）。
     *
     * @param tenantId 租户标识
     * @param sourceId 源标识
     * @return 源
     */
    Optional<LogSource> findById(long tenantId, long sourceId);

    /**
     * 批量查（检索结果补 {@code sourceName} —— 一次查询，不是 N+1）。
     *
     * @param tenantId  租户标识
     * @param sourceIds 源标识集合
     * @return 源 id → 源（**查不到的 id 不在 map 里**）
     */
    java.util.Map<Long, LogSource> findByIds(long tenantId, java.util.Collection<Long> sourceIds);

    /**
     * 乐观锁更新（{@code version} 不匹配时返回空）。
     *
     * @param source 源（{@code version} = 期望的旧版本）
     * @return 落库后的源
     */
    Optional<LogSource> updateWithVersion(LogSource source);

    /**
     * 列表（可选按服务器过滤，按 id 升序）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器过滤（可空 = 全部）
     * @param offset   偏移
     * @param limit    条数
     * @return 源清单
     */
    List<LogSource> findPage(long tenantId, Long serverId, int offset, int limit);

    /**
     * 计数（与 {@link #findPage} 同参数口径）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器过滤（可空）
     * @return 总数
     */
    long count(long tenantId, Long serverId);

    /**
     * <strong>定时任务用</strong>：全部启用的源（跨租户）。
     *
     * <p>⚠️ 采集轮按 {@code server_id} 分组后装复合命令 —— 分组在应用层做
     * （v1 的源是配置级规模，几百到几千行）。
     *
     * @return 启用的源
     */
    List<LogSource> findAllEnabled();
}
