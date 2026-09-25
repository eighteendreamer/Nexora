package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.application.AuditCommandService;
import com.nexora.audit.application.AuditExportService;
import com.nexora.audit.application.AuditQueryService;
import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.tenant.TenantContext;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 审计导出集成测试（{@code 09-test-plan.md} §3.8 导出相关 + §3.9）。
 *
 * <p><strong>CSV 转义是本类最重要的用例</strong>：明细或 User-Agent 里含逗号 / 双引号 / 换行时，
 * 转义写错会让整份 CSV 的列错位——而错位的 CSV 用 Excel 打开时<strong>看起来是正常的</strong>，
 * 只是数据串列了。因此这里用一个真正的 RFC4180 解析器读回来，逐列比对。
 *
 * <p>「导出自身留痕」验证的是：导出是一份完整的内部人员行为档案，
 * 没有留痕就无从追查「谁把数据导走了」。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AuditExportIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_600_021L;

    private static final String PREFIX = "test.export.";

    /** 导出 CSV 的列数（{@code AuditExportService} 的 COLUMNS）。 */
    private static final int COLUMN_COUNT = 16;

    @Autowired
    private AuditCommandService commandService;

    @Autowired
    private AuditExportService exportService;

    @Autowired
    private AuditQueryService queryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 设置租户上下文() {
        // 生产由认证链路写入；导出自身的审计记录取自它
        TenantContext.set(String.valueOf(TENANT_ID));
    }

    @AfterEach
    void 清理审计数据() {
        TenantContext.clear();
        jdbcTemplate.update("DELETE FROM audit.audit_log"
                + " WHERE action LIKE 'test.%'"
                + " OR action LIKE 'audit.log.export'"
                + " OR action LIKE 'audit.archive.%'");
    }

    private void 写入(String action, String detail, String userAgent) {
        commandService.record(
                new AuditEvent(
                        action, "test", "r-" + action, String.valueOf(TENANT_ID), "u-1",
                        true, false, detail, Instant.now()),
                new AuditCallContext(null, false, null, userAgent, null));
    }

    private static Instant 起点() {
        return Instant.now().minus(2, ChronoUnit.HOURS);
    }

    private static Instant 终点() {
        return Instant.now().plus(2, ChronoUnit.HOURS);
    }

    private static AuditLogQuery.Filter 前缀过滤() {
        return new AuditLogQuery.Filter(null, null, PREFIX, null, null, null, null, null, null);
    }

    private static AuditLogQuery.Filter 动作过滤(String action) {
        return new AuditLogQuery.Filter(null, action, null, null, null, null, null, null, null);
    }

    private String 导出() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exportService.export(TENANT_ID, 起点(), 终点(), 前缀过滤(), true, out);
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("正常导出：含表头，行数与查询结果一致")
    void 正常导出含表头且行数一致() {
        写入(PREFIX + "one", "第一条", "JUnit");
        写入(PREFIX + "two", "第二条", "JUnit");

        long matched = queryService.list(TENANT_ID, 起点(), 终点(), 前缀过滤(), 1, 100).total();
        List<List<String>> records = parseCsv(导出());

        assertThat(records.get(0)).containsExactly(
                "id", "occurred_at", "tenant_id", "actor_type", "operator_id", "action",
                "resource_type", "resource_id", "result", "high_risk", "detail",
                "detail_truncated", "detail_redacted", "client_ip", "user_agent", "trace_id");
        assertThat(records).hasSize((int) matched + 1);
        assertThat(records.stream().skip(1).map(row -> row.get(5)))
                .containsExactlyInAnyOrder(PREFIX + "one", PREFIX + "two");
    }

    @Test
    @DisplayName("CSV 转义：明细与 UA 含逗号 / 双引号 / 换行时列不错位")
    void 明细与UA含特殊字符时列不错位() {
        String detail = "详情含,逗号\"引号\n换行";
        String userAgent = "Mozilla/5.0 (\"weird\"), test";
        写入(PREFIX + "escape", detail, userAgent);

        List<List<String>> records = parseCsv(导出());

        assertThat(records).hasSize(2);
        List<String> row = records.stream()
                .filter(r -> r.size() > 5 && (PREFIX + "escape").equals(r.get(5)))
                .findFirst()
                .orElseThrow();
        assertThat(row).hasSize(COLUMN_COUNT);
        assertThat(row.get(5)).isEqualTo(PREFIX + "escape");
        assertThat(row.get(10)).isEqualTo(detail);
        assertThat(row.get(14)).isEqualTo(userAgent);
    }

    @Test
    @DisplayName("未二次确认时拒绝导出（数据外带需显式确认）")
    void 未二次确认被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> exportService.export(
                        TENANT_ID, 起点(), 终点(), 前缀过滤(), false, new ByteArrayOutputStream()),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_EXPORT_NOT_CONFIRMED);
    }

    @Test
    @DisplayName("导出窗口超限被拒绝")
    void 导出窗口超限被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> exportService.export(
                        TENANT_ID, 起点(), 起点().plus(Duration.ofDays(91)),
                        null, true, new ByteArrayOutputStream()),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE);
    }

    @Test
    @DisplayName("导出自身留痕：产生一条高危的 audit.log.export 审计")
    void 导出自身留痕() {
        写入(PREFIX + "trail", "留痕用例", "JUnit");

        导出();

        PageSlice<AuditLog> trail = queryService.list(
                TENANT_ID, 起点(), 终点(), 动作过滤("audit.log.export"), 1, 10);
        assertThat(trail.items()).hasSize(1);
        assertThat(trail.items().get(0).highRisk()).isTrue();
        assertThat(trail.items().get(0).detail().text()).contains("行数 1");
    }

    /**
     * 极简 RFC4180 解析器：只用于测试断言，支持引号包裹、引号翻倍与字段内换行。
     *
     * @param text CSV 文本
     * @return 记录列表（每条记录是字段列表）
     */
    private static List<List<String>> parseCsv(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (inQuotes) {
                if (current == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(current);
                }
                continue;
            }
            if (current == '"') {
                inQuotes = true;
            } else if (current == ',') {
                record.add(field.toString());
                field.setLength(0);
            } else if (current == '\n') {
                record.add(field.toString());
                field.setLength(0);
                records.add(record);
                record = new ArrayList<>();
            } else if (current != '\r') {
                field.append(current);
            }
        }
        if (!record.isEmpty() || field.length() > 0) {
            record.add(field.toString());
            records.add(record);
        }
        return records;
    }
}
