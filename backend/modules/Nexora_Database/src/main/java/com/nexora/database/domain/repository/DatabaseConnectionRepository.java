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
 *
 * <h2>⚠️ 创建是「预取主键 + 以预取主键插入」两件套（不是普通 {@code insert}）</h2>
 * <p>连接与凭据是<strong>互相非空引用</strong>的两行（{@code connection.credential_id}
 * 与 {@code credential.connection_id} 都 NOT NULL 且 {@code > 0}），同一事务内必须先把
 * 一方的 id 定下来。取法：{@link #reserveNextId()} 从序列预取连接主键 →
 * 先建凭据（其 {@code connection_id} = 预取到的值）→
 * {@link #insertWithReservedId} 以预取主键插入连接（{@code credential_id} = 凭据的真实 id）。
 * 两步都在同一事务里；预取走 {@code nextval}（**非事务性**，回滚只会浪费一个序号，不会造出悬空引用）。
 */
public interface DatabaseConnectionRepository {

    /**
     * 预取下一个连接主键（{@code nextval}）—— ⚠️ 双引用创建流程的**第一步**（见类注释）。
     *
     * @return 预取的标识（保证全局唯一、不回滚）
     */
    long reserveNextId();

    /**
     * 以预取的主键插入（回填库生成字段）—— ⚠️ 双引用创建流程的**第三步**（见类注释）。
     *
     * @param connection 连接（未持久化）
     * @param reservedId {@link #reserveNextId()} 预取到的标识
     * @return 带标识的连接
     */
    DatabaseConnection insertWithReservedId(DatabaseConnection connection, long reservedId);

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
