package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code 实施文档 §57 Secrets} 的守门人：<b>主源码里不得出现明文密钥</b>。
 *
 * <h2>⚠️⚠️ 为什么需要它</h2>
 * <p>§57 与 {@code AGENTS.md} 都写着「所有 Secrets 禁止明文进入代码、日志、审计、示例」，
 * 但此前**没有任何东西在拦**。而这类事故的形态很固定：
 * <ul>
 *   <li>调试时把真实 key 粘进 {@code application.yml}「先跑起来」；</li>
 *   <li>把一处 {@code String apiKey = "sk-live-..."} 留在常量里当默认值。</li>
 * </ul>
 * <p>两者都<b>能编译、能跑、测试全绿</b> —— 只有在代码公开或日志外泄时才被发现，
 * 而那时密钥已经用出去了。**这是少数「发现时已经晚了」的缺陷**，所以值得一个静态守卫。
 *
 * <h2>⚠️ 只扫 {@code src/main} 与前端源码，不扫测试</h2>
 * <p>测试夹具**需要**假密钥（{@code "sk-test-123"}），扫测试只会逼人写更隐蔽的假密钥。
 * 代价如实登记：**测试里的真实密钥拦不住** —— 这一条靠评审。
 *
 * <h2>⚠️ 断言的是「像密钥的东西」，不是「出现了 secret 这个词」</h2>
 * <p>源码里到处都是 {@code NEXORA_SECRET_MASTER_KEY} 这类**变量名**与
 * {@code ${...}} **占位符** —— 按词判会永远红（本项目在插件守卫上踩过同一个坑）。
 * 因此只匹配三种**取值形态**：私钥块、{@code sk-} 开头的长串、以及
 * 「密钥类名字 = 一长串字面量」。
 */
@DisplayName("§57 Secrets：主源码里不得出现明文密钥")
class SecretHygieneGuardTest {

    /** 扫描根（相对仓库根）。 */
    private static final List<String> SCAN_ROOTS =
            List.of("backend", "frontend/src");

    /** 私钥块（PEM）。 */
    private static final Pattern PRIVATE_KEY =
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----");

    /** 常见密钥前缀 + 足够长的随机串（{@code sk-} / {@code AKIA} 等）。 */
    private static final Pattern KEY_LITERAL =
            Pattern.compile("\\b(sk|rk|pk)-[A-Za-z0-9_-]{20,}|\\bAKIA[0-9A-Z]{16}\\b");

    /**
     * 「密钥类名字 = 一长串字面量」。
     *
     * <p>⚠️ 值里出现 {@code ${...}} 的是占位符、出现 {@code <} 的是文档占位 —— 都放过。
     */
    private static final Pattern ASSIGNED_SECRET = Pattern.compile(
            "(?i)\\b(password|passwd|secret|api[-_]?key|access[-_]?key|token|credential)\\b"
                    + "\\s*[:=]\\s*\"([^\"$<>{}\\s]{16,})\"");

    /**
     * 允许出现的字面量（**必须写清为什么安全**）。
     *
     * <p>⚠️ 这张表是**例外清单**，不是白名单兜底：往里加东西前先问
     * 「这真的是密钥吗？如果是，就不该出现在源码里」。
     */
    private static final List<String> ALLOWED = List.of(
            // 日志脱敏器的测试样例前缀（M13 的 LogSanitizer 会把它们打码）
            "***");

    @Test
    @DisplayName("扫描范围非空：**后端与前端都必须**扫到文件")
    void 扫描范围非空() {
        List<Path> files = sourceFiles();
        long backendFiles = files.stream()
                .filter(path -> path.toString().replace('\\', '/').contains("/backend/"))
                .count();
        long frontendFiles = files.stream()
                .filter(path -> path.toString().replace('\\', '/').contains("/frontend/src/"))
                .count();
        // ⚠️ 只看总数是不够的：第一版就是「前端几千个文件」把「后端 0 个」掩盖了，
        //    于是塞了密钥也照样绿。→ 必须**逐根**断言。
        assertThat(backendFiles)
                .as("⚠️ 后端一个文件都没扫到 —— 分隔符或过滤条件写错了")
                .isGreaterThan(100);
        assertThat(frontendFiles)
                .as("⚠️ 前端一个文件都没扫到 —— 分隔符或过滤条件写错了")
                .isGreaterThan(100);
    }

    @Test
    @DisplayName("主源码里没有明文密钥")
    void 主源码没有明文密钥() {
        List<String> findings = new ArrayList<>();
        for (Path file : sourceFiles()) {
            String text = read(file);
            collect(findings, file, PRIVATE_KEY, text, "私钥块");
            collect(findings, file, KEY_LITERAL, text, "密钥字面量");
            Matcher assigned = ASSIGNED_SECRET.matcher(text);
            while (assigned.find()) {
                String value = assigned.group(2);
                if (ALLOWED.contains(value)) {
                    continue;
                }
                findings.add(file.getFileName() + " :: 「" + assigned.group(1)
                        + "」被赋了一个 " + value.length() + " 字符的字面量（疑似明文密钥）");
            }
        }
        assertThat(findings)
                .as("⚠️ §57：Secrets 不得明文进入代码 —— 请改成环境变量 / 配置中心 / 密钥管理")
                .isEmpty();
    }

    // ------------------------------------------------------------ 内部

    /**
     * 用某个模式收集命中。
     *
     * @param findings 结果收集器
     * @param file     文件
     * @param pattern  模式
     * @param text     文件内容
     * @param label    人类可读的分类
     */
    private static void collect(
            List<String> findings, Path file, Pattern pattern, String text, String label) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            // ⚠️ 只报「哪个文件 + 哪一类」，**不把命中的内容打进断言消息** ——
            //    否则密钥会顺着 CI 日志再泄一次（这正是 §57 要防的）
            findings.add(file.getFileName() + " :: " + label + "（位置 " + matcher.start() + "）");
        }
    }

    private static List<Path> sourceFiles() {
        Path root = repoRoot();
        List<Path> files = new ArrayList<>();
        for (String scanRoot : SCAN_ROOTS) {
            Path dir = root.resolve(scanRoot);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(dir)) {
                stream.filter(Files::isRegularFile)
                        // ⚠️⚠️ **必须归一分隔符**：Windows 路径是 `\src\main\`，
                        //    直接用 `contains("/src/main/")` 会**一个后端文件都匹配不到**，
                        //    而「扫描范围非空」又被前端的几千个文件满足 → 守卫假绿。
                        //    （2026-10-21 红验证抓到的：塞了 `sk-live-...` 仍然绿。）
                        .map(path -> new Object[] {path, path.toString().replace('\\', '/')})
                        .filter(pair -> ((String) pair[1]).contains("/src/main/")
                                || ((String) pair[1]).contains("/frontend/src/"))
                        .map(pair -> (Path) pair[0])
                        .filter(path -> {
                            String name = path.getFileName().toString();
                            return name.endsWith(".java")
                                    || name.endsWith(".ts")
                                    || name.endsWith(".tsx")
                                    || name.endsWith(".yml")
                                    || name.endsWith(".yaml")
                                    || name.endsWith(".properties");
                        })
                        .filter(path -> !path.toString().contains("/target/"))
                        .forEach(files::add);
            } catch (IOException broken) {
                throw new UncheckedIOException(broken);
            }
        }
        return files;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static Path repoRoot() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null) {
            if (Files.exists(dir.resolve("backend/Nexora_App"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根目录（从 " + Paths.get("").toAbsolutePath() + " 向上）");
    }
}
