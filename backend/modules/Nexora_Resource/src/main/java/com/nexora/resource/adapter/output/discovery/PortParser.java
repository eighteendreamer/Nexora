package com.nexora.resource.adapter.output.discovery;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.model.PublishedPort;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code docker ps} 的 {@code {{.Ports}}} 列的解析器（<strong>纯函数</strong>）。
 *
 * <h2>⚠️⚠️ 四条文法（每条都标明核实程度）</h2>
 * <pre>
 * ports      := binding ("," SP? binding)*
 * binding    := hostPart "-&gt;" containerPart     ← ① 已发布
 *             | containerPart                   ← ② 仅暴露、未发布
 * hostPart   := ip ":" portRange
 * containerPart := portRange "/" protocol
 * portRange  := port | port "-" port            ← ③ 端口范围
 * ip         := IPv4 | "[" IPv6 "]"
 * </pre>
 *
 * <table border="1">
 *   <caption>核实程度（{@code 09-test-plan} §二）</caption>
 *   <tr><th>形态</th><th>样本</th><th>核实</th></tr>
 *   <tr><td>① 宿主端口 ≠ 容器端口</td><td>{@code 0.0.0.0:2222->22/tcp}</td>
 *       <td>✅ <strong>本机实测</strong></td></tr>
 *   <tr><td>③ 端口范围</td><td>{@code 0.0.0.0:2181-2182->2181-2182/tcp}</td>
 *       <td>✅ <strong>本机实测</strong></td></tr>
 *   <tr><td>③ IPv6</td><td>{@code [::]:3306->3306/tcp}</td>
 *       <td>✅ <strong>本机实测</strong></td></tr>
 *   <tr><td><strong>② 仅暴露、未发布</strong></td><td>{@code 443/tcp}（<strong>没有 {@code ->}</strong>）</td>
 *       <td>⚠️ <strong>文档确认，本机未复现</strong>（用户的容器都是 exited，Ports 列为空）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>② 必须单独测</strong>：若解析器假设「每个条目都有 {@code ->}」，
 * 遇到 {@code 443/tcp} 会抛异常或产出错误结果 ——
 * 而它是 {@code Dockerfile} 里 {@code EXPOSE 443} 未配 {@code -p} 的<strong>最常见形态</strong>。
 *
 * <h2>⚠️ 单条失败<u>不</u>让整个解析失败</h2>
 * <p>跳过失败的那一条并记 WARN ——
 * 一个格式不认识的端口不该让<strong>整个容器的端口列表</strong>为空。
 */
public final class PortParser {

    private static final Logger log = LoggerFactory.getLogger(PortParser.class);

    /** 箭头（宿主 → 容器）。 */
    private static final String ARROW = "->";

    /** 默认协议。 */
    private static final String DEFAULT_PROTOCOL = "tcp";

    /** 工具类，不实例化。 */
    private PortParser() {
    }

    /**
     * 解析 {@code {{.Ports}}} 列。
     *
     * @param portsText 原始文本（可为 {@code null} / 空 —— exited 容器就是空）
     * @return 端口列表（**解析失败的单条被跳过**）
     */
    public static List<PublishedPort> parse(String portsText) {
        if (portsText == null || portsText.isBlank()) {
            return List.of();
        }
        List<PublishedPort> ports = new ArrayList<>();
        // ⚠️ 按逗号切是**安全的**：Docker 在 PORTS 列里用 ", " 分隔条目，
        //    而条目本身（IP / 端口 / 协议）不含逗号。
        //    ⚠️ 这与 `Labels` 列**不同** —— 那里是 `k=v` 拼接，值可以含逗号
        //    （所以容器那一列改用 {{.Label}}，见 DiscoveryCommandCatalog）。
        for (String entry : portsText.split(",")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                ports.add(parseEntry(trimmed));
            } catch (NexoraException | IllegalArgumentException ex) {
                // ⚠️ 只捕获**这两个**（Checkstyle 的 IllegalCatch 禁止 catch RuntimeException）——
                //    而它们恰好覆盖了本解析器会遇到的失败：
                //    值对象抛 `NexoraException`，`Integer.parseInt` 抛 `NumberFormatException`
                //    （它是 `IllegalArgumentException` 的子类）。
                log.warn("端口条目解析失败，已跳过：{}（{}）", trimmed, ex.getMessage());
            }
        }
        return ports;
    }

    /**
     * 解析一个条目。
     *
     * @param entry 形如 {@code 0.0.0.0:2222->22/tcp} 或 {@code 443/tcp}
     * @return 端口
     */
    private static PublishedPort parseEntry(String entry) {
        int arrow = entry.indexOf(ARROW);
        if (arrow < 0) {
            // ② 仅暴露、未发布：`443/tcp` —— **没有宿主部分**
            int slash = entry.lastIndexOf('/');
            String portPart = slash < 0 ? entry : entry.substring(0, slash);
            String protocol = slash < 0 ? DEFAULT_PROTOCOL : entry.substring(slash + 1);
            return new PublishedPort(
                    null, null, firstPort(portPart), normalizeProtocol(protocol), entry);
        }

        String hostPart = entry.substring(0, arrow);
        String containerPart = entry.substring(arrow + ARROW.length());

        // 容器部分：`2181-2182/tcp`
        int slash = containerPart.lastIndexOf('/');
        String containerPortPart = slash < 0 ? containerPart : containerPart.substring(0, slash);
        String protocol = slash < 0 ? DEFAULT_PROTOCOL : containerPart.substring(slash + 1);

        // 宿主部分：`0.0.0.0:2181-2182` / `[::]:3306` / `:::8080`
        // ⚠️ 用 **lastIndexOf(':')** 切 —— IPv6 里有多个冒号（`[::]` 与裸 `::`）
        int colon = hostPart.lastIndexOf(':');
        String hostIp = colon < 0 ? null : hostPart.substring(0, colon);
        String hostPortPart = colon < 0 ? hostPart : hostPart.substring(colon + 1);

        return new PublishedPort(
                normalizeIp(hostIp),
                firstPort(hostPortPart),
                firstPort(containerPortPart),
                normalizeProtocol(protocol),
                entry);
    }

    /**
     * 取端口范围里的**第一个**端口。
     *
     * <p>⚠️ 范围（{@code 2181-2182}）只取第一个 ——
     * <strong>原始文本在 {@link PublishedPort#rawText()} 里保留</strong>，
     * 界面显示用它（否则 {@code 2181-2182} 会被显示成 {@code 2181}）。
     *
     * @param text 端口或范围
     * @return 端口
     * @throws NumberFormatException 不是数字
     */
    private static int firstPort(String text) {
        String trimmed = text.trim();
        int dash = trimmed.indexOf('-');
        String first = dash < 0 ? trimmed : trimmed.substring(0, dash);
        return Integer.parseInt(first);
    }

    /**
     * 归一化 IP（去掉 IPv6 的方括号）。
     *
     * @param ip 原始 IP（可为 {@code null}）
     * @return 归一化后的 IP
     */
    private static String normalizeIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        String trimmed = ip.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    /**
     * 归一化协议。
     *
     * @param protocol 原始协议
     * @return 小写协议；空时默认 {@code tcp}
     */
    private static String normalizeProtocol(String protocol) {
        if (protocol == null || protocol.isBlank()) {
            return DEFAULT_PROTOCOL;
        }
        return protocol.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
