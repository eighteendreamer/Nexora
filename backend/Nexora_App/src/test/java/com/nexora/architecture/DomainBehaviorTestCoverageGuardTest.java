package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>「有行为的领域类必须有测试」守卫</b>。
 *
 * <h2>⚠️ 为什么需要它（2026-10-27 实测出来的）</h2>
 * <p>实测 M08 时发现：`TaskAccessPolicy` / `TaskHierarchyPolicy` / `TaskLinkPolicy`
 * **在全仓测试里零提到**，而 `09` 承诺过它们的测试类（其中 `TaskHierarchyPolicy` 的
 * **环检测**逻辑在补测试之前**完全测不到**）。
 * <p>⇒ 把「查零测试的领域类」推广到全仓（本轮实测：**12 处**），并**用守卫防新增**。
 *
 * <h2>⚠️⚠️ 判据为什么必须收窄（宽判据产出 189 处，几乎全是噪音）</h2>
 * <p>第一版判据是「**所有** `domain/**` 下的生产类都要在测试里出现过」⇒ 得到 **189 处**。
 * ⚠️ 其中绝大多数是**值对象 / 枚举 / 错误码 / 异常** —— 它们**不需要**自己的测试
 * （行为在别处被覆盖；或只是数据载体）。
 * <p>⇒ 收窄到「**名字里带行为词**」的类：
 * {@code Policy / Service / Rule / Calculator / Resolver / Checker / Guard / Matcher /
 * Evaluator / Planner / Strategy / Handler / Validator / Factory / Support}。
 * 这是**约定**：本仓这些后缀的类**都是放判定的地方**（见各模块 `01-module-design.md`）。
 * <p>⚠️ 收窄后 **12 处** —— 可人工逐条处理；且**新出现的会被这条守卫抓住**。
 *
 * <h2>⚠️ 豁免清单（写清楚「谁被豁免、为什么」）</h2>
 * <p>豁免**必须**在这里具名登记 —— 否则「豁免」会变成「悄悄放行」。
 *
 * <h2>⚠️ 覆盖面（如实写清）</h2>
 * <p>判据是「类名是否在全仓测试源码里出现过」——
 * ⚠️ 它是**弱判据**（提到名字 ≠ 真的测了行为），
 * 本守卫只提供可全仓自动化的人工复核线索；间接调用可能已有行为覆盖，
 * 注释或字符串仍可能使类名命中；扫描明确排除本守卫，避免自身清单造成假命中。
 * <p>因此，命中或未命中都不证明真实覆盖率；需结合测试断言、执行报告和错误注入验证。
 */
@Tag("architecture")
class DomainBehaviorTestCoverageGuardTest {

    /** 行为词后缀（本仓约定：这些后缀的类放判定）。 */
    private static final List<String> BEHAVIOR_SUFFIXES = List.of(
            "Policy", "Service", "Rule", "Calculator", "Resolver", "Checker", "Guard",
            "Matcher", "Evaluator", "Planner", "Strategy", "Handler", "Validator",
            "Factory", "Support");

    /**
     * 豁免清单：**具名**登记「不需要自己测试的领域类」。
     *
     * <p>⚠️ 只登记**端口**（无实现的接口 —— 行为在实现里，由实现方的测试覆盖）。
     */
    private static final Map<String, String> EXEMPT = Map.of(
            "RuleHitCountPort", "端口（接口，无实现）—— 行为在适配器实现里，由实现方测试覆盖",
            "DomainEventPublisherPort", "端口（接口，无实现）");

    /**
     * ⚠️⚠️ <b>已知待补清单</b>（2026-10-27 首轮扫描的结果）——
     * 这些项仍待补直接策略断言，不代表完全没有间接行为覆盖。
     *
     * <p>⚠️ <b>为什么要有这个清单，而不是让守卫直接报红</b>：
     * 守卫若因 11 处已知项**持续报红**，它就会被无视（`MEMORY.md`：「误报的守卫会被删掉」）。
     * ⇒ 把「**已知待补**」与「**新增漂移**」**分开**：
     * 前者在这里具名登记（**带理由**），后者才报红。
     * <p>⚠️ 本清单**只减不增** —— 补掉一条就删一条；
     * 往这里加条目**必须**在 commit message 里写明理由（否则它就成了「悄悄放行」）。
     */
    private static final Map<String, String> KNOWN_PENDING = Map.ofEntries(
            Map.entry("ProjectCodePolicy", "M06 Project —— 待补（编码 parse/normalize/唯一性）"),
            Map.entry("RequirementCustomFieldValidator", "M07 Requirement —— 待补（自定义字段校验）"),
            Map.entry("RequirementPriorityValidator", "M07 Requirement —— 待补（优先级字典）"));

    /** 类名形态。 */
    private static final Pattern CLASS_DECL = Pattern.compile(
            "\\b(?:public\\s+)?(?:final\\s+)?(?:abstract\\s+)?(?:class|interface|enum|record)\\s+"
                    + "([A-Z][A-Za-z0-9]{3,})");

