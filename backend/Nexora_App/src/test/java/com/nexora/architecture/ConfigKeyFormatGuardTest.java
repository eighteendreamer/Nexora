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
 * <b>各模块配置键必须符合 M04 的键格式</b>（`HANDOFF.md` §五「同一事实两份来源」的第三个方向）。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>「配置默认值」天然是<b>两份来源</b>：
 * <ul>
 *   <li><b>各业务模块</b>：{@code XxxConfigKeys} 里的 <b>代码内缺省值</b>
 *       （13 个模块、63 个键，如 {@code nexora.task.tree.max-depth}）；</li>
 *   <li><b>M04 System</b>：{@code SystemConfig} 表 + {@code ConfigKey} 值对象
 *       —— 带一条<b>键格式校验</b> {@code ^[a-z][a-z0-9.-]{2,127}$}。</li>
 * </ul>
 *
 * <p>两者<b>手写对齐</b>。若某个模块写了一个 M04 格式校验**不接受**的键，
 * 后果是<b>静默的</b>：模块自己的读取路径走「代码内缺省 + 若 M04 有该行则覆盖」，
 * 而 M04 那侧永远存不进该键 ⇒ <b>该配置永远无法被租户覆盖</b>，
 * 而运维在界面上「保存」时才会看到一条格式错误。
 *
 * <h2>⚠️ 也别把「命名风格不同」当缺陷</h2>
 * <p>M04 种植的平台默认值用<b>不带前缀</b>的键（{@code storage.upload.max-size}），
 * 而各模块用 {@code nexora.<模块>.<域>.<项>}。这两者<b>都能过同一条格式校验</b>
 * （它只约束「点分小写命名空间」，不约束前缀）⇒ <b>风格差异是允许的</b>，
 * 本守卫判的是<b>格式是否合法</b>，不是「前缀是否统一」。
 */
@Tag("architecture")
class ConfigKeyFormatGuardTest {

    /** 与 M04 `ConfigKey` 的值对象一致的格式（`02-domain-model.md` §三逐字）。 */
    private static final Pattern KEY_FORMAT = Pattern.compile("^[a-z][a-z0-9.-]{2,127}$");

    /** 模块配置键常量的声明形态。 */
    private static final Pattern KEY_CONSTANT =
            Pattern.compile("public\\s+static\\s+final\\s+String\\s+\\w+\\s*=\\s*\"([^\"]+)\"");

    @Test
    @DisplayName("⚠️ 各模块 ConfigKeys 的每个键都必须符合 M04 的键格式（否则永不可被覆盖）")
    void 配置键都符合M04格式() throws IOException {
        Path root = findRepoRoot();
        List<Path> files = configKeyFiles(root);

        // ⚠️ 防假绿：一个文件都没扫到时必须红
        assertThat(files.size())
                .as("一个 *ConfigKeys.java 都没扫到 —— 路径写错了，下面那条是空匹配")
                .isGreaterThan(8);

        List<String> offenders = new ArrayList<>();
        int total = 0;
        for (Path file : files) {
            Matcher matcher = KEY_CONSTANT.matcher(read(file));
            while (matcher.find()) {
                total += 1;
                String key = matcher.group(1);
                if (!KEY_FORMAT.matcher(key).matches()) {
                    offenders.add(key + "  ← " + relative(root, file));
                }
            }
        }

        // ⚠️ 先断言「真的解析到键了」——否则正则写错时 offenders 恒为空
        assertThat(total)
                .as("一个配置键都没解析到 —— 常量声明形态写错了，下面那条是空匹配")
                .isGreaterThan(40);

        assertThat(offenders)
                .as("⚠️ 以下配置键不符合 M04 `ConfigKey` 的格式 "
                        + "`" + KEY_FORMAT.pattern() + "` —— M04 永远存不进它，\n"
                        + "表现为「这个配置永远无法被租户覆盖」，且只有运维保存时才报错：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 锚点：至少有一个已知的合法键被扫到（防「解析失效→上一条恒真」）")
    void 已知合法键被扫到() throws IOException {
        Path root = findRepoRoot();
        StringBuilder all = new StringBuilder();
        for (Path file : configKeyFiles(root)) {
            all.append(read(file)).append('\n');
        }
        // 这三个键是实测存在的（分批抽样：M08 的树深度、M13 的保留期、M17 的超时）
        for (String known : List.of(
                "nexora.task.tree.max-depth",
                "nexora.log.retention-days",
                "nexora.database.query.timeout-seconds")) {
            assertThat(all.toString())
                    .as("扫不到 " + known + " —— 扫描逻辑失效了，上一条「全部合法」是假的")
                    .contains(known);
        }
    }

    private static List<Path> configKeyFiles(Path root) throws IOException {
        Path base = root.resolve("backend/modules");
        List<Path> result = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(base)) {
            stream.filter(path -> path.getFileName().toString().endsWith("ConfigKeys.java"))
                    .filter(path -> !path.toString().replace('\\', '/').contains("/target/"))
                    .forEach(result::add);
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