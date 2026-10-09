package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationProvider;
import java.util.Optional;

/**
 * Provider 仓储（{@code 03-database-design.md}）。
 *
 * <h2>⚠️ 不提供物理 {@code delete}</h2>
 * <p>历史投递行的 {@code provider_code} 指向本表 —— 删掉会让引用<strong>悬空</strong>，
 * 而「当时是通过谁发的」正是投递日志要回答的问题（{@code 04} §六）。
 */
public interface NotificationProviderRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       Provider 标识
     * @return Provider，不存在时为空
     */
    Optional<NotificationProvider> findById(long tenantId, long id);

    /**
     * 找出某个渠道上<strong>可直接使用</strong>的 Provider。
     *
     * <p>⚠️ 「可用」= {@code enabled} 且 {@code credentialRef} 已配
     * （{@link NotificationProvider#usable()}）—— 否则会选出一个
     * <strong>注定失败</strong>的 Provider，而失败要到投递时才暴露。
     *
     * <p>⚠️ 返回 {@code Optional} 而不是列表：投递时<strong>只用一个</strong> Provider
     * （多 Provider 的负载均衡不在本模块范围内，{@code 00-scope}）。
     *
     * @param tenantId 租户标识
     * @param channel  渠道（<strong>不得为 {@code IN_APP}</strong>）
     * @return 可用 Provider，没有时为空
     */
    Optional<NotificationProvider> findUsableByChannel(long tenantId, NotificationChannel channel);

    /**
     * 列表查询（<strong>不含凭据</strong> —— 见 {@code 04} §2.5）。
     *
     * @param tenantId 租户标识
     * @param channel  渠道过滤，{@code null} 表示全部
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    PageSlice<NotificationProvider> list(long tenantId, NotificationChannel channel, int page, int pageSize);

    /**
     * 插入并回填主键（{@code MEMORY.md} 2.11）。
     *
     * @param provider 新 Provider（{@code id} 为 {@code null}）
     * @return 带主键的 Provider
     */
    NotificationProvider insert(NotificationProvider provider);

    /**
     * 乐观锁更新。
     *
     * @param provider 带当前 {@code version} 的 Provider
     * @return 更新后的 Provider；版本不匹配时为空
     */
    Optional<NotificationProvider> updateWithVersion(NotificationProvider provider);
}
