package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveryCommandKey;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 复合脚本输出的<strong>分节解析器</strong>（纯函数）。
 *
 * <h2>⚠️⚠️ 它解决「合成一条脚本之后没有逐条退出码」的问题</h2>
 * <p>9 条命令合成一条后，<strong>整条命令只有一个退出码</strong> ——
 * 而 {@code PARTIAL} 语义需要<strong>逐条</strong>的成败。
 * <p>因此脚本里每节自己回显 {@code rc=$?}（见 {@link DiscoveryCommandCatalog}），
 * 本类把它切回来。
 *
 * <h2>⚠️ 输出形状</h2>
 * <pre>
 * ==NEXORA:CONTAINERS==
 * &lt;docker ps 的输出&gt;
 * rc=0
 * ==NEXORA:IMAGES==
 * &lt;docker images 的输出&gt;
 * rc=1
 * </pre>
 *
 * <h2>⚠️⚠️ 分节标记可能出现在<u>输出内容里</u>吗</h2>
 * <p>理论上可能（某个容器的日志里恰好含 {@code ==NEXORA:}）。
 * 因此本解析器<strong>只把「独占一行且完全匹配标记格式」的行当作标记</strong> ——
 * 而 Docker / Nginx 的输出里出现这种行的概率极低。
 * <p>⚠️ <strong>如实说明</strong>：这不是「绝对安全」的设计，
 * 而是一个<strong>概率足够低</strong>的折衷。
 * <p>若将来真的被撞上，症状是「某一节的输出被截断」——
 * 而那时应当改用「输出到临时文件 + 按文件读取」（代价是多一轮 SFTP 往返）。
 */
public final class DiscoveryOutputParser {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryOutputParser.class);

    /** 工具类，不实例化。 */
    private DiscoveryOutputParser() {
    }

    /**
     * 一节的结果。
     *
     * @param key      命令键
     * @param exitCode 退出码（**标记存在但没读到 {@code rc=} 时为 {@code null}**）
     * @param output   这一节的输出（**不含分节标记与 {@code rc=} 行**）
     */
    public record ParsedSection(DiscoveryCommandKey key, Integer exitCode, String output) {
    }

    /**
     * 切分复合输出。
     *
     * @param compositeOutput 复合脚本的完整 stdout
     * @return 命令键 → 该节的结果；**没有出现的节不在 map 里**
     */
    public static Map<DiscoveryCommandKey, ParsedSection> parse(String compositeOutput) {
        Map<DiscoveryCommandKey, ParsedSection> sections = new EnumMap<>(DiscoveryCommandKey.class);
        if (compositeOutput == null || compositeOutput.isBlank()) {
            return sections;
        }

        DiscoveryCommandKey currentKey = null;
        StringBuilder currentOutput = new StringBuilder();
        Integer currentExitCode = null;

        for (String line : compositeOutput.split("\\R")) {
            Optional<DiscoveryCommandKey> marker = markerOf(line);
            if (marker.isPresent()) {
                // 遇到新标记 → 收尾上一节
                flush(sections, currentKey, currentExitCode, currentOutput);
                currentKey = marker.get();
                currentOutput.setLength(0);
                currentExitCode = null;
                continue;
            }
            if (currentKey == null) {
                // 标记之前的输出（例如 shell 的启动横幅）—— 丢弃
                continue;
            }
            if (line.startsWith(DiscoveryCommandCatalog.RC_PREFIX)) {
                currentExitCode = parseExitCode(line);
                continue;
            }
            currentOutput.append(line).append('\n');
        }
        flush(sections, currentKey, currentExitCode, currentOutput);
        return sections;
    }

    /**
     * 判断一行是不是分节标记。
     *
     * <p>⚠️ 必须<strong>独占一行且完全匹配</strong> —— 这样「输出内容里恰好含标记」的概率极低。
     *
     * @param line 行
     * @return 命令键；不是标记时为空
     */
    private static Optional<DiscoveryCommandKey> markerOf(String line) {
        String trimmed = line == null ? "" : line.trim();
        if (!trimmed.startsWith(DiscoveryCommandCatalog.SECTION_PREFIX)
                || !trimmed.endsWith(DiscoveryCommandCatalog.SECTION_SUFFIX)) {
            return Optional.empty();
        }
        int start = DiscoveryCommandCatalog.SECTION_PREFIX.length();
        int end = trimmed.length() - DiscoveryCommandCatalog.SECTION_SUFFIX.length();
        if (end <= start) {
            return Optional.empty();
        }
        return DiscoveryCommandKey.fromCode(trimmed.substring(start, end));
    }

    /**
     * 解析 {@code rc=<数字>}。
     *
     * @param line 行
     * @return 退出码；解析失败时为 {@code null}
     */
    private static Integer parseExitCode(String line) {
        try {
            return Integer.parseInt(line.trim()
                    .substring(DiscoveryCommandCatalog.RC_PREFIX.length()).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 收尾一节。
     *
     * @param sections 结果
     * @param key      命令键（可为 {@code null}）
     * @param exitCode 退出码
     * @param output   输出
     */
    private static void flush(
            Map<DiscoveryCommandKey, ParsedSection> sections,
            DiscoveryCommandKey key, Integer exitCode, StringBuilder output) {
        if (key == null) {
            return;
        }
        if (sections.containsKey(key)) {
            // ⚠️ 同一个键出现两次：**保留第一次**并记 WARN ——
            //    它意味着分节标记被输出内容撞上了（见类注释）
            log.warn("发现输出里同一个分节标记出现了两次：{}（保留第一次）", key.code());
            return;
        }
        sections.put(key, new ParsedSection(key, exitCode, output.toString()));
    }
}
