package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.NetworkName;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker network ls --no-trunc --format '{{json .}}'} 的解析器（纯函数）。
 *
 * <h2>⚠️ 自然键是 {@code Name} 而不是 {@code ID}</h2>
 * <p><strong>实测</strong>：{@code docker network ls} 的 {@code ID} 在不加
 * {@code --no-trunc} 时是 <strong>12 位</strong>。
 * <p>而 {@code Name} 在 Docker 里<strong>保证唯一</strong>，且<strong>人可读</strong>。
 */
public final class NetworkSectionParser {

    private static final Logger log = LoggerFactory.getLogger(NetworkSectionParser.class);

    /** 工具类，不实例化。 */
    private NetworkSectionParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput 该节输出
     * @return 网络列表
     */
    public static List<DiscoveredNetwork> parse(String sectionOutput) {
        return JsonSectionSupport.parseLines(sectionOutput).stream()
                .flatMap(row -> toNetwork(row).stream())
                .toList();
    }

    /**
     * 一行 → 网络。
     *
     * @param row 字段映射
     * @return 网络；名字缺失 / 非法时为空
     */
    private static Optional<DiscoveredNetwork> toNetwork(Map<String, String> row) {
        String name = JsonSectionSupport.value(row, "Name");
        if (name == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new DiscoveredNetwork(
                    JsonSectionSupport.value(row, "ID"),
                    new NetworkName(name),
                    JsonSectionSupport.value(row, "Driver"),
                    JsonSectionSupport.value(row, "Scope"),
                    // ⚠️ 实测：Internal 是字符串 "false" / "true"
                    Boolean.parseBoolean(JsonSectionSupport.value(row, "Internal"))));
        } catch (com.nexora.core.common.exception.NexoraException
                 | IllegalArgumentException ex) {
            log.warn("网络行字段非法，已跳过：{}", ex.getMessage());
            return Optional.empty();
        }
    }
}
