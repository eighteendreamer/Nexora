package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.application.AuditCommandService;
import com.nexora.audit.application.AuditQueryService;
import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.model.ClientIp;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.common.pagination.PageSlice;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 审计写入集成测试（{@code 09-test-plan.md} §3.4「不丢」的两条对立用例）。
 *
 * <p>本类<strong>刻意不加 {@code @Transactional}</strong>：审计写入用的是
 * {@code REQUIRES_NEW} 独立事务，它<strong>不受测试事务回滚影响</strong>
 * （这正是 D1 的验证）。因此数据清理必须显式做，测试数据用 {@code test.} 前缀标记。
 *
 * <p>「业务事务回滚后审计仍在」与「审计写入失败不阻断业务」是<strong>互相对立</strong>的两条：
 * 只测前者会写出「审计失败就抛异常」，只测后者会写出「审计失败就静默丢弃」。
 * 后者的降级分支在 {@code AuditCommandServiceTest}（单元）覆盖，前者只能在这里验证——
 * 因为它验证的是<strong>事务传播语义</strong>，桩测试永远看不见。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AuditWriteIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_600_001L;

    @Autowired
    private AuditCommandService commandService;

    @Autowired
    private AuditQueryService queryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void 清理审计数据() {
        jdbcTemplate.update("DELETE FROM audit.audit_log WHERE action LIKE 'test.%'");
    }

    private static AuditEvent event(String action, String detail, Instant occurredAt) {
        return new AuditEvent(
                action, "test", "r-" + action, String.valueOf(TENANT_ID), "u-1",
                true, false, detail, occurredAt);
    }

    private static Instant 起点() {
        return Instant.now().minus(2, ChronoUnit.HOURS);
    }

    private static Instant 终点() {
        return Instant.now().plus(2, ChronoUnit.HOURS);
    }

    private AuditLog 唯一记录(String action) {
        PageSlice<AuditLog> slice = queryService.list(
                TENANT_ID, 起点(), 终点(), byAction(action), 1, 10);
        assertThat(slice.items()).as("按动作 %s 应恰好查到一条", action).hasSize(1);
        return slice.items().get(0);
    }

    private static AuditLogQuery.Filter byAction(String action) {
        return new AuditLogQuery.Filter(null, action, null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("写入成功后能查到，occurredAt 是事件时间、createdAt 是落库时间")
    void 写入后可查且时间字段合理() {
        Instant occurredAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Timestamp dbBefore = jdbcTemplate.queryForObject("SELECT clock_timestamp()", Timestamp.class);

        commandService.record(
                event("test.write.basic", "普通操作", occurredAt), AuditCallContext.NON_HTTP);

        Timestamp dbAfter = jdbcTemplate.queryForObject("SELECT clock_timestamp()", Timestamp.class);
        AuditLog log = 唯一记录("test.write.basic");
        assertThat(log.id()).isNotNull().isPositive();
        assertThat(log.occurredAt()).isEqualTo(occurredAt);
        assertThat(log.createdAt()).isNotNull();
        // occurred_at 来自应用节点时钟、created_at 来自数据库时钟（设计上刻意分开，
        // 用于识别写入延迟），两者是不同机器的时钟，因此不能用「createdAt >= occurredAt」
        // 表达；这里用数据库时钟界定 created_at 的取值区间
        assertThat(log.createdAt()).isBetween(dbBefore.toInstant(), dbAfter.toInstant());
        assertThat(log.tenantId()).isEqualTo(TENANT_ID);
        assertThat(log.actorType()).isEqualTo(ActorType.USER);
        assertThat(log.operatorId()).isEqualTo("u-1");
        assertThat(log.result()).isEqualTo(AuditResult.SUCCEEDED);
    }

    @Test
    @DisplayName("业务事务回滚后审计仍在（REQUIRES_NEW 的存在理由）")
    void 业务事务回滚后审计仍在() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        template.execute(status -> {
            commandService.record(
                    event("test.write.rollback", "模拟登录失败", Instant.now()),
                    AuditCallContext.NON_HTTP);
            // 模拟 AuthCommandService.login() 失败路径：记完审计就回滚
            status.setRollbackOnly();
            return null;
        });

        // 若审计与业务共事务，这条断言会失败——而它恰恰是审计最需要留下的记录之一
        assertThat(唯一记录("test.write.rollback").action().value())
                .isEqualTo("test.write.rollback");
    }

    @Test
    @DisplayName("敏感值在落库前被脱敏：库中无明文且 redacted 为真")
    void 敏感值落库前被脱敏() {
        commandService.record(
                event("test.write.redact", "password=Abc123! 重置了用户密码", Instant.now()),
                AuditCallContext.NON_HTTP);

        AuditLog log = 唯一记录("test.write.redact");
        assertThat(log.detail().text()).isEqualTo("password=***REDACTED*** 重置了用户密码");
        assertThat(log.detail().redacted()).isTrue();

        Integer plaintext = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit.audit_log WHERE action = ? AND detail LIKE '%Abc123!%'",
                Integer.class,
                "test.write.redact");
        assertThat(plaintext).isZero();
    }

    @Test
    @DisplayName("客户端信息与链路标识按调用上下文补全")
    void 客户端信息与链路标识被补全() {
        AuditCallContext context = new AuditCallContext(
                "u-9", true, ClientIp.parse("203.0.113.7").orElseThrow(), "JUnit/1.0", "trace-write-1");

        commandService.record(event("test.write.context", null, Instant.now()), context);

        AuditLog log = 唯一记录("test.write.context");
        assertThat(log.clientIp().value()).isEqualTo("203.0.113.7");
        assertThat(log.userAgent()).isEqualTo("JUnit/1.0");
        assertThat(log.traceId()).isEqualTo("trace-write-1");
    }

    @Test
    @DisplayName("明细缺失时仍能落库并查回（明细为空而不是拒绝写入）")
    void 明细缺失仍能落库() {
        commandService.record(event("test.write.nodetail", null, Instant.now()),
                AuditCallContext.NON_HTTP);

        AuditLog log = 唯一记录("test.write.nodetail");
        assertThat(log.detail().text()).isEmpty();
        assertThat(log.detail().truncated()).isFalse();
    }

    @Test
    @DisplayName("超长明细被截断而不是丢弃记录")
    void 超长明细被截断() {
        commandService.record(
                event("test.write.longdetail", "x".repeat(2500), Instant.now()),
                AuditCallContext.NON_HTTP);

        AuditLog log = 唯一记录("test.write.longdetail");
        assertThat(log.detail().text()).hasSize(2000);
        assertThat(log.detail().truncated()).isTrue();
    }
}
