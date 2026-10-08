package com.nexora.storage.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 聚合的单元测试（{@code 09-test-plan.md} §3.2，用例 21–40）。
 *
 * <p>重点在<strong>状态机的非法转换</strong>与<strong>「不给某些方法」</strong> ——
 * 后者是本模块最要紧的两条设计（不变式 4 与 6），而它们<strong>只能靠反射断言</strong>。
 */
class StorageObjectTest {

    private static final long TENANT = 9920001L;
    private static final Instant AT = Instant.parse("2026-10-08T02:00:00Z");

    private static ObjectKey key() {
        return new ObjectKey("t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A");
    }

    private static StorageObject pending() {
        return new StorageObject(
                TENANT, key(), new ObjectSize(1024L), new ContentType("application/pdf"),
                null, "tester", AT, null);
    }

    private static StorageObject ready() {
        StorageObject object = pending();
        object.markVerified(
                new ObjectSize(2048L), new ObjectEtag("\"abc123\""), null, AT.plusSeconds(5));
        return object;
    }

    @Nested
    @DisplayName("新建（预分配）")
    class 新建 {

        @Test
        @DisplayName("状态恒为 PENDING，且 size / etag / verifiedAt 都为空")
        void 新建为PENDING() {
            StorageObject object = pending();

            assertThat(object.status()).isEqualTo(StorageStatus.PENDING);
            assertThat(object.size()).isNull();
            assertThat(object.etag()).isNull();
            assertThat(object.verifiedAt()).isNull();
            assertThat(object.deletedAt()).isNull();
            assertThat(object.version()).isZero();
            assertThat(object.id()).isNull();
        }

        @Test
        @DisplayName("⚠️ 键的租户前缀与 tenantId 不符 → 抛（不变式 1）")
        void 键租户不符被拒() {
            assertThatThrownBy(
                            () ->
                                    new StorageObject(
                                            1L, key(), null, null, null, "tester", AT, null))
                    .isInstanceOf(NexoraException.class)
                    .as("⚠️ 断言【错误码】而不是文案 —— 文案会改，码不会")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_KEY_TENANT_MISMATCH);
        }

