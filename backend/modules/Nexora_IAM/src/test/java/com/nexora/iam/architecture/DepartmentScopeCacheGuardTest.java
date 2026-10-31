package com.nexora.iam.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 「本模块的权限 / 数据范围解析<strong>没有缓存</strong>」这条前提的守卫。
 *
 * <h2>⚠️⚠️ 为什么一条「没有某东西」也要守卫</h2>
 *
 * <p>{@code OPEN-DECISIONS.md} 的 <strong>O-7</strong>（部门移动/停用事件订阅未接线）本轮的处置是
 * <strong>结案而不是补代码</strong>，理由是：{@code EffectivePermissionResolver} 与数据范围解析
 * <strong>每次都实时查库、没有任何缓存</strong> ⇒ 订阅部门事件是<strong>空转</strong>。
 *
 * <p>这个结论<strong>完全依赖「没有缓存」这个前提</strong>。一旦有人给解析链路加了
 * {@code @Cacheable}（很自然的性能优化），前提就没了，而
 * <strong>不会有任何测试变红</strong> —— 权限会静默变陈旧：用户被移出部门后仍按旧子树可见。
 * 这正是本仓反复出现的形态（{@code MEMORY.md}：注释/文档的承诺不算数，只有守卫算数）。
 *
 * <h2>判据：成对不变式（不是「永远不许有缓存」）</h2>
 *
 * <table border="1">
 *   <caption>四种组合</caption>
 *   <tr><th>缓存</th><th>部门事件订阅</th><th>判定</th></tr>
 *   <tr><td>无</td><td>无</td><td>✅ <strong>当前状态</strong>（实时查库，订阅无意义）</td></tr>
 *   <tr><td>有</td><td>有</td><td>✅ 允许（但必须保证订阅真的能失效）</td></tr>
 *   <tr><td><strong>有</strong></td><td><strong>无</strong></td><td>❌ <strong>权限会静默陈旧</strong></td></tr>
 *   <tr><td>无</td><td><strong>有</strong></td><td>❌ <strong>死订阅</strong>（O-7 原文说的「空转」）</td></tr>
 * </table>
 *
 * <p>所以这里<strong>不断言「永远 0 / 0」</strong>（那会挡住正当的缓存优化），
 * 只断言<strong>两者必须同向</strong>。
 *
 * <h2>⚠️ 必须先剥注释再数</h2>
 *
 * <p>{@code DepartmentSubtreePort} 的 javadoc <strong>逐字提到</strong>
 * {@code DepartmentMovedEvent} / {@code DepartmentDisabledEvent}（原文写「到达时本模块需失效相关缓存」）。
 * 若直接对全文做 {@code contains}，<strong>「零订阅」会被注释数成「有订阅」</strong> ⇒ 守卫永远绿。
 * 本类因此有一条<strong>自检用例</strong>钉住「剥注释真的生效」。
 *
 * <p>⚠️ 该 javadoc 那句话在 2026-10-31 之前是<strong>假的</strong>（没有缓存可失效、也没有订阅）——
 * 本轮已改成如实描述。注释里的承诺不算数，这条守卫才是判据。
 *
 * <h2>本守卫<strong>不覆盖</strong>什么（如实登记）</h2>
 *
 * <ul>
 *   <li><strong>手写的缓存</strong>：只认显式缓存设施（注解 / Caffeine / {@code CacheManager} /
 *       {@code RedisTemplate}）。有人用 {@code HashMap} 自己缓存子树，本守卫<strong>看不见</strong> ——
 *       那种情况下判据是「有没有在部门事件里清它」，只能靠 review。</li>
 *   <li><strong>缓存是否真的能失效</strong>：本守卫只保证「加了缓存就必须有订阅」，
 *       不保证订阅的处理器真的清了那份缓存（那是 M02 事件 → M03 处理的联调范围）。</li>
 *   <li><strong>M06 的部门路径快照</strong>：那是另一个机制（快照 + 订阅刷新，O-37 已修），
 *       不归本模块管。</li>
 * </ul>
 *
 * @see <a href="../../../../../../../../../docs/DECISION-RECOMMENDATIONS.md">DECISION-RECOMMENDATIONS</a>（O-7）
 */
class DepartmentScopeCacheGuardTest {

    /** 出现任一即视为「引入了缓存」。只认显式缓存设施，不认 {@code Map} 之类的普通集合。 */
    private static final List<String> CACHE_MARKERS = List.of(
            "@Cacheable", "@CacheEvict", "@CachePut", "@CacheConfig",
            "Caffeine", "CacheManager", "ConcurrentMapCache", "RedisTemplate");

