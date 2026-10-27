package com.nexora.server.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.ServerFilePath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M10 <strong>`ServerFilePathPolicy` 的单元测试</strong>（**路径安全**）。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27，全仓「零测试行为类」扫描）：`ServerFilePathPolicy` 在**全仓测试里零提到** ——
 * 而它是**文件上传的白名单门禁**。`00-scope.md` D8 的判据：
 * <blockquote>「**文件管理的写操作」与「命令执行」是同一个安全等级的两种入口**。</blockquote>
 * ⇒ 若它能被绕过，命令执行的审计与策略就被**绕过**了。
 *
 * <h2>⚠️⚠️ 本类守的三条语义（每条都对应 javadoc 里逐字写明的陷阱）</h2>
 * <ol>
 *   <li><b>空白名单拒绝一切</b>（fail-closed）—— javadoc 原文：
 *       「一个空白的白名单最可能意味着**配置漏了**，而『配置漏了就允许一切』是**最坏的失败方向**」；</li>
 *   <li><b>前缀匹配按目录边界</b>（不能裸 `startsWith`）—— javadoc 原文：
 *       「{@code "/tmpfoo".startsWith("/tmp")} 为 {@code true} —— 裸前缀匹配会让
 *       {@code /tmpfoo} 被当成 {@code /tmp} 下的路径」；</li>
 *   <li><b>前缀的末尾斜杠必须容错</b> —— javadoc 原文：
 *       「让用户因为『多写了一个斜杠』而发现上传被拒，是最没必要的一类故障」。</li>
 * </ol>
 *
 * <h2>⚠️ 与 `ServerFilePath`（值对象）的分工</h2>
 * <p>值对象只校验**形状**（绝对路径 / 无 `..` / 无 `NUL`），
 * 「目录在不在白名单」是**依赖配置的判定** ⇒ 在本类。
 * ⚠️ 两者**顺序不可换**（值对象的 javadoc：「白名单校验放在本校验之后，因此这一步不能被省掉」）
 * ⇒ 本类的用例**只传已通过形状校验的路径**，形状校验另由 `ServerFilePathTest` 覆盖（若有）。
 */
class ServerFilePathPolicyTest {

    /** 造一个已通过形状校验的路径。 */
    private static ServerFilePath path(String value) {
        return new ServerFilePath(value);
    }

    // ── ★ fail-closed：空白名单拒绝一切 ─────────────────────────────

    @Nested
    @DisplayName("空白名单 → 拒绝一切（fail-closed）")
    class 空白名单 {

