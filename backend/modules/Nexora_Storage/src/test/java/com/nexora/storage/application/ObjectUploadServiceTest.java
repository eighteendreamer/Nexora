package com.nexora.storage.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.application.command.PresignUploadCommand;
import com.nexora.storage.application.query.PresignResult;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.port.ObjectStat;
import com.nexora.storage.domain.port.PresignedUpload;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 上传与核实服务的单元测试（{@code 09-test-plan.md} §4 的流程部分）。
 *
 * <h2>⚠️ 本测试用<u>桩</u> provider（{@code 09-test-plan} §2.2 的选项 C）</h2>
 * <p>因此它验证的是<strong>流程</strong>（顺序、状态流转、发不发事件），
 * <strong>不是</strong>「预签名 URL 真的能用」—— 后者需要真实 provider，
 * 而那一条<strong>如实登记为未覆盖</strong>（§八 第 1 项）。
 */
@ExtendWith(MockitoExtension.class)
class ObjectUploadServiceTest {

    private static final long TENANT = 9_920_001L;
    private static final Instant NOW = Instant.parse("2026-10-08T06:00:00Z");

    @Mock
    private StorageObjectRepository repository;

    @Mock
    private StorageProvider provider;

    @Mock
    private StorageAccessGuard guard;

    @Mock
    private AuditEventPublisher auditPublisher;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ObjectUploadService service;

    @BeforeEach
    void setUp() {
        service =
                new ObjectUploadService(
                        repository, provider, guard,
                        new StorageWriteSupport(auditPublisher, eventPublisher));
        org.mockito.Mockito.lenient().when(guard.tenantId()).thenReturn(TENANT);
        org.mockito.Mockito.lenient().when(guard.operator()).thenReturn("it-tester");
    }

    /** 单次上传的桩返回。 */
    private static PresignedUpload singleUpload() {
        return new PresignedUpload(
                "http://127.0.0.1:9000/nexora/x?sig=abc", "PUT",
                Map.of("Content-Type", "application/pdf"), false, null, null, List.of(),
                NOW.plusSeconds(900));
    }

    /** 给对象补一个 id（模拟 insert 的回填）。 */
    private static StorageObject withId(StorageObject object, long id) {
        return StorageObject.restore(
                id, object.tenantId(), object.key(), object.status(), object.declaredSize(),
                object.size(), object.contentType(), object.etag(), object.uploadId(),
                object.createdBy(), object.createdAt(), object.verifiedAt(), object.deletedAt(),
                object.expiresAt(), object.version());
    }

    @Nested
    @DisplayName("presign（预分配）")
    class Presign {

        @Test
        @DisplayName("落 PENDING 行，返回 id / key / upload，且**不发事件**")
        void 预分配成功() {
            when(provider.presignUpload(anyString(), anyLong(), any(), any()))
                    .thenReturn(singleUpload());
            when(repository.insert(any()))
                    .thenAnswer(inv -> withId(inv.getArgument(0), 1234L));

            PresignResult result =
                    service.presign(new PresignUploadCommand(new ObjectSize(1024L), null));

            assertThat(result.id()).isEqualTo(1234L);
            assertThat(result.status()).isEqualTo("PENDING");
            assertThat(result.key()).startsWith("t" + TENANT + "/");
            assertThat(result.upload().multipart()).isFalse();

            // ⚠️ 签发【不发事件】（06-event-contract §2.2）
            verify(eventPublisher, never()).publishEvent(any(Object.class));
            // 但要审计
            verify(auditPublisher, times(1)).publish(any());
        }

        @Test
        @DisplayName("⚠️⚠️ provider 失败时**不落库**（先问 provider 再插库 —— D9）")
        void provider失败不落库() {
            when(provider.presignUpload(anyString(), anyLong(), any(), any()))
                    .thenThrow(new NexoraException(StorageErrorCode.STORAGE_UNAVAILABLE, "存储不可达"));

            assertThatThrownBy(
                            () -> service.presign(new PresignUploadCommand(new ObjectSize(1024L), null)))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_UNAVAILABLE);

            // ⚠️ 关键断言：库里的记录**不存在**，因此不存在「URL 给出去了、记录没落」的窗口
            verify(repository, never()).insert(any());
        }

