package com.nexora.resource.adapter.output.discovery;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.model.ComposeProjectName;
import com.nexora.resource.domain.model.ContainerId;
import com.nexora.resource.domain.model.ContainerName;
import com.nexora.resource.domain.model.ContainerState;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.ImageRef;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker ps -a --no-trunc --format '…'} 输出的解析器（纯函数）。
 *
 * <h2>⚠️⚠️ 制表符切分必须用 {@code split("\t", -1)}</h2>
 * <p><strong>实测</strong>（本机 Docker 29.3.1）：<strong>8 个字段 / 7 个制表符</strong>，
 * 且非 Compose 容器上<strong>最后 3 个字段全空、行尾以制表符结束</strong>。
 *
 * <p>⚠️ Java 的 {@code split("\t")}（不带 limit）<strong>会删掉所有末尾空串</strong> ——
 * 于是 {@code parts.length} 变成 5，而 {@code parts[5]} 会
 * <strong>{@code ArrayIndexOutOfBoundsException}</strong>。
 *
 * <p><strong>判据：外部命令的字段用 {@code split(sep, -1)} 切，永远不假设「末尾字段非空」。</strong>
 *
 * <h2>⚠️ {@code {{.Names}}} 是<u>逗号分隔</u>的</h2>
 * <p>一个容器可以有多个名字（来自 {@code --link} 与 {@code --name}）——
 * <strong>取第一个</strong>。
 *
 * <h2>⚠️ 单行失败<u>不</u>让整节失败</h2>
 * <p>跳过那一行并记 WARN —— 一个格式不认识的容器不该让<strong>整台机器的容器列表</strong>为空。
 */
public final class ContainerSectionParser {

    private static final Logger log = LoggerFactory.getLogger(ContainerSectionParser.class);

    /** 字段数（**实测：8 个字段 / 7 个制表符**）。 */
    private static final int FIELD_COUNT = 8;

    private static final int IDX_ID = 0;
    private static final int IDX_NAMES = 1;
    private static final int IDX_IMAGE = 2;
    private static final int IDX_STATE = 3;
    private static final int IDX_PORTS = 4;
    private static final int IDX_COMPOSE_PROJECT = 5;
    private static final int IDX_COMPOSE_SERVICE = 6;
    private static final int IDX_COMPOSE_WORKING_DIR = 7;

    /** 工具类，不实例化。 */
    private ContainerSectionParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput 该节的输出
     * @return 容器列表（**解析失败的行被跳过**）
     */
    public static List<DiscoveredContainer> parse(String sectionOutput) {
        if (sectionOutput == null || sectionOutput.isBlank()) {
            return List.of();
        }
        List<DiscoveredContainer> containers = new ArrayList<>();
        for (String line : sectionOutput.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            try {
                containers.add(parseLine(line));
            } catch (NexoraException | IllegalArgumentException ex) {
                // ⚠️ 只捕获**这两个**（Checkstyle 的 IllegalCatch 禁止 catch RuntimeException）——
                //    值对象抛 `NexoraException`，本类的字段数检查抛 `IllegalArgumentException`。
                log.warn("容器行解析失败，已跳过：{}（{}）", abbreviate(line), ex.getMessage());
            }
        }
        return containers;
    }

    /**
     * 解析一行。
     *
     * @param line 制表符分隔的一行
     * @return 容器
     */
    private static DiscoveredContainer parseLine(String line) {
        // ⚠️ 必须带 -1（保留末尾空串）—— 见类注释
        String[] parts = line.split("\\t", -1);
        if (parts.length < FIELD_COUNT) {
            throw new IllegalArgumentException("字段数不足：" + parts.length);
        }
        String composeProject = blankToNull(parts[IDX_COMPOSE_PROJECT]);
        return new DiscoveredContainer(
                new ContainerId(parts[IDX_ID]),
                new ContainerName(firstName(parts[IDX_NAMES])),
                new ImageRef(parts[IDX_IMAGE]),
                // ⚠️ 不认识的取值 → UNKNOWN（**不抛错** —— 一个陌生状态不该毁掉整轮发现）
                ContainerState.fromCode(parts[IDX_STATE]).orElse(ContainerState.UNKNOWN),
                // ⚠️ state 是机器可读的，而这里是**给人看的**（「Up 2 days」）——
                //    本列在 --format 里没取，留 null
                null,
                composeProject == null ? null : new ComposeProjectName(composeProject),
                blankToNull(parts[IDX_COMPOSE_SERVICE]),
                blankToNull(parts[IDX_COMPOSE_WORKING_DIR]),
                PortParser.parse(parts[IDX_PORTS]));
    }

    /**
     * 取容器名（{@code {{.Names}}} 可能是逗号分隔的）。
     *
     * @param names 原始名字列
     * @return 第一个名字
     */
    private static String firstName(String names) {
        if (names == null || names.isBlank()) {
            throw new IllegalArgumentException("容器名为空");
        }
        int comma = names.indexOf(',');
        return (comma < 0 ? names : names.substring(0, comma)).trim();
    }

    /**
     * 空串 → {@code null}。
     *
     * @param value 值
     * @return 去空白后的值；空时返回 {@code null}
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 截断过长的日志内容。
     *
     * @param line 行
     * @return 截断后的行
     */
    private static String abbreviate(String line) {
        return line.length() <= 120 ? line : line.substring(0, 120) + "…";
    }
}
