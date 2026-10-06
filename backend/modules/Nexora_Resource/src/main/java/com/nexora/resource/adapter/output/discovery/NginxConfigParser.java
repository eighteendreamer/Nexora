package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.NginxServerName;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code nginx -T} 输出的解析器（纯函数）。
 *
 * <h2>⚠️⚠️ 核实程度：<u>按文档实现，不是按实测实现</u></h2>
 * <p><strong>本机没有安装 nginx</strong>，因此本类的样本<strong>全部是按文档构造的</strong>
 * （{@code 09-test-plan} §二 已标注）。
 * <p>⚠️ 因此它与 {@link ContainerSectionParser}（有本机实测样本）
 * <strong>不是一个可信度等级</strong> —— 这是如实标注，不是谦虚。
 *
 * <h2>⚠️ {@code nginx -T} 的输出形状</h2>
 * <pre>
 * # configuration file /etc/nginx/nginx.conf:
 * user  nginx;
 * http {
 *     server {
 *         listen 80 default_server;
 *         server_name _;
 *         root /var/www/html;
 *     }
 * }
 * # configuration file /etc/nginx/conf.d/app.conf:
 * server {
 *     listen 443 ssl;
 *     server_name app.example.com www.example.com;
 *     location / {
 *         proxy_pass http://127.0.0.1:5001;
 *     }
 * }
 * </pre>
 *
 * <h2>⚠️⚠️ 自然键是「{@code server_name} 组合 + {@code listen} 组合」→ 哈希</h2>
 * <p>不能直接做唯一约束（jsonb 数组顺序无关、拼成文本会超 btree 上限），
 * 因此算 {@code sha256(排序后的两个列表)}。
 * <p>⚠️ <strong>必须排序</strong> —— {@code nginx -T} 里 {@code server_name} 的顺序
 * <strong>无意义</strong>（同一个站点两次输出可能顺序不同）。
 *
 * <h2>⚠️ 花括号计数（而不是正则）</h2>
 * <p>{@code server} 块可以嵌套 {@code location} / {@code if} 块 ——
 * 用正则匹配「{@code server {...}}」会在<strong>第一个 {@code }}</strong> 处停下，
 * 而那是内层块的结尾。
 * <p>因此本类用<strong>花括号计数</strong>找块的边界。
 */
public final class NginxConfigParser {

    private static final Logger log = LoggerFactory.getLogger(NginxConfigParser.class);

    /** {@code # configuration file <path>:} —— nginx -T 在每个文件前打这一行。 */
    private static final Pattern CONFIG_FILE =
            Pattern.compile("^#\\s*configuration file\\s+(.+?):\\s*$");

    /** {@code server_name a b c;} */
    private static final Pattern SERVER_NAME = Pattern.compile("server_name\\s+([^;]+);");

    /** {@code listen 443 ssl default_server;} */
    private static final Pattern LISTEN = Pattern.compile("listen\\s+([^;]+);");

    /** {@code root /var/www;} */
    private static final Pattern ROOT = Pattern.compile("\\broot\\s+([^;]+);");

    /** {@code proxy_pass http://127.0.0.1:5001;} */
    private static final Pattern PROXY_PASS = Pattern.compile("proxy_pass\\s+([^;]+);");

    /** 工具类，不实例化。 */
    private NginxConfigParser() {
    }

    /**
     * 解析 {@code nginx -T} 的输出。
     *
     * @param sectionOutput 该节输出
     * @return 站点列表（**解析失败的块被跳过**）
     */
    public static List<DiscoveredNginxSite> parse(String sectionOutput) {
        if (sectionOutput == null || sectionOutput.isBlank()) {
            return List.of();
        }
        List<DiscoveredNginxSite> sites = new ArrayList<>();
        String currentFile = null;
        List<String> lines = List.of(sectionOutput.split("\\R"));

        int index = 0;
        while (index < lines.size()) {
            String line = lines.get(index);
            Matcher fileMatcher = CONFIG_FILE.matcher(line.trim());
            if (fileMatcher.matches()) {
                currentFile = fileMatcher.group(1).trim();
                index++;
                continue;
            }
            if (startsServerBlock(line)) {
                int end = findBlockEnd(lines, index);
                List<String> block = lines.subList(index, Math.min(end + 1, lines.size()));
                DiscoveredNginxSite site = toSite(block, currentFile);
                if (site != null) {
                    sites.add(site);
                }
                index = end + 1;
                continue;
            }
            index++;
        }
        return sites;
    }

