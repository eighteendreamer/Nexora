package com.nexora.resource.domain.service;

import com.nexora.resource.domain.model.DiscoveredComposeProject;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.ResourceType;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.Change;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.DiffableResource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 资源清单的差异计算（{@code 02-domain-model.md} §七）。
 *
 * <h2>⚠️⚠️ 本类存在的理由：<u>关键字段</u>是领域知识</h2>
 * <p>{@link DiscoveryDiffPolicy} 只做「比较两个映射」，
 * 而<strong>「哪些字段算关键」是每一类资源各自的领域知识</strong> ——
 * 它不属于编排（{@code DiscoveryService}），也不属于传输（解析器）。
 *
 * <h2>⚠️⚠️ 每一类的关键字段都<u>不含</u>相对时间与人读措辞</h2>
 * <table border="1">
 *   <caption>刻意排除的字段</caption>
 *   <tr><th>资源</th><th>排除</th><th>为什么</th></tr>
 *   <tr><td>容器</td><td>{@code statusText}（{@code Up 2 days}）</td>
 *       <td><strong>每天都在变</strong> → 每次发现都产出满屏假 {@code CHANGED}</td></tr>
 *   <tr><td>镜像</td><td>{@code sizeText} / {@code createdText}（{@code 2 weeks ago}）</td>
 *       <td>人读串 + 相对时间</td></tr>
 *   <tr><td>Compose</td><td>{@code configFiles}</td><td>路径不会变</td></tr>
 * </table>
 *
 * <p><strong>判据：进差异判定的字段必须是「绝对量」，不能是「相对时间」或「人读措辞」。</strong>
 *
 * <h2>⚠️ 自然键逐类（{@code 00-scope} D4）</h2>
 * <p>⚠️ <strong>容器用 id 不用名字</strong> —— 重建会换 id，
 * 而用户<strong>最关心的恰恰是「它被重建了」</strong>。
 */
public final class ResourceInventoryDiffer {

    /** 工具类，不实例化。 */
    private ResourceInventoryDiffer() {
    }

    /**
     * 计算两次清单之间的全部差异。
     *
     * @param previous 上一轮清单（**从未发现过时传 {@link ResourceInventory#EMPTY}**）
     * @param current  本轮清单
     * @return 差异列表（顺序：容器 → 镜像 → 卷 → 网络 → Compose → Nginx）
     */
    public static List<Change> diff(ResourceInventory previous, ResourceInventory current) {
        List<Change> changes = new ArrayList<>();
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.CONTAINER, containers(previous), containers(current)));
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.IMAGE, images(previous), images(current)));
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.VOLUME, volumes(previous), volumes(current)));
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.NETWORK, networks(previous), networks(current)));
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.COMPOSE, composeProjects(previous), composeProjects(current)));
        changes.addAll(DiscoveryDiffPolicy.diff(
                ResourceType.NGINX_SITE, nginxSites(previous), nginxSites(current)));
        return changes;
    }

    /**
     * 容器：自然键是 id，关键字段是镜像 / 状态 / Compose 服务。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> containers(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredContainer container : inventory.containers()) {
            map.put(container.containerId().value(), new DiffableResource(
                    container.containerId().value(), container.name().value(),
                    // ⚠️ 不含 statusText（「Up 2 days」每天在变）
                    Map.of("imageRef", container.imageRef().value(),
                            "state", container.state().code(),
                            "composeService", String.valueOf(container.composeService()))));
        }
        return map;
    }

    /**
     * 镜像：自然键是 {@code (imageId, tag)}，关键字段是仓库与标签。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> images(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredImage image : inventory.images()) {
            String key = image.imageId().value() + ":" + image.tag();
            // ⚠️ 不含 sizeText / createdText（人读串与相对时间）
            map.put(key, new DiffableResource(key, image.repository() + ":" + image.tag(),
                    Map.of("repository", image.repository(), "tag", image.tag())));
        }
        return map;
    }

    /**
     * 卷：自然键是名字，关键字段是驱动与挂载点。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> volumes(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredVolume volume : inventory.volumes()) {
            map.put(volume.name().value(), new DiffableResource(
                    volume.name().value(), volume.name().value(),
                    Map.of("driver", String.valueOf(volume.driver()),
                            "mountpoint", String.valueOf(volume.mountpoint()))));
        }
        return map;
    }

    /**
     * 网络：自然键是名字，关键字段是驱动 / 作用域 / 是否内部。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> networks(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredNetwork network : inventory.networks()) {
            map.put(network.name().value(), new DiffableResource(
                    network.name().value(), network.name().value(),
                    Map.of("driver", String.valueOf(network.driver()),
                            "scope", String.valueOf(network.scope()),
                            "internal", String.valueOf(network.internal()))));
        }
        return map;
    }

    /**
     * Compose 项目：自然键是名字，关键字段只有状态。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> composeProjects(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredComposeProject project : inventory.composeProjects()) {
            map.put(project.name().value(), new DiffableResource(
                    project.name().value(), project.name().value(),
                    // ⚠️ configFiles 不算关键字段（路径不会变）
                    Map.of("status", project.status())));
        }
        return map;
    }

    /**
     * Nginx 站点：自然键是哈希，关键字段是域名 / 监听 / 上游。
     *
     * @param inventory 清单
     * @return 可比较映射
     */
    public static Map<String, DiffableResource> nginxSites(ResourceInventory inventory) {
        Map<String, DiffableResource> map = new LinkedHashMap<>();
        for (DiscoveredNginxSite site : inventory.nginxSites()) {
            map.put(site.siteKey(), new DiffableResource(
                    site.siteKey(),
                    site.serverNames().isEmpty()
                            ? site.siteKey() : site.serverNames().get(0).value(),
                    Map.of("serverNames", String.valueOf(site.serverNames()),
                            "listenPorts", String.valueOf(site.listenPorts()),
                            "proxyPasses", String.valueOf(site.proxyPasses()))));
        }
        return map;
    }
}
