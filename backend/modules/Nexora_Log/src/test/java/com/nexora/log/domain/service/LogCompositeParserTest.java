package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LogCompositeParser} 单测（{@code 09} 用例 569–576）。
 */
class LogCompositeParserTest {

    @Test
    @DisplayName("569：正常三段 → 每节 (rc, output, cursor) 正确")
    void 正常解析() {
        String stdout = """
                ==NEXORA:S7==
                line-a
                line-b
                rc=0
                cursor=150:7
                ==NEXORA:S8==
                hello
                rc=0
                """;
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L, 8L));
        assertThat(sections).hasSize(2);
        LogCompositeParser.SectionResult seven = sections.get(7L);
        assertThat(seven.exitCode()).isZero();
        assertThat(seven.output()).isEqualTo("line-a\nline-b");
        assertThat(seven.cursorEcho()).isEqualTo("150:7");
        LogCompositeParser.SectionResult eight = sections.get(8L);
        assertThat(eight.exitCode()).isZero();
        assertThat(eight.output()).isEqualTo("hello");
        assertThat(eight.cursorEcho()).isNull();
    }

    @Test
    @DisplayName("570：节缺失 → 不在 map 里（不是「空节」）")
    void 节缺失() {
        String stdout = "==NEXORA:S7==\nrc=0\n";
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L, 9L));
        assertThat(sections).containsOnlyKeys(7L);
        assertThat(sections).doesNotContainKey(9L);
    }

    @Test
    @DisplayName("571：rc 行缺失 → exitCode 为 null（但节在）")
    void rc缺失() {
        String stdout = "==NEXORA:S7==\ncontent-only\n";
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        assertThat(sections.get(7L).exitCode()).isNull();
        assertThat(sections.get(7L).output()).isEqualTo("content-only");
    }

    @Test
    @DisplayName("572：正文含 rc=0 / cursor=fake 行 → 节尾锚定，解析仍正确")
    void 正文碰撞rc与cursor() {
        // FILE 节：正文里出现了 rc=0 与 cursor=fake —— 结构行在节尾，不受影响
        String stdout = """
                ==NEXORA:S7==
                a line mentioning rc=0 in passing
                cursor=fake
                rc=0
                cursor=999:7
                """;
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        LogCompositeParser.SectionResult seven = sections.get(7L);
        assertThat(seven.exitCode()).isZero();
        assertThat(seven.cursorEcho()).isEqualTo("999:7");
        assertThat(seven.output()).contains("a line mentioning rc=0 in passing")
                .contains("cursor=fake");
    }

    @Test
    @DisplayName("573：正文含【不在预期集合】的节头形状行 → 当内容")
    void 非预期节头当内容() {
        String stdout = """
                ==NEXORA:S7==
                ==NEXORA:S99==
                still content
                rc=0
                """;
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        assertThat(sections).hasSize(1);
        assertThat(sections.get(7L).output()).contains("==NEXORA:S99==");
    }

    @Test
    @DisplayName("⚠️ 574：正文含【预期 id】的节头（极端碰撞）→ 至少不崩（概率折衷，已登记）")
    void 预期节头碰撞不崩() {
        String stdout = """
                ==NEXORA:S7==
                ==NEXORA:S7==
                rc=0
                """;
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        assertThat(sections).hasSize(1); // 后一个节头开启新节，前一个节成了「空节」
        assertThat(sections.get(7L).exitCode()).isZero();
    }

    @Test
    @DisplayName("575：文件不存在（rc=1）→ 可区分")
    void 异常节可区分() {
        String stdout = "==NEXORA:S7==\nrc=1\ncursor=0:0\n";
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        assertThat(sections.get(7L).exitCode()).isEqualTo(1);
    }

    @Test
    @DisplayName("576：空输出节（rc=0 无行）→ output 空")
    void 空输出节() {
        String stdout = "==NEXORA:S7==\nrc=0\n";
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(stdout, List.of(7L));
        assertThat(sections.get(7L).output()).isEmpty();
    }
}
