package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.application.AuditCommandService;
import com.nexora.audit.application.AuditExportService;
import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.common.exception.NexoraException;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * 导出上限集成测试：把配置里的行数上限调小来触发，而不是真造十万条数据。
 *
 * <p>上限的作用是约束「流式直出」占用的连接时长与内存，因此它必须真的会拦下超限的请求——
 * 一个永远不触发（或触发时抛错码不对）的上限等于没有上限。
 *
 * <p>单独成类的原因：上限是<strong>配置</strong>，改它会换一个 Spring 上下文
 * （与 {@link AuditExportIntegrationTest} 的上下文不同），因此不能混在同一个类里。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@TestPropertySource(properties = "nexora.audit.export-row-limit=2")
class AuditExportRowLimitIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_600_022L;

    private static final String PREFIX = "test.exportlimit.";

    @Autowired
    private AuditCommandService commandService;

    @Autowired
    private AuditExportService exportService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void 清理审计数据() {
        jdbcTemplate.update("DELETE FROM audit.audit_log WHERE action LIKE 'test.%'");
    }

    @Test
    @DisplayName("行数超过配置上限时抛 AUDIT_EXPORT_ROW_LIMIT_EXCEEDED")
    void 行数超上限被拒绝() {
        Instant now = Instant.now();
        for (int i = 0; i < 3; i++) {
            commandService.record(
                    new AuditEvent(
                            PREFIX + "row" + i, "test", "r-" + i, String.valueOf(TENANT_ID), "u-1",
                            true, false, "第 " + i + " 条", now),
                    AuditCallContext.NON_HTTP);
        }
        AuditLogQuery.Filter filter =
                new AuditLogQuery.Filter(null, null, PREFIX, null, null, null, null, null, null);

        NexoraException ex = catchThrowableOfType(
                () -> exportService.export(
                        TENANT_ID,
                        now.minus(1, ChronoUnit.HOURS),
                        now.plus(1, ChronoUnit.HOURS),
                        filter,
                        true,
                        new ByteArrayOutputStream()),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_EXPORT_ROW_LIMIT_EXCEEDED);
    }
}
