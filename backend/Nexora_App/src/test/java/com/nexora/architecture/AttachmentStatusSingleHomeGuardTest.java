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

    /**
     * **枚举式转移判定的特征片段**（TD-20 要被收敛掉的那种「各模块自己写一份」的形态）。
     *
     * <p>⚠️⚠️ <strong>判据必须是「枚举常量比较」而不是「javadoc 里那段示例」</strong>
     * （2026-10-25 实测踩到，且**此前一直没有被发现**）：
     * 本守卫第一版匹配的是 {@code this == PENDING && (target == READY || target == FAILED)} ——
     * 而那段表达式<b>只出现在 {@code AttachmentUploadStates} 的 javadoc 里</b>，
     * 真实实现用的是<b>字符串比较</b>（{@code PENDING.equals(from) && (READY.equals(to) …)}）。
     * <p>⇒ 第一版守卫<b>一直在守注释</b>：把 javadoc 那段删掉它才会红，而实现里再抄一份它<b>不红</b>。
     * <p>⚠️ 现在改为匹配 <b>{@code this == PENDING} 这种「枚举实例比较」</b>
     * （那正是三份被删掉的实现里的写法），并**配合 `read()` 剥注释** ⇒ 只认代码、不认注释。
     */
    private static final Pattern TRANSITION_EXPRESSION = Pattern.compile(
            "this\\s*==\\s*PENDING\\s*&&\\s*\\(\\s*target\\s*==\\s*READY");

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

        // ⚠️⚠️ 判据是「**一处都不许有**」，而不是「恰好 Core 那一处」——
        //    因为 Core 的**唯一实现用的是字符串比较**（`PENDING.equals(from)`），
        //    而本判据匹配的是**枚举实例比较**（`this == PENDING && (target == READY…`）
        //    —— 那正是三份被删掉的实现里的写法。Core 自己**不应**命中。
        //    ⇒ 任何文件命中 = 又有人自己写了一份枚举式转移。
        assertThat(offenders)
                .as("⚠️ 以下文件**自己实现**了「附件上传状态」的枚举式转移判定 —— "
                        + "`AGENTS.md` 硬约束 2：同一状态机只能有一个可信实现。\n"
                        + "改为委托 `AttachmentUploadStates.allowsTransition(...)`（TD-20）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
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
        // ⚠️ 且必须是**字符串比较**形态 —— 判据① 正是靠「枚举式写法不存在」成立的，
        //    若这里改成枚举式，判据① 会变成「Core 自己也命中」而报红（那是自洽的，
        //    但会让「唯一实现」这条锚点失去意义）⇒ 钉住它。
        assertThat(core)
                .as("唯一实现改成了枚举比较形态 —— 请同步检查判据① 的期望值")
                .contains("PENDING.equals(from)")
                .contains("READY.equals(to)");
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

    /**
     * 读源码并<b>剥掉注释行</b>（`MEMORY.md` 5.1 / `SourceGuardHygieneTest`）。
     *
     * <p>⚠️ <strong>为什么不剥会静默失效</strong>：本类的断言里有**裸标识符**
     * （如 {@code contains("reviewPolicy")}）—— 那个词<b>在 javadoc 里也会出现</b>。
     * 实测：把字段声明删掉（只留注释）后守卫<b>仍全绿</b>。
     * ⇒ 剥注释 + 用「声明形态」双保险。
     *
     * @param path 源码路径
     * @return 剥掉注释行后的内容
     * @throws IOException 读失败
     */
    private static String read(Path path) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("*") || trimmed.startsWith("//")
                    || trimmed.startsWith("/*") || trimmed.startsWith("import ")) {
                continue;
            }
            int comment = trimmed.indexOf("//");
            if (comment >= 0) {
                trimmed = trimmed.substring(0, comment);
            }
            out.append(trimmed).append('\n');
        }
        return out.toString();
    }
}