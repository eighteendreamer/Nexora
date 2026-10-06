package com.nexora.resource.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.application.OperationExecutor.OperationOutcome;
import com.nexora.resource.domain.event.ResourceOperationExecutedEvent;
import com.nexora.resource.infrastructure.ServerExecutionAdapter;
import com.nexora.server.api.CommandOutcome;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 一次操作执行之后的<strong>记录</strong>：审计与事件（{@code 06-event-contract} §3.3）。
 *
 * <h2>⚠️⚠️ 本类补的是一个<u>如实登记过的</u>缺口</h2>
 * <p>{@code 09-test-plan} §11.1 第 5 条写着：
 * 「{@code ResourceOperationExecutedEvent} 的『真的发出来了』**未验证** ——
 * 它只在执行成功/失败之后发，而集成测试里没有可用的 SSH，
 * 连接失败会在**到达发布点之前**抛错」。
 *
 * <p>⚠️ <strong>那个判断只对了一半</strong>：
 * 集成测试确实做不到，但 {@link ServerExecutionAdapter} 是一个<strong>可替换的协作者</strong> ——
 * 把它换成「返回一个成功结果」的桩，就能<strong>直接走到发布点</strong>。
 * <p><strong>判据：验不了「整条链路」时，先问「我要验证的那一段的边界在哪」——
 * 把边界外的部分替换成桩，往往就够了。</strong>
 * （与「发现流程要 SSH，但分类映射是纯函数」是同一条判断。）
 *
 * <h2>⚠️ 本类覆盖三条**不报错**的纪律</h2>
 * <ol>
 *   <li><strong>失败也要发</strong> —— 「重启成功了」与「重启失败了」同样是事实；
 *       只在失败时发会让「成功的操作」在事件流里**不存在**；</li>
 *   <li><strong>必须在 {@code throw} 之前发</strong> —— 否则这条事实随异常一起消失；</li>
 *   <li><strong>只读动作不发</strong> —— 否则事件流会被「有人看了一眼日志」淹没。</li>
 * </ol>
 */
class OperationExecutorTest {

    private static final long TENANT = 9_940_001L;
    private static final long SERVER = 12L;
    private static final long ROW_ID = 101L;

    private ResourceWriteSupport writeSupport;
    private ServerExecutionAdapter executionAdapter;
    private OperationExecutor executor;

    @BeforeEach
    void 装配() {
        writeSupport = mock(ResourceWriteSupport.class);
        executionAdapter = mock(ServerExecutionAdapter.class);
        executor = new OperationExecutor(writeSupport, executionAdapter);
    }

    @Test
    @DisplayName("⚠️⚠️ 成功 → 发事件（含容器名，**订阅方要给人看**）")
    void 成功时发事件() {
        桩返回(0, "web-1\n", "");

        OperationOutcome outcome = executor.execute(
                TENANT, SERVER, ROW_ID, "web-1", OperationAction.START, "docker start web-1", "zs");

        assertThat(outcome.exitCode()).isZero();
        assertThat(outcome.containerRowId()).isEqualTo(ROW_ID);
        assertThat(outcome.action()).isEqualTo("START");
        assertThat(outcome.stdout()).isEqualTo("web-1\n");

        ResourceOperationExecutedEvent event = captureEvent();
        assertThat(event.tenantId()).isEqualTo(TENANT);
        assertThat(event.serverId()).isEqualTo(SERVER);
        assertThat(event.containerRowId()).isEqualTo(ROW_ID);
        assertThat(event.containerName())
                .as("⚠️ 只给 id 会让通知里出现一个看不懂的数字")
                .isEqualTo("web-1");
        assertThat(event.action()).isEqualTo("START");
        assertThat(event.exitCode()).isZero();
        assertThat(event.executedBy()).isEqualTo("zs");
        assertThat(event.occurredAt()).isNotNull();
    }

