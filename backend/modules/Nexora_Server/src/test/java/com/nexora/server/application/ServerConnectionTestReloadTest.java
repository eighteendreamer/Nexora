package com.nexora.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEvent;
import com.nexora.server.adapter.output.transport.ConnectionProbeResult;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.service.CommandPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * {@link ServerConnectionService#testConnection} 的「探测后重新加载」守卫。
 *
 * <h2>⚠️⚠️ 它守的是一个真实现场抓到的竞态（2026-10-21 全链路冒烟）</h2>
 * <p>症状：刚建好的服务器调 {@code POST /servers/{id}/connection-test} 偶发
 * <strong>409 {@code SERVER_VERSION_CONFLICT}「服务器已被他人修改，请刷新后重试」</strong>
 * —— 而没有任何人在改它。
 *
 * <p>根因：探测是<strong>数秒</strong>的网络调用（本机实测 3.6 秒），期间 M10 自己的
 * {@code ServerHeartbeatTask}（默认 60 秒一轮、<strong>覆盖全部服务器</strong>）
 * 已经把这一行改过；`persist` 用的是<strong>加载时</strong>的版本 → 必然冲突。
 *
 * <p>⚠️ 为什么不是「心跳那侧修」：心跳已经容忍冲突（{@code persistQuietly}，
 * 冲突只丢一个 60 秒样本）；而<strong>用户主动点的这一次不能失败</strong>。
 *
 * <h2>这个测试为什么能守住它</h2>
 * <p>它<strong>不</strong>断言「没有抛异常」——那样在修好之前会红、修好之后会绿，
 * 但换一种实现（比如吞掉异常）也会绿。它断言的是<strong>机制</strong>：
 * 写回时用的是<strong>第二次加载</strong>的那个对象（版本 1），而不是第一次（版本 0）。
 */
class ServerConnectionTestReloadTest {

    private static final long TENANT_ID = 7L;
    private static final long SERVER_ID = 1L;

    private final List<AuditEvent> audits = new ArrayList<>();
    private final List<Object> publishedEvents = new ArrayList<>();
    private final ServerRepository serverRepository = mock(ServerRepository.class);

    /** 真实实例 + 收集器（与 {@code ServerConnectionServiceOriginTest} 同一手法）。 */
    private final ServerWriteSupport writeSupport =
            new ServerWriteSupport(serverRepository, audits::add, publishedEvents::add);

    private final ServerAccessGuard guard = mock(ServerAccessGuard.class);
    private final ServerTransport transport = mock(ServerTransport.class);
    private final ServerConnectionFactory connectionFactory = mock(ServerConnectionFactory.class);

    private final ServerConnectionService service = new ServerConnectionService(
            guard, writeSupport, connectionFactory, transport,
            mock(ServerCommandLogRepository.class), mock(CommandPolicy.class), serverRepository);

    private static Server server(long version) {
        Instant now = Instant.now();
        return Server.restore(
                SERVER_ID, TENANT_ID, "web-01", "10.0.0.1", 22, "root",
                9L, null, "DEV", null, "UNKNOWN", null,
                null, null, null, null, version, now, now, null, "tester", "tester");
    }

    @Test
    @DisplayName("⚠️ 探测之后重新加载：写回用的是最新版本（心跳可能刚改过这一行）")
    void 探测后重新加载再写回() {
        Server stale = server(0L);
        Server fresh = server(1L);
        when(guard.requireServer(SERVER_ID)).thenReturn(stale, fresh);
        when(connectionFactory.forServer(any())).thenReturn(null);
        when(transport.probe(any()))
                .thenReturn(ConnectionProbeResult.fail(
                        ConnectionProbeResult.FailureReason.TIMEOUT, Duration.ofMillis(10)));
        when(serverRepository.updateWithVersion(any()))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));

        ConnectionTestView view = service.testConnection(SERVER_ID);

        verify(guard, times(2)).requireServer(SERVER_ID);
        ArgumentCaptor<Server> captured = ArgumentCaptor.forClass(Server.class);
        verify(serverRepository).updateWithVersion(captured.capture());
        assertThat(captured.getValue().version())
                .as("写回必须用**第二次加载**的版本；用第一次的（0）就是那个 409")
                .isEqualTo(1L);
        assertThat(view.elapsedMs())
                .as("SEC-02：连接失败响应必须屏蔽精确 elapsedMs，防止时间侧信道")
                .isZero();
    }
}
