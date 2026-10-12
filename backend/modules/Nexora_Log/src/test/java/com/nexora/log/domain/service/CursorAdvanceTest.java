package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link CursorAdvance} 单测（{@code 09} 用例 551–556 的落点）。
 *
 * <h2>⚠️ 最重要的一条：收缩判定<u>不能靠 {@code tail} 的 rc</u></h2>
 * <p>E5 实测：offset 超出 EOF 时 {@code tail} <strong>rc=0 且无输出</strong>——
 * 靠 rc 的实现会「既不收缩也不读」，静默丢数据。
 * 因此 {@code decideFileAction} 只看 {@code size} 与 {@code offset} 的关系。
 */
class CursorAdvanceTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    @Test
    @DisplayName("551：正常（inode 同 + size ≥ offset）→ CONTINUE")
    void 正常续读() {
        assertThat(CursorAdvance.decideFileAction("100:7", 150, 7))
                .isEqualTo(CursorAdvance.FileAction.CONTINUE);
    }

    @Test
    @DisplayName("552：空批（size == offset）→ 仍然 CONTINUE（读不到就是读不到）")
    void 空批仍续读() {
        assertThat(CursorAdvance.decideFileAction("100:7", 100, 7))
                .isEqualTo(CursorAdvance.FileAction.CONTINUE);
    }

    @Test
    @DisplayName("553：轮转（inode 变）→ 从新文件开头读")
    void 轮转() {
        assertThat(CursorAdvance.decideFileAction("100:7", 999, 8))
                .isEqualTo(CursorAdvance.FileAction.RESET_ROTATED);
    }

    @Test
    @DisplayName("554：收缩（size < offset）→ 从 0 读")
    void 收缩() {
        assertThat(CursorAdvance.decideFileAction("100:7", 40, 7))
                .isEqualTo(CursorAdvance.FileAction.RESET_TRUNCATED);
    }

    @Test
    @DisplayName("⚠️ 555：offset 超出 EOF 时【不看 rc】—— 纯函数没有 rc 入参，size<offset 必收缩")
    void 收缩不看rc() {
        // ⚠️ 这条用例的形态本身就是证明：判定函数的入参里**没有 rc** ——
        //    「靠 rc 判断」的实现根本写不出来（E5 的坑被类型挡住）。
        assertThat(CursorAdvance.decideFileAction("99999:7", 10, 7))
                .isEqualTo(CursorAdvance.FileAction.RESET_TRUNCATED);
    }

    @Test
    @DisplayName("556：轮转【又】收缩（inode 变 且 size < offset）→ 从 0 读")
    void 轮转又收缩() {
        assertThat(CursorAdvance.decideFileAction("100:7", 5, 9))
                .isEqualTo(CursorAdvance.FileAction.RESET_ROTATED);
    }

    @Test
    @DisplayName("563：首次（空游标 / 解析失败）→ 从末尾开始")
    void 首次从末尾() {
        assertThat(CursorAdvance.decideFileAction("", 123, 7))
                .isEqualTo(CursorAdvance.FileAction.FIRST_FROM_END);
        assertThat(CursorAdvance.decideFileAction("坏游标", 123, 7))
                .isEqualTo(CursorAdvance.FileAction.FIRST_FROM_END);
    }

    @Test
    @DisplayName("游标格式：offset:inode 往返")
    void 游标往返() {
        assertThat(CursorAdvance.formatFileCursor(150, 7)).isEqualTo("150:7");
        assertThat(CursorAdvance.parseFileCursor("150:7"))
                .contains(new CursorAdvance.FileCursor(150, 7));
        assertThat(CursorAdvance.parseFileCursor("")).isEmpty();
        assertThat(CursorAdvance.parseFileCursor("150")).isEmpty();
        assertThat(CursorAdvance.parseFileCursor(":7")).isEmpty();
    }

    @Test
    @DisplayName("557：SYSTEMD 取最后一条 __CURSOR；空批不动")
    void systemd游标() {
        assertThat(CursorAdvance.advanceJournalCursor("old", "new")).isEqualTo("new");
        assertThat(CursorAdvance.advanceJournalCursor("old", null)).isEqualTo("old");
        assertThat(CursorAdvance.advanceJournalCursor("old", "  ")).isEqualTo("old");
    }

    @Test
    @DisplayName("558：DOCKER 取最后一行 ts；空批不动")
    void docker游标() {
        assertThat(CursorAdvance.advanceDockerCursor("old", "t2")).isEqualTo("t2");
        assertThat(CursorAdvance.advanceDockerCursor("old", null)).isEqualTo("old");
    }

    @Test
    @DisplayName("⚠️ 558/559：DOCKER 边界 —— 丢弃 ts ≤ 游标（E6：--since 纳秒含边界）")
    void docker边界() {
        String cursor = "2026-10-12T11:36:06.242090476Z";
        assertThat(CursorAdvance.afterDockerCursor(cursor, cursor)).isFalse();
        assertThat(CursorAdvance.afterDockerCursor(
                cursor, "2026-10-12T11:36:06.242090475Z")).isFalse();
        assertThat(CursorAdvance.afterDockerCursor(
                cursor, "2026-10-12T11:36:06.242090477Z")).isTrue();
        // 空游标 = 无边界 → 全保留
        assertThat(CursorAdvance.afterDockerCursor("", cursor)).isTrue();
    }

    @Test
    @DisplayName("⚠️ DOCKER 比较用 Instant 而不是字符串（RFC3339Nano 尾随零不定长）")
    void docker不用字符串比较() {
        // ".24Z" 与 ".242Z"：字符串比较会给出**相反**的结论（'Z' > '2'）——
        // 而 Instant 比较是正确的（.24 < .242）。
        assertThat(CursorAdvance.afterDockerCursor(
                "2026-10-12T11:36:06.24Z", "2026-10-12T11:36:06.242Z")).isTrue();
        assertThat(CursorAdvance.afterDockerCursor(
                "2026-10-12T11:36:06.242Z", "2026-10-12T11:36:06.24Z")).isFalse();
    }
}
