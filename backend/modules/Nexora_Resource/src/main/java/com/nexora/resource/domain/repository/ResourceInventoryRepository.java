package com.nexora.resource.domain.repository;

import com.nexora.resource.domain.model.ResourceContainerRef;
import java.util.List;
import com.nexora.resource.domain.model.ResourceInventory;
import java.time.Instant;

/**
 * 资源清单仓储（{@code 01-module-design} §1.3 的 3 个仓储之一）。
 *
 * <h2>⚠️⚠️ 它覆盖 6 张表，这是刻意的</h2>
 * <p>6 类资源<strong>永远是「一起写、一起读」的</strong>：
 * 一次发现写全量，一个接口读全量。
 * <p>做成 6 个仓储会让「写一次发现」变成 <strong>6 次调用 + 6 个事务边界</strong> ——
 * 而它们<strong>必须在一个事务里</strong>（否则中途失败会留下
 * 「容器更新了、镜像没更新」的半截状态）。
 *
 * <p><strong>判据：仓储的边界应当对齐「事务边界」，而不是「表边界」。</strong>
 *
 * <h2>⚠️ 「整体替换」的语义</h2>
 * <p>{@link #replaceForServer} 是<strong>全量替换</strong>：先删这台服务器的旧行，
 * 再插入新行。因此：
 * <ul>
 *   <li>它<strong>必须在调用方的事务里</strong>（仓储自己不开事务）；</li>
 *   <li>⚠️ 它<strong>会重置 {@code resource_container.application_id}</strong> ——
 *       调用方要在替换后重新建立「容器 → 应用」的归属。</li>
 * </ul>
 */
public interface ResourceInventoryRepository {

    /**
     * 读一台服务器的全部资源（6 类一次给）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 资源清单；**任何一类为空时该列表为空，而不是 {@code null}**
     */
    ResourceInventory loadByServer(long tenantId, long serverId);

    /**
     * 整体替换一台服务器的资源（**发现时调用**）。
     *
     * <p>⚠️ 调用方必须保证在<strong>事务</strong>里 —— 本方法不开事务。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param inventory     新清单
     * @param discoveredAt  发现时间
     */
    void replaceForServer(
            long tenantId, long serverId, ResourceInventory inventory, Instant discoveredAt);

    /**
     * 跨服务器列容器（**「资源」页用**）。
     *
     * <p>⚠️ 与 {@link #loadByServer} 不同：它<strong>不分 6 类</strong>，
     * 只列容器 —— 因为「跨服务器的容器清单」是一个<strong>独立的视图</strong>
     * （按状态 / 关键字筛），而不是「某台服务器的资源」。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识（**可为 {@code null}** —— 不限服务器）
     * @param state      容器状态（可为 {@code null}）
     * @param keyword    名称关键字（可为 {@code null}）
     * @param pageNumber 页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 容器列表
     */
    List<ResourceContainerRef> listContainers(
            long tenantId, Long serverId, String state, String keyword,
            int pageNumber, int pageSize);

    /**
     * 统计跨服务器的容器数（与 {@link #listContainers} 同条件）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识（可为 {@code null}）
     * @param state    容器状态（可为 {@code null}）
     * @param keyword  名称关键字（可为 {@code null}）
     * @return 总数
     */
    long countContainers(long tenantId, Long serverId, String state, String keyword);

    /**
     * 一次取回多台服务器的<strong>全部容器</strong>（**「应用」页算容器数用**）。
     *
     * <h2>⚠️⚠️ 为什么需要它（而不是逐台 {@link #loadByServer}）</h2>
     * <p>「应用」页要显示每个应用的<strong>容器数</strong>，而一页应用可能来自
     * <strong>十几台服务器</strong>。逐台 {@code loadByServer} 是
     * <strong>每台 6 次查询</strong>（它一次读 6 张表）—— 20 台就是 120 次。
     *
     * <h2>⚠️⚠️ 为什么返回 {@link ResourceContainerRef} 而不是 {@code DiscoveredContainer}</h2>
     * <p>{@code DiscoveredContainer} <strong>不带 {@code serverId}</strong> ——
     * 而调用方必须按服务器分组才能把容器归到应用上。
     *
     * <h2>⚠️⚠️ 为什么不在 SQL 里直接按 {@code application_id} 分组计数</h2>
     * <p>{@code resource_container.application_id} 确实已经物化了归属
     * （由 {@link #relinkContainersToApplications} 用 {@code app_key} 规则写入）。
     * <p>⚠️ 但那样会让「哪些容器属于一个应用」<strong>有两处实现</strong>
     * （SQL 里一处、Java 里一处），而它们<strong>会分叉且不报错</strong>。
     * <p><strong>判据：同一规则只能有一处实现</strong>（{@code AGENTS.md} 硬约束 ②）——
     * 因此这里只负责<strong>取数据</strong>，归属判定仍由调用方用同一条规则算。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合（**空集合直接返回空列表**）
     * @return 容器引用列表（含 {@code serverId}）
     */
    List<ResourceContainerRef> listContainersByServers(
            long tenantId, java.util.Collection<Long> serverIds);

    /**
     * 按<strong>行标识</strong>查一个容器（**操作端点用**）。
     *
     * <p>⚠️ 入参是<strong>行 id</strong>而不是 Docker 的 64 位 id ——
     * 因为接口路径用的是行 id（短、可反查名字，{@code 04-api-contract} §2.5）。
     *
     * @param tenantId      租户标识
     * @param containerRowId 行标识
     * @return 容器引用；不存在时为空
     */
    java.util.Optional<ResourceContainerRef> findContainerById(long tenantId, long containerRowId);

    /**
     * 把一台服务器的容器重新挂到应用上（**替换后调用**）。
     *
     * <p>⚠️ 单独一个方法（而不是塞进 {@code replaceForServer}）：
     * 归属是<strong>另一个聚合的字段</strong>，而替换是「观测记录的写入」——
     * 混在一起会让「谁改了 {@code application_id}」看不出来。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 更新的行数
     */
    int relinkContainersToApplications(long tenantId, long serverId);
}
