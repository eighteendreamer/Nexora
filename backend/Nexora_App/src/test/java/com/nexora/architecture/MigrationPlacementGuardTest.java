package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 迁移文件（{@code V*.sql}）的<strong>位置</strong>守门人：**每个迁移必须真的会被 Flyway 扫到**。
 *
 * <h2>⚠️⚠️ 为什么需要它（2026-10-24 实测）</h2>
 * <p>发现一处**孤儿迁移文件**：{@code backend/db/migration/notification/V2000__notification_core.sql}
 * —— 与 {@code modules/Nexora_Notification/src/main/resources/db/migration/notification/V2000__…sql}
 * **逐字节相同**（md5 一致），且：
 * <ul>
 *   <li>它<strong>不在任何 classpath</strong>（{@code Nexora_App/target/classes/db/} 里没有）；</li>
 *   <li>全仓<strong>零引用</strong>（穷尽 grep，唯一命中是 {@code .git/index} 即它自己）；</li>
 *   <li>引入后从未被读取。</li>
 * </ul>
 *
 * <p>它之所以能躺这么久，是因为既有的三道位置守卫都是<strong>单模块</strong>的
 * （审计 / 通知 / 插件各查各的）——**没有任何一条守卫在问「这个迁移文件会被扫到吗」**。
 *
 * <h2>判据</h2>
 * <p>{@code application.yml} 的 {@code flyway.locations = classpath:db/migration}，
 * 而 Flyway 的 {@code classpath:} 前缀会<strong>聚合所有 jar 的 {@code db/migration/} 递归内容</strong>
 * （实测：53 条历史与文件数吻合）。因此一个迁移文件**只有在**位于
 * 某个模块（或 App）的 {@code src/main/resources/db/migration/} 之下时才会被扫到。
 *
 * <p>⚠️ 判据里**必须包含 {@code src/main/resources/}** —— 只说「路径含 db/migration」
 * 会让 {@code backend/db/migration/…} 这种孤儿目录**照样通过**（那正是本守卫要拦的东西）。
 *
 * <p>⚠️ 只扫 {@code backend/}，且排除 {@code target/}（构建产物里的是拷贝，不是源）。
 */
@DisplayName("架构守卫：迁移文件必须位于会被 Flyway 扫到的位置")
class MigrationPlacementGuardTest {

    /** 会被 Flyway 扫到的前缀（类路径根）。 */
    private static final String SOURCE_ROOT_MARKER = "src/main/resources/db/migration/";

    @Test
    @DisplayName("⚠️⚠️ 每个 V*.sql 都在 `*/src/main/resources/db/migration/` 之下（否则它永远不生效）")
    void 迁移文件位置正确() {
        // ⚠️ surefire 的工作目录是**模块目录**（`Nexora_App`），不是 `backend/` ——
        //    实测第一版用 `Path.of("")` 直接当 backend，扫描数为 0、
        //    被自己的「扫到了吗」断言拦住（MEMORY.md 2.1 的空匹配）。
        Path backend = Path.of("").toAbsolutePath().getParent();
        List<Path> all = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(backend)) {
            stream.filter(Files::isRegularFile)
                    .map(path -> path.toString().replace('\\', '/'))
                    .filter(name -> name.contains("/db/migration/"))
                    .filter(name -> !name.contains("/target/"))
                    .filter(name -> {
                        String file = name.substring(name.lastIndexOf('/') + 1);
                        return file.startsWith("V") && file.endsWith(".sql");
                    })
                    .forEach(name -> all.add(Path.of(name)));
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }

        // ⚠️ 先证明「真的扫到了」—— 扫描条件写错时 0 个文件，
        //    而「没有一个位置错」对空集合**恒真**（MEMORY.md 2.1 的空匹配静默通过）
        assertThat(all)
                .as("一个迁移文件都没扫到 —— 扫描条件写错了？这道守卫会静默变绿")
                .hasSizeGreaterThan(40);

        List<String> misplaced = all.stream()
                .map(path -> path.toString().replace('\\', '/'))
                .filter(name -> !name.contains(SOURCE_ROOT_MARKER))
                .map(name -> name.substring(Math.max(0, name.indexOf("/backend/") + 1)))
                .sorted()
                .toList();

        assertThat(misplaced)
                .as("⚠️ 这些迁移**不在任何 classpath 上** ⇒ 永远不生效（孤儿文件）。"
                        + "应当移到所属模块的 `src/main/resources/db/migration/<module>/` 之下，"
                        + "或删除（若是另一份的副本）：%s", misplaced)
                .isEmpty();
    }
}