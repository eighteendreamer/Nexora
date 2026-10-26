package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * <b>「06 事件契约声明的发布数量」↔「代码里的事件类数」对账守卫</b>。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>各模块 {@code 06-event-contract.md} 开头常有一张**声明式**的表：
 * <pre>
 * | **发布** | **0** | 六个候选逐个核对，没有一个成立（§二） |
 * | **发布** | 12 | 当前无订阅方（§3.3） |
 * </pre>
 * <p>这是**可机械核对**的承诺：声明的条数必须等于
 * {@code com.nexora.<模块>.domain.event} 下 {@code *Event.java} 的**文件数**。
 * <p>⚠️ 本仓库另有一个守卫 {@code DomainEventPublicationGuardTest} 管「每个事件类都有发布方」，
 * 但它<b>不</b>核对「契约声明的数量」—— 那是本守卫的职责（两者互补，不重叠）。
 *
 * <h2>⚠️⚠️ 判据为什么收得这么窄（重要 —— 这是「误报会害死守卫」的实例）</h2>
 * <p>本守卫<b>只</b>解析上面那种**表格形态**的「发布 N」声明。
 * <p>⚠️ 曾尝试过更宽的判据（「06 里提到的所有驼峰 `XxxEvent` 名，在代码里都要有同名类」），
 * 实测得到 <b>33 处候选 —— <u>全部是误报</u></b>：
 * 各模块的 06 是**论证型文档**，大量事件名出现在
 * 「**候选事件逐条核对 → 为什么不成立**」表、「**为什么没有 `XxxEvent`**」小节里
 * （例如 M14 的 6 个候选全写在「为什么不成立」列）。
 * ⇒ **「提到了这个名字」≠「承诺要发这个事件」**。
 * <p>⇒ 若用宽判据，这个守卫会**天天误报**，然后被删掉（比没有守卫更糟）。
 * 因此这里只认**声明式表格**：新增模块若采用该形态会自动纳入，
 * 而「论证型文字」不会干扰。
 *
 * <h2>⚠️ 覆盖面（如实写清）</h2>
 * <p>当前全仓只有 <b>4 个模块</b>用了这种表格形态
 * （Database / Log / Monitor 声明 0 个；Requirement 声明 12 个）。
 * 其余模块的 06 用别的写法（如「## 2. 本模块发布的事件」小节 + 表格），<b>本守卫不解析</b>。
 */
@Tag("architecture")
class EventContractCountParityGuardTest {

    /** 声明行：`| **发布** | 12 | …` 或 `| 发布 | **0** |`。 */
    private static final Pattern DECLARED_COUNT = Pattern.compile(
            "^\\|\\s*\\*{0,2}发布\\*{0,2}\\s*\\|\\s*\\*{0,2}(\\d+)\\*{0,2}\\s*\\|");

    @Test
    @DisplayName("⚠️ 06 契约声明的「发布 N」必须等于代码里的事件类数（只认声明式表格）")
    void 契约声明的事件数等于代码类数() throws IOException {
        Path root = findRepoRoot();
        List<String> mismatches = new ArrayList<>();
        Map<String, String> checked = new TreeMap<>();

        for (Path moduleDir : moduleDirs(root)) {
            String module = moduleDir.getFileName().toString().replace("Nexora_", "");
            Path contract = root.resolve("docs/modules/Nexora_" + module + "/06-event-contract.md");
            if (!Files.isRegularFile(contract)) {
                continue;
            }
            Integer declared = declaredCount(contract);
            if (declared == null) {
                // ⚠️ 没写「发布 N」表格的模块**不算缺口** —— 那只是没采用该写法（本守卫的边界）
                continue;
            }
            int actual = countEventClasses(moduleDir);
            checked.put(module, declared + " vs " + actual + "（代码）");
            if (declared != actual) {
                mismatches.add(module + "：契约声明 " + declared + " 个、代码实际 " + actual + " 个");
            }
        }

        // ⚠️ 防假绿：一个模块都没解析到说明形态变了，本守卫会**恒真**
        assertThat(checked)
                .as("⚠️ 一个「发布 N」声明都没解析到 —— 声明表格的形态变了，"
                        + "本守卫可能已经**什么都没查**")
                .isNotEmpty();

        assertThat(mismatches)
                .as("⚠️ 以下模块的「06 声明的事件数」与「代码事件类数」不一致：\n"
                        + "⚠️ 两边必须选一个改（多一个少一个都要有理由）：\n      "
                        + String.join("\n      ", mismatches)
                        + "\n  已对照：" + checked)
                .isEmpty();
    }

    // ── 解析 ─────────────────────────────────────────────────────────

    /**
     * 抽契约里声明的发布数量。
     *
     * @param contract 06 契约文件
     * @return 声明的数量；**没有该形态的声明时返回 {@code null}**
     * @throws IOException 读失败
     */
    private static Integer declaredCount(Path contract) throws IOException {
        for (String line : Files.readAllLines(contract, StandardCharsets.UTF_8)) {
            Matcher m = DECLARED_COUNT.matcher(line);
            if (m.find()) {
                return Integer.valueOf(m.group(1));
            }
        }
        return null;
    }

    /**
     * 数模块里的领域事件类（`domain/event/*Event.java`）。
     *
     * @param moduleDir 模块目录
     * @return 类数
     * @throws IOException 遍历失败
     */
    private static int countEventClasses(Path moduleDir) throws IOException {
        Path events = moduleDir.resolve("src/main/java");
        if (!Files.isDirectory(events)) {
            return 0;
        }
        try (Stream<Path> stream = Files.walk(events)) {
            return (int) stream
                    .filter(p -> p.getParent() != null
                            && "event".equals(p.getParent().getFileName().toString())
                            && p.getFileName().toString().endsWith("Event.java"))
                    .count();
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