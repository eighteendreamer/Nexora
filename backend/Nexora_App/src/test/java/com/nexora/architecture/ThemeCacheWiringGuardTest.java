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
 * {@code O-6} 的守门人：<b>{@code ThemeChangedEvent} 必须有订阅方，且主题读必须走缓存</b>。
 *
 * <h2>⚠️⚠️ 为什么需要它</h2>
 * <p>O-6 的原文：「主题变更会发 {@code ThemeChangedEvent}，但**没有订阅者**，读的仍是数据库」。
 * 这正是 `MEMORY.md` 4.13「事件给外部结果用；**判据是「订阅方存在」**」与
 * 项目自检第 3 条（「存在但零调用方的方法要么接线、要么删掉」）所针对的形态。
 *
 * <p>⚠️ 而它的**失效方式是静默的**：`publishEvent` 照常返回、事务照常提交、
 * 测试照常全绿 —— 只是「改了主题没人响应」。这与 O-37（快照刷新方法零调用方）
 * 同族，都是「**发了但没人听**」。
 *
 * <h2>⚠️ 三条断言</h2>
 * <ol>
 *   <li>{@code ThemeChangedEvent} 在读路径侧**确有订阅方**（本模块的失效监听器）；</li>
 *   <li>主题仓储有**缓存装饰器**，且它 `@Primary`（否则容器注入的仍是无缓存那份）；</li>
 *   <li>失效监听器**监听该事件**并失效**同一个键**（键构造只有一处）。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么用源码守卫而不是「发事件 + 查缓存」的集成测试</h2>
 * <p>那需要「真 Redis + 真事务提交（`AFTER_COMMIT` 的失效在事务内不会触发）」，
 * 而本仓库的集成测试默认跑在 `@Transactional` 里 ⇒ <b>失效根本不会执行</b>，
 * 会得到一个「测了但测错东西」的假绿（`MEMORY.md` 2.10 同族）。
 * 而本字段的失效方式固定，源码层能全钉住 —— 与 `RequirementCanReviewGuardTest` 同一取舍。
 */
@Tag("architecture")
class ThemeCacheWiringGuardTest {

    private static final String SYS = "backend/modules/Nexora_System/src/main/java"
            + "/com/nexora/system/infrastructure/";

    @Test
    @DisplayName("O-6：ThemeChangedEvent 必须有订阅方（不许「发了没人听」）")
    void 主题事件有订阅方() throws IOException {
        Path root = findRepoRoot();
        String listener = read(root.resolve(SYS + "SysCacheInvalidationListener.java"));

        // ⚠️ 先断言读到的确实是那个文件，否则路径写错时下面会「空文件恒真」
        assertThat(listener).as("失效监听器源码读到了吗").contains("class SysCacheInvalidationListener");

        assertThat(listener)
                .as("O-6：ThemeChangedEvent 没有订阅方 —— 主题变更发出去没人响应，"
                        + "读的仍是数据库（`MEMORY.md` 4.13：判据是「订阅方存在」）")
                .contains("ThemeChangedEvent");
        assertThat(listener)
                .as("O-6：监听到了事件但没有真正的订阅方法（`@TransactionalEventListener` 才生效）")
                .contains("onThemeChanged(");
        // 且必须真的失效主题键，而不是只订阅不动手
        assertThat(listener)
                .as("O-6：订阅了主题事件但没失效主题缓存")
                .contains("SysCacheKeys.theme(");
    }

    @Test
    @DisplayName("O-6：主题仓储必须有缓存装饰器，且 @Primary（否则注入的仍是无缓存那份）")
    void 主题仓储有缓存装饰器() throws IOException {
        Path root = findRepoRoot();
        String decorator = read(root.resolve(SYS + "CachedThemeRepository.java"));

        assertThat(decorator).as("缓存装饰器源码读到了吗").contains("class CachedThemeRepository");
        assertThat(decorator).as("O-6：装饰器必须实现 ThemeRepository").contains("implements ThemeRepository");
        assertThat(decorator)
                .as("O-6：装饰器缺 @Primary —— 容器里有两个 ThemeRepository，"
                        + "没有 @Primary 时注入到的是无缓存那份，装饰器形同虚设")
                .contains("@Primary");
        // 装饰器必须真的用缓存（读 + 写），而不是只挂个名字
        assertThat(decorator).as("O-6：装饰器读路径没用缓存").contains("cache.get(");
        assertThat(decorator).as("O-6：装饰器写路径没失效缓存").contains("cache.evict(");
    }

    @Test
    @DisplayName("O-6：缓存键只有一处构造（读写两端拼错 = 永远失效不掉）")
    void 缓存键集中在唯一入口() throws IOException {
        Path root = findRepoRoot();
        String keys = read(root.resolve(SYS + "SysCacheKeys.java"));
        String decorator = read(root.resolve(SYS + "CachedThemeRepository.java"));

        assertThat(keys).as("缓存键集中处读到了吗").contains("class SysCacheKeys");
        assertThat(keys).as("O-6：SysCacheKeys 没有主题键").contains("static String theme(");

        // ⚠️ 装饰器不得自己拼 `nexora:sys:` 前缀 —— 键拼接必须只有 SysCacheKeys 一处
        //    （项目纪律：失效端与写入端拼出完全相同的键，拼错不报错、只让缓存永远失效不掉）
        assertThat(decorator)
                .as("O-6：CachedThemeRepository 自己拼了缓存键前缀 —— "
                        + "键构造必须只在 SysCacheKeys 一处（拼错时「改了主题但界面不更新」，很难定位）")
                .doesNotContain("nexora:sys:");
    }

    /** 从测试文件位置向上找到同时含 `backend/` 与 `frontend/` 的目录（仓库根）。 */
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