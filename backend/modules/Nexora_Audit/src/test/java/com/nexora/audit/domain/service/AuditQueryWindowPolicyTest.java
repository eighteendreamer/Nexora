package com.nexora.audit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 查询窗口校验单元测试（{@code 09-test-plan.md} §2.3）。
 *
 * <p>窗口校验把「分区表必须带分区键查询」这条性能纪律变成了契约。
 * 其中「恰好等于上限应通过」是边界用例：区间判断最容易写成 {@code <} 而不是 {@code <=}，
 * 而这类错误只会让「刚好选满上限」的用户收到莫名其妙的错误。
 */
class AuditQueryWindowPolicyTest {

    private static final int MAX_DAYS = 90;

    private static final Instant FROM = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void 窗口_from缺失应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(1L, null, FROM, MAX_DAYS),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED);
    }

    @Test
    void 窗口_to缺失应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(1L, FROM, null, MAX_DAYS),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED);
    }

    @Test
    void 窗口_from晚于to应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(
                        1L, FROM.plusSeconds(1), FROM, MAX_DAYS),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_INVALID);
    }

    @Test
    void 窗口_超过上限应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(
                        1L, FROM, FROM.plus(Duration.ofDays(MAX_DAYS)).plusMillis(1), MAX_DAYS),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE);
    }

    @Test
    void 窗口_恰好等于上限应通过() {
        assertThatCode(() -> AuditQueryWindowPolicy.validateWindow(
                1L, FROM, FROM.plus(Duration.ofDays(MAX_DAYS)), MAX_DAYS))
                .doesNotThrowAnyException();
    }

    @Test
    void 窗口_统计接口上限更严() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(
                        1L, FROM, FROM.plus(Duration.ofDays(32)), 31),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE);
    }

    @Test
    void 窗口_租户为负应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validateWindow(-1L, FROM, FROM.plusSeconds(60), MAX_DAYS),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_TENANT_INVALID);
    }

    @Test
    void 窗口_租户为null表示跨租户平台查询应通过() {
        assertThatCode(() -> AuditQueryWindowPolicy.validateWindow(
                null, FROM, FROM.plus(Duration.ofDays(MAX_DAYS)), MAX_DAYS))
                .doesNotThrowAnyException();
    }

    @Test
    void 分页_每页条数超上限应拒绝() {
        NexoraException ex = catchThrowableOfType(
                () -> AuditQueryWindowPolicy.validatePage(1, 101, 100), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(AuditErrorCode.AUDIT_QUERY_PAGE_INVALID);
    }
}
