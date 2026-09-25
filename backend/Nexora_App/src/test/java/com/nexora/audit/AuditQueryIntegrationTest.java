package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.application.AuditCommandService;
import com.nexora.audit.application.AuditQueryService;
import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditGroupCount;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 审计查询集成测试（{@code 09-test-plan.md} §3.3 跨租户隔离 + §3.2 分区纪律）。
 *
 * <p>「不串」是本模块三条标准之一，而跨租户越权<strong>不会报错</strong>，
 * 只会静默串数据——因此必须有专门的断言，且必须在真实数据库上验证
 * （SQL 里少一个 {@code tenant_id} 条件在桩测试里看不出来）。
 *
 * <p>本类不加 {@code @Transactional}：写入用独立事务，测试事务回滚不掉它。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AuditQueryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_A = 9_600_011L;

    private static final long TENANT_B = 9_600_012L;

    private static final String PREFIX = "test.query.";

    @Autowired
    private AuditCommandService commandService;

    @Autowired
    private AuditQueryService queryService;

    @Autowired
    private AuditSettings settings;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void 清理审计数据() {
        jdbcTemplate.update("DELETE FROM audit.audit_log WHERE action LIKE 'test.%'");
        jdbcTemplate.update("DELETE FROM audit.audit_log WHERE action LIKE 'iam.auth.%'");
    }

    private void 写入(long tenantId, String action) {
        写入(tenantId, action, true, false, "u-1");
    }

    private void 写入(
            long tenantId, String action, boolean success, boolean highRisk, String operatorId) {
        commandService.record(
                new AuditEvent(
                        action, "test", "r-" + action, String.valueOf(tenantId), operatorId,
                        success, highRisk, "查询集成测试", Instant.now()),
                AuditCallContext.NON_HTTP);
    }

    private static Instant 起点() {
        return Instant.now().minus(2, ChronoUnit.HOURS);
    }

    private static Instant 终点() {
        return Instant.now().plus(2, ChronoUnit.HOURS);
    }

    /**
     * 统计的起始时间：**跨 7 天**，与前端「登录日志」页真实调用一致（页面默认拉最近 7 天）。
     *
     * <p>O-26 的根因是统计 SQL 本身非法（计数查询带了 ORDER BY），与窗口宽度无关；
     * 旧测试没抓到是因为它只跑了「40 天超限被拒」这条分支，**从未走到仓储层**。
     * 这里用合法的 7 天窗口，才能真正把统计的每一条 SQL 执行一遍。
     */
    private static Instant 统计起点() {
        return Instant.now().minus(7, ChronoUnit.DAYS);
    }

    private static Instant 统计终点() {
        return Instant.now().plus(1, ChronoUnit.HOURS);
    }

    private static AuditLogQuery.Filter 前缀过滤() {
        return new AuditLogQuery.Filter(null, null, PREFIX, null, null, null, null, null, null);
    }

    private static AuditLogQuery.Filter 动作过滤(String action) {
        return new AuditLogQuery.Filter(null, action, null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("租户 A 写的审计，租户 B 查不到")
    void 跨租户隔离() {
        写入(TENANT_A, PREFIX + "a");

        PageSlice<AuditLog> asB = queryService.list(
                TENANT_B, 起点(), 终点(), 动作过滤(PREFIX + "a"), 1, 10);

        assertThat(asB.items()).isEmpty();
    }

    @Test
    @DisplayName("按 id 跨租户查详情返回「不存在」而不是「无权限」")
    void 跨租户查详情不可见() {
        写入(TENANT_A, PREFIX + "detail");
        AuditLog log = queryService.list(
                        TENANT_A, 起点(), 终点(), 动作过滤(PREFIX + "detail"), 1, 10)
                .items().get(0);

        NexoraException ex = catchThrowableOfType(
                () -> queryService.detail(TENANT_B, log.id(), log.occurredAt()),
                NexoraException.class);

        // 返回 403 等于确认「这个 id 存在」，可被用来枚举记录数量
        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_RECORD_NOT_FOUND);
    }

    @Test
    @DisplayName("平台级记录租户管理员不可见，平台级接口可见")
    void 平台级记录租户不可见() {
        写入(0L, PREFIX + "platform");

        assertThat(queryService.list(TENANT_A, 起点(), 终点(),
                动作过滤(PREFIX + "platform"), 1, 10).items())
                .isEmpty();
        assertThat(queryService.platformList(null, 起点(), 终点(),
                动作过滤(PREFIX + "platform"), 1, 10).items())
                .hasSize(1);
    }

    @Test
    @DisplayName("平台级查询能看到多租户，租户级查询只看到自己")
    void 平台级查询跨租户() {
        写入(TENANT_A, PREFIX + "a");
        写入(TENANT_B, PREFIX + "b");

        assertThat(queryService.list(TENANT_A, 起点(), 终点(), 前缀过滤(), 1, 50).items())
                .extracting(log -> log.action().value())
                .containsExactly(PREFIX + "a");

        assertThat(queryService.platformList(null, 起点(), 终点(), 前缀过滤(), 1, 50).items())
                .extracting(log -> log.action().value())
                .containsExactlyInAnyOrder(PREFIX + "a", PREFIX + "b");
    }

    @Test
    @DisplayName("查询不带时间范围被拒绝（分区纪律）")
    void 缺少时间范围被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> queryService.list(TENANT_A, null, 终点(), null, 1, 20), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED);
    }

    @Test
    @DisplayName("平台级查询不带时间范围同样被拒绝")
    void 平台级查询缺少时间范围被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> queryService.platformList(null, 起点(), null, null, 1, 20), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED);
    }

    @Test
    @DisplayName("查询窗口超过上限被拒绝")
    void 窗口超限被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> queryService.list(
                        TENANT_A, 起点(), 起点().plus(Duration.ofDays(91)), null, 1, 20),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE);
    }

    @Test
    @DisplayName("统计接口的窗口上限比列表更严")
    void 统计窗口更严() {
        NexoraException ex = catchThrowableOfType(
                () -> queryService.statistics(
                        TENANT_A, 起点(), 起点().plus(Duration.ofDays(40)), 10),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE);
        assertThat(settings.statisticsMaxDays()).isLessThan(settings.queryMaxDays());
    }

    @Test
    @DisplayName("统计跨 7 天窗口（与前端一致）不报错，且三类分组内容正确")
    void 统计跨多天窗口() {
        // 用**跨 7 天**的窗口而不是 2 小时：前端「登录日志」页默认就是最近 7 天，
        // 旧测试只用「超限被拒绝」的路径，永远走不到真正的统计 SQL（O-26）。
        写入(TENANT_A, "iam.auth.login", true, false, "u-1");
        写入(TENANT_A, "iam.auth.login.failed", false, false, "u-1");
        写入(TENANT_A, "test.query.high", true, true, "u-2");
        // 另一个租户的记录不得进入统计（跨租户隔离）
        写入(TENANT_B, "test.query.other", true, false, "u-9");

        AuditQueryService.AuditStatistics stats =
                queryService.statistics(TENANT_A, 统计起点(), 统计终点(), 10);

        assertThat(stats.total()).isEqualTo(3);
        assertThat(stats.highRisk()).isEqualTo(1);

        // countByResult：GROUP BY result
        assertThat(stats.byResult())
                .extracting(AuditGroupCount::key, AuditGroupCount::count)
                .containsExactlyInAnyOrder(
                        tuple(AuditResult.SUCCEEDED.name(), 2L),
                        tuple(AuditResult.FAILED.name(), 1L));

        // topActions：GROUP BY action
        assertThat(stats.topActions())
                .extracting(AuditGroupCount::key, AuditGroupCount::count)
                .containsExactlyInAnyOrder(
                        tuple("iam.auth.login", 1L),
                        tuple("iam.auth.login.failed", 1L),
                        tuple("test.query.high", 1L));

        // topOperators：GROUP BY operator_id（只统计 USER / AGENT）
        assertThat(stats.topOperators())
                .extracting(AuditGroupCount::key, AuditGroupCount::count)
                .containsExactlyInAnyOrder(tuple("u-1", 2L), tuple("u-2", 1L));
    }

    @Test
    @DisplayName("每页条数越界被夹取到上限而不是报错")
    void 每页条数越界被夹取() {
        写入(TENANT_A, PREFIX + "pagesize");

        assertThatCode(() -> {
            PageSlice<AuditLog> slice = queryService.list(
                    TENANT_A, 起点(), 终点(), 前缀过滤(), 1, Integer.MAX_VALUE);
            assertThat(slice.pageSize()).isEqualTo(settings.maxPageSize());
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("每页条数为 0 时回退到默认值")
    void 每页条数为零回退默认() {
        PageSlice<AuditLog> slice = queryService.list(TENANT_A, 起点(), 终点(), 前缀过滤(), 1, 0);

        assertThat(slice.pageSize()).isEqualTo(settings.defaultPageSize());
    }

    @Test
    @DisplayName("查详情必须带 occurredAt（分区表主键是复合的）")
    void 详情缺少occurredAt被拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> queryService.detail(TENANT_A, 1L, null), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED);
    }

    @Test
    @DisplayName("登录日志视角按 iam.auth. 前缀过滤，能查到 M03 实际发出的动作名")
    void 登录日志视角匹配真实动作名() {
        // 这条测试防的是「前缀写错 → 恒为空」：
        // 曾经实现里写的是 "auth."，生成 LIKE 'auth.%'，
        // 而 M03 实际发出的是 iam.auth.login / iam.auth.login.failed / iam.auth.logout，
        // 一个都匹配不上——页面永远空白且不报任何错。
        写入(TENANT_A, "iam.auth.login");
        写入(TENANT_A, "iam.auth.login.failed");
        写入(TENANT_A, "test.query.unrelated");

        PageSlice<AuditLog> logs = queryService.loginLogs(TENANT_A, 起点(), 终点(), 1, 20);

        assertThat(logs.items())
                .as("登录日志必须能查到 iam.auth.* 的动作；查不到说明前缀写错了")
                .extracting(item -> item.action().value())
                .contains("iam.auth.login", "iam.auth.login.failed")
                .doesNotContain("test.query.unrelated");
    }
}
