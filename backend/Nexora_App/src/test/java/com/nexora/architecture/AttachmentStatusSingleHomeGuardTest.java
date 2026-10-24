package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@code TD-20} 的守门人：<b>「附件上传状态机」只能有一个可信实现</b>。
 *
 * <h2>⚠️⚠️ 为什么需要它</h2>
 * <p>实测（2026-10-25）：<b>三个模块各写了一份逐字同源的上传状态枚举</b> ——
 * M07 {@code AttachmentStatus} / M08 {@code UploadStatus} / M09 {@code UploadStatus}，
 * 三份的转移判定式<strong>逐字相同</strong>：
 * <pre>{@code
 * boolean allowed = (this == PENDING && (target == READY || target == FAILED))
 *         || (this == FAILED && target == PENDING);
 * }</pre>
 * 而 M09 的 javadoc <b>自己写着</b>「与 M07 的 {@code AttachmentStatus}、M08 的
 * {@code UploadStatus} <b>逐字同源</b>」—— <b>抄的人知道自己在抄</b>。
 *
 * <p>⇒ 违反 {@code AGENTS.md} 硬约束 2。这正是 `HANDOFF.md` 第五节说的
 * 「<b>同一事实两份来源</b>」那一类（它举的例子正是「状态枚举」）。
 *
 * <h2>⚠️ 三条判据（各自独立，不互相掩盖）</h2>
 * <ol>
 *   <li><b>形状只有一处</b>：全仓只有 {@code AttachmentUploadStates} 定义转移判定式；</li>
 *   <li><b>三份都委托</b>：各模块的枚举调用 Core 的实现，而<b>不再自己写转移表达式</b>；</li>
 *   <li><b>反向锚点</b>：三份枚举仍在、且核心实现仍在 ——
 *       防「文件改名/被删 → 守卫扫不到 → 全绿」的假绿。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么判据是「转移表达式」而不是「枚举名」</h2>
 * <p>枚举<b>名字不同是允许的</b>（M07 叫 {@code AttachmentStatus}、M08/M09 叫 {@code UploadStatus}，
 * 那是各模块自己的词汇）。被禁的是<b>规则的第二份实现</b> ——
 * 所以判据取「那段 <b>allowed 表达式</b>在几个文件里出现」。
 */
@Tag("architecture")
class AttachmentStatusSingleHomeGuardTest {

    /** 转移判定式的特征片段（三份实现里逐字相同的那一段）。 */
    private static final Pattern TRANSITION_EXPRESSION = Pattern.compile(
            "this\\s*==\\s*PENDING\\s*&&\\s*\\(\\s*target\\s*==\\s*READY\\s*\\|\\|\\s*target\\s*==\\s*FAILED\\s*\\)");

    /** 唯一实现所在文件（`root.relativize` 之后的形式 —— 判据① 比较的是这个）。 */
    private static final String SINGLE_HOME =
            "backend/Nexora_Core/src/main/java/com/nexora/core/common/state/AttachmentUploadStates.java";

    /** 三份必须委托的枚举（`模块目录 → 类型名`）。 */
    private static final List<String[]> DELEGATORS = List.of(
            new String[] {"Nexora_Requirement", "AttachmentStatus.java"},
            new String[] {"Nexora_Task", "UploadStatus.java"},
            new String[] {"Nexora_TestCase", "UploadStatus.java"});

    @Test
    @DisplayName("TD-20：转移判定式只允许出现在 Core 的唯一实现里（不许各模块再写一份）")
    void 转移判定式只有一处() throws IOException {
        Path root = findRepoRoot();
        List<Path> sources = moduleSources(root);

        // ⚠️ 防假绿：一个源文件都没扫到时必须红
        assertThat(sources.size())
                .as("一个模块源文件都没扫到 —— 路径写错了，下面那条是空匹配")
                .isGreaterThan(500);

        List<String> offenders = new ArrayList<>();
        for (Path source : sources) {
            String text = read(source);
            if (TRANSITION_EXPRESSION.matcher(text).find()) {
                offenders.add(relative(root, source));
            }
        }

        assertThat(offenders)
                .as("⚠️ 以下文件仍**自己实现**了「附件上传状态」的转移判定式 —— "
                        + "`AGENTS.md` 硬约束 2：同一状态机只能有一个可信实现。\n"
                        + "改为委托 `AttachmentUploadStates.allowsTransition(...)`（TD-20）：\n      "
                        + String.join("\n      ", offenders))
                .containsExactly(SINGLE_HOME);
    }

    @Test
    @DisplayName("TD-20：三份枚举都必须委托 Core（公开 API 一字不变，只换实现）")
    void 三份枚举都委托() throws IOException {
        Path root = findRepoRoot();
        for (String[] delegator : DELEGATORS) {
            Path file = findInModule(root, delegator[0], delegator[1]);
            String text = read(file);
            String where = delegator[0] + "/" + delegator[1];

            // ⚠️ 先断言读到的确实是那个枚举，否则路径写错时下面会「空文件恒真」
            assertThat(text).as(where + " 读到了吗").contains("public enum ");

            assertThat(text)
                    .as(where + " 没有委托 Core 的唯一实现 —— 它仍在自己判转移")
                    .contains("AttachmentUploadStates.allowsTransition(");
            assertThat(text)
                    .as(where + " 的 downloadable() 没有委托（三份语义相同，应共用一处）")
                    .contains("AttachmentUploadStates.downloadable(");
            // 公开 API 必须一字不变
            assertThat(text)
                    .as(where + " 的公开方法签名被改动了 —— 本次上提要求「公开 API 一字不变」")
                    .contains("public void requireTransitionTo(")
                    .contains("public boolean downloadable()");
        }
    }

    @Test
    @DisplayName("TD-20：Core 的唯一实现仍在，且含三值（防「文件没了 → 判据①全绿」）")
    void 唯一实现仍在() throws IOException {
        Path root = findRepoRoot();
        String core = read(root.resolve(SINGLE_HOME));

        assertThat(core).as("AttachmentUploadStates 读到了吗").contains("class AttachmentUploadStates");
        assertThat(core)
                .as("AttachmentUploadStates 缺取值 —— 三个模块的库层 CHECK 依赖这三个值")
                .contains("\"PENDING\"")
                .contains("\"READY\"")
                .contains("\"FAILED\"");
        // 转移规则本身必须还在（否则判据① 会因「唯一实现也没了」而全绿）
        assertThat(core)
                .as("AttachmentUploadStates 的转移规则不见了")
                .contains("allowsTransition");
    }

    private static Path findInModule(Path root, String module, String fileName) throws IOException {
        Path base = root.resolve("backend/modules").resolve(module).resolve("src/main/java");
        try (Stream<Path> stream = Files.walk(base)) {
            return stream.filter(path -> path.getFileName().toString().equals(fileName))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("找不到 " + module + "/" + fileName));
        }
    }

    /** 后端全部 Java 源（含 Core 与 App），排除 target。 */
    private static List<Path> moduleSources(Path root) throws IOException {
        List<Path> result = new ArrayList<>();
        for (String scope : List.of("backend/Nexora_Core", "backend/modules", "backend/plugins")) {
            Path base = root.resolve(scope);
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(base)) {
                stream.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !path.toString().replace('\\', '/').contains("/target/"))
                        .forEach(result::add);
            }
        }
        return result;
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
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

    private static String read(Path path) throws IOException {
        return String.join("\n", Files.readAllLines(path, StandardCharsets.UTF_8));
    }
}