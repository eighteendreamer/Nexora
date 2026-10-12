package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeKind;
import java.util.List;
import java.util.Optional;

/**
 * 探测项仓储（{@code 01-module-design.md} §一）。
 *
 * <h2>⚠️ 除「调度批次」外，<u>所有</u>方法都带 {@code tenantId}</h2>
 * <p>租户隔离的第一道防线是<strong>仓储签名</strong>而不是「调用方记得加条件」
 * （{@code MEMORY.md} 4.9：越权防线要<strong>独立成行</strong>，便于 {@code grep} 复核）。
 */
public interface ProbeRepository {

    /**
     * 按标识查（<strong>带租户</strong>）。
     *
     * @param tenantId 租户标识
     * @param id       探测项标识
     * @return 探测项；不存在<strong>或不属于本租户</strong>时为空
     */
    Optional<Probe> findById(long tenantId, long id);

    /**
     * 分页列出本租户的探测项。
     *
     * @param tenantId 租户标识
     * @param offset   偏移
     * @param limit    条数
     * @return 探测项
     */
    List<Probe> findPage(long tenantId, int offset, int limit);

    /**
     * 本租户的探测项总数。
     *
     * @param tenantId 租户标识
     * @return 总数
     */
    long countByTenant(long tenantId);

    /**
     * ⚠️ <strong>跨租户</strong>取一批待调度的探测项（游标分页）。
     *
     * <p>方法名里带 {@code Schedule} <strong>是刻意的</strong> ——
     * 与 M10 的 {@code findHeartbeatBatch} 同一手法：让「这是唯一一条
     * 没有请求上下文的路径」在<strong>名字上</strong>就看得见，防止被误用成普通查询。
     *
     * @param cursor 上一批的最大标识（首次传 {@code 0}）
     * @param limit  本批条数
     * @return 已启用的探测项
     */
    List<Probe> findScheduleBatch(long cursor, int limit);

    /**
     * 目标是否已存在（唯一约束的<strong>预检</strong>）。
     *
     * <p>⚠️ 它<strong>不能</strong>代替唯一索引：预检与插入之间有竞态，
     * 真正的防线是库层的 {@code uk_probe_target}（含 {@code COALESCE(server_id, 0)}）。
     * 本方法只是为了让调用方<strong>拿到一个 409 而不是一个 500</strong>。
     *
     * @param tenantId 租户标识
     * @param kind     探测类型
     * @param serverId 归属服务器（可为 {@code null}）
     * @param target   目标字符串
     * @return 已存在返回 {@code true}
     */
    boolean existsTarget(long tenantId, ProbeKind kind, Long serverId, String target);

    /**
     * 插入并<strong>回填</strong>数据库生成的标识。
     *
     * @param probe 探测项
     * @return 带标识的探测项
     */
    Probe insert(Probe probe);

    /**
     * 按乐观锁更新。
     *
     * @param probe 探测项（{@code version} 为读取时的值）
     * @return 更新后的探测项；版本冲突时为空
     */
    Optional<Probe> updateWithVersion(Probe probe);
}
