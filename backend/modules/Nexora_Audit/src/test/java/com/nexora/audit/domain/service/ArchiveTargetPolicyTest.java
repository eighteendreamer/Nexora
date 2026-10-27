package com.nexora.audit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.core.common.exception.NexoraException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M05 <strong>`ArchiveTargetPolicy` 的单元测试</strong>。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27，「零测试行为类」全仓扫描）：`ArchiveTargetPolicy` 在**全仓测试里零提到**。
 * <p>⚠️⚠️ <b>而它的 javadoc 第一句就是</b>：
 * <blockquote>「<b>本类存在的唯一理由是安全</b>：{@code targetUri} 由调用方给出……
 * 服务端<b>必须</b>校验它落在配置的归档根目录之内。没有这道校验，
 * {@code POST /archive-batches} 就是一个 <b>任意文件写入漏洞</b>：调用方可以把审计导到任意路径。」</blockquote>
 * <p>⇒ **一个「任意文件写入漏洞」的唯一防线，此前没有任何测试**。
 *
 * <h2>⚠️ 本类守的语义（全部来自 javadoc）</h2>
 * <ol>
 *   <li><b>越界必须拒</b>（`../` 逃逸、绝对路径逃逸、前缀相邻目录）；</li>
 *   <li><b>相对路径「基本都会被拒」是有意的</b> —— javadoc：「相对路径的含义随启动目录变化，
 *       而归档目标一旦写错，数据就落到了无人看管的位置」；</li>
 *   <li><b>接受三种写法</b>：`file:///abs/path`、`file://abs/path`、裸路径；</li>
 *   <li><b>文件名由分区名派生</b>（`<目录>/<分区名>.csv`），**不接受调用方指定文件名** ——
 *       javadoc：「『目标目录』是环境信息，『文件名』是数据身份，后者不该由请求方决定」；</li>
 *   <li><b>`resolveFile` 要自证不变式</b>（不依赖调用方记得先调 `resolveDirectory`）。</li>
 * </ol>
 * <p>⚠️ <b>已知局限（javadoc 明确写了，本类不假装它不存在）</b>：
 * 「本类<b>不防符号链接</b>」—— 纯字面路径比较，若归档根内有指向外部的符号链接，写文件仍会落到外部。
 * ⇒ 本类**不测符号链接** —— 那是**已声明的局限（有明确理由）**，不是缺陷。
 * 写一个「假装能测」的用例反而是凑数（`MEMORY.md`：不做假测试）。
 */
class ArchiveTargetPolicyTest {

    /**
     * 造一个根在临时目录下的策略。
     *
     * @param root 临时根目录
     * @return 策略
     */
    private static ArchiveTargetPolicy policyAt(Path root) {
        return new ArchiveTargetPolicy(root.toString());
    }

    // ── ★ 越界必须拒（任意文件写入漏洞的唯一防线）───────────────────

    @Nested
    @DisplayName("越界必须拒（否则就是任意文件写入）")
    class 越界 {

        @Test
        @DisplayName("⚠️⚠️ `..` 逃逸 → 拒绝（`.../root/../../etc` 必须被 normalized 后拦下）")
        void 双点逃逸被拒(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);
            String escape = root.resolve("../../etc").toString();

