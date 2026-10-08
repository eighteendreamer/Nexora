package com.nexora.storage.domain.port;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.storage.domain.event.StorageObjectDeletedEvent;
import com.nexora.storage.domain.event.StorageObjectFailedEvent;
import com.nexora.storage.domain.event.StorageObjectVerifiedEvent;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 端口类型与事件的单元测试（{@code 09-test-plan.md} §3）。
 *
 * <p>⚠️ 这些类型的价值**全部**在<strong>拒绝不自洽的输入</strong>上 ——
 * 只测「能构造出来」会让「校验根本没生效」的实现全绿。
 */
class StoragePortTypesTest {

    private static final Instant AT = Instant.parse("2026-10-08T03:00:00Z");

    @Nested
    @DisplayName("PresignedUpload（04-api-contract §3.1：单次与分片互斥）")
    class PresignedUploadTest {

        @Test
        @DisplayName("单次上传：有 URL，无分片信息")
        void 单次上传() {
            PresignedUpload upload =
                    new PresignedUpload(
                            "http://127.0.0.1:9000/nexora/x?sig=abc", "PUT",
                            Map.of("Content-Type", "application/pdf"),
                            false, null, null, List.of(), AT.plusSeconds(900));

            assertThat(upload.multipart()).isFalse();
            assertThat(upload.url()).isNotBlank();
            assertThat(upload.headers()).containsEntry("Content-Type", "application/pdf");
            assertThat(upload.parts()).isEmpty();
        }

        @Test
        @DisplayName("分片上传：有 uploadId / partSize / parts，**无**单次 URL")
        void 分片上传() {
            PresignedUpload upload =
                    new PresignedUpload(
                            null, "PUT", Map.of(), true, "2~abc", 8388608L,
                            List.of(
                                    new PresignedPart(1, "http://x/1", AT.plusSeconds(900)),
                                    new PresignedPart(2, "http://x/2", AT.plusSeconds(900))),
                            AT.plusSeconds(900));

            assertThat(upload.multipart()).isTrue();
            assertThat(upload.uploadId()).isEqualTo("2~abc");
            assertThat(upload.parts()).hasSize(2);
            assertThat(upload.url()).isNull();
        }

