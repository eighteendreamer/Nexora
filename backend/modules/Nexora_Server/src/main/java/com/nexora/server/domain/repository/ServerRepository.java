package com.nexora.server.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.server.application.query.ServerQuery;
import com.nexora.server.domain.model.Server;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 服务器仓储。
 *
 * <p><strong>不提供物理 {@code delete}</strong>——本模块只有软删除
 * （{@code 02-domain-model.md} §2.1 的 {@code deletedAt}）。
 * 用接口的形状<strong>强制</strong>这一点：没有方法就无法调用。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据（MEMORY §2.8 的形态）。
 */
public interface ServerRepository {

    /**
     * 按标识查（带租户过滤，不含已软删除的）。
     *
     * @param tenantId 租户标识
     * @param id       服务器标识
     * @return 服务器，不存在时为空
     */
    Optional<Server> findById(long tenantId, long id);

    /**
     * 列表查询（**计数与列表用同一组条件**）。
     *
     * <p>⚠️ <strong>计数与列表必须用同一组条件</strong> ——
     * 否则会出现「列表有 3 条、总数说 10 条」。
     * M09 踩过这一条（{@code TestCaseRepositoryImpl.list} 的注释逐字记录）。
     *
     * <p>⚠️ 两次查询都要<strong>新建 wrapper</strong>：
     * {@code selectCountByQuery} 会临时改写查询列。
     *
     * @param query 查询条件（**租户是它的第一个分量**）
     * @return 分页结果
     */
    PageSlice<Server> list(ServerQuery query);

    /**
     * 批量按标识查（避免 N+1）。
     *
     * @param tenantId 租户标识
     * @param ids      标识集合
     * @return 服务器列表（缺失的标识被忽略）
     */
    List<Server> findAllByIds(long tenantId, Collection<Long> ids);

    /**
     * 新增。
     *
     * <p>⚠️ <strong>返回值必须带生成的主键</strong> —— 否则调用方拿到
     * {@code null} 的 {@code id}，而后续的「写标签关联」「写审计」会全部失败。
     * M09 交付时<strong>真的抓到过 3 处这样的缺陷</strong>。
     *
     * @param server 服务器
     * @return 落库后的服务器（含生成的主键与初始 {@code version}）
     */
    Server insert(Server server);

    /**
     * 乐观锁更新（{@code version} 从聚合自身读取）。
     *
     * <p>⚠️ <strong>返回 {@code Optional.empty()} 而不是抛异常</strong> ——
     * 「并发编辑」是<strong>正常发生的</strong>，不是异常情况
     * （与 M09 的 {@code TestCaseRepository.updateWithVersion} 同一形态）。
     * 用 {@code Optional} 强制调用方处理它。
     *
     * <p>⚠️ <strong>版本递增只能有一处定义</strong>（新版本 = 期望版本 + 1）。
     * M08 的 O-36 是这条纪律的来处：适配器与聚合各递增一次，
     * 结果「库里的 version 是 1、接口响应里的是 0」。
     *
     * @param server 服务器（{@code version} 是期望版本）
     * @return 落库后的服务器（{@code version} 已 +1）；版本不匹配时为空
     */
    Optional<Server> updateWithVersion(Server server);

    /**
     * 软删除（乐观锁）。
     *
     * @param tenantId        租户标识
     * @param id              服务器标识
     * @param expectedVersion 期望的版本
     * @param at              删除时间
     * @param operator        删除人
     * @return {@code true} 表示成功；{@code false} 表示版本不匹配
     */
    boolean softDelete(long tenantId, long id, long expectedVersion, Instant at, String operator);

    /**
     * 名称是否已存在（同租户内，排除已删除的）。
     *
     * @param tenantId 租户标识
     * @param name     名称
     * @param excludeId 要排除的标识（更新时排除自己），可为 {@code null}
     * @return {@code true} 表示已存在
     */
    boolean existsByName(long tenantId, String name, Long excludeId);

    /**
     * 查引用某凭据的服务器名（<strong>用于凭据退役的前置检查</strong>）。
     *
     * <p>⚠️ 返回<strong>名字</strong>而不是数量：错误信息里要列出它们，
     * 让用户知道先去哪几台改（{@code 02-domain-model.md} §3.3）。
     *
     * @param tenantId     租户标识
     * @param credentialId 凭据标识
     * @return 服务器名列表
     */
    List<String> findNamesByCredentialId(long tenantId, long credentialId);

    /**
     * 查引用某凭据的服务器（<strong>聚合，不是名字</strong>）。
     *
     * <p>用途：凭据轮换 / 退役后把它们打回 {@code UNKNOWN}。
     * <p>⚠️ <strong>返回聚合而不是名字</strong>：打回状态需要改聚合，
     * 而「按名字反查 id」是一个<strong>多余的往返</strong>，
     * 且名字可能重名（虽然库层唯一，但依赖它来定位是脆弱的）。
     *
     * @param tenantId     租户标识
     * @param credentialId 凭据标识
     * @return 服务器列表
     */
    List<Server> findByCredentialId(long tenantId, long credentialId);

    /**
     * 查某分组下的服务器名（<strong>用于分组删除的前置检查</strong>）。
     *
     * @param tenantId 租户标识
     * @param groupId  分组标识
     * @return 服务器名列表
     */
    List<String> findNamesByGroupId(long tenantId, long groupId);

    /**
     * 统计租户下的服务器数（不含已软删除的）。
     *
     * <p>用途：{@code ServerQueryFacade.countByTenant} 的落点。
     *
     * @param tenantId 租户标识
     * @return 服务器数
     */
    long countByTenant(long tenantId);

    /**
     * 按凭据标识统计引用数（<strong>用于界面提前禁用退役按钮</strong>）。
     *
     * @param tenantId     租户标识
     * @param credentialId 凭据标识
     * @return 引用数
     */
    long countByCredentialId(long tenantId, long credentialId);

    /**
     * 取一批服务器（<strong>跨租户</strong>，平台级心跳任务专用）。
     *
     * <h2>⚠️⚠️ 这是本仓储<u>唯一</u>不按租户过滤的方法</h2>
     * <p>心跳是<strong>平台级任务</strong>：它没有请求上下文，
     * 因此拿不到（也不该拿）某个租户。若不做成跨租户，
     * 心跳就只能服务「当前租户」—— 而它根本不在请求里。
     *
     * <p>⚠️ <strong>它的名字里带 {@code Heartbeat}</strong> 是刻意的：
     * 一个叫 {@code findAll} 的跨租户方法会被误用（有人拿它做列表查询，
     * 于是<strong>跨租户读到别人的数据且不报错</strong>）。
     * <strong>让唯一的使用场景出现在名字里</strong>，是防止它被扩散的最便宜手段。
     *
     * <p>⚠️ <strong>按 id 游标分页</strong>（不是 offset）：
     * 心跳边跑边可能新增服务器，offset 分页会<strong>漏掉或重复</strong>；
     * 游标分页在「只追加」的场景下是稳定的。
     *
     * @param afterId 只取 id 大于它的（首轮传 {@code 0}）
     * @param limit   最多返回多少条
     * @return 服务器列表（按 id 升序，不含已软删除的）
     */
    List<Server> findHeartbeatBatch(long afterId, int limit);
}
