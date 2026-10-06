package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.ImageId;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker images --no-trunc --format '{{json .}}'} 的解析器（纯函数）。
 *
 * <h2>⚠️⚠️ {@code ID} 带 {@code sha256:} 前缀（实测）</h2>
 * <pre>
 * {"Containers":"1","CreatedAt":"2026-09-14 21:01:48 +0800 CST","CreatedSince":"2 weeks ago",
 *  "Digest":"&lt;none&gt;","ID":"sha256:ac461fb352abc50da10a51c7d02462e9c05488f11f53f14b3ad79a8145f638a0",
 *  "Repository":"grafana/grafana","SharedSize":"N/A","Size":"1.92GB","Tag":"latest","UniqueSize":"N/A"}
 * </pre>
 *
 * <h2>⚠️⚠️ {@code Size} 与 {@code CreatedSince} 原样存，<u>不解析</u></h2>
 * <ul>
 *   <li>{@code Size} 是 <strong>{@code "1.92GB"}</strong>（人读串），
 *       且 Docker 有 {@code Size} / {@code SharedSize} / {@code UniqueSize}
 *       <strong>三列</strong> —— 语义本身有歧义。<strong>不解析就不会错。</strong></li>
 *   <li>{@code CreatedSince}（{@code 2 weeks ago}）是<strong>相对时间</strong>，
 *       <strong>绝不进差异判定</strong>（它每天都在变）。</li>
 * </ul>
 */
public final class ImageSectionParser {

    private static final Logger log = LoggerFactory.getLogger(ImageSectionParser.class);

    /** 工具类，不实例化。 */
    private ImageSectionParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput 该节输出
     * @return 镜像列表（**解析失败的行被跳过**）
     */
    public static List<DiscoveredImage> parse(String sectionOutput) {
        return JsonSectionSupport.parseLines(sectionOutput).stream()
                .flatMap(row -> toImage(row).stream())
                .toList();
    }

    /**
     * 一行 → 镜像。
     *
     * @param row 字段映射
     * @return 镜像；关键字段缺失 / 非法时为空
     */
    private static java.util.Optional<DiscoveredImage> toImage(Map<String, String> row) {
        String id = JsonSectionSupport.value(row, "ID");
        String repository = JsonSectionSupport.value(row, "Repository");
        if (id == null || repository == null) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(new DiscoveredImage(
                    new ImageId(id),
                    repository,
                    // ⚠️ 无标签时 Docker 给 "<none>"，而 value() 会把它变成 null ——
                    //    本模块要求非空，因此这里归一成字面量
                    JsonSectionSupport.value(row, "Tag") == null ? "<none>" : JsonSectionSupport.value(row, "Tag"),
                    JsonSectionSupport.value(row, "Size"),
                    JsonSectionSupport.value(row, "CreatedSince")));
        } catch (com.nexora.core.common.exception.NexoraException
                 | IllegalArgumentException ex) {
            log.warn("镜像行字段非法，已跳过：{}", ex.getMessage());
            return java.util.Optional.empty();
        }
    }
}