        @Test
        @DisplayName("⚠️ 分片但缺 uploadId / partSize / parts → 抛（客户端会无从下手）")
        void 分片缺信息被拒() {
            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            null, "PUT", Map.of(), true, null, 8388608L,
                                            List.of(new PresignedPart(1, "http://x/1", AT)),
                                            AT))
                    .isInstanceOf(IllegalArgumentException.class);

            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            null, "PUT", Map.of(), true, "2~a", null,
                                            List.of(new PresignedPart(1, "http://x/1", AT)), AT))
                    .isInstanceOf(IllegalArgumentException.class);

            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            null, "PUT", Map.of(), true, "2~a", 8388608L,
                                            List.of(), AT))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("⚠️ 单次上传却带了分片信息 → 抛（两种形态互斥）")
        void 单次带分片信息被拒() {
            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            "http://x/1", "PUT", Map.of(), false, "2~a", null,
                                            List.of(), AT))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("⚠️ 分片却同时给了单次 URL → 抛")
        void 分片带单次URL被拒() {
            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            "http://x/1", "PUT", Map.of(), true, "2~a", 8388608L,
                                            List.of(new PresignedPart(1, "http://x/1", AT)), AT))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("⚠️ 单次上传却没有 URL → 抛")
        void 单次缺URL被拒() {
            assertThatThrownBy(
                            () ->
                                    new PresignedUpload(
                                            null, "PUT", Map.of(), false, null, null, List.of(), AT))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("headers / parts 为 null 时归一为空集合（不是 NPE）")
        void 空集合归一() {
            PresignedUpload upload =
                    new PresignedUpload("http://x/1", "PUT", null, false, null, null, null, AT);

            assertThat(upload.headers()).isEmpty();
            assertThat(upload.parts()).isEmpty();
        }
    }

    @Nested
    @DisplayName("PresignedPart / UploadedPart（分片序号从 1 开始）")
    class PartTest {

        @Test
        @DisplayName("⚠️ 序号 0 或负数 → 抛（S3 从 1 开始；从 0 开始会在 Complete 时报 InvalidPart）")
        void 序号必须从1开始() {
            assertThatThrownBy(() -> new PresignedPart(0, "http://x/0", AT))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new PresignedPart(-1, "http://x/-1", AT))
                    .isInstanceOf(IllegalArgumentException.class);

            assertThatThrownBy(() -> new UploadedPart(0, new ObjectSize(1L), new ObjectEtag("\"a\"")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("序号 1 合法")
        void 序号1合法() {
            assertThat(new PresignedPart(1, "http://x/1", AT).partNumber()).isEqualTo(1);
            assertThat(new UploadedPart(1, new ObjectSize(1L), new ObjectEtag("\"a\"")).partNumber())
                    .isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("ObjectStat（01-module-design D4：『字节真的在』的证据）")
    class ObjectStatTest {

        @Test
        @DisplayName("size 与 etag 都必填（READY 的三个证据缺一不可）")
        void 必填字段() {
            assertThatThrownBy(() -> new ObjectStat(null, null, new ObjectEtag("\"a\"")))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new ObjectStat(new ObjectSize(1L), null, null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("contentType 可空（provider 可能不返回）")
        void contentType可空() {
            ObjectStat stat = new ObjectStat(new ObjectSize(1024L), null, new ObjectEtag("\"abc\""));

            assertThat(stat.contentType()).isNull();
            assertThat(stat.size()).isEqualTo(new ObjectSize(1024L));
        }

        @Test
        @DisplayName("带 contentType")
        void 带contentType() {
            ObjectStat stat =
                    new ObjectStat(
                            new ObjectSize(1024L), new ContentType("application/pdf"),
                            new ObjectEtag("\"abc\""));

            assertThat(stat.contentType()).isEqualTo(new ContentType("application/pdf"));
        }
    }

    @Nested
    @DisplayName("三个事件（06-event-contract §三）")
    class EventTest {

        @Test
        @DisplayName("Verified：key / etag / verifiedAt 必填")
        void verified必填字段() {
            StorageObjectVerifiedEvent event =
                    StorageObjectVerifiedEvent.of(
                            9920001L, "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                            2048L, "\"abc123\"", "application/pdf", AT);

            assertThat(event.size()).isEqualTo(2048L);
            assertThat(event.contentType()).isEqualTo("application/pdf");

            assertThatThrownBy(
                            () ->
                                    StorageObjectVerifiedEvent.of(
                                            1L, null, 1L, "\"a\"", null, AT))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(
                            () ->
                                    StorageObjectVerifiedEvent.of(
                                            1L, "t1/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A", 1L, null, null, AT))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("Failed：reason 是分类常量，不是原始报错")
        void failed的分类常量() {
            StorageObjectFailedEvent event =
                    StorageObjectFailedEvent.of(
                            9920001L, "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                            StorageObjectFailedEvent.REASON_ABSENT, AT);

            assertThat(event.reason()).isEqualTo("ABSENT");

            assertThatThrownBy(
                            () -> StorageObjectFailedEvent.of(1L, "k", null, AT))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("Deleted：expired 区分「有人删了」与「到期了」")
        void deleted的expired标志() {
            StorageObjectDeletedEvent explicit =
                    StorageObjectDeletedEvent.of(1L, "t1/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A", false, AT);
            StorageObjectDeletedEvent expired =
                    StorageObjectDeletedEvent.of(1L, "t1/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A", true, AT);

            assertThat(explicit.expired()).isFalse();
            assertThat(expired.expired()).isTrue();
        }
    }
}
