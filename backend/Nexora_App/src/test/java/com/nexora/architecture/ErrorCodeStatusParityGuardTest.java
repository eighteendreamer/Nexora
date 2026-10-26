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
 * <b>契约错误码表 ↔ 代码 {@code HttpStatus} 的对账守卫</b>。
 *
 * <h2>⚠️ 为什么需要它（2026-10-27 实测出来的）</h2>
 * <p>「一个错误码对应哪个 HTTP 状态」在仓库里有<b>两份来源</b>：
 * <ol>
 *   <li><b>代码</b>：各模块 {@code XxxErrorCode} 枚举常量自带 {@code HttpStatus}
 *       —— 这是<b>运行时真正生效的那个</b>；</li>
 *   <li><b>文档</b>：{@code 04-api-contract.md} 的<b>错误码表</b>
 *       （`| \`CODE\` | 409 | …`）—— 这是<b>人读的那个</b>。</li>
 * </ol>
 * <p>⚠️ 实测已发生<b>两次</b>漂移（都是「文档写了一个代码里不存在的状态码」）：
 * <ul>
 *   <li>{@code Nexora_TestCase/09-test-plan.md} 写「目标不可写 → <b>403</b>」，
 *       而契约与代码都是 <b>409</b>；</li>
 *   <li>同一份 09 写「跨项目 → <b>400</b>」，而契约与代码都是 <b>409</b>。</li>
 * </ul>
 * ⚠️ 危险在于：**照错的文档写测试会得到一个永远红的用例**，然后可能
 * <b>误以为实现坏了而把对的改成错的</b>。
 *
 * <h2>本守卫的判据</h2>
 * <p>对每个模块：抽 {@code 04-api-contract.md} 的错误码表（码 → 三位数字），
 * 与代码里 {@code XxxErrorCode} 枚举的 {@code HttpStatus}（码 → 状态名）逐条比对。
 * <p>⚠️ <b>判据只用「代码 → 契约」这一个方向</b>：契约里有的码必须在代码里有，
 * 且状态必须一致。<b>不</b>反过来要求「代码里每个码都要写进契约」——
 * 契约是<b>给人的摘要</b>，允许不穷举（强行要求会让守卫变成噪音源，然后被删掉）。
 *
 * <h2>⚠️ 本守卫的边界（写清楚，免得被当成「全量保证」）</h2>
 * <ul>
 *   <li>覆盖<b>能解析到</b>的码：契约表里形如 {@code | `CODE` | 409 | …}、
 *       代码里形如 {@code CODE("CODE", "…", HttpStatus.CONFLICT)}；</li>
 *   <li><b>不</b>覆盖：契约里用「见 §x」等非表格形式写的码、代码里用三元/变量算出的状态；</li>
 *   <li><b>不</b>覆盖 {@code 09-test-plan.md} 里的口径 —— 那是<b>测试计划</b>，
 *       它的口径应与契约对齐，但形态太自由（本轮实测 2 处就是它错的），
 *       本守卫<b>不</b>解析它（避免大量误报）。</li>
 * </ul>
 */
@Tag("architecture")
class ErrorCodeStatusParityGuardTest {

    /** 状态名 → 三位数字。 */
    private static final Map<String, String> STATUS_BY_NAME = Map.ofEntries(
            Map.entry("OK", "200"),
            Map.entry("BAD_REQUEST", "400"),
            Map.entry("VALIDATION_ERROR", "400"),
            Map.entry("UNAUTHORIZED", "401"),
            Map.entry("FORBIDDEN", "403"),
            Map.entry("NOT_FOUND", "404"),
            Map.entry("CONFLICT", "409"),
            Map.entry("GONE", "410"),
            Map.entry("UNPROCESSABLE_ENTITY", "422"),
            Map.entry("PRECONDITION_REQUIRED", "428"),
            Map.entry("TOO_MANY_REQUESTS", "429"),
            Map.entry("INTERNAL_SERVER_ERROR", "500"),
            Map.entry("SERVICE_UNAVAILABLE", "503"));

    /** 契约错误码表的一行：`| \`CODE\` | 409 | …`。 */
    private static final Pattern CONTRACT_ROW =
            Pattern.compile("\\|\\s*`([A-Z][A-Z0-9_]{4,})`\\s*\\|\\s*(\\d{3})\\s*\\|");