    /** 部门维度变化的事件：M02 发布，本模块若缓存了子树就必须订阅。 */
    private static final List<String> DEPARTMENT_EVENTS = List.of(
            "DepartmentMovedEvent", "DepartmentDisabledEvent");

    @Test
    @DisplayName("⚠️ 扫描范围非空：确实读到了 M03 主源码（否则下面两条永远绿）")
    void 扫描范围非空() throws IOException {
        List<Path> sources = 主源码();

        assertThat(sources)
                .as("src/main/java 下一个 .java 都没读到 —— 守卫的工作目录或路径变了，"
                        + "此时「没找到缓存」和「没扫到文件」长得一模一样")
                .hasSizeGreaterThan(50);
        assertThat(sources.stream().map(Path::toString).collect(Collectors.toList()))
                .as("没扫到解析链路的核心类 —— 扫描范围不对，守卫等于没跑")
                .anyMatch(path -> path.endsWith("EffectivePermissionResolver.java"))
                .anyMatch(path -> path.endsWith("DataScopeResolver.java"));
    }

    @Test
    @DisplayName("⚠️⚠️ 缓存与部门事件订阅必须同向（O-7 的结论钉子）")
    void 缓存与部门事件订阅必须成对() throws IOException {
        String code = 全部主源码去注释();

        long cache = 计数(code, CACHE_MARKERS);
        long events = 计数(code, DEPARTMENT_EVENTS);

        if (cache > 0) {
            assertThat(events)
                    .as("引入了缓存（命中 %d 处缓存设施），却**没有**订阅部门事件 —— "
                            + "部门移动/停用后子树会陈旧，用户按旧部门可见或漏见，"
                            + "而且【不会有任何报错】。补订阅或撤掉缓存，见 O-7", cache)
                    .isGreaterThan(0);
        } else {
            assertThat(events)
                    .as("没有任何缓存，却订阅了部门事件 —— 这是 O-7 原文说的「空转」订阅："
                            + "收到事件也没有东西可失效。要么同时引入缓存，要么撤掉订阅")
                    .isZero();
        }
    }

    @Test
    @DisplayName("⚠️ 去注释真的生效（端口 javadoc 里提到了这两个事件名）")
    void 注释不算订阅() throws IOException {
        Path port = Path.of(
                "src/main/java/com/nexora/iam/domain/service/DepartmentSubtreePort.java");
        assertThat(Files.exists(port))
                .as("找不到 %s —— 本自检的路径写错了", port)
                .isTrue();

        String raw = Files.readString(port, StandardCharsets.UTF_8);

        // 前提：javadoc 确实提到这两个事件（本轮已改成「不订阅」的表述，但事件名仍在）
        assertThat(raw)
                .as("前提变了：javadoc 不再提这两个事件名 ⇒ 本自检失去意义，请改判据")
                .contains("DepartmentMovedEvent")
                .contains("DepartmentDisabledEvent");

        // 结论：剥掉注释后，它们不该再被数成「订阅」
        assertThat(去注释(raw))
                .as("⚠️ 去注释没生效 —— 那样「零订阅」会被 javadoc 数成「有订阅」，"
                        + "上面的成对不变式就永远绿了")
                .doesNotContain("DepartmentMovedEvent")
                .doesNotContain("DepartmentDisabledEvent");
    }

    /** 递归收集 {@code src/main/java} 下的全部源文件。 */
    private static List<Path> 主源码() throws IOException {
        try (Stream<Path> stream = Files.walk(Path.of("src", "main", "java"))) {
            return stream.filter(path -> path.toString().endsWith(".java"))
                    .collect(Collectors.toList());
        }
    }

    /** 全部主源码剥注释后拼成一份文本（跨文件计数即可，不需要按文件区分）。 */
    private static String 全部主源码去注释() throws IOException {
        StringBuilder merged = new StringBuilder();
        for (Path path : 主源码()) {
            merged.append(去注释(Files.readString(path, StandardCharsets.UTF_8))).append('\n');
        }
        return merged.toString();
    }

    private static long 计数(String code, List<String> markers) {
        return markers.stream().mapToLong(marker -> 出现次数(code, marker)).sum();
    }

    private static long 出现次数(String haystack, String needle) {
        long count = 0;
        int from = 0;
        while (true) {
            int at = haystack.indexOf(needle, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + needle.length();
        }
    }

    /**
     * 剥掉块注释与行注释。
     *
     * <p>⚠️ 不能只滤「以 {@code *} 开头的行」：单行块注释 {@code /* x *}{@code /} 与
     * 行尾 {@code // x} 都留着代码行里。这里对整段文本做替换，覆盖三种写法。
     *
     * @param source 源文件全文
     * @return 去掉注释后的文本
     */
    private static String 去注释(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("//[^\\n]*", "");
    }
}
