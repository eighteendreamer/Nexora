package com.nexora.storage.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 「对象存储未配置」时的降级行为（{@code 01-module-design} D9）。
 *
 * <h2>⚠️ 为什么需要这个实现，而不是「没有 bean」</h2>
 * <p>应用服务**构造注入** {@code StorageProvider} —— 没有 bean 会让
 * <strong>整个应用启动失败</strong>，而 M19 只是 24 个模块之一。
 * 而「对象存储还没配」是一个**正常的部署状态**（本机开发、CI、演示环境）。
 */
class UnconfiguredStorageProviderTest {

    private final UnconfiguredStorageProvider provider = new UnconfiguredStorageProvider();

    @Test
    @DisplayName("⚠️ 八个方法**全部**抛 503（写必须失败，不能假装成功）")
    void 全部抛503() {
        assertUnavailable(() -> provider.presignUpload("k", 1L, null, Duration.ofMinutes(1)));
        assertUnavailable(() -> provider.presignParts("k", "u", List.of(1), Duration.ofMinutes(1)));
        assertUnavailable(() -> provider.listParts("k", "u"));
        assertUnavailable(() -> provider.completeMultipart("k", "u", List.of()));
        assertUnavailable(() -> provider.abortMultipart("k", "u"));
        assertUnavailable(() -> provider.presignDownload("k", null, Duration.ofMinutes(1)));
        assertUnavailable(() -> provider.delete("k"));
        // ⚠️ stat 也必须抛 —— **不能返回 empty**（那会被当成「字节不存在」，
        //    于是对象被标记 FAILED —— 一个**错误的结论**）
        assertUnavailable(() -> provider.stat("k"));
    }

    @Test
    @DisplayName("⚠️ 错误信息要**指向该去配什么**（否则会被误判成「对象存储挂了」）")
    void 错误信息指向配置() {
        assertThatThrownBy(() -> provider.delete("k"))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("nexora.storage.enabled")
                .hasMessageContaining("NEXORA_STORAGE_ENDPOINT");
    }

    @Test
    @DisplayName("错误码是 STORAGE_UNAVAILABLE（503，**可重试**）")
    void 错误码是503() {
        assertThatThrownBy(() -> provider.delete("k"))
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(StorageErrorCode.STORAGE_UNAVAILABLE);
        assertThat(StorageErrorCode.STORAGE_UNAVAILABLE.httpStatus().value()).isEqualTo(503);
    }

    @Test
    @DisplayName("⚠️ 默认配置就是「未启用」（不配也能启动）")
    void 默认未启用() {
        assertThat(new StorageProperties().isEnabled()).isFalse();
        assertThat(new StorageProperties().isPathStyle())
                .as("⚠️ 默认 path-style —— MinIO/Ceph 必须用它，而 AWS SDK v2 默认是 virtual-hosted")
                .isTrue();
        assertThat(new StorageProperties().getAccessKey()).isEmpty();
        assertThat(new StorageProperties().getSecretKey()).isEmpty();
    }

    private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(StorageErrorCode.STORAGE_UNAVAILABLE);
    }
}
