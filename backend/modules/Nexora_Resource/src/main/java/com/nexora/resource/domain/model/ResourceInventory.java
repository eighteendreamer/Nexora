package com.nexora.resource.domain.model;

import java.util.List;
import java.util.Map;

/**
 * 一台服务器上的<strong>全部资源</strong>（6 类一次给）。
 *
 * <h2>⚠️⚠️ 为什么是一个「包」而不是 6 个独立的读</h2>
 * <p>6 类资源<strong>永远是「一起写、一起读」的</strong>：
 * <ul>
 *   <li><strong>写</strong>：一次发现写全量（{@code replaceForServer}）；</li>
 *   <li><strong>读</strong>：服务器资源接口一次返回全部类型。</li>
 * </ul>
 * <p>拆成 6 次请求会让页面<strong>逐块闪烁</strong>，且
 * <strong>6 次请求之间数据可能不一致</strong>（第 3 次请求时刚好又跑了一轮发现）。
 * <p><strong>判据：同一个页面同时展示的数据，应当来自同一次请求。</strong>
 * （{@code 04-api-contract} §3.3）
 *
 * <h2>⚠️ 它不含「应用」与「轮次」</h2>
 * <p>应用（{@link ResourceApplication}）是<strong>真聚合</strong>、独立读写；
 * 轮次（{@link DiscoveryRun}）是<strong>另一条时间线</strong>。
 * 把它们塞进来会让「读一次资源」变成「一定要连轮次一起读」。
 *
 * @param containers      容器
 * @param images          镜像
 * @param volumes         卷
 * @param networks        网络
 * @param composeProjects Compose 项目
 * @param nginxSites      Nginx 站点
 */
public record ResourceInventory(
        List<DiscoveredContainer> containers,
        List<DiscoveredImage> images,
        List<DiscoveredVolume> volumes,
        List<DiscoveredNetwork> networks,
        List<DiscoveredComposeProject> composeProjects,
        List<DiscoveredNginxSite> nginxSites) {

    /**
     * 空清单（服务器上什么都没有，或某几类命令失败）。
     */
    public static final ResourceInventory EMPTY = new ResourceInventory(
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of());

    /**
     * 构造并归一化（所有列表不可变）。
     *
     * @param containers      容器
     * @param images          镜像
     * @param volumes         卷
     * @param networks        网络
     * @param composeProjects Compose 项目
     * @param nginxSites      Nginx 站点
     */
    public ResourceInventory {
        containers = containers == null ? List.of() : List.copyOf(containers);
        images = images == null ? List.of() : List.copyOf(images);
        volumes = volumes == null ? List.of() : List.copyOf(volumes);
        networks = networks == null ? List.of() : List.copyOf(networks);
        composeProjects = composeProjects == null ? List.of() : List.copyOf(composeProjects);
        nginxSites = nginxSites == null ? List.of() : List.copyOf(nginxSites);
    }

    /**
     * 各类资源的数量（**审计与事件载荷用**）。
     *
     * <p>⚠️ 只给<strong>数量</strong>不给清单 —— 审计与事件的暴露面是
     * <strong>广播 + 审计</strong>（{@code 01-module-design} D9）。
     *
     * @return 类型 → 数量
     */
    public Map<ResourceType, Integer> counts() {
        return Map.of(
                ResourceType.CONTAINER, containers.size(),
                ResourceType.IMAGE, images.size(),
                ResourceType.VOLUME, volumes.size(),
                ResourceType.NETWORK, networks.size(),
                ResourceType.COMPOSE, composeProjects.size(),
                ResourceType.NGINX_SITE, nginxSites.size());
    }

    /**
     * 总条目数（判断「真的没有资源」还是「解析失败」用）。
     *
     * @return 总数
     */
    public int total() {
        return containers.size() + images.size() + volumes.size()
                + networks.size() + composeProjects.size() + nginxSites.size();
    }
}
