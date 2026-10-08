package com.nexora.storage.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.model.ObjectKey;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 键策略的单元测试（{@code 09-test-plan.md} §3.1，用例 1–20）。
 *
 * <p>⚠️ <strong>这是本模块的安全地基</strong>：前缀错了就是跨租户。
 * 因此本测试的重点不是「能生成」，而是<strong>「生成的键<u>只能</u>属于那一个租户」</strong>。
 */
class ObjectKeyPolicyTest {

    private static final long TENANT = 9920001L;
    private static final Instant AT = Instant.parse("2026-10-08T02:00:00Z");

    @Nested
    @DisplayName("issue（签发）")
    class 签发 {

        @Test
        @DisplayName("签发的键形状合法，且能解析回租户 / 年 / 月")
        void 形状合法() {
            ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);

            assertThat(key.tenantId()).isEqualTo(TENANT);
            assertThat(key.year()).isEqualTo(2026);
            assertThat(key.month()).isEqualTo(10);
        }

        @Test
        @DisplayName("⚠️ 年月取自 UTC（跨时区部署时同一批对象落到同一前缀）")
        void 年月取自UTC() {
            // 2026-10-01 00:30 UTC 与 2026-09-30 23:30 UTC 只差一小时，但月份不同
            ObjectKey october = ObjectKeyPolicy.issue(TENANT, Instant.parse("2026-10-01T00:30:00Z"));
            ObjectKey september = ObjectKeyPolicy.issue(TENANT, Instant.parse("2026-09-30T23:30:00Z"));

            assertThat(october.month()).isEqualTo(10);
            assertThat(september.month()).isEqualTo(9);
        }

        @Test
        @DisplayName("⚠️ ULID 恰好 26 字符（定长是「字典序 = 时间序」的前提）")
        void ULID恰好26字符() {
            ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);
            String ulid = key.value().substring(key.value().lastIndexOf('/') + 1);

            assertThat(ulid).hasSize(26);
        }

        @Test
        @DisplayName("⚠️ ULID 不含 I / L / O / U（Crockford Base32）")
        void ULID不含易混字符() {
            // 签 200 次，覆盖随机部分的各种取值
            for (int i = 0; i < 200; i++) {
                ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);
                String ulid = key.value().substring(key.value().lastIndexOf('/') + 1);

                assertThat(ulid).doesNotContain("I").doesNotContain("L")
                        .doesNotContain("O").doesNotContain("U");
            }
        }

        @Test
        @DisplayName("⚠️ 字典序 = 时间序（同月内先生成的一定排在前面）")
        void 字典序等于时间序() {
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                keys.add(ObjectKeyPolicy.issue(TENANT, AT.plusMillis(i)).value());
            }

            List<String> sorted = new ArrayList<>(keys);
            sorted.sort(String::compareTo);

            assertThat(sorted).as("⚠️ 若 ULID 变长或编码不是高位在前，这条会红").isEqualTo(keys);
        }

        @Test
        @DisplayName("同一毫秒签发两次得到两个不同的键")
        void 同毫秒不重复() {
            ObjectKey first = ObjectKeyPolicy.issue(TENANT, AT);
            ObjectKey second = ObjectKeyPolicy.issue(TENANT, AT);

            assertThat(first.value()).isNotEqualTo(second.value());
        }

        @Test
        @DisplayName("大量签发不重复（随机部分够用）")
        void 大量签发不重复() {
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < 2000; i++) {
                keys.add(ObjectKeyPolicy.issue(TENANT, AT).value());
            }

            assertThat(keys).doesNotHaveDuplicates();
        }

        @Test
        @DisplayName("⚠️ 键里不含原文件名（02-domain-model §4.1 的三类问题）")
        void 不含原文件名() {
            ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);

            // 签名里根本没有文件名参数 —— 这条断言守的是「将来别加进去」
            assertThat(key.value()).doesNotContain(".xlsx").doesNotContain("工资表");
        }

        @Test
        @DisplayName("租户非正 → 抛")
        void 租户非正被拒() {
            assertThatThrownBy(() -> ObjectKeyPolicy.issue(0L, AT))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> ObjectKeyPolicy.issue(-1L, AT))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("时刻为空 → 抛")
        void 时刻为空被拒() {
            assertThatThrownBy(() -> ObjectKeyPolicy.issue(TENANT, null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 跨年边界：12 月 31 日与次年 1 月 1 日落到不同前缀")
        void 跨年边界() {
            ZonedDateTime end = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
            ZonedDateTime start = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

            ObjectKey a = ObjectKeyPolicy.issue(TENANT, end.toInstant());
            ObjectKey b = ObjectKeyPolicy.issue(TENANT, start.toInstant());

            assertThat(a.value()).contains("/2026/12/");
            assertThat(b.value()).contains("/2027/01/");
        }
    }

    @Nested
    @DisplayName("requireMatches（校验）—— ⚠️ 本模块最重要的一条校验")
    class 校验 {

        @Test
        @DisplayName("前缀与租户一致 → 通过")
        void 一致通过() {
            ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);

            ObjectKeyPolicy.requireMatches(key, TENANT);
        }

        @Test
        @DisplayName("⚠️⚠️ 前缀是【别的租户】→ 抛（不校验它就是跨租户，且不报错）")
        void 跨租户被拒() {
            ObjectKey otherTenant = ObjectKeyPolicy.issue(111L, AT);

            assertThatThrownBy(() -> ObjectKeyPolicy.requireMatches(otherTenant, TENANT))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("租户");
        }

        @Test
        @DisplayName("⚠️ 前缀是【别的租户】但数字长得像（前缀匹配陷阱）→ 仍被拒")
        void 前缀匹配陷阱() {
            // 9920001 与 992000 是两个不同的租户；用字符串 startsWith 会误判
            ObjectKey shortTenant = ObjectKeyPolicy.issue(992000L, AT);

            assertThatThrownBy(() -> ObjectKeyPolicy.requireMatches(shortTenant, TENANT))
                    .as("⚠️ 用 startsWith 判租户会在这里放过 —— 必须解析出数字再比")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("键为 null → 抛")
        void 空键被拒() {
            assertThatThrownBy(() -> ObjectKeyPolicy.requireMatches(null, TENANT))
                    .isInstanceOf(NexoraException.class);
        }
    }
}
