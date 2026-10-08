package com.nexora.storage.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 值对象的单元测试（{@code 09-test-plan.md} §3.1，用例 1–20）。
 *
 * <p>每个值对象都覆盖<strong>三个方向</strong>：<strong>合法</strong>、<strong>边界</strong>、
 * <strong>非法</strong>。只测合法值会让「校验根本没生效」的实现全绿 ——
 * 而值对象的价值<strong>全部</strong>在拒绝非法输入上。
 */
class StorageValueObjectsTest {

    /** 一个形状完全合法的键，供各用例复用。 */
    static final String VALID_KEY = "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A";

    @Nested
    @DisplayName("ObjectKey（02-domain-model §4.1：形状固定）")
    class ObjectKeyTest {

        @Test
        @DisplayName("合法键：构造成功，且能解析出租户 / 年 / 月")
        void 合法键() {
            ObjectKey key = new ObjectKey(VALID_KEY);

            assertThat(key.value()).isEqualTo(VALID_KEY);
            assertThat(key.tenantId()).isEqualTo(9920001L);
            assertThat(key.year()).isEqualTo(2026);
            assertThat(key.month()).isEqualTo(10);
        }

        @ParameterizedTest
        @DisplayName("⚠️ 非法形状逐条被拒（少段 / 月份越界位数 / ULID 长度错 / 小写）")
        @ValueSource(
                strings = {
                    // 少一段
                    "t9920001/2026/10",
                    // 多一段
                    "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A/extra",
                    // ULID 长度 25（短一位）
                    "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2",
                    // ULID 长度 27（多一位）
                    "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2AB",
                    // ⚠️ ULID 含小写字母
                    "t9920001/2026/10/01jq8z3k5m7n9p2r4t6v8x0y2a",
                    // ⚠️ 年份只有 3 位
                    "t9920001/202/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                    // ⚠️ 租户为 0（[1-9] 开头）
                    "t0/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                    // ⚠️ 租户前导零
                    "t09920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                    // 不是 t 开头
                    "x9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                    // 含 ..
                    "t9920001/2026/../01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                    // 空串
                    "",
                })
        void 非法形状被拒(String value) {
            assertThatThrownBy(() -> new ObjectKey(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 形状正则与库层 CHECK 同源：ULID 的字符集不含 I / L / O / U")
        void ULID字符集不含ILOU() {
            // Crockford Base32 排除 I / L / O / U —— 逐个验证它们被拒
            for (char bad : new char[] {'I', 'L', 'O', 'U'}) {
                String value = "t1/2026/10/" + String.valueOf(bad).repeat(26);
                assertThatThrownBy(() -> new ObjectKey(value))
                        .as("含 %s 的 ULID 应被拒", bad)
                        .isInstanceOf(NexoraException.class);
            }
        }

        @Test
        @DisplayName("⚠️ 值为 null 时抛异常（不是静默通过）")
        void 空值被拒() {
            assertThatThrownBy(() -> new ObjectKey(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("toString 返回裸键（不是 {value=...}）")
        void toString是裸键() {
            assertThat(new ObjectKey(VALID_KEY)).hasToString(VALID_KEY);
        }
    }

    @Nested
    @DisplayName("ObjectSize（02-domain-model §四：1 – 5 GiB）")
    class ObjectSizeTest {

        @Test
        @DisplayName("合法大小：1 字节 / 8 MiB / 8 MiB+1 / 5 GiB")
        void 合法大小() {
            assertThat(new ObjectSize(1).bytes()).isEqualTo(1);
            assertThat(new ObjectSize(8L * 1024 * 1024).bytes()).isEqualTo(8388608L);
            assertThat(new ObjectSize(8L * 1024 * 1024 + 1).bytes()).isEqualTo(8388609L);
            assertThat(new ObjectSize(5L * 1024 * 1024 * 1024).bytes()).isEqualTo(5368709120L);
        }

        @ParameterizedTest
        @DisplayName("非法大小：0 / 负数 / 超过 5 GiB")
        @ValueSource(longs = {0L, -1L, 5368709121L, Long.MAX_VALUE})
        void 非法大小(long bytes) {
            assertThatThrownBy(() -> new ObjectSize(bytes)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 分片阈值是【严格大于】8 MiB（与库层 ck_..._multipart_shape 方向一致）")
        void 分片阈值是严格大于() {
            assertThat(new ObjectSize(8388608L).requiresMultipart()).isFalse();
            assertThat(new ObjectSize(8388609L).requiresMultipart()).isTrue();
        }

        @Test
        @DisplayName("分片数：不超阈值时为 1；超出时向上取整")
        void 分片数() {
            assertThat(new ObjectSize(1024L).partCount()).isEqualTo(1);
            assertThat(new ObjectSize(8388608L).partCount()).isEqualTo(1);
            // 8 MiB + 1 字节 → 2 片
            assertThat(new ObjectSize(8388609L).partCount()).isEqualTo(2);
            // 100 MB → ceil(104857600 / 8388608) = 13 片
            assertThat(new ObjectSize(104857600L).partCount()).isEqualTo(13);
        }

        @Test
        @DisplayName("orNull：null 进去 null 出来（不静默当成 0）")
        void orNull() {
            assertThat(ObjectSize.orNull(null)).isNull();
            assertThat(ObjectSize.orNull(1024L)).isEqualTo(new ObjectSize(1024L));
        }
    }

    @Nested
    @DisplayName("ContentType（02-domain-model §4.2：**不做白名单**）")
    class ContentTypeTest {

        @ParameterizedTest
        @DisplayName("⚠️ 任意取值都合法 —— 含 .html / .svg（靠 Content-Disposition 隔离，不靠拒绝）")
        @ValueSource(
                strings = {
                    "application/pdf",
                    "image/png",
                    // ⚠️ 下面两个是「下载时会执行」的类型，本模块刻意【不】拒绝它们
                    "text/html",
                    "image/svg+xml",
                    "application/octet-stream",
                    // 乱写的也放行（不做白名单）
                    "totally/unknown",
                })
        void 任意取值合法(String value) {
            assertThat(new ContentType(value).value()).isEqualTo(value);
        }

        @Test
        @DisplayName("边界：255 个字符合法，256 个非法")
        void 长度边界() {
            assertThat(new ContentType("a".repeat(255)).value()).hasSize(255);
            assertThatThrownBy(() -> new ContentType("a".repeat(256)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("空白被拒")
        void 空白被拒() {
            assertThatThrownBy(() -> new ContentType("   ")).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("orNull：null 进去 null 出来")
        void orNull() {
            assertThat(ContentType.orNull(null)).isNull();
            assertThat(ContentType.orNull("image/png")).isEqualTo(new ContentType("image/png"));
        }
    }

    @Nested
    @DisplayName("ObjectEtag（02-domain-model §四：含引号、分片带 -N 后缀）")
    class ObjectEtagTest {

        @ParameterizedTest
        @DisplayName("合法 ETag：带引号 / 不带引号 / 分片后缀 / 大写")
        @ValueSource(
                strings = {
                    "\"d41d8cd98f00b204e9800998ecf8427e\"",
                    "d41d8cd98f00b204e9800998ecf8427e",
                    "\"abc123-13\"",
                    "\"ABCDEF\"",
                    "\"a\"",
                })
        void 合法ETag(String value) {
            assertThat(new ObjectEtag(value).value()).isEqualTo(value);
        }

        @ParameterizedTest
        @DisplayName("非法 ETag：空 / 含非法字符 / 超长")
        @ValueSource(strings = {"", "\"abc 123\"", "\"abc/123\"", "\"abc+123\""})
        void 非法ETag(String value) {
            assertThatThrownBy(() -> new ObjectEtag(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("超长（65 字符）被拒")
        void 超长被拒() {
            assertThatThrownBy(() -> new ObjectEtag("a".repeat(65)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ unquoted() 只用于展示 —— 去引号后原值不变")
        void 去引号() {
            ObjectEtag etag = new ObjectEtag("\"abc123\"");

            assertThat(etag.unquoted()).isEqualTo("abc123");
            // ⚠️ 原值（存库、参与比较用的）不变
            assertThat(etag.value()).isEqualTo("\"abc123\"");
        }

        @Test
        @DisplayName("无引号的 ETag：unquoted() 原样返回")
        void 无引号时原样返回() {
            assertThat(new ObjectEtag("abc123").unquoted()).isEqualTo("abc123");
        }
    }

    @Nested
    @DisplayName("StorageStatus（02-domain-model §三）")
    class StorageStatusTest {

        @Test
        @DisplayName("只有 DELETED 是终态")
        void 终态判定() {
            assertThat(StorageStatus.DELETED.isTerminal()).isTrue();
            assertThat(StorageStatus.PENDING.isTerminal()).isFalse();
            assertThat(StorageStatus.READY.isTerminal()).isFalse();
            assertThat(StorageStatus.FAILED.isTerminal()).isFalse();
        }

        @Test
        @DisplayName("取值恰好 4 个（守卫：多了说明有人加了没落点的状态）")
        void 取值恰好四个() {
            assertThat(StorageStatus.values())
                    .containsExactlyInAnyOrder(
                            StorageStatus.PENDING,
                            StorageStatus.READY,
                            StorageStatus.FAILED,
                            StorageStatus.DELETED);
        }
    }
}