        @Test
        @DisplayName("tenantId 非正 → 抛")
        void 租户非正被拒() {
            assertThatThrownBy(
                            () ->
                                    new StorageObject(
                                            0L, key(), null, null, null, "tester", AT, null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 申报大小 ≤ 8 MiB 却带 uploadId → 抛（与库层 CHECK 同向）")
        void 小文件带分片id被拒() {
            assertThatThrownBy(
                            () ->
                                    new StorageObject(
                                            TENANT, key(), new ObjectSize(1024L), null, "mp-1",
                                            "tester", AT, null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("大文件带 uploadId → 通过（单向约束）")
        void 大文件带分片id通过() {
            StorageObject object =
                    new StorageObject(
                            TENANT, key(), new ObjectSize(20L * 1024 * 1024), null, "mp-1",
                            "tester", AT, null);

            assertThat(object.uploadId()).isEqualTo("mp-1");
            assertThat(object.requiresMultipart()).isTrue();
        }

        @Test
        @DisplayName("到期时刻不晚于创建时刻 → 抛")
        void 到期时刻非法被拒() {
            assertThatThrownBy(
                            () ->
                                    new StorageObject(
                                            TENANT, key(), null, null, null, "tester", AT, AT))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("状态机（02-domain-model §三）")
    class 状态机 {

        @Test
        @DisplayName("PENDING → READY：markVerified 写入三个字段")
        void 核实通过() {
            StorageObject object = pending();
            object.markVerified(
                    new ObjectSize(2048L), new ObjectEtag("\"abc123\""),
                    new ContentType("image/png"), AT.plusSeconds(5));

            assertThat(object.status()).isEqualTo(StorageStatus.READY);
            assertThat(object.size()).isEqualTo(new ObjectSize(2048L));
            assertThat(object.etag()).isEqualTo(new ObjectEtag("\"abc123\""));
            assertThat(object.contentType()).isEqualTo(new ContentType("image/png"));
            assertThat(object.verifiedAt()).isEqualTo(AT.plusSeconds(5));
            assertThat(object.isReady()).isTrue();
        }

        @Test
        @DisplayName("markVerified 传 null contentType 时保留原值（provider 没返回时不清空）")
        void 核实时不覆盖contentType() {
            StorageObject object = pending();
            object.markVerified(new ObjectSize(2048L), new ObjectEtag("\"abc\""), null, AT);

            assertThat(object.contentType()).isEqualTo(new ContentType("application/pdf"));
        }

        @Test
        @DisplayName("⚠️ READY 再核实是【幂等】的（客户端重试），不抛错")
        void 重复核实幂等() {
            StorageObject object = ready();
            object.markVerified(new ObjectSize(4096L), new ObjectEtag("\"def456\""), null, AT.plusSeconds(9));

            assertThat(object.status()).isEqualTo(StorageStatus.READY);
            assertThat(object.size()).isEqualTo(new ObjectSize(4096L));
            assertThat(object.verifiedAt()).isEqualTo(AT.plusSeconds(9));
        }

        @Test
        @DisplayName("⚠️ markVerified 传 null size / etag → 抛（READY 的三个证据缺一不可）")
        void 核实缺证据被拒() {
            StorageObject object = pending();

            assertThatThrownBy(
                            () -> object.markVerified(null, new ObjectEtag("\"abc\""), null, AT))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(
                            () -> object.markVerified(new ObjectSize(1L), null, null, AT))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("PENDING → FAILED：markAbsent")
        void 核实失败() {
            StorageObject object = pending();
            object.markAbsent();

            assertThat(object.status()).isEqualTo(StorageStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️ READY → FAILED 不允许（FAILED 只能从 PENDING 来）")
        void READY不能转FAILED() {
            StorageObject object = ready();

            assertThatThrownBy(object::markAbsent).isInstanceOf(NexoraException.class);
            assertThat(object.status()).isEqualTo(StorageStatus.READY);
        }

        @Test
        @DisplayName("→ DELETED：markDeleted 写入删除时刻")
        void 删除() {
            StorageObject object = ready();
            object.markDeleted(true, AT.plusSeconds(60));

            assertThat(object.status()).isEqualTo(StorageStatus.DELETED);
            assertThat(object.deletedAt()).isEqualTo(AT.plusSeconds(60));
            assertThat(object.isDeleted()).isTrue();
        }

        @Test
        @DisplayName("⚠️ markDeleted 幂等（清理任务会重跑）")
        void 删除幂等() {
            StorageObject object = ready();
            object.markDeleted(false, AT);
            object.markDeleted(false, AT.plusSeconds(1));

            assertThat(object.status()).isEqualTo(StorageStatus.DELETED);
        }

        @Test
        @DisplayName("⚠️ DELETED 是终态：不能再核实、不能再标记失败")
        void 终态不可转() {
            StorageObject object = ready();
            object.markDeleted(false, AT);

            assertThatThrownBy(
                            () ->
                                    object.markVerified(
                                            new ObjectSize(1L), new ObjectEtag("\"a\""), null,
                                            AT.plusSeconds(1)))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(object::markAbsent).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("requireReady：PENDING / FAILED / DELETED 都抛，READY 通过")
        void requireReady() {
            assertThatThrownBy(() -> pending().requireReady()).isInstanceOf(NexoraException.class);

            StorageObject failed = pending();
            failed.markAbsent();
            assertThatThrownBy(failed::requireReady).isInstanceOf(NexoraException.class);

            StorageObject deleted = ready();
            deleted.markDeleted(false, AT);
            assertThatThrownBy(deleted::requireReady).isInstanceOf(NexoraException.class);

            ready().requireReady();
        }
    }

    @Nested
    @DisplayName("⚠️⚠️ 「不给某些方法」—— 本模块两条最要紧的设计（只能用反射断言）")
    class 方法集合守卫 {

        @Test
        @DisplayName("不变式 4：没有 setStatus（PENDING→READY 只能由 markVerified 驱动）")
        void 没有setStatus() {
            List<String> names =
                    Arrays.stream(StorageObject.class.getDeclaredMethods())
                            .map(Method::getName)
                            .toList();

            assertThat(names)
                    .as("⚠️ 一旦有 setStatus，调用方就会用它 —— 而「客户端说传完了」不是证据")
                    .doesNotContain("setStatus", "updateStatus", "changeStatus");
        }

        @Test
        @DisplayName("不变式 6：对象不可变 —— 没有改 key / 改 size 的方法")
        void 没有改键与改大小的方法() {
            List<String> names =
                    Arrays.stream(StorageObject.class.getDeclaredMethods())
                            .map(Method::getName)
                            .toList();

            assertThat(names)
                    .as("⚠️ 覆盖会让「已登记的附件内容变了」而不报错 —— 改文件 = 新 key")
                    .doesNotContain("setKey", "changeKey", "setSize", "setEtag");
        }

        @Test
        @DisplayName("⚠️ 能改状态的方法【恰好】是那三个（多了就是有人开了后门）")
        void 改状态的方法恰好三个() {
            List<String> stateChangers =
                    Arrays.stream(StorageObject.class.getDeclaredMethods())
                            .map(Method::getName)
                            .filter(name -> name.startsWith("mark"))
                            .sorted()
                            .toList();

            assertThat(stateChangers)
                    .containsExactly("markAbsent", "markDeleted", "markVerified");
        }
    }

    @Nested
    @DisplayName("restore（从库还原）")
    class 还原 {

        @Test
        @DisplayName("READY 的对象能完整还原")
        void 还原READY() {
            StorageObject object =
                    StorageObject.restore(
                            1234L, TENANT, key(), StorageStatus.READY,
                            new ObjectSize(2048L), new ObjectSize(2048L),
                            new ContentType("application/pdf"), new ObjectEtag("\"abc123\""),
                            null, "tester", AT, AT.plusSeconds(5), null, null, 3L);

            assertThat(object.id()).isEqualTo(1234L);
            assertThat(object.status()).isEqualTo(StorageStatus.READY);
            assertThat(object.size()).isEqualTo(new ObjectSize(2048L));
            assertThat(object.etag()).isEqualTo(new ObjectEtag("\"abc123\""));
            assertThat(object.version()).isEqualTo(3L);
        }

        @Test
        @DisplayName("⚠️ restore 也校验租户前缀（形状不合说明有人绕过领域层写了库）")
        void 还原也校验租户() {
            assertThatThrownBy(
                            () ->
                                    StorageObject.restore(
                                            1L, 1L, key(), StorageStatus.PENDING, null, null, null,
                                            null, null, "tester", AT, null, null, null, 0L))
                    .isInstanceOf(NexoraException.class);
        }
    }
}