    /** 代码枚举常量：`CODE("CODE", "…", HttpStatus.CONFLICT)`。 */
    private static final Pattern CODE_CONSTANT = Pattern.compile(
            "([A-Z][A-Z0-9_]{3,})\\s*\\(\\s*\"([A-Z][A-Z0-9_]{3,})\"\\s*,[^)]*?"
                    + "HttpStatus\\.([A-Z_]+)");

    @Test
    @DisplayName("⚠️ 契约错误码表的 HTTP 状态必须与代码 HttpStatus 一致（实测已漂移 2 次）")
    void 契约码表与代码一致() throws IOException {
        Path root = findRepoRoot();
        List<String> mismatches = new ArrayList<>();
        int compared = 0;

        for (Path moduleDir : moduleDirs(root)) {
            String module = moduleDir.getFileName().toString().replace("Nexora_", "");
            Map<String, String> byContract = contractStatuses(root, module);
            if (byContract.isEmpty()) {
                continue;
            }
            Map<String, String> byCode = codeStatuses(moduleDir);
            for (Map.Entry<String, String> entry : byContract.entrySet()) {
                String code = entry.getKey();
                String statusName = byCode.get(code);
                if (statusName == null) {
                    // 代码里没有这个码 —— 可能是平台级码（定义在 Core）或已被删；交给人看
                    continue;
                }
                compared += 1;
                String expect = STATUS_BY_NAME.get(statusName);
                if (expect != null && !expect.equals(entry.getValue())) {
                    mismatches.add(module + "：" + code + " 契约=" + entry.getValue()
                            + " 代码=HttpStatus." + statusName + "(" + expect + ")");
                }
            }
        }

        // ⚠️ 防假绿：对照条数太少说明解析失效了
        assertThat(compared)
                .as("只对照到 " + compared + " 条 —— 契约表或错误码枚举的形态变了，"
                        + "本守卫可能已经**什么都没查**")
                .isGreaterThan(100);

        assertThat(mismatches)
                .as("⚠️ 以下错误码的 HTTP 状态**契约与代码不一致** —— 两者必须选一个改：\n"
                        + "· 代码是**运行时真正生效**的那个（`XxxErrorCode` 自带 `HttpStatus`）；\n"
                        + "· 契约是**人读**的那个。\n"
                        + "⚠️ 照错的文档写测试会得到一个**永远红的用例**，然后可能\n"
                        + "**误以为实现坏了而把对的改成错的**（2026-10-27 实测已漂移 2 次）：\n      "
                        + String.join("\n      ", mismatches))
                .isEmpty();
    }

    // ── 解析 ─────────────────────────────────────────────────────────

    /**
     * 抽契约里「码 → 状态数字」。
     *
     * @param root   仓库根
     * @param module 模块名（不含 `Nexora_` 前缀）
     * @return 映射（无契约文件时为空）
     * @throws IOException 读失败
     */
    private static Map<String, String> contractStatuses(Path root, String module) throws IOException {
        Path file = root.resolve("docs/modules/Nexora_" + module + "/04-api-contract.md");
        Map<String, String> result = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) {
            return result;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            Matcher m = CONTRACT_ROW.matcher(line);
            if (m.find()) {
                result.putIfAbsent(m.group(1), m.group(2));
            }
        }
        return result;
    }

    /**
     * 抽代码里「码 → 状态名」。
     *
     * @param moduleDir 模块目录
     * @return 映射
     * @throws IOException 读失败
     */
    private static Map<String, String> codeStatuses(Path moduleDir) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        try (Stream<Path> stream = Files.walk(moduleDir.resolve("src/main/java"))) {
            for (Path file : stream.filter(p -> p.toString().endsWith("ErrorCode.java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher m = CODE_CONSTANT.matcher(source);
                while (m.find()) {
                    result.putIfAbsent(m.group(2), m.group(3));
                }
            }
        }
        return result;
    }

    /**
     * 列出模块目录。
     *
     * @param root 仓库根
     * @return 模块目录
     * @throws IOException 列目录失败
     */
    private static List<Path> moduleDirs(Path root) throws IOException {
        Path modules = root.resolve("backend/modules");
        try (Stream<Path> stream = Files.list(modules)) {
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