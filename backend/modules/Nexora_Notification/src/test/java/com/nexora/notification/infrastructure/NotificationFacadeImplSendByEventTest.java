package com.nexora.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.application.NotificationDispatchService;
import com.nexora.notification.domain.NotificationErrorCode;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@code NotificationFacadeImpl.sendByEvent} 的用例（{@code V2002}）。
 *
 * <h2>⚠️⚠️ 本类的重心：<strong>三种「根本没试」必须分得开</strong></h2>
 * <p>没有工作流 / 有意停用 / <strong>启用着但没配收件人</strong> ——
 * ⚠️ 合成一个「没发出去」会让<strong>最后一行彻底消失</strong>，
 * 而它正是<strong>唯一需要人去修</strong>的那一行。
 *
 * <p>⚠️ 另一条：<strong>「试了但全挂了」（{@code FAILED}）与「根本没试」是两件事</strong> ——
 * 前者要查投递链路，后者要改配置。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M20 按事件码发送（sendByEvent，V2002）")
class NotificationFacadeImplSendByEventTest {

    private static final long TENANT = 1L;
    private static final String EVENT = "task.assigned";
    private static final Instant NOW = Instant.parse("2026-10-12T04:00:00Z");

    @Mock
    private NotificationDispatchService dispatchService;

    @Mock
    private NotificationWorkflowRepository workflowRepository;

    @Mock
    private CurrentOperatorResolver operatorResolver;

    private NotificationFacadeImpl facade;

    @BeforeEach
    void setUp() {
        facade = new NotificationFacadeImpl(dispatchService, workflowRepository, operatorResolver);
    }

    /** 造一个启用的工作流，收件人为 {@code recipients}。 */
    private static NotificationWorkflow workflow(List<Long> recipients, boolean enabled) {
        NotificationWorkflow workflow = new NotificationWorkflow(
                TENANT,
                new EventCode(EVENT),
                new TemplateCode(EVENT),
                List.of(NotificationChannel.EMAIL),
                "u1",
                NOW);
        workflow.updateRecipients(recipients, "u1", NOW);
        if (!enabled) {
            workflow.disable("u1", NOW);
        }
        return workflow;
    }

    /** 桩：发送成功并返回带 id 的通知。 */
    private void stubSendSuccess(long notificationId) {
        Notification notification = mock(Notification.class);
        when(notification.id()).thenReturn(notificationId);
        when(dispatchService.send(anyLong(), anyString(), any(NotificationRequest.class)))
                .thenReturn(notification);
    }

    @Test
    @DisplayName("⚠️ 没有工作流 → NO_WORKFLOW（**根本没试**）")
    void noWorkflow() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.empty());

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result.status()).isEqualTo(EventSendResult.Status.NO_WORKFLOW);
        assertThat(result.deliveredSomething()).isFalse();
    }

    @Test
    @DisplayName("⚠️ 工作流已停用 → DISABLED（**有意为之**，不是故障）")
    void disabled() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L), false)));

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result.status()).isEqualTo(EventSendResult.Status.DISABLED);
    }

    @Test
    @DisplayName("⚠️⚠️ 启用着但**没配收件人** → RECIPIENTS_MISSING（**配置错误**，不静默跳过）")
    void recipientsMissing() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(), true)));

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result.status()).isEqualTo(EventSendResult.Status.RECIPIENTS_MISSING);
        // ⚠️ **一次都没试** —— 它不该被当成「发了 0 条然后成功」。
        verify(dispatchService, times(0)).send(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("两个收件人 → **扇出两次**（各一条通知，便于追溯「谁收到了」）")
    void fansOutToEveryRecipient() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L, 8L), true)));
        when(operatorResolver.resolve()).thenReturn("system");
        Notification first = mock(Notification.class);
        Notification second = mock(Notification.class);
        when(first.id()).thenReturn(101L);
        when(second.id()).thenReturn(102L);
        when(dispatchService.send(anyLong(), anyString(), any(NotificationRequest.class)))
                .thenReturn(first, second);

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of("taskName", "T"));

        assertThat(result.status()).isEqualTo(EventSendResult.Status.SENT);
        assertThat(result.recipientCount()).isEqualTo(2);
        assertThat(result.sentCount()).isEqualTo(2);
        assertThat(result.notificationIds()).containsExactly(101L, 102L);
        verify(dispatchService, times(2)).send(anyLong(), anyString(), any(NotificationRequest.class));
    }

    @Test
    @DisplayName("⚠️ 一个收件人失败**不中止**其余 → PARTIALLY_SENT")
    void oneFailureDoesNotAbortTheRest() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L, 8L), true)));
        when(operatorResolver.resolve()).thenReturn("system");
        Notification ok = mock(Notification.class);
        when(ok.id()).thenReturn(101L);
        when(dispatchService.send(anyLong(), anyString(), any(NotificationRequest.class)))
                .thenThrow(new NexoraException(
                        NotificationErrorCode.NOTIFICATION_VARIABLE_MISSING, "模板变量缺失"))
                .thenReturn(ok);

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result.status()).isEqualTo(EventSendResult.Status.PARTIALLY_SENT);
        assertThat(result.failedCount()).isEqualTo(1);
        assertThat(result.sentCount()).isEqualTo(1);
        // ⚠️ 两个收件人都被**试过**（第二个没有被第一个的失败挡住）。
        verify(dispatchService, times(2)).send(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("⚠️ 全部失败 → FAILED（**试了，全挂了** —— 与「根本没试」是两件事）")
    void allFailed() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L), true)));
        when(operatorResolver.resolve()).thenReturn("system");
        when(dispatchService.send(anyLong(), anyString(), any(NotificationRequest.class)))
                .thenThrow(new NexoraException(
                        NotificationErrorCode.NOTIFICATION_TEMPLATE_NOT_FOUND, "模板不存在"));

        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result.status()).isEqualTo(EventSendResult.Status.FAILED);
        assertThat(result.deliveredSomething()).isFalse();
        assertThat(result.failedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("⚠️ 它**不抛异常**（后台任务没有人接）—— 失败全部走返回值")
    void neverThrows() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L), true)));
        when(operatorResolver.resolve()).thenReturn("system");
        when(dispatchService.send(anyLong(), anyString(), any(NotificationRequest.class)))
                .thenThrow(new NexoraException(
                        NotificationErrorCode.NOTIFICATION_TEMPLATE_NOT_FOUND, "模板不存在"));

        // 断言「没有异常穿出」—— 这正是它与 `send(...)` 的分工。
        EventSendResult result = facade.sendByEvent(TENANT, EVENT, Map.of());

        assertThat(result).isNotNull();
    }

    @Test
    @DisplayName("传入 channelsOverride 时优先使用调用方指定的渠道（如告警规则渠道）")
    void channelsOverrideTakesPrecedenceOverWorkflowChannels() {
        when(workflowRepository.findByEventCode(eq(TENANT), any(EventCode.class)))
                .thenReturn(Optional.of(workflow(List.of(7L), true)));
        when(operatorResolver.resolve()).thenReturn("system");
        stubSendSuccess(201L);

        EventSendResult result = facade.sendByEvent(
                TENANT, EVENT, Map.of("ruleName", "CPU High"), List.of("IN_APP", "WEBHOOK"));

        assertThat(result.status()).isEqualTo(EventSendResult.Status.SENT);
        ArgumentCaptor<NotificationRequest> captor =
                ArgumentCaptor.forClass(NotificationRequest.class);
        verify(dispatchService).send(eq(TENANT), eq("system"), captor.capture());
        assertThat(captor.getValue().channels()).containsExactly("IN_APP", "WEBHOOK");
    }
}
