package com.nexora.monitor.domain.port;

import java.util.List;
import java.util.Optional;

/**
 * 服务器目录端口（{@code 04} §3.2 总览页的「服务器卡片」）。
 *
 * <h2>⚠️⚠️ 它与 {@link MetricQueryPort#serversWithSamples} 是<u>两个</u>问题</h2>
 * <table border="1">
 *   <caption>不要混用</caption>
 *   <tr><th>端口</th><th>回答的问题</th></tr>
 *   <tr><td>{@link MetricQueryPort#serversWithSamples}</td>
 *       <td>「<strong>哪些服务器在<u>这个时间窗口</u>里有数据</strong>」（聚合任务的工作集）</td></tr>
 *   <tr><td>{@code ServerDirectoryPort}</td>
 *       <td>「<strong>这个租户有<u>哪些</u>服务器</strong>」（总览页的清单）</td></tr>
 * </table>
 * ⚠️ <strong>用前者做后者会让「一台已经死掉的服务器」从总览里消失</strong> ——
 * 而那正是<strong>最需要被看见</strong>的一台。且它<strong>不报错</strong>，
 * 只表现为「列表短了一点」。
 *
 * <h2>⚠️ 只读、按租户、分页</h2>
 * <p>与 M10 的 {@code ServerQueryFacade} 一致 —— 本模块<strong>不</strong>拥有服务器，
 * 它只是把 M10 的清单读过来展示。
 */
public interface ServerDirectoryPort {

    /**
     * 分页列出本租户的服务器。
     *
     * @param tenantId   租户标识
     * @param pageNumber 页码（<strong>从 1 开始</strong>）
     * @param pageSize   每页条数
     * @return 服务器卡片（含<strong>离线</strong>的那些）
     */
    List<ServerCard> page(long tenantId, int pageNumber, int pageSize);

    /**
     * 取一台服务器的地址（容器指标抓取用）。
     *
     * <p>⚠️ <strong>「不存在」与「不属于本租户」刻意不区分</strong>（一律空）——
     * 与平台的跨租户约定一致（{@code MEMORY.md} 4.9：跨租户「不存在」一律 404）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 地址；不存在或不属于本租户时为空
     */
    Optional<ServerAddress> find(long tenantId, long serverId);

    /**
     * 一张服务器卡片。
     *
     * @param serverId 服务器标识
     * @param name     名称
     * @param online   ⚠️ <strong>在线状态来自 M10</strong>（心跳判定）——
     *                 本模块<strong>不重复判定</strong>（{@code 00-scope} D10）
     */
    record ServerCard(long serverId, String name, boolean online) {
    }

    /**
     * 一台服务器的地址。
     *
     * @param serverId 服务器标识
     * @param name     名称
     * @param host     主机名或 IP（⚠️ 容器指标抓取拿它拼 {@code http://host:port/metrics}）
     */
    record ServerAddress(long serverId, String name, String host) {
    }
}
