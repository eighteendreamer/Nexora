package com.nexora.server.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import com.nexora.server.application.CommandExecutionView;
import com.nexora.server.application.ServerConnectionService;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ServerExecutionFacade} 的两个重载（D101 第 2 条）单测。
 *
 * <h2>⚠️ 它钉住三件事</h2>
 * <ol>
 *   <li><strong>6 参版恒委托 {@code USER}</strong> —— M11 的既有调用零改动，
 *       且将来没人能把它悄悄改成别的（改了本测试红）；</li>
 *   <li><strong>7 参版透传 {@code origin}</strong> —— M13 的 {@code SCHEDULER} 真的到得了
 *       {@code ServerConnectionService}（而不是在适配层被丢掉，
 *       那会让「不写审计」的需求<strong>静默失效</strong>）；</li>
 *   <li><strong>「服务器不存在 → 空」的既有语义一字未变</strong>。</li>
 * </ol>
 */
class ServerExecutionFacadeTest {

    private final ServerConnectionService connectionService = mock(ServerConnectionService.class);

    private final ServerExecutionFacadeImpl impl = new ServerExecutionFacadeImpl(connectionService);

    @Test
    @DisplayName("6 参版（default 方法）恒以 CommandOrigin.USER 委托 7 参版")
    void 六参版委托USER() {
        AtomicReference<CommandOrigin> seen = new AtomicReference<>();
        // 只实现 7 参版（接口是函数式形状：唯一抽象方法 = 7 参 execute）
        ServerExecutionFacade facade = (tenantId, serverId, command, timeout, maxOutput, operator,
                                        origin) -> {
            seen.set(origin);
            return Optional.empty();
        };

        facade.execute(1L, 2L, "df -h", Duration.ofSeconds(30), 1024, "alice");

        assertThat(seen.get()).isEqualTo(CommandOrigin.USER);
    }

    @Test
    @DisplayName("7 参版把 origin 透传到 ServerConnectionService（SCHEDULER 不会被吞）")
    void 七参版透传origin() {
        when(connectionService.executeInternal(
                eq(7L), eq(1L), anyString(), any(Duration.class), anyInt(), anyString(),
                eq(CommandOrigin.SCHEDULER)))
                .thenReturn(new CommandExecutionView(
                        100L, 0, "out", "", 12L, 3, false, false));

        Optional<CommandOutcome> outcome = impl.execute(
                7L, 1L, "journalctl -u nginx", Duration.ofSeconds(30), 262_144,
                "system:log-ingest", CommandOrigin.SCHEDULER);

        verify(connectionService).executeInternal(
                7L, 1L, "journalctl -u nginx", Duration.ofSeconds(30), 262_144,
                "system:log-ingest", CommandOrigin.SCHEDULER);
        assertThat(outcome).isPresent();
        assertThat(outcome.get().exitCode()).isZero();
        assertThat(outcome.get().stdout()).isEqualTo("out");
    }

    @Test
    @DisplayName("服务器不存在（含已软删除）→ Optional.empty（既有语义，一字未变）")
    void 服务器不存在返回空() {
        when(connectionService.executeInternal(
                eq(7L), eq(1L), anyString(), any(), anyInt(), anyString(), any()))
                .thenThrow(new NexoraException(ServerErrorCode.SERVER_NOT_FOUND, "不存在"));

        Optional<CommandOutcome> outcome = impl.execute(
                7L, 1L, "df -h", Duration.ofSeconds(30), 1024, "alice", CommandOrigin.USER);

        assertThat(outcome).isEmpty();
    }
}