            assertThatThrownBy(() -> policy.resolveDirectory(escape))
                    .as("⚠️ javadoc：「没有这道校验，`POST /archive-batches` 就是一个"
                            + "**任意文件写入漏洞**」")
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID);
        }

        @Test
        @DisplayName("⚠️⚠️ **相邻目录名**不被误放行（`/rootfoo` 不匹配根 `/root`）")
        void 相邻目录名被拒(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);
            String sibling = root.getParent().resolve(root.getFileName() + "foo").toString();

            assertThatThrownBy(() -> policy.resolveDirectory(sibling))
                    .as("⚠️ 若实现用裸 `startsWith(String)`，这个前缀相邻目录会被误放行 —— "
                            + "`Path.startsWith` 是按**路径段**比的，这正是它该用的原因")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 完全不相关的绝对路径 → 拒绝")
        void 无关绝对路径被拒(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThatThrownBy(() -> policy.resolveDirectory("/tmp/elsewhere"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 根目录**本身**→ 允许（`startsWith` 含自身）")
        void 根目录本身被允许(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThatCode(() -> policy.resolveDirectory(root.toString()))
                    .as("⚠️ 归档到根目录下的**第一层**应当允许（根本身是合法目标）")
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("⚠️ 根目录下**多层子目录** → 允许")
        void 多层子目录被允许(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThatCode(() -> policy.resolveDirectory(
                    root.resolve("a/b/c").toString())).doesNotThrowAnyException();
        }
    }

    // ── 相对路径（javadoc：「基本都会被拒」）────────────────────────

    @Test
    @DisplayName("⚠️ 相对路径**基本都会被拒**（按进程工作目录解析后落在根之外）")
    void 相对路径被拒(@TempDir Path root) {
        ArchiveTargetPolicy policy = policyAt(root);

        assertThatThrownBy(() -> policy.resolveDirectory("archives/2026-10"))
                .as("⚠️ javadoc：「相对路径的含义随启动目录变化，而归档目标一旦写错，"
                        + "数据就落到了无人看管的位置」⇒ 被拒是**有意的**")
                .isInstanceOf(NexoraException.class);
    }

    // ── 三种写法都接受 ──────────────────────────────────────────────

    @Nested
    @DisplayName("接受三种写法（javadoc 逐字列举）")
    class 写法 {

        @Test
        @DisplayName("⚠️ `file:` URI 被接受（用平台自己的 `toUri()`，不假设 Unix 形态）")
        void fileURI被接受(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            // ⚠️⚠️ **不要手写 `"file://" + path`**（2026-10-27 实测踩到）：
            //    在 Windows 上那是 `file://C://Users//...` —— **authority 段非法** ⇒ 抛
            //    `IllegalArgumentException: Illegal character in authority`。
            //    ⇒ 必须用平台自己的 `Path.toUri()` 来构造（它产出 `file:///C:/...`）。
            String uri = root.toUri().toString();

            assertThat(policy.resolveDirectory(uri))
                    .as("⚠️ file URI 会被规范化为 `Path` —— 应与裸路径得到同一个结果；"
                            + "（实测环境是 Windows，`toUri()` 产出 `file:///C:/...`）")
                    .isEqualTo(policy.resolveDirectory(root.toString()));
        }

        @Test
        @DisplayName("⚠️ 裸路径被接受")
        void 裸路径被接受(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThat(policy.resolveDirectory(root.toString()))
                    .as("返回值是**规范化后的绝对路径**")
                    .isAbsolute();
        }

        @Test
        @DisplayName("⚠️ `file:` 前缀但 URI 非法 → `AUDIT_ARCHIVE_TARGET_INVALID`（不是 500）")
        void 非法URI被拒(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThatThrownBy(() -> policy.resolveDirectory("file:://bad uri with space"))
                    .as("⚠️ javadoc：刻意只捕获 `IllegalArgumentException | FileSystemNotFoundException`"
                            + "（Checkstyle 禁 catch 泛型）—— 那两种覆盖了实际会遇到的输入")
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID);
        }
    }

    // ── 空值 ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("空值处理")
    class 空值 {

        @Test
        @DisplayName("⚠️ `targetUri` 为 null / 空白 → 拒绝（不是 NPE = 500）")
        void 目标为空被拒(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);

            assertThatThrownBy(() -> policy.resolveDirectory(null))
                    .isInstanceOf(NexoraException.class)
                    .extracting(e -> ((NexoraException) e).getErrorCode())
                    .isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID);
            assertThatThrownBy(() -> policy.resolveDirectory("   "))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 根目录配置为 null / 空白 → **构造时**就拒")
        void 根目录为空构造时拒() {
            assertThatThrownBy(() -> new ArchiveTargetPolicy(null))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ArchiveTargetPolicy("  "))
                    .as("⚠️ 「归档根目录未配置」在**构造时**暴露，而不是等到第一次解析")
                    .isInstanceOf(NexoraException.class);
        }
    }

    // ── ★ resolveFile：文件名由分区名派生 ───────────────────────────

    @Nested
    @DisplayName("resolveFile（文件名由分区名派生，不接受调用方指定）")
    class 文件解析 {

        @Test
        @DisplayName("⚠️ 文件路径 = `<目录>/<分区名>.csv`")
        void 文件路径由分区名派生(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);
            ArchivePartitionName partition = new ArchivePartitionName("audit_log_2026_10");

            Path file = policy.resolveFile(partition, root.toString());

            assertThat(file.getFileName().toString())
                    .as("⚠️ javadoc：「『目标目录』是环境信息，『文件名』是数据身份，"
                            + "后者**不该由请求方决定**」⇒ 文件名只能来自分区名")
                    .isEqualTo("audit_log_2026_10.csv");
            assertThat(file.getParent()).isEqualTo(root.toAbsolutePath().normalize());
        }

        @Test
        @DisplayName("⚠️⚠️ `resolveFile` **自证不变式**（越界目录 ⇒ 文件路径也越界 ⇒ 拒绝）")
        void 文件解析也校验越界(@TempDir Path root) {
            ArchiveTargetPolicy policy = policyAt(root);
            ArchivePartitionName partition = new ArchivePartitionName("audit_log_2026_10");

            assertThatThrownBy(() -> policy.resolveFile(
                    partition, root.resolve("../../etc").toString()))
                    .as("⚠️ javadoc：「这里再校验一次包含关系，是为了让『文件路径在根目录内』"
                            + "这个不变式在本方法内**自证**，而不依赖调用方记得先调 `resolveDirectory`」")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 分区名含 `..` 在**值对象**就被拒（文件路径拿不到它）")
        void 分区名先被值对象卡死() {
            assertThatThrownBy(() -> new ArchivePartitionName("../escape"))
                    .as("⚠️ javadoc：「分区名已由 `ArchivePartitionName` 的**严格正则卡死**」—— "
                            + "这是**第一道**防线（`resolveFile` 的再校验是第二道）")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 分区名的合法形态（`audit_log_YYYY_MM`）能通过")
        void 合法分区名通过() {
            assertThatCode(() -> new ArchivePartitionName("audit_log_2026_10"))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> new ArchivePartitionName("audit_log_2026-10"))
                    .as("⚠️ 必须是下划线分隔（`YYYY_MM`），连字符非法")
                    .isInstanceOf(NexoraException.class);
        }
    }

    // ── archiveRoot 的形态 ─────────────────────────────────────────

    @Test
    @DisplayName("⚠️ `archiveRoot()` 返回**规范化后的绝对路径**（相对配置按工作目录解析）")
    void 根目录被规范化(@TempDir Path root) {
        ArchiveTargetPolicy policy = policyAt(root);

        assertThat(policy.archiveRoot()).isAbsolute();
        assertThat(policy.archiveRoot().toString())
                .as("⚠️ 不含 `.` / `..` 段（`normalize()` 已做）")
                .doesNotContain("..");
    }

    @Test
    @DisplayName("⚠️ 根目录含 `..` 时构造即规范化（后续比较才不会错位）")
    void 根目录规范化(@TempDir Path root) {
        String messy = root.resolve("a/../b").toString();
        ArchiveTargetPolicy policy = new ArchiveTargetPolicy(messy);

        assertThat(policy.archiveRoot())
                .as("⚠️ 若根不规范化，`requireInsideRoot` 的比较会与候选路径的规范化形态不匹配 "
                        + "⇒ 出现「预检通过、实际写出根目录」的错位（javadoc 原文）")
                .isEqualTo(root.resolve("b").toAbsolutePath().normalize());
    }

}
