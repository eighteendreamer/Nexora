package com.nexora.resource.application;

import com.nexora.resource.adapter.output.discovery.ComposeProjectParser;
import com.nexora.resource.adapter.output.discovery.ContainerSectionParser;
import com.nexora.resource.adapter.output.discovery.DiscoveryOutputParser;
import com.nexora.resource.adapter.output.discovery.ImageSectionParser;
import com.nexora.resource.adapter.output.discovery.NetworkSectionParser;
import com.nexora.resource.adapter.output.discovery.NginxConfigParser;
import com.nexora.resource.adapter.output.discovery.VolumeSectionParser;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.DiscoveryRunStatus;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.ResourceType;
import com.nexora.resource.domain.model.RunCommandOutcome;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 把<strong>发现脚本的原始输出</strong>映射成<strong>领域对象</strong>（纯函数）。
 *
 * <h2>⚠️⚠️ 本类从 {@code DiscoveryService} 抽出来（**因为文件长度上限**）</h2>
 * <p>{@code pom.xml} 有一条 {@code checkstyle-service-length}：<strong>{@code *Service.java} 不得超过 500 行</strong>
 * （{@code config/checkstyle/file-length.xml}）。
 * <p>⚠️ 而 {@code DiscoveryService} 初稿是 <strong>676 行</strong> ——
 * 它同时做了「编排」与「解析结果的分类映射」两件事。
 *
 * <p><strong>抽出来之后两者都更清楚</strong>：
 * {@code DiscoveryService} 只说「先做什么、再做什么」，
 * 本类只说「这段输出是什么意思」。
 *
 * <p><strong>判据：文件长度上限的价值不在于「限制行数」，
 * 而在于它逼你把「两件事」分开。</strong>
 *
 * <h2>⚠️⚠️ 三个「不报错」的分界（{@link #classify}）</h2>
 * <ol>
 *   <li><strong>节不存在 → {@code SKIPPED}</strong> —— 它<strong>没被执行过</strong>，
 *       而「失败」是一个未经验证的断言；</li>
 *   <li><strong>退出码非 0 → {@code FAILED}</strong>（带 {@code failureKind}）；</li>
 *   <li><strong>退出码 0 但输出非空却解析不出条目 → {@code UNPARSEABLE}</strong> ——
 *       与「真的没有资源」（输出为空）<strong>必须分开</strong>：
 *       前者要改解析器，后者是正常。</li>
 * </ol>
 */
final class DiscoveryOutcomeMapper {

    /** stderr 摘要的截断长度（与库层的 {@code varchar(500)} 同宽）。 */
    private static final int STDERR_EXCERPT_LENGTH = 500;

    /** 工具类，不实例化。 */
    private DiscoveryOutcomeMapper() {
    }

    /**
     * 把分节结果解析成资源清单。
     *
     * @param sections 分节结果
     * @return 资源清单（**某节的退出码非 0 时该类为空**）
     */
    static ResourceInventory toInventory(
            Map<DiscoveryCommandKey, DiscoveryOutputParser.ParsedSection> sections) {
        return new ResourceInventory(
                parse(sections, DiscoveryCommandKey.CONTAINERS, ContainerSectionParser::parse),
                parse(sections, DiscoveryCommandKey.IMAGES, ImageSectionParser::parse),
                parse(sections, DiscoveryCommandKey.VOLUMES, VolumeSectionParser::parse),
                parse(sections, DiscoveryCommandKey.NETWORKS, NetworkSectionParser::parse),
                parse(sections, DiscoveryCommandKey.COMPOSE_PROJECTS, ComposeProjectParser::parse),
                parse(sections, DiscoveryCommandKey.NGINX_SITES, NginxConfigParser::parse));
    }

    /**
     * 逐条判定 9 个命令的结果。
     *
     * @param sections 分节结果
     * @param stderr   整条命令的 stderr（**见 {@link #failureKindOf} 的如实说明**）
     * @return 命令结果列表（**按 {@link DiscoveryCommandKey} 的声明顺序**）
     */
    static List<RunCommandOutcome> classifyAll(
            Map<DiscoveryCommandKey, DiscoveryOutputParser.ParsedSection> sections, String stderr) {
        return java.util.Arrays.stream(DiscoveryCommandKey.values())
                .map(key -> classify(key, sections.get(key), stderr))
                .toList();
    }

    /**
     * 判定一节的状态（**三个分界的唯一实现处**）。
     *
     * @param key     命令键
     * @param section 该节（可为 {@code null} —— 节不存在）
     * @param stderr  整条命令的 stderr
     * @return 命令结果
     */
    static RunCommandOutcome classify(
            DiscoveryCommandKey key,
            DiscoveryOutputParser.ParsedSection section,
            String stderr) {
        if (section == null) {
            // ⚠️ 它**没被执行过** —— 「失败」是一个未经验证的断言
            return new RunCommandOutcome(
                    key, RunCommandOutcome.CommandStatus.SKIPPED, null, null, 0, 0, null);
        }
        Integer exitCode = section.exitCode();
        if (exitCode == null || exitCode != 0) {
            return new RunCommandOutcome(
                    key, RunCommandOutcome.CommandStatus.FAILED, exitCode,
                    failureKindOf(exitCode, stderr), 0, 0, excerpt(stderr));
        }
        int itemCount = countItems(key, section.output());
        if (itemCount == 0 && !section.output().isBlank()) {
            // ⚠️ 命令成功、输出有内容，却解析不出条目 → 格式不认识（Docker 升级了）
            return new RunCommandOutcome(
                    key, RunCommandOutcome.CommandStatus.UNPARSEABLE, exitCode, null, 0, 0, null);
        }
        return new RunCommandOutcome(
                key, RunCommandOutcome.CommandStatus.OK, exitCode, null, itemCount, 0, null);
    }

    /**
     * 推出轮次状态。
     *
     * @param succeeded 成功数
     * @param failed    失败数
     * @return 状态
     */
    static DiscoveryRunStatus runStatusOf(int succeeded, int failed) {
        if (succeeded == 0) {
            return DiscoveryRunStatus.FAILED;
        }
        if (failed == 0) {
            return DiscoveryRunStatus.SUCCEEDED;
        }
        // ⚠️ **常态**：一台没装 Docker 的机器上，docker ps 返回 127 而 nginx -T 成功
        return DiscoveryRunStatus.PARTIAL;
    }

    /**
     * 各类资源的数量（**事件载荷用** —— 只给数量不给清单）。
     *
     * @param inventory 清单
     * @return 类型取值 → 数量
     */
    static Map<String, Integer> countOf(ResourceInventory inventory) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        inventory.counts().forEach((type, count) -> counts.put(type.code(), count));
        return counts;
    }

    /**
     * 整体失败时的命令结果（**9 条全部 SKIPPED**）。
     *
     * @return 命令结果列表
     */
    static List<RunCommandOutcome> allSkipped() {
        return java.util.Arrays.stream(DiscoveryCommandKey.values())
                .map(key -> new RunCommandOutcome(
                        key, RunCommandOutcome.CommandStatus.SKIPPED, null, null, 0, 0, null))
                .toList();
    }

    /**
     * 数一节的条目数。
     *
     * @param key    命令键
     * @param output 该节输出
     * @return 条目数
     */
    private static int countItems(DiscoveryCommandKey key, String output) {
        return switch (key) {
            case CONTAINERS -> ContainerSectionParser.parse(output).size();
            case IMAGES -> ImageSectionParser.parse(output).size();
            case VOLUMES -> VolumeSectionParser.parse(output).size();
            case NETWORKS -> NetworkSectionParser.parse(output).size();
            case COMPOSE_PROJECTS -> ComposeProjectParser.parse(output).size();
            case NGINX_SITES -> NginxConfigParser.parse(output).size();
            // 服务 / 端口 / 进程**不落资源表**（00-scope D6），但它们的执行结果要记
            case SERVICES, LISTENING_PORTS, PROCESSES -> countNonBlankLines(output);
        };
    }

    /**
     * 数非空行（服务 / 端口 / 进程这三节用）。
     *
     * @param output 输出
     * @return 非空行数
     */
    private static int countNonBlankLines(String output) {
        if (output == null || output.isBlank()) {
            return 0;
        }
        return (int) output.lines().filter(line -> !line.isBlank()).count();
    }

    /**
     * 从退出码推出失败分类。
     *
     * <p>⚠️ <strong>如实说明</strong>：这里<strong>只按退出码</strong>分类，
     * 而 {@code stderr} 是<strong>整条复合命令的</strong>（不是逐节的）——
     * 因为 9 条命令合成了一条，stderr 只有一个流。
     * <p>⚠️ 因此「权限不足」与「守护进程没在跑」这两类<strong>在 v1 归到 {@code OTHER}</strong> ——
     * 要精确区分它们，需要给每条命令加 {@code 2>&1} 并把 stderr 混进该节的输出，
     * 而**那会污染可解析的输出**（{@code docker ps} 的 stderr 会混进 JSON 行里）。
     * <p><strong>登记为已知取舍。</strong>
     *
     * @param exitCode 退出码
     * @param stderr   整条命令的 stderr
     * @return 分类
     */
    private static RunCommandOutcome.FailureKind failureKindOf(Integer exitCode, String stderr) {
        if (exitCode != null && exitCode == 127) {
            // ⚠️ 127 = command not found —— 这是**最常见**的一类（机器上没装 Docker）
            return RunCommandOutcome.FailureKind.NOT_INSTALLED;
        }
        String text = stderr == null ? "" : stderr.toLowerCase(java.util.Locale.ROOT);
        if (text.contains("permission denied")) {
            return RunCommandOutcome.FailureKind.PERMISSION_DENIED;
        }
        if (text.contains("cannot connect to the docker daemon")) {
            return RunCommandOutcome.FailureKind.DAEMON_NOT_RUNNING;
        }
        return RunCommandOutcome.FailureKind.OTHER;
    }

    /**
     * 截断 stderr。
     *
     * @param stderr stderr
     * @return 摘要（可为 {@code null}）
     */
    private static String excerpt(String stderr) {
        if (stderr == null || stderr.isBlank()) {
            return null;
        }
        String trimmed = stderr.trim();
        return trimmed.length() <= STDERR_EXCERPT_LENGTH
                ? trimmed : trimmed.substring(0, STDERR_EXCERPT_LENGTH);
    }

    /**
     * 从清单里解析一类资源。
     *
     * @param sections 分节结果
     * @param key      命令键
     * @param parser   解析函数
     * @param <T>      资源类型
     * @return 资源列表（**节不存在或退出码非 0 时为空**）
     */
    private static <T> List<T> parse(
            Map<DiscoveryCommandKey, DiscoveryOutputParser.ParsedSection> sections,
            DiscoveryCommandKey key,
            Function<String, List<T>> parser) {
        DiscoveryOutputParser.ParsedSection section = sections.get(key);
        if (section == null || section.exitCode() == null || section.exitCode() != 0) {
            return List.of();
        }
        return parser.apply(section.output());
    }
}