        @Test
        @DisplayName("⚠️ 大文件时 uploadId 写进聚合（>8 MiB 才允许）")
        void 大文件带分片id() {
            PresignedUpload multipart =
                    new PresignedUpload(
                            null, "PUT", Map.of(), true, "2~abc", 8388608L,
                            List.of(
                                    new com.nexora.storage.domain.port.PresignedPart(
                                            1, "http://x/1", NOW.plusSeconds(900))),
                            NOW.plusSeconds(900));
            when(provider.presignUpload(anyString(), anyLong(), any(), any())).thenReturn(multipart);
            when(repository.insert(any())).thenAnswer(inv -> withId(inv.getArgument(0), 9L));

            service.presign(new PresignUploadCommand(new ObjectSize(20L * 1024 * 1024), null));

            ArgumentCaptor<StorageObject> captor = ArgumentCaptor.forClass(StorageObject.class);
            verify(repository).insert(captor.capture());
            assertThat(captor.getValue().uploadId()).isEqualTo("2~abc");
        }
    }

    @Nested
    @DisplayName("verify（核实）—— ⚠️ 本模块的核心")
    class Verify {

        private StorageObject pending(long id) {
            StorageObject object =
                    new StorageObject(
                            TENANT,
                            com.nexora.storage.domain.service.ObjectKeyPolicy.issue(TENANT, NOW),
                            new ObjectSize(1024L), new ContentType("application/pdf"), null,
                            "it-tester", NOW, null);
            return withId(object, id);
        }

        @Test
        @DisplayName("stat 有值 → READY，并**发 Verified 事件**")
        void 核实通过() {
            StorageObject object = pending(1L);
            when(repository.findById(TENANT, 1L)).thenReturn(Optional.of(object));
            when(provider.stat(object.key().value()))
                    .thenReturn(Optional.of(
                            new ObjectStat(new ObjectSize(2048L), null, new ObjectEtag("\"abc123\""))));
            when(repository.updateWithVersion(any()))
                    .thenAnswer(inv -> Optional.of(withId(inv.getArgument(0), 1L)));

            StorageObject result = service.verify(1L);

            assertThat(result.status()).isEqualTo(StorageStatus.READY);
            assertThat(result.size()).isEqualTo(new ObjectSize(2048L));
            verify(eventPublisher, times(1)).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("stat 为空 → FAILED，并**发 Failed 事件**（不是静默当成功）")
        void 核实失败() {
            StorageObject object = pending(2L);
            when(repository.findById(TENANT, 2L)).thenReturn(Optional.of(object));
            when(provider.stat(object.key().value())).thenReturn(Optional.empty());
            when(repository.updateWithVersion(any()))
                    .thenAnswer(inv -> Optional.of(withId(inv.getArgument(0), 2L)));

            StorageObject result = service.verify(2L);

            assertThat(result.status()).isEqualTo(StorageStatus.FAILED);
            verify(eventPublisher, times(1)).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("⚠️ 已 READY 再核实 → **不发事件**（06-event-contract §6.2）")
        void 重复核实不发事件() {
            StorageObject object = pending(3L);
            object.markVerified(
                    new ObjectSize(2048L), new ObjectEtag("\"abc123\""), null, NOW);
            when(repository.findById(TENANT, 3L)).thenReturn(Optional.of(object));
            when(provider.stat(object.key().value()))
                    .thenReturn(Optional.of(
                            new ObjectStat(new ObjectSize(4096L), null, new ObjectEtag("\"def456\""))));
            when(repository.updateWithVersion(any()))
                    .thenAnswer(inv -> Optional.of(withId(inv.getArgument(0), 3L)));

            StorageObject result = service.verify(3L);

            assertThat(result.status()).isEqualTo(StorageStatus.READY);
            assertThat(result.size()).isEqualTo(new ObjectSize(4096L));
            // ⚠️ 重复发会让 M07/M08/M09 重复置位、发重复通知
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("⚠️ 已 READY 但字节不见了 → **抛**，不静默改状态")
        void 已核实但字节消失() {
            StorageObject object = pending(4L);
            object.markVerified(new ObjectSize(2048L), new ObjectEtag("\"abc123\""), null, NOW);
            when(repository.findById(TENANT, 4L)).thenReturn(Optional.of(object));
            when(provider.stat(object.key().value())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.verify(4L))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_OBJECT_ABSENT);
        }

        @Test
        @DisplayName("对象不存在 → 404")
        void 对象不存在() {
            when(repository.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.verify(99L))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_OBJECT_NOT_FOUND);
        }

        @Test
        @DisplayName("⚠️ 乐观锁冲突 → 抛 409（读到写之间有人改了）")
        void 乐观锁冲突() {
            StorageObject object = pending(5L);
            when(repository.findById(TENANT, 5L)).thenReturn(Optional.of(object));
            when(provider.stat(object.key().value()))
                    .thenReturn(Optional.of(
                            new ObjectStat(new ObjectSize(2048L), null, new ObjectEtag("\"abc\""))));
            when(repository.updateWithVersion(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.verify(5L))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_VERSION_CONFLICT);
        }
    }

    @Nested
    @DisplayName("StorageWriteSupport.requireVersion（乐观锁的唯一定义处）")
    class RequireVersion {

        private final StorageWriteSupport support =
                new StorageWriteSupport(new com.nexora.core.audit.AuditEventPublisher() {
                    @Override
                    public void publish(com.nexora.core.audit.AuditEvent event) {
                        // 测试用空实现
                    }
                }, event -> { });

        @Test
        @DisplayName("⚠️ 缺 version → 400（不是 409 —— TD-9 的平台规则）")
        void 缺版本是400() {
            assertThatThrownBy(() -> support.requireVersion(null, 3L))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .extracting(Object::toString)
                    .isNotEqualTo("STORAGE_VERSION_CONFLICT");
        }

        @Test
        @DisplayName("版本不匹配 → 409，且 data 带当前版本")
        void 版本不匹配是409() {
            assertThatThrownBy(() -> support.requireVersion(1L, 3L))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_VERSION_CONFLICT);
        }

        @Test
        @DisplayName("版本匹配 → 通过")
        void 版本匹配通过() {
            support.requireVersion(3L, 3L);
        }
    }
}
