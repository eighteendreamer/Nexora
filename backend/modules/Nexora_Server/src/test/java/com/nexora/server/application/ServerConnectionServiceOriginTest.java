package com.nexora.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.CommandResult;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.event.ServerCommandExecutedEvent;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.service.CommandDecision;
import com.nexora.server.domain.service.CommandPolicy;
import com.nexora.server.domain.service.PolicyMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * {@link CommandOrigin} 留痕分级单测（{@code Nexora_Log/01-module-design.md} D101 第 5 条）。
 *
 * <h2>⚠️ 它钉住的是「SCHEDULER 不写审计、仍写命令日志与事件」</h2>
 * <p>M13 的日志采集是<strong>定时</strong>的 —— 每轮写一条审计会把 M05 淹成噪声。
 * 分级逻辑在 {@code runAndRecord} 的穷举 switch 里，
 * <strong>只有从这里（而非集成测试）</strong>可以精确断言「审计发布器收到 0 条」——
 * 集成测试看不到「没写的那条」。
 *
 * <h2>⚠️ 审计/事件的实际接收</h2>
 * <p>{@link ServerWriteSupport} 用<strong>真实实例</strong>（依赖注入两个「收集器」）——
 * 若哪天 writeSupport 换了审计通路（不再经 {@link AuditEventPublisher}），
 * 本测试会红（而不是继续绿着测一个失效的 mock）。
 */
class ServerConnectionServiceOriginTest {

    private static final long TENANT_ID = 7L;
    private static final long SERVER_ID = 1L;

    private final List<AuditEvent> audits = new ArrayList<>();
    private final List<Object> publishedEvents = new ArrayList<>();

    /** 真实实例 + 收集器（见类注释）。 */
    private final ServerWriteSupport writeSupport = new ServerWriteSupport(
            null, audits::add, publishedEvents::add);

    private final ServerTransport transport = mock(ServerTransport.class);
    private final ServerConnectionFactory connectionFactory = mock(ServerConnectionFactory.class);
    private final ServerCommandLogRepository commandLogRepository =
            mock(ServerCommandLogRepository.class);
    private final CommandPolicy commandPolicy = mock(CommandPolicy.class);
    private final ServerRepository serverRepository = mock(ServerRepository.class);

    private final ServerConnectionService service = new ServerConnectionService(
            null, writeSupport, connectionFactory, transport, commandLogRepository,
            commandPolicy, serverRepository);

    /**
     * 造一台「已配凭据」的服务器（{@code credentialId != null} ⇒ {@code hasCredential()}）。
     *
     * @return 服务器聚合
     */
    private static Server server() {
        Instant now = Instant.now();
        return Server.restore(
                SERVER_ID, TENANT_ID, "web-01", "10.0.0.1", 22, "root",
                9L, null, "DEV", null, "ONLINE", null,
                null, null, null, null, 0L, now, now, null, "tester", "tester");
    }

    private void arrangeHappyPath() {
        when(serverRepository.findById(TENANT_ID, SERVER_ID)).thenReturn(Optional.of(server()));
        when(commandPolicy.decide(anyString()))
                .thenReturn(new CommandDecision(null, PolicyMode.ALLOW, "默认放行"));
        when(connectionFactory.forServer(any())).thenReturn(null);
        when(transport.execute(any(), any()))
                .thenReturn(new CommandResult(0, "hello", "", Duration.ofMillis(50), 5, false));
        when(commandLogRepository.append(any())).thenAnswer(invocation -> {
            ServerCommandLogRepository.CommandLogView view = invocation.getArgument(0);
            return new ServerCommandLogRepository.CommandLogView(
                    100L, view.tenantId(), view.serverId(), view.commandSha256(),
                    view.commandDigest(), view.exitCode(), view.durationMs(),
                    view.outputBytes(), view.truncated(), view.denied(), view.deniedRule(),
                    view.executedBy(), view.executedAt());
        });
    }

    @Test
    @DisplayName("SCHEDULER：不写审计，但仍写命令日志与事件（D101 第 3 条）")
    void 定时采集不写审计但留命令日志() {
        arrangeHappyPath();

        service.executeInternal(
                TENANT_ID, SERVER_ID, "journalctl -u nginx --no-pager",
                Duration.ofSeconds(30), 262_144, "system:log-ingest", CommandOrigin.SCHEDULER);

        assertThat(audits).isEmpty();
        verify(commandLogRepository).append(any());
        assertThat(publishedEvents)
                .hasSize(1)
                .first()
                .isInstanceOf(ServerCommandExecutedEvent.class);
    }

    @Test
    @DisplayName("USER：审计 + 命令日志 + 事件（既有行为一字未变）")
    void 用户动作写审计() {
        arrangeHappyPath();

        service.executeInternal(
                TENANT_ID, SERVER_ID, "df -h",
                Duration.ofSeconds(30), 262_144, "alice", CommandOrigin.USER);

        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).action()).isEqualTo("server.command.execute");
        assertThat(audits.get(0).resourceType()).isEqualTo("server");
        verify(commandLogRepository).append(any());
        assertThat(publishedEvents).hasSize(1);
    }

    @Test
    @DisplayName("⚠️ DENY 刻意<u>不</u>分级：SCHEDULER 命中危险规则时仍写审计（安全事件）")
    void 被拒绝的命令不分级() {
        when(serverRepository.findById(TENANT_ID, SERVER_ID)).thenReturn(Optional.of(server()));
        when(commandPolicy.decide(anyString()))
                .thenReturn(new CommandDecision("builtin.rm-rf", PolicyMode.DENY, "危险"));

        NexoraException ex = catchThrowableOfType(
                () -> service.executeInternal(
                        TENANT_ID, SERVER_ID, "rm -rf /",
                        Duration.ofSeconds(30), 262_144, "system:log-ingest",
                        CommandOrigin.SCHEDULER),
                NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(ServerErrorCode.SERVER_COMMAND_DENIED);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).action()).isEqualTo("server.command.denied");
        assertThat(audits.get(0).highRisk()).isTrue();
    }
}
