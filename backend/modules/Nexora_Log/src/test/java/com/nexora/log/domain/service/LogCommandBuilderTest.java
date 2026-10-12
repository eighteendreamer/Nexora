package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.log.domain.model.ContainerName;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.model.UnitName;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LogCommandBuilder} 单测（{@code 09} 用例 564–568 与注入面 577–588 的核心落点）。
 *
 * <h2>⚠️ 注入用例组在这里（真实 SSH 的端到端不做 —— 如实登记）</h2>
 * <p>参数白名单在<strong>值对象</strong>（被拒的注入串在本测试里断言构造失败），
 * 单引号转义在<strong>构造器</strong>（断言生成命令里参数被正确包裹/转义）。
 */
class LogCommandBuilderTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    private static LogSource source(long id, SourceKind kind, String unit, String path,
            String container) {
        return LogSource.restore(
                id, 1L, 11L, "src-" + id, kind,
                unit == null ? null : new UnitName(unit),
                path == null ? null : new LogPath(path),
                container == null ? null : new ContainerName(container),
                60, true, 0L, "t", NOW, "t", NOW);
    }

    @Test
    @DisplayName("564：节头 ==NEXORA:S<id>==、节顺序 = 请求顺序")
    void 节顺序() {
        var built = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(7, SourceKind.SYSTEMD, "nginx.service", null, null), "", NOW),
                new LogCommandBuilder.SourceRequest(
                        source(3, SourceKind.DOCKER, null, null, "web"), "", NOW)));
        int first = built.command().indexOf("==NEXORA:S7==");
        int second = built.command().indexOf("==NEXORA:S3==");
        assertThat(first).isGreaterThanOrEqualTo(0);
        assertThat(second).isGreaterThan(first);
        assertThat(built.included()).containsExactly(7L, 3L);
        assertThat(built.deferred()).isEmpty();
    }

    @Test
    @DisplayName("565/566：每节 rc=$? 紧跟读取命令；FILE 节带 cursor= 回显")
    void rc与游标回显() {
        var built = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(7, SourceKind.FILE, null, "/var/log/a b.log", null), "100:7", NOW)));
        String command = built.command();
        assertThat(command).contains("rc=$?");
        // ⚠️ rc 紧跟读取命令（中间不插别的命令）——读取命令里的 offset 是**远端算出**的 start
        int read = command.indexOf("tail -c +$((start + 1))");
        int rc = command.indexOf("rc=$?");
        assertThat(read).isGreaterThanOrEqualTo(0);
        assertThat(rc).isGreaterThan(read);
        assertThat(command.substring(read, rc)).doesNotContain("rc=$?");
        // FILE：字面化了旧 inode/offset（远端判定轮转/收缩）
        assertThat(command).contains("'7'").contains("start=100");
        assertThat(command).contains("echo cursor=");
    }

    @Test
    @DisplayName("⚠️ 567：不变量 —— 命令长度恒 ≤ 4096（不写死源数）")
    void 命令长度不变量() {
        // 用「最坏输入」灌满：512 字符路径
        String longPath = "/" + "x".repeat(511);
        List<LogCommandBuilder.SourceRequest> requests = java.util.stream.IntStream
                .rangeClosed(1, 20)
                .mapToObj(i -> new LogCommandBuilder.SourceRequest(
                        source(i, SourceKind.FILE, null, longPath, null), "1:1", NOW))
                .toList();
        var built = LogCommandBuilder.build(requests);
        assertThat(built.command().length())
                .isLessThanOrEqualTo(LogCommandBuilder.MAX_COMMAND_LENGTH);
        assertThat(built.included()).isNotEmpty();
        // 装不下的进 deferred（下一轮 —— 公平轮转的输入）
        assertThat(built.included().size() + built.deferred().size()).isEqualTo(20);
    }

    @Test
    @DisplayName("⚠️ 568：超限的源进 deferred（不饿死由调用方排序保证 —— 这里只断言『不丢』）")
    void 超限进deferred() {
        String longPath = "/" + "y".repeat(511);
        List<LogCommandBuilder.SourceRequest> requests = java.util.stream.IntStream
                .rangeClosed(1, 20)
                .mapToObj(i -> new LogCommandBuilder.SourceRequest(
                        source(i, SourceKind.FILE, null, longPath, null), "1:1", NOW))
                .toList();
        var built = LogCommandBuilder.build(requests);
        assertThat(built.deferred()).isNotEmpty();
        assertThat(built.included()).doesNotContainAnyElementsOf(built.deferred());
    }

    @Test
    @DisplayName("⚠️ 586：用户参数全部在单引号内（含空格路径）")
    void 参数在单引号内() {
        var built = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(1, SourceKind.FILE, null, "/var/log/my app/x.log", null),
                        "1:1", NOW)));
        assertThat(built.command()).contains("'/var/log/my app/x.log'");
    }

    @Test
    @DisplayName("⚠️ 584：转义（不是拒绝）—— 值对象允许的字符集不再含引号，但转义函数独立成立")
    void 单引号转义函数() {
        // 直接测包内静态转义（纵深：即使将来白名单放宽，转义仍成立）
        assertThat(LogCommandBuilder.shellQuote("a'b")).isEqualTo("'a'\\''b'");
        assertThat(LogCommandBuilder.shellQuote("plain")).isEqualTo("'plain'");
    }

    @Test
    @DisplayName("⚠️ 安全：注入字符集在【值对象】被拒（578–583）；路径里的可见特殊字符由【转义】兜底")
    void 注入串被值对象拒() {
        // 控制字符 / 相对路径：值对象拒
        assertThat(catchThrowable(() -> new LogPath("/tmp/a\nb"))).isNotNull();
        assertThat(catchThrowable(() -> new LogPath("/tmp/a\rb"))).isNotNull();
        assertThat(catchThrowable(() -> new LogPath("relative/x"))).isNotNull();
        assertThat(catchThrowable(() -> new UnitName("nginx; sh"))).isNotNull();
        assertThat(catchThrowable(() -> new ContainerName("--privileged"))).isNotNull();
        assertThat(catchThrowable(() -> new ContainerName("web;ls"))).isNotNull();
        // ⚠️ 路径【允许】分号等可见字符（真实路径会有）——安全靠单引号转义，不靠字符集
        //    （02 §3.3 逐字：白名单是「什么能进来」，转义是「进来后怎么放」）。
        assertThat(new LogPath("/tmp/a;rm -rf /")).isNotNull();
        assertThat(LogCommandBuilder.shellQuote("/tmp/a;rm -rf /"))
                .isEqualTo("'/tmp/a;rm -rf /'");
    }

    @Test
    @DisplayName("⚠️ 安全兜底：脏游标（超长 / 含控制字符）按【首次】处理，且不进命令原文")
    void 脏游标被夹取() {
        String dirty = "x".repeat(3000);
        var built = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(1, SourceKind.SYSTEMD, "nginx.service", null, null), dirty, NOW)));
        // 超长游标不进命令（换成 --since 的首次形态）
        assertThat(built.command()).doesNotContain(dirty.substring(0, 100));
        assertThat(built.command()).contains("--since '@");

        String newline = "abc\ndef";
        var built2 = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(2, SourceKind.SYSTEMD, "nginx.service", null, null), newline, NOW)));
        assertThat(built2.command()).doesNotContain(newline);
    }

    @Test
    @DisplayName("SYSTEMD：有游标用 --after-cursor，首次用 --since '@epoch'")
    void systemd两种形态() {
        var withCursor = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(1, SourceKind.SYSTEMD, "nginx.service", null, null), "cur", NOW)));
        assertThat(withCursor.command()).contains("--after-cursor 'cur'");
        assertThat(withCursor.command()).doesNotContain("--since");

        var first = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(1, SourceKind.SYSTEMD, "nginx.service", null, null), "", NOW)));
        assertThat(first.command()).contains("--since '@" + NOW.getEpochSecond() + "'");
    }

    @Test
    @DisplayName("DOCKER：2>&1 合流 + --since 用游标 + --until 用 now")
    void docker形态() {
        var built = LogCommandBuilder.build(List.of(
                new LogCommandBuilder.SourceRequest(
                        source(1, SourceKind.DOCKER, null, null, "web"),
                        "2026-10-12T11:00:00Z", NOW)));
        assertThat(built.command())
                .contains("docker logs --timestamps")
                .contains("--since '2026-10-12T11:00:00Z'")
                .contains("--until '" + NOW + "'")
                .contains("2>&1");
    }

    private static Throwable catchThrowable(Runnable runnable) {
        try {
            runnable.run();
            return null;
        } catch (RuntimeException ex) {
            return ex;
        }
    }
}
