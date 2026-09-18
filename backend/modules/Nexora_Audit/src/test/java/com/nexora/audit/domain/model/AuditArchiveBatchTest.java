package com.nexora.audit.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.service.AuditRetentionPolicy;
import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 归档状态机与保留期单元测试（{@code 09-test-plan.md} §2.6）。
 *
 * <p>状态机的存在理由是<strong>「先校验再删」</strong>：校验和比对是发现
 * 「导出文件损坏」的唯一手段，跳过它等于把数据删了却不知道备份能不能用。
 * 库层约束只能表达「某个状态必须有什么字段」，表达不了「状态只能一步步推进」，
 * 因此这里的断言是这条防线的唯一机器验证。
 */
class AuditArchiveBatchTest {

    private static final String OPERATOR = "tester";

    private static final String TARGET_URI = "file:///tmp/audit-archive";

    private static AuditArchiveBatch pending() {
        return AuditArchiveBatch.pending(
                ArchivePartitionName.of(YearMonth.of(2026, 1)), TARGET_URI, OPERATOR);
    }

    private static AuditArchiveBatch exported() {
        return pending().exported(
                10L, new ArchiveChecksum("a".repeat(64)), TARGET_URI, OPERATOR);
    }

    @Nested
    @DisplayName("状态机")
    class 状态机 {

        @Test
        void 状态机_正常推进() {
            AuditArchiveBatch batch = exported().verified(OPERATOR).detached(OPERATOR).purged(OPERATOR);

            assertThat(batch.status()).isEqualTo(ArchiveBatchStatus.PURGED);
            assertThat(batch.checksum()).isNotNull();
            assertThat(batch.rowCount()).isEqualTo(10L);
        }

        @Test
        void 状态机_不允许跳步() {
            NexoraException ex = catchThrowableOfType(
                    () -> pending().detached(OPERATOR), NexoraException.class);

            assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_未校验不允许detach() {
            NexoraException ex = catchThrowableOfType(
                    () -> exported().detached(OPERATOR), NexoraException.class);

            assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_PURGED是终态() {
            AuditArchiveBatch purged = exported().verified(OPERATOR).detached(OPERATOR).purged(OPERATOR);

            assertThat(catchThrowableOfType(() -> purged.purged(OPERATOR), NexoraException.class)
                    .getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
            assertThat(catchThrowableOfType(() -> purged.failed("boom", OPERATOR), NexoraException.class)
                    .getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_FAILED是终态() {
            AuditArchiveBatch failed = exported().failed("导出中断", OPERATOR);

            assertThat(failed.status()).isEqualTo(ArchiveBatchStatus.FAILED);
            assertThat(failed.failureReason()).isEqualTo("导出中断");
            assertThat(catchThrowableOfType(() -> failed.verified(OPERATOR), NexoraException.class)
                    .getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_FAILED必须有失败原因() {
            NexoraException ex = catchThrowableOfType(
                    () -> exported().failed("  ", OPERATOR), NexoraException.class);

            assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_未导出时不允许校验() {
            assertThat(catchThrowableOfType(() -> pending().verified(OPERATOR), NexoraException.class)
                    .getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        }

        @Test
        void 状态机_进行中判定与终态互斥() {
            assertThat(pending().active()).isTrue();
            assertThat(exported().failed("x", OPERATOR).active()).isFalse();
        }
    }

    @Nested
    @DisplayName("保留期")
    class 保留期 {

        private static final Instant NOW = Instant.parse("2026-09-18T00:00:00Z");

        @Test
        void 保留期_未超出在线窗口不可归档() {
            // 2026-09 分区覆盖到 2026-10-01，当前 2026-09-18，在线保留期 180 天
            Instant rangeEnd = ArchivePartitionName.of(YearMonth.of(2026, 9)).rangeEnd();

            assertThat(AuditRetentionPolicy.isArchivable(rangeEnd, NOW, 180)).isFalse();
        }

        @Test
        void 保留期_判定按分区整体而非部分() {
            // 同一分区的起点已超出在线窗口、终点未超出时，仍必须整块判定为不可归档
            ArchivePartitionName partition = ArchivePartitionName.of(YearMonth.of(2026, 9));
            Instant boundary = partition.rangeStart().plus(Duration.ofDays(1));

            assertThat(AuditRetentionPolicy.isArchivable(partition.rangeEnd(), boundary, 180)).isFalse();
        }

        @Test
        void 保留期_超出在线窗口可归档() {
            Instant rangeEnd = ArchivePartitionName.of(YearMonth.of(2025, 1)).rangeEnd();

            assertThat(AuditRetentionPolicy.isArchivable(rangeEnd, NOW, 180)).isTrue();
        }

        @Test
        void 保留期_可见窗口起点按在线天数回推() {
            assertThat(AuditRetentionPolicy.visibleFrom(NOW, 30))
                    .isEqualTo(NOW.minus(Duration.ofDays(30)));
        }
    }
}
