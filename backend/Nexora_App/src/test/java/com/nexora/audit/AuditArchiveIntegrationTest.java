package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.application.AuditArchiveService;
import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.ArchiveBatchStatus;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.audit.domain.repository.AuditArchiveBatchRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 审计归档集成测试（{@code 09-test-plan.md} §3.7）。
 *
 * <p>归档是<strong>唯一会真正删除审计数据的路径</strong>，因此它的两条纪律必须被机器验证：
 * <ol>
 *   <li>「先校验再删」——状态机不允许跳步；</li>
 *   <li>不可归档的分区（未超在线保留期）必须被拒绝。</li>
 * </ol>
 * 这里用 2099 年的分区做测试数据，避免动到任何真实分区。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AuditArchiveIntegrationTest extends AbstractIntegrationTest {

    private static final String 待分离分区 = "audit_log_2099_01";

    private static final String 待清除分区 = "audit_log_2099_02";

    @Autowired
    private AuditArchiveService archiveService;

    @Autowired
    private AuditArchiveBatchRepository batchRepository;

    @Autowired
    private AuditSettings settings;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void 清理测试分区与批次() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS audit." + 待分离分区);
        jdbcTemplate.execute("DROP TABLE IF EXISTS audit." + 待清除分区);
        jdbcTemplate.update(
                "DELETE FROM audit.audit_archive_batch WHERE partition_name LIKE 'audit_log_2099_%'");
        jdbcTemplate.update("DELETE FROM audit.audit_log"
                + " WHERE action LIKE 'test.%' OR action LIKE 'audit.archive.%'");
    }

    private String 归档目标() {
        return settings.archiveRoot() + "/integration-test";
    }

    private void 建测试分区(String 分区名) {
        ArchivePartitionName name = ArchivePartitionName.of(分区名);
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS audit." + 分区名
                + " PARTITION OF audit.audit_log FOR VALUES FROM ('" + name.rangeStart()
                + "') TO ('" + name.rangeEnd() + "')");
    }

    private boolean 分区仍挂载在父表上(String 分区名) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_inherits i"
                        + " JOIN pg_class c ON c.oid = i.inhrelid"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'audit' AND c.relname = ?",
                Integer.class,
                分区名);
        return count != null && count > 0;
    }

    private boolean 表存在(String 分区名) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'audit' AND c.relname = ? AND c.relkind = 'r'",
                Integer.class,
                分区名);
        return count != null && count > 0;
    }

    @Test
    @DisplayName("分区名格式非法时拒绝建批次（动态标识符的唯一防线）")
    void 分区名格式非法被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> archiveService.create("audit_log_2026_9", 归档目标(), true, "tester"),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_PARTITION_INVALID);
    }

    @Test
    @DisplayName("未超出在线保留期的分区不可归档")
    void 未超在线保留期不可归档() {
        String 当前月分区 =
                ArchivePartitionName.of(YearMonth.now(ZoneOffset.UTC)).value();

        NexoraException ex = catchThrowableOfType(
                () -> archiveService.create(当前月分区, 归档目标(), true, "tester"),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_NOT_ELIGIBLE);
    }

    @Test
    @DisplayName("PENDING 批次直接 detach 被拒，且分区必须仍在主表上")
    void 跳步detach被拒且分区未被分离() {
        建测试分区(待分离分区);
        AuditArchiveBatch batch = batchRepository.save(AuditArchiveBatch.pending(
                ArchivePartitionName.of(待分离分区), 归档目标(), "tester"));
        assertThat(batch.status()).isEqualTo(ArchiveBatchStatus.PENDING);

        NexoraException ex = catchThrowableOfType(
                () -> archiveService.detach(batch.id(), "tester"), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        // 「先校验再删」：状态机拒绝之后，数据必须一行都没有离开在线表
        assertThat(分区仍挂载在父表上(待分离分区))
                .as("状态机拒绝后分区必须仍挂载在主表上")
                .isTrue();
    }

    @Test
    @DisplayName("PENDING 批次直接 purge 被拒，且分区表必须未被删除")
    void 跳步purge被拒且分区未被删除() {
        建测试分区(待清除分区);
        AuditArchiveBatch batch = batchRepository.save(AuditArchiveBatch.pending(
                ArchivePartitionName.of(待清除分区), 归档目标(), "tester"));

        NexoraException ex = catchThrowableOfType(
                () -> archiveService.purge(batch.id(), true, "tester"), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID);
        // purge 是本模块唯一会真正删除审计数据的操作，跳步时必须什么都没删
        assertThat(表存在(待清除分区)).as("状态机拒绝后分区表必须仍然存在").isTrue();
    }

    @Test
    @DisplayName("批次不存在时拒绝推进")
    void 批次不存在被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> archiveService.detail(999_999_999L), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_ARCHIVE_NOT_FOUND);
    }
}
