package com.nexora.storage.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.application.query.DownloadUrl;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 按对象键签发下载地址（{@code 04-api-contract} §3.5，端点 10；{@code OPEN-DECISIONS} O-46）。
 *
 * <h2>⚠️ 为什么这条路径值得单独测</h2>
 * <p>消费方（M07/M08/M09）只存了 {@code storageKey}，因此这是它们**唯一**能拿到
 * 下载地址的入口。它比按 id 的入口多两个风险点：
 * <ul>
 *   <li><strong>key → 对象</strong>的查找<strong>必须带租户条件</strong> ——
 *       否则「拿别人的 key 换下载地址」是一条<strong>不报错</strong>的越权；</li>
 *   <li>未核实的对象<strong>必须 409 而不是签出一个必然 404 的 URL</strong> ——
 *       那个 404 来自对象存储，<strong>看起来像平台故障</strong>。</li>
 * </ul>
 */
@DisplayName("按 key 签发下载地址")
class ObjectQueryServiceDownloadByKeyTest {

    private static final long TENANT = 1L;
    private static final String KEY = "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0";

    private StorageObjectRepository repository;
    private StorageProvider provider;
    private ObjectQueryService service;

    @BeforeEach
    void 构造服务() {
        repository = mock(StorageObjectRepository.class);
        provider = mock(StorageProvider.class);
        StorageAccessGuard guard = mock(StorageAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);

        service =
                new ObjectQueryService(
                        repository, provider, guard, mock(StorageWriteSupport.class));
    }

    private static StorageObject 对象(StorageStatus status) {
        boolean ready = status == StorageStatus.READY;
        return StorageObject.restore(
                7L,
                TENANT,
                new ObjectKey(KEY),
                status,
                new ObjectSize(1024L),
                ready ? new ObjectSize(1024L) : null,
                null,
                ready ? new com.nexora.storage.domain.model.ObjectEtag("\"etag\"") : null,
                null,
                "tester",
                Instant.now(),
                ready ? Instant.now() : null,
                null,
                null,
                0L);
    }

    @Test
    @DisplayName("✅ 已核实 → 签发地址，且**按租户**查（key 不是全局唯一）")
    void 已核实时签发地址() {
        when(repository.findByKey(TENANT, new ObjectKey(KEY)))
                .thenReturn(Optional.of(对象(StorageStatus.READY)));
        when(provider.presignDownload(anyString(), any(), any(Duration.class)))
                .thenReturn("http://127.0.0.1:9000/nexora/x?sig=abc");

        DownloadUrl url = service.downloadUrlByKey(KEY, "a.pdf");

        assertThat(url.url()).contains("sig=abc");
        // ⚠️ 必须**带租户**查 —— 不带的话，拿别人的 key 就能换到下载地址
        verify(repository).findByKey(TENANT, new ObjectKey(KEY));
    }

    @Test
    @DisplayName("⚠️ 未核实（PENDING）→ 409，且**不去签 URL**（否则用户拿到一个必然 404 的地址）")
    void 未核实时拒绝() {
        when(repository.findByKey(TENANT, new ObjectKey(KEY)))
                .thenReturn(Optional.of(对象(StorageStatus.PENDING)));

        assertThatThrownBy(() -> service.downloadUrlByKey(KEY, null))
                .isInstanceOf(NexoraException.class);

        verify(provider, never()).presignDownload(anyString(), any(), any(Duration.class));
    }

    @Test
    @DisplayName("⚠️ key 不存在或属于别的租户 → 404（**刻意不区分**，区分会外泄「这个 key 存在」）")
    void 不存在时拒绝() {
        when(repository.findByKey(TENANT, new ObjectKey(KEY))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.downloadUrlByKey(KEY, null))
                .isInstanceOf(NexoraException.class);

        verify(provider, never()).presignDownload(anyString(), any(), any(Duration.class));
    }
}