    /**
     * 判断一行是否开始一个 {@code server} 块。
     *
     * @param line 行
     * @return {@code true} 表示是
     */
    private static boolean startsServerBlock(String line) {
        String trimmed = stripComment(line).trim();
        return trimmed.equals("server {") || trimmed.startsWith("server {")
                || trimmed.matches("server\\s*\\{");
    }

    /**
     * 找块的结束行（**花括号计数**）。
     *
     * @param lines 所有行
     * @param start 起始行号
     * @return 结束行号（**未闭合时返回最后一行**）
     */
    private static int findBlockEnd(List<String> lines, int start) {
        int depth = 0;
        for (int i = start; i < lines.size(); i++) {
            String line = stripComment(lines.get(i));
            for (int c = 0; c < line.length(); c++) {
                char ch = line.charAt(c);
                if (ch == '{') {
                    depth++;
                } else if (ch == '}') {
                    depth--;
                    if (depth == 0) {
                        return i;
                    }
                }
            }
        }
        log.warn("Nginx server 块未闭合（从第 {} 行开始）", start);
        return lines.size() - 1;
    }

    /**
     * 一个块 → 站点。
     *
     * @param block       块的所有行
     * @param configFile  当前配置文件（可为 {@code null}）
     * @return 站点；没有 {@code server_name} 时为空
     */
    private static DiscoveredNginxSite toSite(List<String> block, String configFile) {
        String joined = String.join(" ", block.stream().map(NginxConfigParser::stripComment).toList());

        List<NginxServerName> serverNames = new ArrayList<>();
        Matcher nameMatcher = SERVER_NAME.matcher(joined);
        while (nameMatcher.find()) {
            for (String name : nameMatcher.group(1).trim().split("\\s+")) {
                String cleaned = name.trim().replace("\"", "");
                if (cleaned.isEmpty()) {
                    continue;
                }
                try {
                    serverNames.add(new NginxServerName(cleaned));
                } catch (com.nexora.core.common.exception.NexoraException
                         | IllegalArgumentException ex) {
                    log.warn("server_name 非法，已跳过：{}", cleaned);
                }
            }
        }
        if (serverNames.isEmpty()) {
            // ⚠️ 没有 server_name 的 server 块不是「一个站点」（它只是配置片段）
            return null;
        }

        List<String> listenPorts = new ArrayList<>();
        Matcher listenMatcher = LISTEN.matcher(joined);
        while (listenMatcher.find()) {
            listenPorts.add(listenMatcher.group(1).trim());
        }

        List<String> proxyPasses = new ArrayList<>();
        Matcher proxyMatcher = PROXY_PASS.matcher(joined);
        while (proxyMatcher.find()) {
            proxyPasses.add(proxyMatcher.group(1).trim());
        }

        Matcher rootMatcher = ROOT.matcher(joined);
        String rootPath = rootMatcher.find() ? rootMatcher.group(1).trim() : null;

        return new DiscoveredNginxSite(
                siteKey(serverNames, listenPorts),
                serverNames, listenPorts, configFile, rootPath, proxyPasses);
    }

    /**
     * 计算自然键：{@code sha256(排序后的 server_name + "||" + 排序后的 listen)}。
     *
     * <p>⚠️ <strong>必须排序</strong> —— {@code nginx -T} 里 {@code server_name} 的顺序无意义，
     * 而 jsonb 数组<strong>顺序不同就不相等</strong>。
     *
     * @param serverNames 域名
     * @param listenPorts 监听
     * @return 64 位十六进制
     */
    public static String siteKey(List<NginxServerName> serverNames, List<String> listenPorts) {
        TreeSet<String> names = new TreeSet<>();
        serverNames.forEach(name -> names.add(name.value().toLowerCase(Locale.ROOT)));
        TreeSet<String> ports = new TreeSet<>();
        listenPorts.forEach(port -> ports.add(port.toLowerCase(Locale.ROOT)));
        String canonical = String.join("\\n", names) + "||" + String.join("\\n", ports);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    /**
     * 去掉行内注释（{@code #} 之后的部分）。
     *
     * <p>⚠️ <strong>不去掉 {@code # configuration file} 行</strong> ——
     * 那一行在调用它之前就已经被单独匹配了。
     *
     * @param line 行
     * @return 去注释后的行
     */
    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }
}
