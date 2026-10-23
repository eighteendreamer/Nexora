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
 * 持久化写回的守门人：<strong>更新实体时必须显式声明 <code>ignoreNulls</code></strong>。
 *
 * <h2>⚠️⚠️ 为什么需要它（2026-10-23 部门移动实测）</h2>
 * <p>MyBatis-Flex 的 {@code BaseMapper} 有两个重载：
 * <ul>
 *   <li>{@code update(entity)} —— <strong>默认方法</strong>，语义是「<strong>只更新非 null 字段</strong>」；</li>
 *   <li>{@code update(entity, boolean ignoreNulls)} —— 显式声明。</li>
 * </ul>
 *
 * <p>用前者时，<strong>「把某列置空」的写回会静默无效</strong>。实测现场是
 * 「部门移动到根」（{@code parent_id} 应当置 {@code null}）：
 *
 * <blockquote>
 * 接口返回 <b>200</b>、审计记 <code>SUCCEEDED</code>、{@code updated_at} <b>真的变了</b>
 * （说明 UPDATE 确实执行了）—— 但 {@code parent_id} / {@code path} / {@code level}
 * <b>一个都没写</b>，部门树里子部门仍挂在原来的父下。
 * </blockquote>
 *
 * ⚠️ 这个缺陷<strong>能编译、能跑、单测全绿</strong>（除非单测专门断言「置空」），
 * 而且失败形态是「接口说成功、数据没变」—— 最容易被当成前端问题排查半天。
 *
 * <h2>⚠️ 本项目其实「知道」这个坑（所以才更该有守卫）</h2>
 * <p>至少 4 个模块已经写了专门用例来钉它：
 * {@code DatabasePersistenceIntegrationTest}（「清空默认库真写 NULL」）、
 * {@code DeploymentRepositoryIntegrationTest}（「拒绝时把 approved_by 写成 NULL」）、
 * {@code LogPersistenceIntegrationTest}（「重触发真的清空 resolved_at」）、
 * {@code TaskPersistenceIntegrationTest}（「{@code ignoreNulls = false} 的验证点」）。
 *
 * <p>→ 但那些都是<strong>散落的、按模块发现一个补一个</strong>的用例。
 * 2026-10-23 一次全仓扫描就找出 <strong>15 处</strong> 裸 {@code update(entity)} ——
 * 说明「靠人记得」不够，需要一个<strong>覆盖全仓</strong>的静态守卫。
 *
 * <h2>⚠️ 判据只针对「Mapper 的 update」，不针对领域仓储</h2>
 * <p>模块自己的领域仓储接口也有 {@code update(entity)}（如 {@code DiscoveryRunRepository}）——
 * 它们的 null 语义由各自实现决定，<strong>不在本守卫的范围</strong>。
 * 因此只匹配「<strong>形如 {@code xxxMapper.update(entity)}</strong>」的调用
 * （Mapper 是 MyBatis-Flex 的 {@code BaseMapper} 子接口，命名以 {@code Mapper} 结尾）。
 *
 * <p>⚠️ 2026-10-23 的批量修复中，我正是把一处领域仓储（{@code runRepository.update(entity)}）
 * 误当成 Mapper 改了 —— 编译立刻报错才发现。本条判据正是从那次误伤里收紧出来的。
 */
@DisplayName("持久化守卫：Mapper 更新必须显式声明 ignoreNulls")
class MapperUpdateNullSemanticsGuardTest {

    /**
     * 裸 {@code xxxMapper.update(entity)} —— 缺少 {@code ignoreNulls} 显式声明。
     *
     * <p>⚠️ 用 {@code .update(entity)} **带分号**收尾，避免命中
     * {@code .update(entity, false)}（不同重载）与 {@code .updateByQuery(...)}。
     */
    private static final Pattern BARE_UPDATE =
            Pattern.compile("\\b\\w*Mapper\\s*\\.\\s*update\\s*\\(\\s*\\w+\\s*\\)\\s*;");

    /** 扫描范围：后端主源码（测试夹具不受此约束）。 */
    private static final String SCAN_ROOT = "backend/modules";

    @Test
    @DisplayName("⚠️ 主源码里不得出现裸 Mapper.update(entity)（会静默丢掉「置空」）")
    void 主源码不得出现裸Mapper更新() {
        List<String> offenders = new ArrayList<>();
        int scanned = 0;
        for (Path file : sourceFiles()) {
            scanned++;
            String content = read(file);
            Matcher matcher = BARE_UPDATE.matcher(content);
            while (matcher.find()) {
                offenders.add(relative(file) + " → " + matcher.group().trim());
            }
        }

        // ⚠️ 先证明「真的扫到了文件」—— 否则路径匹配写错时守卫会**假绿**
        assertThat(scanned)
                .as("扫描到的 Java 文件数为 0 —— 路径匹配写错了（守卫形同虚设）")
                .isGreaterThan(50);

        assertThat(offenders)
                .as("⚠️ 这些调用会**静默丢掉「把列置空」的更新**（接口 200 但数据没变）。"
                        + "改为 `update(entity, false)` —— 除非该列确实不允许置空，"
                        + "那就补一条注释说明为什么安全：%s", offenders)
                .isEmpty();
    }

    private static List<Path> sourceFiles() {
        Path root = repoRoot();
        Path dir = root.resolve(SCAN_ROOT);
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                    // ⚠️⚠️ **必须归一分隔符**：Windows 上是 `\src\main\java\`，
                    //    不归一就一个文件都匹配不到，而「扫描数为 0」会被上面的
                    //    `scanned > 50` 断言拦住（同一坑在 SecretHygieneGuardTest 踩过）。
                    .filter(path -> {
                        String normalized = path.toString().replace('\\', '/');
                        return normalized.contains("/src/main/java/")
                                && !normalized.contains("/target/");
                    })
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .forEach(files::add);
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
        return files;
    }

    private static String relative(Path file) {
        Path root = repoRoot();
        return root.relativize(file).toString().replace('\\', '/');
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
        throw new IllegalStateException(
                "找不到仓库根目录（从 " + Paths.get("").toAbsolutePath() + " 向上）");
    }
}