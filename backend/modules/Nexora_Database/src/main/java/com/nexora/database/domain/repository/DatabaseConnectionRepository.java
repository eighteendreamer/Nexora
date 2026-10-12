package com.nexora.database.domain.repository;

import com.nexora.database.domain.model.ConnectionName;
import com.nexora.database.domain.model.DatabaseConnection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 数据库连接仓储（{@code 02} §3.5；软删语义）。
 *
 * <p>⚠️ 三条与全平台同源的纪律：
 * <ol>
 *   <li>{@code insert} 必须返回<strong>带数据库生成标识</strong>的对象（M09 抓到过 3 处违反）；</li>
 *   <li>乐观锁更新走 {@link #updateWithVersion}（版本递增**只在实现一处**）；</li>
 *   <li>所有查询都带 {@code tenantId}，且<strong>没有「不带租户」的重载</strong>
 *       （软删行一律不可见——{@code deleted_at IS NULL}）。</li>
 * </ol>
 */
public interface DatabaseConnectionRepository {

    /**
     * 插入（回填主键与库生成字段）。
     *
     * @param connection 连接（未持久化）
     * @return 带标识的连接
     */
    DatabaseConnection insert(DatabaseConnection connection);

    /**
     * 按标识查（**未软删**）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 连接
     */
    Optional<DatabaseConnection> findById(long tenantId, long id);

    /**
     * 按名称查（**未软删**）——创建/改名的重名检查用。
     *
     * @param tenantId 租户
     * @param name     名称
     * @return 连接
     */
    Optional<DatabaseConnection> findByName(long tenantId, ConnectionName name);

    /**
     * 分页列表（按 id 升序）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<DatabaseConnection> findPage(long tenantId, int offset, int limit);

    /**
     * 计数（与 {@link #findPage} 同口径）。
     *
     * @param tenantId 租户
     * @return 总数
     */
    long count(long tenantId);

    /**
     * 乐观锁更新（{@code WHERE version = 期望}；冲突返回空）。
     *
     * @param connection 连接（{@code id} 与 {@code version} 必填）
     * @return 更新后的连接；冲突为空
     */
    Optional<DatabaseConnection> updateWithVersion(DatabaseConnection connection);

    /**
     * 软删（乐观锁；{@code deleted_at} 置位——部分唯一索引同时释放名字）。
     *
     * @param tenantId        租户
     * @param id              标识
     * @param expectedVersion 期望版本
     * @param at              删除时间
     * @param operator        操作者
     * @return 是否删除成功（{@code false} = 版本冲突或不存在）
     */
    boolean softDelete(long tenantId, long id, long expectedVersion, Instant at, String operator);
}
