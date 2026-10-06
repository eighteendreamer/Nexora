package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.VolumeName;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker volume ls --format '{{json .}}'} 的解析器（纯函数）。
 *
 * <h2>⚠️ 自然键是 {@code Name}</h2>
 * <p>Docker 保证卷名唯一，且<strong>人可读</strong>（审计里看得懂）。
 */
public final class VolumeSectionParser {

    private static final Logger log = LoggerFactory.getLogger(VolumeSectionParser.class);

    /** 工具类，不实例化。 */
    private VolumeSectionParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput 该节输出
     * @return 卷列表
     */
    public static List<DiscoveredVolume> parse(String sectionOutput) {
        return JsonSectionSupport.parseLines(sectionOutput).stream()
                .flatMap(row -> toVolume(row).stream())
                .toList();
    }

    /**
     * 一行 → 卷。
     *
     * @param row 字段映射
     * @return 卷；名字缺失 / 非法时为空
     */
    private static Optional<DiscoveredVolume> toVolume(Map<String, String> row) {
        String name = JsonSectionSupport.value(row, "Name");
        if (name == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new DiscoveredVolume(
                    new VolumeName(name),
                    JsonSectionSupport.value(row, "Driver"),
                    JsonSectionSupport.value(row, "Scope"),
                    JsonSectionSupport.value(row, "Mountpoint")));
        } catch (com.nexora.core.common.exception.NexoraException
                 | IllegalArgumentException ex) {
            log.warn("卷行字段非法，已跳过：{}", ex.getMessage());
            return Optional.empty();
        }
    }
}
