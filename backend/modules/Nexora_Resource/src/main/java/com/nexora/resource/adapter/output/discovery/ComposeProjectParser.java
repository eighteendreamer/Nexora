package com.nexora.resource.adapter.output.discovery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.resource.domain.model.ComposeProjectName;
import com.nexora.resource.domain.model.DiscoveredComposeProject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker compose ls -a --format json} 的解析器（纯函数）。
 *
 * <h2>⚠️⚠️ 它与其它 JSON 解析器<u>不同</u>：整个输出是一个<u>数组</u></h2>
 * <p><strong>实测</strong>（本机，3 个真实项目）：
 * <pre>
 * [{"Name":"ack-nestjs-boilerplate","Status":"exited(1)",
 *   "ConfigFiles":"G:////…////docker-compose.yml"},
 *  {"Name":"dify","Status":"exited(14)",
 *   "ConfigFiles":"G:////…////docker-compose.yaml,G:////…////docker-compose.external.yaml,…"},
 *  {"Name":"knowforge-monitoring","Status":"exited(2)",
 *   "ConfigFiles":"G:////…////docker-compose.monitoring.yaml"}]
 * </pre>
 *
 * <h2>⚠️⚠️ {@code Status} 是<strong>带退出码的串</strong></h2>
 * <p>{@code "exited(14)"} / {@code "running"} —— <strong>不是枚举值</strong>，原样存。
 *
 * <h2>⚠️⚠️ {@code ConfigFiles} 是<strong>逗号拼接的串</strong></h2>
 * <p>而<strong>路径可以含逗号</strong> —— 因此这里按逗号拆成<strong>列表</strong>，
 * 「按逗号切」这件事<strong>只在这一处发生一次</strong>。
 * <p>⚠️ 如实说明：这个拆分<strong>在「路径真的含逗号」时是错的</strong>，
 * 而 Docker 的 JSON 输出里<strong>没有给「文件个数」</strong> ——
 * 因此无法无歧义地拆。
 * <p>缓解：单文件（最常见）时不拆；多文件时按逗号拆并<strong>在界面上原样展示原始串</strong>。
 *
 * <h2>⚠️ 必须带 {@code -a}</h2>
 * <p><strong>实测</strong>：不带 {@code -a} 时 {@code docker compose ls} 只列 running 的，
 * <strong>返回 {@code []}</strong>。
 */
public final class ComposeProjectParser {

    private static final Logger log = LoggerFactory.getLogger(ComposeProjectParser.class);

    /** ⚠️ {@code ObjectMapper} 的读写是线程安全的（配置完成后）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 工具类，不实例化。 */
    private ComposeProjectParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput 该节输出（一个 JSON 数组）
     * @return Compose 项目列表；整体解析失败时为空
     */
    public static List<DiscoveredComposeProject> parse(String sectionOutput) {
        if (sectionOutput == null || sectionOutput.isBlank()) {
            return List.of();
        }
        String trimmed = sectionOutput.trim();
        try {
            List<Map<String, String>> rows =
                    MAPPER.readValue(trimmed, new TypeReference<List<Map<String, String>>>() {});
            List<DiscoveredComposeProject> projects = new ArrayList<>();
            for (Map<String, String> row : rows) {
                DiscoveredComposeProject project = toProject(row);
                if (project != null) {
                    projects.add(project);
                }
            }
            return projects;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            // ⚠️ 整体解析失败 → 返回空（**不抛错**）——
            //    它等价于「这一节没拿到数据」，而调用方会据 itemCount 判定 UNPARSEABLE
            log.warn("Compose 项目 JSON 解析失败：{}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 一行 → Compose 项目。
     *
     * @param row 字段映射
     * @return 项目；名字缺失 / 非法时为空
     */
    private static DiscoveredComposeProject toProject(Map<String, String> row) {
        String name = row.get("Name");
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return new DiscoveredComposeProject(
                    new ComposeProjectName(name.trim()),
                    row.get("Status") == null ? "unknown" : row.get("Status").trim(),
                    splitConfigFiles(row.get("ConfigFiles")));
        } catch (com.nexora.core.common.exception.NexoraException
                 | IllegalArgumentException ex) {
            log.warn("Compose 项目字段非法，已跳过：{}", ex.getMessage());
            return null;
        }
    }

    /**
     * 拆分配置文件列表。
     *
     * <p>⚠️ 单文件时<strong>不拆</strong>（保留原样）—— 因为「单文件」是最常见的情况，
     * 而拆它没有收益（还可能把一个含逗号的路径拆坏）。
     *
     * @param configFiles 原始串
     * @return 文件列表
     */
    private static List<String> splitConfigFiles(String configFiles) {
        if (configFiles == null || configFiles.isBlank()) {
            return List.of();
        }
        String trimmed = configFiles.trim();
        if (!trimmed.contains(",")) {
            return List.of(trimmed);
        }
        List<String> files = new ArrayList<>();
        for (String part : trimmed.split(",")) {
            if (!part.isBlank()) {
                files.add(part.trim());
            }
        }
        return files;
    }
}