    @Test
    @DisplayName("⚠️⚠️ 失败**也**发事件，且必须在 `throw` **之前**发")
    void 失败时也发事件() {
        桩返回(1, "", "Error response from daemon: No such container: web-1");

        assertThatThrownBy(() -> executor.execute(
                TENANT, SERVER, ROW_ID, "web-1", OperationAction.STOP, "docker stop web-1", "zs"))
                .as("⚠️ 命令退出码非 0 是 502（失败的是**被管的机器**，不是平台）")
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("退出码 1");

        // ⚠️ 事件已经发出来了 —— 它在 throw 之前发。
        //    若挪到 throw 之后，这条「重启失败了」的事实会随异常一起消失。
        ResourceOperationExecutedEvent event = captureEvent();
        assertThat(event.exitCode()).isEqualTo(1);
        assertThat(event.action()).isEqualTo("STOP");
        assertThat(event.containerName()).isEqualTo("web-1");
    }

    @Test
    @DisplayName("⚠️⚠️ 只读动作（LOGS / INSPECT / PROCESSES）**不发**事件")
    void 只读动作不发事件() {
        桩返回(0, "2026-10-05 log line\n", "");

        executor.execute(TENANT, SERVER, ROW_ID, "web-1",
                OperationAction.LOGS, "docker logs --tail 200 web-1 2>&1", "zs");

        verify(writeSupport, never()).publish(any());
        // ⚠️ 但**审计仍然写** —— 「谁看了东西」是审计，不是事件
        verify(writeSupport).audit(eq(SERVER), anyString(), eq(false), anyString());
    }

    @Test
    @DisplayName("⚠️ 服务器不存在（门面返回空）→ 404，且**不发**事件（什么都没发生）")
    void 服务器不存在不发事件() {
        when(executionAdapter.execute(anyLong(), anyLong(), anyString(), any(), anyInt(), anyString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> executor.execute(
                TENANT, SERVER, ROW_ID, "web-1", OperationAction.START, "docker start web-1", "zs"))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("服务器不存在");

        verify(writeSupport, never()).publish(any());
        verify(writeSupport, never()).audit(anyLong(), anyString(), any(Boolean.class), anyString());
    }

    @Test
    @DisplayName("⚠️ 服务器级操作（CLEAN）的事件里，容器 id 与名字都是 null")
    void 服务器级操作没有容器() {
        桩返回(0, "Total reclaimed space: 1.234GB", "");

        executor.execute(TENANT, SERVER, null, null,
                OperationAction.CLEAN, "docker system prune -f", "zs");

        ResourceOperationExecutedEvent event = captureEvent();
        assertThat(event.action()).isEqualTo("CLEAN");
        assertThat(event.containerRowId())
                .as("⚠️ 强行给 0 会让订阅方以为「容器 0 被清理了」")
                .isNull();
        assertThat(event.containerName()).isNull();
    }

    @Test
    @DisplayName("⚠️ 高危动作在审计里标 highRisk=true（凭据的「谁在什么时候动了生产」）")
    void 高危动作标记() {
        桩返回(0, "", "");

        executor.execute(TENANT, SERVER, ROW_ID, "web-1",
                OperationAction.REMOVE, "docker rm web-1", "zs");

        verify(writeSupport).audit(SERVER, ResourceWriteSupport.ACTION_CONTAINER, true,
                "REMOVE 成功（退出码 0）");
    }

    /**
     * 让门面返回一个指定的执行结果。
     *
     * @param exitCode 退出码
     * @param stdout   标准输出
     * @param stderr   标准错误
     */
    private void 桩返回(int exitCode, String stdout, String stderr) {
        when(executionAdapter.execute(anyLong(), anyLong(), anyString(), any(), anyInt(), anyString()))
                .thenReturn(Optional.of(new CommandOutcome(exitCode, stdout, stderr, false)));
    }

    /**
     * 抓出唯一一条 {@link ResourceOperationExecutedEvent}。
     *
     * @return 事件
     */
    @SuppressWarnings("unchecked")
    private ResourceOperationExecutedEvent captureEvent() {
        ArgumentCaptor<List<Object>> captor = ArgumentCaptor.forClass(List.class);
        verify(writeSupport).publish(captor.capture());

        List<Object> published = captor.getValue();
        assertThat(published).as("一次操作 → 一次事件发布").hasSize(1);
        assertThat(published.get(0)).isInstanceOf(ResourceOperationExecutedEvent.class);
        return (ResourceOperationExecutedEvent) published.get(0);
    }
}
