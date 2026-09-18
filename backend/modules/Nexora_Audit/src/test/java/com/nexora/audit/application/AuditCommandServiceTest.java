package com.nexora.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.nexora.audit.domain.event.AuditWriteFailedEvent;
import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.repository.AuditLogRepository;
import com.nexora.audit.domain.service.SensitiveValueRedactor;
import com.nexora.core.audit.AuditEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * 审计写入单元测试（{@code 09-test-plan.md} §3.4 的降级分支）。
 *
 * <p>「审计写入失败不阻断业务」这条路径<strong>只在异常时走到</strong>，
 * 平时不会被覆盖——必须有专门用例。这里用桩仓储直接抛出 {@code DataAccessException}，
 * 验证两件事同时成立：{@code record} 不向外抛异常，且发出了
 * {@code AuditWriteFailedEvent}（供告警，且该事件不依赖数据库）。
 *
 * <p>真正的「业务事务回滚后审计仍在」是事务语义问题，由
 * {@code Nexora_App} 的集成测试用 {@code TransactionTemplate} 验证。
 */
class AuditCommandServiceTest {

    private static AuditEvent event(String action, String tenantId, String detail) {
        return new AuditEvent(
                action, "test", "r-1", tenantId, "u-1", true, false, detail, Instant.now());
    }

    @Test
    @DisplayName("落库失败时不抛异常，并发出 AuditWriteFailedEvent")
    void 落库失败时降级并发出失败事件() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(repository).append(any());
        List<Object> published = new ArrayList<>();
        ApplicationEventPublisher publisher = published::add;
        AuditCommandService service = new AuditCommandService(repository, publisher);

        assertThatCode(() -> service.record(event("test.audit.degrade", "7", "普通操作"),
                AuditCallContext.NON_HTTP)).doesNotThrowAnyException();

        assertThat(published).hasSize(1);
        AuditWriteFailedEvent failed = (AuditWriteFailedEvent) published.get(0);
        assertThat(failed.action()).isEqualTo("test.audit.degrade");
        assertThat(failed.resourceType()).isEqualTo("test");
        assertThat(failed.tenantId()).isEqualTo(7L);
        assertThat(failed.failureReason()).contains("落库失败");
    }

    @Test
    @DisplayName("租户标识无法解析时失败事件归并为平台级")
    void 失败事件的租户归并() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(repository).append(any());
        List<Object> published = new ArrayList<>();
        AuditCommandService service = new AuditCommandService(repository, published::add);

        service.record(event("test.audit.degrade", "not-a-number", null), AuditCallContext.NON_HTTP);

        assertThat(((AuditWriteFailedEvent) published.get(0)).tenantId()).isZero();
    }

    @Test
    @DisplayName("落库前已完成脱敏与归一")
    void 落库前完成脱敏与归一() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        AuditCommandService service =
                new AuditCommandService(repository, event -> { });
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(
                event("test.audit.redact", "7", "password=Abc123! 重置了用户密码"),
                AuditCallContext.NON_HTTP);

        verify(repository).append(captor.capture());
        AuditLog log = captor.getValue();
        assertThat(log.detail().text())
                .isEqualTo("password=" + SensitiveValueRedactor.MASK + " 重置了用户密码");
        assertThat(log.detail().redacted()).isTrue();
        assertThat(log.tenantId()).isEqualTo(7L);
        assertThat(log.actorType()).isEqualTo(ActorType.USER);
        assertThat(log.operatorId()).isEqualTo("u-1");
        assertThat(log.result()).isEqualTo(AuditResult.SUCCEEDED);
    }

    @Test
    @DisplayName("非法动作被归一为 unknown.invalid 而不是抛异常")
    void 非法动作被归一() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        AuditCommandService service = new AuditCommandService(repository, event -> { });
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);

        assertThatCode(() -> service.record(
                event("login", "7", null), AuditCallContext.NON_HTTP)).doesNotThrowAnyException();

        verify(repository).append(captor.capture());
        assertThat(captor.getValue().action().value()).isEqualTo("unknown.invalid");
    }

    @Test
    @DisplayName("非法动作与超长明细被归一后仍落库，不抛异常")
    void 非法输入被归一后仍落库() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        List<Object> published = new ArrayList<>();
        AuditCommandService service = new AuditCommandService(repository, published::add);
        // 发生时间极远未来 + 非法动作，仍应被归一后落库，而不是抛异常
        AuditEvent weird = new AuditEvent(
                "IAM.Bad.Action", "test", null, "7", "u-1", false, false,
                "x".repeat(3000), Instant.now().plusSeconds(86400));

        service.record(weird, AuditCallContext.NON_HTTP);

        verify(repository).append(any());
        assertThat(published).isEmpty();
    }

    @Test
    @DisplayName("落库成功后不发失败事件")
    void 落库成功不发失败事件() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        List<Object> published = new ArrayList<>();
        AuditCommandService service = new AuditCommandService(repository, published::add);

        service.record(event("test.audit.ok", "7", null), AuditCallContext.NON_HTTP);

        verify(repository).append(any());
        assertThat(published).isEmpty();
    }

    @Test
    @DisplayName("仓储抛非 DataAccessException 时不应被吞掉（契约只降级数据库故障）")
    void 非数据库异常不被吞掉() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        doThrow(new IllegalStateException("boom")).when(repository).append(any());
        AuditCommandService service = new AuditCommandService(repository, event -> { });

        assertThatCode(() -> service.record(event("test.audit.boom", "7", null),
                AuditCallContext.NON_HTTP)).isInstanceOf(IllegalStateException.class);
    }
}
