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

/**
 * <b>「06 事件契约声明的订阅数」↔「代码里的订阅者」对账守卫</b>。
 *
 * <h2>⚠️ 为什么需要它（2026-10-27 实测出来的）</h2>
 * <p>各模块 {@code 06-event-contract.md} 开头的声明式表格里有「**订阅 N**」一行：
 * <pre>
 * | **订阅** | **0** | 本模块不依赖任何模块的事件（依赖全是「显式调用/读取」，§四） |
 * </pre>
 * <p>⚠️ 实测已发生漂移：<b>M08 的 06 契约写「订阅：0 个」，而代码里有
 * {@code task/infrastructure/StorageObjectEventListener} 订阅 M19/M14 的两个事件</b>
 * （commit {@code 31b81d8}「M08 对接 M19」加入，契约未回写）。
 * <p>⇒ 本次已把 M08 那两份文档补记；<b>本守卫防的是「下次再漂移」</b>。
 *
 * <h2>判据</h2>
 * <p>对**声明「订阅 0」**的模块：其**生产代码**里不得出现订阅注解
 * （{@code @ApplicationModuleListener} / {@code @EventListener} / {@code @TransactionalEventListener}）。
 * <p>⚠️ <b>只检查「声明 0」的模块</b>：声明了「订阅 N&gt;0」的模块**允许**有订阅者
 * （数量关系太弱 —— 一个类可以订阅多个事件，硬数会误报）。
 *
 * <h2>⚠️ 判据的两个坑（都踩过）</h2>
 * <ol>
 *   <li><b>订阅机制不止一种</b>：M08 用的是 {@code @ApplicationModuleListener}
 *       （Spring Modulith），**不是** {@code @EventListener} ⇒
 *       只 grep {@code @EventListener} 会**漏掉它**（实测差点因此误判「M08 没有订阅者」）；</li>
 *   <li><b>必须排除 {@code src/test/}</b>：测试里出现这些注解名是正常的。</li>
 * </ol>
 *
 * <h2>⚠️ 覆盖面（如实写清）</h2>
 * <p>当前全仓只有 <b>4 个模块</b>用了「订阅 N」这种声明式表格
 * （Database / Log / Monitor / Requirement，均声明 0）。
 * 其余模块用别的写法，<b>本守卫不解析</b>。
 */
@Tag("architecture")
class EventSubscriptionParityGuardTest {

    /** 声明行：`| **订阅** | **0** | …`。 */
    private static final Pattern DECLARED = Pattern.compile(
            "^\\|\\s*\\*{0,2}订阅\\*{0,2}\\s*\\|\\s*\\*{0,2}(\\d+)\\*{0,2}\\s*\\|");

    /** 三种订阅注解（Spring 事件 + Spring Modulith）。 */
    private static final List<String> SUBSCRIPTION_ANNOTATIONS = List.of(
            "@ApplicationModuleListener", "@EventListener", "@TransactionalEventListener");

    @Test
    @DisplayName("⚠️ 06 契约声明「订阅 0」的模块，代码里不得有订阅注解（M08 实测漂移过）")
    void 声明零订阅的模块不得有订阅者() throws IOException {
        Path root = findRepoRoot();
        List<String> mismatches = new ArrayList<>();
        Map<String, String> checked = new LinkedHashMap<>();

        for (Path moduleDir : moduleDirs(root)) {
            String module = moduleDir.getFileName().toString().replace("Nexora_", "");
            Path contract = root.resolve("docs/modules/Nexora_" + module + "/06-event-contract.md");
            if (!Files.isRegularFile(contract)) {
                continue;
            }
            Integer declared = declaredSubscriptions(contract);
            if (declared == null || declared != 0) {
                // ⚠️ 没写「订阅 N」、或声明 N>0 的模块**不在本守卫范围**（那是它的边界）
                continue;
            }
            List<String> offenders = subscribers(moduleDir);
            checked.put(module, offenders.isEmpty() ? "0 ✅" : offenders.size() + " ❌");
            for (String file : offenders) {
                mismatches.add(module + "：" + file);
            }
        }

        // ⚠️ 防假绿：一个模块都没解析到说明形态变了，本守卫会**恒真**
        assertThat(checked)
                .as("⚠️ 一个「订阅 N」声明都没解析到 —— 声明表格的形态变了，本守卫可能**什么都没查**")
                .isNotEmpty();

        assertThat(mismatches)
                .as("⚠️ 以下模块在 06 契约里声明「**订阅 0**」，而代码里**有订阅注解**：\n"
                        + "⚠️ 两者必须选一个改 —— 要么回写契约（像 M08 那样把例外写清楚），\n"
                        + "要么去掉订阅。**不要**让「声明 0」与「实际有」并存（那正是 M08 漂移的形态）：\n      "
                        + String.join("\n      ", mismatches)
                        + "\n  已对照：" + checked)
                .isEmpty();
    }

    // ── 解析 ─────────────────────────────────────────────────────────

    /**
     * 抽契约里声明的订阅数量。
     *
     * @param contract 06 契约文件
     * @return 声明的数量；**没有该形态的声明时返回 {@code null}**
     * @throws IOException 读失败
     */
    private static Integer declaredSubscriptions(Path contract) throws IOException {
        for (String line : Files.readAllLines(contract, StandardCharsets.UTF_8)) {
            Matcher m = DECLARED.matcher(line);
            if (m.find()) {
                return Integer.valueOf(m.group(1));
            }
        }
        return null;
    }

    /**
     * 找出生产代码里的订阅者文件（相对仓库根）。
     *
     * @param moduleDir 模块目录
     * @return 命中文件列表
     * @throws IOException 遍历失败
     */
    private static List<String> subscribers(Path moduleDir) throws IOException {
        List<String> offenders = new ArrayList<>();
        Path src = moduleDir.resolve("src/main/java");
        if (!Files.isDirectory(src)) {
            return offenders;
        }
        try (Stream<Path> stream = Files.walk(src)) {
            for (Path file : stream.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = stripComments(Files.readString(file, StandardCharsets.UTF_8));
                for (String annotation : SUBSCRIPTION_ANNOTATIONS) {
                    if (source.contains(annotation)) {
                        offenders.add(file.getFileName().toString() + "（" + annotation + "）");
                        break;
                    }
                }
            }
        }
        return offenders;
    }

    /**
     * 剥掉行注释、块注释与 javadoc。
     *
     * <p>⚠️⚠️ **必须剥**（`MEMORY.md` 5.1）：实测 `Requirement.java` 的**类注释**里
     * 出现了 {@code @ApplicationModuleListener} 这个词（在讲「异常被吞掉」的表格里），
     * 不剥注释会把它**误判成订阅者**。判据是「**注解用法**」，不是「提到这个名字」。
     *
     * @param source 源码
     * @return 剥掉注释后的源码
     */
    private static String stripComments(String source) {
        // 简化实现：足够用于「判注解用法」——先去掉块注释与 javadoc，再逐行去掉行注释
        String withoutBlock = source.replaceAll("(?s)/\\*.*?\\*/", " ");
        StringBuilder out = new StringBuilder();
        for (String line : withoutBlock.split("\\R")) {
            int idx = line.indexOf("//");
            out.append(idx >= 0 ? line.substring(0, idx) : line).append('\n');
        }
        return out.toString();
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