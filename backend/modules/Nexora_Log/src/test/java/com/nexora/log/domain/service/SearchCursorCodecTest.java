package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SearchCursorCodec} 单测（翻页游标：{@code 09} 用例 691/692 的编解码面）。
 */
class SearchCursorCodecTest {

    private static final Instant TS = Instant.parse("2026-10-12T14:05:03.123456789Z");

    @Test
    @DisplayName("⚠️ 无后缀 = 全新请求 → skip 0（不能误丢边界行）")
    void 无后缀是全新请求() {
        SearchCursorCodec.Boundary boundary =
                SearchCursorCodec.decode("2026-10-12T14:05:03.123456789Z");
        assertThat(boundary.timestamp()).isEqualTo(TS);
        assertThat(boundary.skip()).isZero();
    }

    @Test
    @DisplayName("|k 后缀 = 翻页 → skip k；encode 恒带后缀")
    void 后缀往返() {
        String cursor = SearchCursorCodec.encode(TS, 3);
        assertThat(cursor).isEqualTo("2026-10-12T14:05:03.123456789Z|3");
        assertThat(SearchCursorCodec.decode(cursor))
                .isEqualTo(new SearchCursorCodec.Boundary(TS, 3));
        // k=1 也带后缀（与「无后缀」区分开）
        assertThat(SearchCursorCodec.encode(TS, 1)).isEqualTo(TS + "|1");
    }

    @Test
    @DisplayName("非法输入 → 400 LOG_QUERY_INVALID")
    void 非法输入() {
        assertThat(catchThrowable(() -> SearchCursorCodec.decode("不是时间"))).isNotNull();
        assertThat(catchThrowable(() -> SearchCursorCodec.decode("2026-10-12T14:05:03Z|x")))
                .isNotNull();
        assertThat(catchThrowable(() -> SearchCursorCodec.decode(""))).isNotNull();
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
