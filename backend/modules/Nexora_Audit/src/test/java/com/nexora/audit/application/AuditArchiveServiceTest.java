package com.nexora.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.ArchiveBatchStatus;
import com.nexora.audit.domain.model.ArchiveChecksum;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.audit.domain.repository.AuditArchiveBatchRepository;
import com.nexora.audit.domain.repository.AuditArchiveStore;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * BUG-01 回归守卫：归档批次校验的状态机拒绝不得把批次覆盖为 {@code FAILED}。
 */
class AuditArchiveServiceTest {

    private static final ArchivePartitionName PARTITION =
            ArchivePartitionName.of("audit_log_2025_01");
    private static final ArchiveChecksum CHECKSUM =
            new ArchiveChecksum("a".repeat(64));
    private static final ArchiveChecksum OTHER_CHECKSUM =
            new ArchiveChecksum("b".repeat(64));

    private final AuditArchiveBatchRepository batchRepository =
            mock(AuditArchiveBatchRepository.class);
    private final AuditArchiveStore archiveStore = mock(AuditArchiveStore.class);
    private final AuditSettings settings = mock(AuditSettings.class);
    private final AuditEventPublisher auditPublisher = mock(AuditEventPublisher.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final AuditArchiveService service = new AuditArchiveService(
            batchRepository, archiveStore, settings, auditPublisher, eventPublisher);

    @Test
    @DisplayName("DETACHED 批次再次 verify：抛状态非法异常，不碰文件也不把状态覆写为 FAILED")
    void detached批次校验不得改写为failed() {
        AuditArchiveBatch detached = AuditArchiveBatch.pending(PARTITION, "/archive", "op")
                .exported(10L, CHECKSUM, "/archive", "op")
                .verified("op")
                .detached("op");
        when(batchRepository.findById(19L)).thenReturn(Optional.of(detached));

        NexoraException ex = catchThrowableOfType(
                () -> service.verify(19L, "op"), NexoraException.class);

        assertThat(ex).isNotNull();
        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        verify(archiveStore, never()).verifyFile(any(), any());
        verify(batchRepository, never()).save(any());
    }

    @Test
    @DisplayName("PENDING / VERIFIED 批次 verify：抛状态非法异常且保持原状态不被覆写")
    void pending与verified批次校验不改写状态() {
        AuditArchiveBatch pending = AuditArchiveBatch.pending(PARTITION, "/archive", "op");
        AuditArchiveBatch verified = pending
                .exported(5L, CHECKSUM, "/archive", "op")
                .verified("op");
        when(batchRepository.findById(1L)).thenReturn(Optional.of(pending));
        when(batchRepository.findById(2L)).thenReturn(Optional.of(verified));

        NexoraException ex1 = catchThrowableOfType(
                () -> service.verify(1L, "op"), NexoraException.class);
        NexoraException ex2 = catchThrowableOfType(
                () -> service.verify(2L, "op"), NexoraException.class);

        assertThat(ex1.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        assertThat(ex2.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        verify(archiveStore, never()).verifyFile(any(), any());
        verify(batchRepository, never()).save(any());
    }

    @Test
    @DisplayName("EXPORTED 批次真实校验失败（校验和不匹配）：正常记为 FAILED 并抛出")
    void exported批次校验和不匹配时记为failed() {
        AuditArchiveBatch exported = AuditArchiveBatch.pending(PARTITION, "/archive", "op")
                .exported(10L, CHECKSUM, "/archive", "op");
        when(batchRepository.findById(3L)).thenReturn(Optional.of(exported));
        when(archiveStore.verifyFile(PARTITION, "/archive"))
                .thenReturn(new AuditArchiveStore.ArchiveFile(
                        "/archive/audit_log_2025_01.csv", 10L, OTHER_CHECKSUM));
        when(batchRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        NexoraException ex = catchThrowableOfType(
                () -> service.verify(3L, "op"), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        ArgumentCaptor<AuditArchiveBatch> saved = ArgumentCaptor.forClass(AuditArchiveBatch.class);
        verify(batchRepository).save(saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(ArchiveBatchStatus.FAILED);
        assertThat(saved.getValue().failureReason()).contains("校验和不匹配");
    }
}