    @Test
    @DisplayName("⚠️ 「名字带行为词」的领域类必须有测试（实测 M08 三个零测试，其中环检测完全测不到）")
    void 有行为的领域类必须有测试() throws IOException {
        Path root = findRepoRoot();
        List<String> offenders = new ArrayList<>();
        Map<String, Integer> perModule = new LinkedHashMap<>();

        for (Path moduleDir : moduleDirs(root)) {
            String module = moduleDir.getFileName().toString().replace("Nexora_", "");
            int count = 0;
            for (Path file : javaFilesUnder(moduleDir.resolve("src/main/java"), "/domain/")) {
                String simple = file.getFileName().toString().replace(".java", "");
                if (!isBehaviorClass(simple) || EXEMPT.containsKey(simple)) {
                    continue;
                }
                if (mentionedInAnyTest(root, simple)) {
                    continue;
                }
                if (KNOWN_PENDING.containsKey(simple)) {
                    // ⚠️ 已知待补 —— 不报红（避免「守卫因已知项常年报红 ⇒ 被无视」）
                    continue;
                }
                offenders.add(module + "：" + simple);
                count += 1;
            }
            if (count > 0) {
                perModule.put(module, count);
            }
        }

        assertThat(KNOWN_PENDING)
                .as("⚠️ 已知待补清单已清空 ⇒ **请连这条断言一起删掉**（它存在的意义就是「盯着这张清单变短」）")
                .isNotEmpty();
        assertThat(KNOWN_PENDING.size())
                .as("待补清单只减不增（首轮 11 条，当前剩余 3 条）；新增条目必须说明理由")
                .isLessThanOrEqualTo(3);

        assertThat(perModule.keySet())
                .as("⚠️ 以下模块有「零测试的行为类」（**新增漂移**，不在已知待补清单里）"
                        + " —— 每一条都必须处理：\n"
                        + "  ① 补测试（**首选** —— 补之前先读它的 javadoc 确认要守哪条语义）；\n"
                        + "  ② 或具名登记进本类的 `EXEMPT`（**必须写理由**，不能悄悄放过）。\n"
                        + "  ⚠️ 意味着「判定的地方没人守」—— 方向改错不会报错，只会静默放行：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    @Test
    void 守卫清单不能被算作测试引用(@TempDir Path root) throws IOException {
        Path tests = Files.createDirectories(root.resolve("backend/sample/src/test/java"));
        Path ownSource = tests.resolve(DomainBehaviorTestCoverageGuardTest.class.getSimpleName() + ".java");
        String pending = KNOWN_PENDING.keySet().iterator().next();
        Files.writeString(ownSource, pending, StandardCharsets.UTF_8);
        assertThat(mentionedInAnyTest(root, pending)).isFalse();

        Files.writeString(tests.resolve("ActualBehaviorTest.java"),
                "class ActualBehaviorTest { " + pending + " policy; }", StandardCharsets.UTF_8);
        assertThat(mentionedInAnyTest(root, pending)).isTrue();
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 是否是「有行为的」类（名字带行为词后缀）。
     *
     * @param simple 简单类名
     * @return 是返回 {@code true}
     */
    private static boolean isBehaviorClass(String simple) {
        return BEHAVIOR_SUFFIXES.stream().anyMatch(simple::endsWith);
    }

    /**
     * 该类名是否在**任何测试源码**里出现过。
     *
     * @param root   仓库根
     * @param simple 简单类名
     * @return 出现过返回 {@code true}
     * @throws IOException 遍历失败
     */
    private static boolean mentionedInAnyTest(Path root, String simple) throws IOException {
        String needle = "\\b" + Pattern.quote(simple) + "\\b";
        try (Stream<Path> stream = Files.walk(root.resolve("backend"))) {
            for (Path file : stream.filter(f -> f.toString().endsWith(".java")).toList()) {
                String path = file.toString().replace('\\', '/');
                if (!path.contains("/src/test/")
                        || file.getFileName().toString().equals(
                                DomainBehaviorTestCoverageGuardTest.class.getSimpleName() + ".java")) {
                    continue;
                }
                String source = Files.readString(file, StandardCharsets.UTF_8);
                if (Pattern.compile(needle).matcher(source).find()) {
                    return true;
                }
            }
        }
        // ⚠️ 前端测试也可能覆盖（如 Zod schema），一并看
        try (Stream<Path> stream = Files.walk(root.resolve("frontend/src"))) {
            for (Path file : stream.filter(f -> f.toString().contains(".test.")).toList()) {
                if (Files.readString(file, StandardCharsets.UTF_8).contains(simple)) {
                    return true;
                }
            }
        } catch (IOException ignored) {
            // 没有前端目录时忽略
        }
        return false;
    }

    /**
     * 列出某目录下（限定路径片段）的 java 文件。
     *
     * @param base    基目录
     * @param segment 必须包含的路径片段
     * @return 文件列表
     * @throws IOException 遍历失败
     */
    private static List<Path> javaFilesUnder(Path base, String segment) throws IOException {
        if (!Files.isDirectory(base)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(base)) {
            return stream.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> f.toString().replace('\\', '/').contains(segment))
                    .toList();
        }
    }

    /**
     * 列出模块目录。
     *
     * @param root 仓库根
     * @return 模块目录
     * @throws IOException 列目录失败
     */
    private static List<Path> moduleDirs(Path root) throws IOException {
        try (Stream<Path> stream = Files.list(root.resolve("backend/modules"))) {
            return stream.filter(Files::isDirectory).toList();
        }
    }

    /**
     * 找到仓库根（同时含 `backend/` 与 `frontend/`）。
     *
     * @return 仓库根
     */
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