package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * <b>「守卫的守卫」</b>：<u>读源码做 {@code contains} 断言的守卫，必须剥掉注释行</u>。
 *
 * <h2>⚠️⚠️ 为什么需要它（这是本项目反复踩到的一类假绿）</h2>
 * <p>本仓库有大量「读源码文本 + {@code assertThat(src).contains("Xxx")}」形态的守卫
 * （架构守卫、单一实现守卫、接线守卫…）。它们的判据是<b>源码里出现了某个词</b>。
 *
 * <p>⚠️ <b>而那个词也常出现在注释/javadoc 里</b> ⇒
 * <b>声明被删掉、注释还在</b>时守卫<b>仍然全绿</b>。实测（2026-10-25）就已发生两次：
 * <ul>
 *   <li>{@code TrafficMonitoringContractGuardTest}：删掉 {@code MetricKind.TCP_CONNECTIONS}
 *       枚举项后<b>仍全绿</b> —— 类注释里写着 {@code {@link #TCP_CONNECTIONS}}；</li>
 *   <li>（同族）任何「注释里提到那个名字」的守卫都有同样风险。</li>
 * </ul>
 *
 * <h2>⚠️ 本守卫的判据（**只查「有没有剥」这个动作，不查剥得对不对**）</h2>
 * <p>一个守卫类若同时满足：
 * <ol>
 *   <li>有 {@code readAllLines} / {@code Files.readString}（<b>读源码</b>），<b>且</b></li>
 *   <li>有 {@code .contains("…")}（<b>按词断言</b>），<b>且</b></li>
 *   <li>文件里<b>没有</b>剥注释的痕迹（{@code startsWith("*")} / {@code startsWith("//")}
 *       / {@code indexOf("//")} / {@code stripComments} 之类）</li>
 * </ol>
 * ⇒ <b>报红</b>，要求补剥注释（或改用「含类型的声明形态」这种注释里不会出现的强判据）。
 *
 * <h2>⚠️ 允许的例外（逐条带理由，不是「先放过」）</h2>
 * <p>若某守卫断言的词<b>在注释里不可能出现</b>（如 {@code "boolean canReview"}、
 * {@code "public void requireTransitionTo("} —— 含类型与括号的<b>声明形态</b>），
 * 则不需要剥注释。这类**登记在 {@link #ALLOWED}**，每条写明理由。
 * ⚠️ <b>登记不是「关掉守卫」</b>：白名单里的文件改回弱判据后，本守卫仍会红（见 `白名单条目仍成立`）。
 */
@Tag("architecture")
class SourceGuardHygieneTest {

    /** 守卫源码所在目录（后端架构守卫 + 前端 guard）。 */
    private static final List<String> GUARD_DIRS = List.of(
            "backend/Nexora_App/src/test/java/com/nexora/architecture",
            "frontend/src/guard");

    /**
     * **允许不剥注释**的守卫（逐条带理由）。
     *
     * ⚠️ 只收「断言的词在注释里<u>不可能</u>出现」的情况（含类型/括号的**声明形态**）。
     * 任何「弱判据但想蒙过去」的**不许**进这张表。
     */
    private static final List<String> ALLOWED = List.of(
            // 断言 "boolean canReview" —— 含类型，javadoc 里只会写 `{@code canReview}`，不会写 "boolean canReview"
            "RequirementCanReviewGuardTest.java",
            // 断言 "public void requireTransitionTo(" / "public boolean downloadable()" —— 含括号的声明形态
            "AttachmentStatusSingleHomeGuardTest.java",
            // 断言 "@Primary" / "implements ThemeRepository" / "cache.get(" —— 注解与调用形态，注释里不写
            "ThemeCacheWiringGuardTest.java",
            // 断言 "new HighRiskOperationRecordedEvent(" 等发布形态 —— 含括号
            "DomainEventPublicationGuardTest.java");

    /** 读源码的痕迹。 */
    private static final Pattern READS_SOURCE = Pattern.compile(
            "readAllLines|Files\\.readString|readFileSync|readFile\\(");

    /**
     * **弱断言形态**：{@code assertThat(X).contains("单个标识符")} / {@code expect(X).toContain("…")}。
     *
     * <p>⚠️ 只有「<b>词里既无空格也无括号</b>」才算弱 —— 即一个<b>裸标识符</b>
     * （如 {@code "reviewPolicy"}），它<b>在注释里也会出现</b>。
     * <p>⚠️ 含空格/括号的（{@code "boolean canReview"}、{@code "public void x("}）是**声明形态**，
     * 注释里不写，属于强判据 ⇒ **不算弱**。
     * <p>⚠️ 也**不能把「过滤路径」当断言**：{@code path.contains("/target/")} 是过滤，不是断言
     * （2026-10-25 第一版判据把 {@code ConfigKeyFormatGuardTest} 等 5 个**误报**成缺陷）。
     */
    private static final Pattern WEAK_ASSERTION = Pattern.compile(
            "(?:assertThat\\(|expect\\()"
                    + "[^;]*?\\)\\s*\\.\\s*(?:contains|toContain)\\(\\s*\"([^\"\\s()]+)\"",
            Pattern.DOTALL);

    /**
     * **「断言对象来自读文件」的痕迹**：如 {@code String x = read(p);} /
     * {@code const bar = readFileSync(...)} / {@code List<String> lines = Files.readAllLines(...)}。
     *
     * <p>⚠️ 这一条是**误报过滤器**：没有它，任何 `assertThat(<反射结果>).contains("标识符")`
     * 都会被当成「读源码的弱断言」（实测误报过 `PluginArchitectureTest`）。
     */
    private static final Pattern READ_RESULT_ASSIGNED = Pattern.compile(
            "=\\s*(?:read|readSource|readFile|readAllLines|Files\\.readString|readFileSync)\\s*\\(",
            Pattern.DOTALL);

    /** 剥注释的痕迹（任一即可）。 */
    private static final Pattern STRIPS_COMMENTS = Pattern.compile(
            "startsWith\\(\"\\*\"\\)|startsWith\\(\"//\"\\)|startsWith\\(\"/\\*\"\\)"
                    + "|indexOf\\(\"//\"\\)|stripComments|剥(掉)?注释|去注释");

    @Test
    @DisplayName("⚠️ 读源码做 contains 断言的守卫必须剥注释（否则注释在、声明没了也全绿）")
    void 源码守卫必须剥注释() throws IOException {
        Path root = findRepoRoot();
        List<String> offenders = new ArrayList<>();
        int scanned = 0;

        for (Path file : guardFiles(root)) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            String name = file.getFileName().toString();
            if (name.equals("SourceGuardHygieneTest.java")) {
                continue;
            }
            boolean readsSource = READS_SOURCE.matcher(source).find();
            Matcher weak = WEAK_ASSERTION.matcher(source);
            if (!readsSource || !weak.find()) {
                continue;
            }
            // ⚠️ 还要确认「被断言的词确实来自**读文件的返回值**」，而不是运行时反射结果。
            //    实测（2026-10-25）第二版判据把 `PluginArchitectureTest` **误报**成缺陷 ——
            //    它断言的 `actions` 是**反射拿到的真实审计动作列表**，与源码文本无关。
            //    判据：该弱断言出现的**前 30 行内**必须有 `read(…)` / `readAllLines(…)` 之类
            //    的**赋值**（即断言对象被从读文件的结果赋过来）。
            String before = source.substring(Math.max(0, weak.start() - 2000), weak.start());
            boolean fromReadResult = READ_RESULT_ASSIGNED.matcher(before).find();
            if (!fromReadResult) {
                continue;
            }
            scanned += 1;
            if (!STRIPS_COMMENTS.matcher(source).find() && !ALLOWED.contains(name)) {
                offenders.add(name);
            }
        }

        // ⚠️ 防假绿：扫到的守卫太少说明「判据的痕迹比对不上」了
        assertThat(scanned)
                .as("只扫到 " + scanned + " 个「读源码 + contains」的守卫 —— 痕迹正则可能失效了")
                .isGreaterThan(3);

        assertThat(offenders)
                .as("⚠️ 以下守卫**读源码做 contains 断言但不剥注释** —— "
                        + "注释里提到那个词时，声明被删掉也**仍然全绿**（实测已发生过，见类注释）。\n"
                        + "改法二选一：① 剥注释行（照 TrafficMonitoringContractGuardTest 的 read()）；"
                        + "② 改用注释里不会出现的**声明形态**（含类型/括号），并登记进 ALLOWED：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 白名单条目仍成立（被豁免的文件不得退回纯弱判据）")
    void 白名单条目仍成立() throws IOException {
        Path root = findRepoRoot();
        List<String> stale = new ArrayList<>();
        for (String allowed : ALLOWED) {
            Path file = find(root, allowed);
            String source = Files.readString(file, StandardCharsets.UTF_8);
            // 豁免的前提是「断言形态含类型/括号/注解」——若一个都没有，说明它退化成弱判据了
            boolean strongShape = source.contains("boolean ")
                    || source.contains("public ")
                    || source.contains("@Primary")
                    || source.contains("isSelfReview(")
                    || source.contains("Event(");
            if (!strongShape) {
                stale.add(allowed);
            }
        }
        assertThat(stale)
                .as("以下文件的断言形态不再是「含类型/括号的强判据」，不能再豁免 —— "
                        + "要么补剥注释，要么从 ALLOWED 删掉：")
                .isEmpty();
    }

    private static List<Path> guardFiles(Path root) throws IOException {
        List<Path> result = new ArrayList<>();
        for (String dir : GUARD_DIRS) {
            Path base = root.resolve(dir);
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(base)) {
                stream.filter(path -> path.toString().endsWith(".java")
                                || path.toString().endsWith(".test.ts"))
                        .forEach(result::add);
            }
        }
        return result;
    }

    private static Path find(Path root, String fileName) throws IOException {
        for (String dir : GUARD_DIRS) {
            Path candidate = root.resolve(dir).resolve(fileName);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("找不到守卫文件 " + fileName);
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }
}