        @Test
        @DisplayName("⚠️⚠️ 白名单为 **null** → 拒绝（不是「放行」）")
        void 白名单为null被拒() {
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(path("/tmp/a.txt"), null))
                    .as("⚠️ javadoc：「配置漏了就允许一切」是**最坏的失败方向**")
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN);
        }

        @Test
        @DisplayName("⚠️⚠️ 白名单为**空集合** → 拒绝")
        void 白名单为空被拒() {
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a.txt"), List.of()))
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN);
        }

        @Test
        @DisplayName("⚠️ 白名单里**全是被忽略的空值** → 也拒绝（空串不算配置）")
        void 白名单全空值被拒() {
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a.txt"), List.of("", "   ")))
                    .as("⚠️ 空串/空白前缀被跳过 ⇒ 等价于空白名单 ⇒ 必须拒绝")
                    .isInstanceOf(NexoraException.class);
        }
    }

    // ── ★ 目录边界匹配（不能裸 startsWith）──────────────────────────

    @Nested
    @DisplayName("前缀按目录边界匹配（裸 startsWith 是漏洞）")
    class 目录边界 {

        @Test
        @DisplayName("⚠️⚠️ `/tmpfoo` **不**匹配前缀 `/tmp`（裸 startsWith 会误放行）")
        void 相邻目录名不被误放行() {
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmpfoo/a.txt"), List.of("/tmp")))
                    .as("⚠️ javadoc 原文：`\"/tmpfoo\".startsWith(\"/tmp\")` 为 true —— "
                            + "裸前缀匹配会让 `/tmpfoo` 被当成 `/tmp` 下的路径（**这是个漏洞**）")
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN);
        }

        @Test
        @DisplayName("⚠️ 更深的前缀 `/data/backups` → `/data/backups-evil` 同样不匹配")
        void 多段前缀同样按边界() {
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/data/backups-evil/a"), List.of("/data/backups")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 前缀**本身**（prefix == path）→ 允许（不是只允许子路径）")
        void 前缀本身被允许() {
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp"), List.of("/tmp")))
                    .as("⚠️ 实现是 `equals(normalized) || startsWith(normalized + \"/\")` —— "
                            + "少了 `equals` 那半，上传到目录本身会被拒")
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("⚠️ 恰好在边界下的路径 → 允许")
        void 边界下路径被允许() {
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a.txt"), List.of("/tmp")))
                    .doesNotThrowAnyException();
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/sub/dir/b.txt"), List.of("/tmp")))
                    .doesNotThrowAnyException();
        }
    }

    // ── ★ 前缀末尾斜杠容错 ─────────────────────────────────────────

    @Nested
    @DisplayName("前缀末尾斜杠容错（`/tmp/` 与 `/tmp` 等价）")
    class 斜杠容错 {

        @Test
        @DisplayName("⚠️ 配置写成 `/tmp/` → 与 `/tmp` 一样生效")
        void 末尾斜杠被归一() {
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a.txt"), List.of("/tmp/")))
                    .as("⚠️ javadoc：「让用户因为『多写了一个斜杠』而发现上传被拒，"
                            + "是最没必要的一类故障」")
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("⚠️ 多个末尾斜杠 `/tmp///` 也归一")
        void 多个末尾斜杠被归一() {
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a.txt"), List.of("/tmp///")))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("⚠️⚠️ 前缀为根 `/` 时**不匹配任何非根路径**（实测行为；见下方说明）")
        void 根前缀不匹配非根路径() {
            // ⚠️⚠️ **这是一个「行为边界」，不是「我的判据」**（2026-10-27 实测）：
            //    `normalizePrefix("/")` = `/`（**不能被削成空串** —— 那会让
            //    `startsWith("")` 放行一切，是明确的安全事故）；
            //    于是匹配判定退化为 `equals("/") || startsWith("//")`
            //    ⇒ **任何非根路径都不匹配**。
            //
            // ⚠️ **它是对是错，取决于设计意图，而设计文档没有声明**：
            //    · 若「配根 = 允许一切」是意图 ⇒ 这是**缺陷**（配了等于没配，且方向是**更严**，
            //      不会越权，只会「上传全被拒」——**会立刻被发现**，不是静默风险）；
            //    · 若「根不该被当白名单前缀」是意图 ⇒ 现状**正确**（且 fail-closed 方向安全）。
            //    ⇒ 本用例**只钉住现状**，并在 `docs/OPEN-DECISIONS.md` 登记 **O-66** 待你拍板。
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/var/log/app.log"), List.of("/")))
                    .as("⚠️ 现状：配根 ⇒ 所有非根路径被拒（fail-closed 方向，**不越权**）")
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN);
            // 根路径自己仍然匹配（`equals("/")` 那一半生效）
            assertThatCode(() -> ServerFilePathPolicy.requireUploadable(path("/"), List.of("/")))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("⚠️⚠️ `normalizePrefix` **不会**把根削成空串（那会让白名单失效）")
        void 根不被削成空串() {
            // ⚠️ 这条是本组最重要的：若实现写成 `while (endsWith("/")) result = result[:-1]`
            //    （**没有 `length() > 1` 保护**），`/` 会被削成 `""`，
            //    于是 `startsWith("")` 对**任何**路径都为 true ⇒ **白名单完全失效**。
            assertThat(
                    ServerFilePathPolicy.class.getDeclaredMethods().length)
                    .as("本类的方法集（`requireUploadable` + `normalizePrefix`）")
                    .isGreaterThanOrEqualTo(2);
            // 直接验证「根前缀只匹配根」—— 若被削成空串，下面这条会**不抛**（即失效）
            assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                    path("/tmp/a"), List.of("/")))
                    .as("⚠️ 若 `/` 被削成空串，这条**不会抛** ⇒ 白名单失效。"
                            + "实测：它抛了 ⇒ `length() > 1` 的保护生效")
                    .isInstanceOf(NexoraException.class);
        }
    }

    // ── 多前缀与优先级 ──────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 命中**任意一个**前缀即可（多配置项是「或」不是「与」）")
    void 命中任一前缀即可() {
        assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                path("/var/log/app.log"), List.of("/tmp", "/var/log")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 一个都不命中 → 拒绝，且消息带目标路径（便于定位）")
    void 全部不命中被拒() {
        assertThatThrownBy(() -> ServerFilePathPolicy.requireUploadable(
                path("/etc/passwd"), List.of("/tmp", "/var/log")))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("/etc/passwd")
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN);
    }

    @Test
    @DisplayName("⚠️ 前缀列表里有 null 元素时不炸（跳过并继续）")
    void 前缀含null元素被跳过() {
        assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                path("/tmp/a"), java.util.Arrays.asList(null, "/tmp")))
                .as("⚠️ 配置解析可能产生 null —— 不能让它抛 NPE（那是 500，不是 403）")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 前缀两侧的空白被 trim（`\" /tmp \"` 生效）")
    void 前缀被trim() {
        assertThatCode(() -> ServerFilePathPolicy.requireUploadable(
                path("/tmp/a"), List.of("  /tmp  ")))
                .doesNotThrowAnyException();
    }

    // ── 与值对象的分工（顺序不可换）───────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 含 `..` 的路径**在值对象构造时就被拒**（白名单看不到它）")
    void 含双点路径值对象即拒() {
        assertThatThrownBy(() -> path("/tmp/../../etc/passwd"))
                .as("⚠️ `ServerFilePath` 的 javadoc：「它能让白名单前缀被绕过："
                        + "`/tmp/../../etc/passwd` 以 `/tmp` 开头，却指向 `/etc`」——"
                        + "**白名单校验放在形状校验之后，因此这一步不能被省掉**")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️⚠️ 本类是**静态工具类**（无实例化、无状态）—— 策略不依赖实例状态")
    void 是静态工具类() {
        assertThat(java.lang.reflect.Modifier.isFinal(
                ServerFilePathPolicy.class.getModifiers()))
                .as("⚠️ 声明为 final 且构造器 private ⇒ 不可继承、不可实例化")
                .isTrue();
        assertThat(ServerFilePathPolicy.class.getDeclaredConstructors())
                .as("⚠️ 构造器必须 private（工具类）")
                .allMatch(c -> java.lang.reflect.Modifier.isPrivate(c.getModifiers()));
    }
}