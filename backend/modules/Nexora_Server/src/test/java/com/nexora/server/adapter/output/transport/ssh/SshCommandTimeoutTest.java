package com.nexora.server.adapter.output.transport.ssh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.CommandRequest;
import com.nexora.server.adapter.output.transport.CommandResult;
import java.time.Duration;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.future.OpenFuture;
import org.apache.sshd.client.session.ClientSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code runCommand} 的**超时判据**：用事件集，不用 {@code isClosed()}。
 *
 * <h2>为什么单开这个测试</h2>
 *
 * <p>2026-11-03 实跑中，连接测试**时好时坏**：同一台机器、同一份代码，
 * 一次返 {@code success:true}，另一次返 {@code SERVER_COMMAND_TIMEOUT}（HTTP 504）。
 *
 * <p>根因在 {@code channel.isClosed()} 与 {@code waitFor(CLOSED)} 的**语义差**：
 *
 * <pre>
 * events=[CLOSED, EOF, EXIT_STATUS, OPENED]   ← 远端已关闭、命令执行完了
 * isClosed=false                              ← 本地 closeFuture 还没翻过来（滞后）
 * </pre>
 *
 * <p>于是「已经成功执行完的命令」被判成超时，而 {@code stdout} 里明明有输出。
 * <b>这是一个纯竞态：真实 SSH 下只能靠反复跑碰运气复现</b>，
 * 所以判据必须由桩来钉死 —— 桩可以**稳定地**制造「事件已 CLOSED、isClosed 仍 false」。
 *
 * <h2>两个用例是成对的</h2>
 *
 * <ul>
 *   <li>①事件含 CLOSED + isClosed=false ⇒ **不得**抛超时（这是缺陷的形态）</li>
 *   <li>②事件不含 CLOSED ⇒ **必须**抛 {@code SERVER_COMMAND_TIMEOUT}（真超时不能被放过）</li>
 * </ul>
 *
 * <p>只有 ① 会「永远绿」—— 一个只判「不抛异常」的测试对「永不抛异常」的实现恒真。
 * ② 保证修复没有把真超时一起吞掉。
 */
class SshCommandTimeoutTest {

    /** 命令超时用的固定值（断言消息里会出现它）。 */
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    /**
     * 造一个「已打开」的 exec 通道桩。
     *
     * @param events  {@code waitFor} 要返回的事件集
     * @param exit    远端退出码
     * @param isClosed {@code isClosed()} 的返回值（**故意可与事件集矛盾**）
     * @return 通道桩
     * @throws Exception 桩的 open future 校验声明了受检异常
     */
    private static ChannelExec channelStub(
            Set<ClientChannelEvent> events, int exit, boolean isClosed) throws Exception {
        // ⚠️ 必须 mock **ChannelExec** 而不是 ClientChannel：
        //    `createExecChannel` 的返回类型是 ChannelExec，Mockito 运行时**检查实际类型**
        //    （WrongTypeOfReturnValue），doReturn 也绕不过去。
        ChannelExec channel = mock(ChannelExec.class);
        OpenFuture openFuture = mock(OpenFuture.class);
        // ⚠️ `open().verify(timeout)` 是链式调用，必须返回自身
        when(openFuture.verify(any(Duration.class))).thenReturn(openFuture);
        when(channel.open()).thenReturn(openFuture);
        when(channel.waitFor(any(Collection.class), any(Duration.class))).thenReturn(events);
        when(channel.getExitStatus()).thenReturn(exit);
        // ⚠️ lenient：修复后这个桩**不该被调用**（判据已换成事件集）。
        //    用严格模式会报 UnnecessaryStubbing —— 而那正是「修复生效」的证据，
        //    不该让测试因为「桩没被用上」而变红。
        lenient().when(channel.isClosed()).thenReturn(isClosed);
        return channel;
    }

    @Test
    @DisplayName("⚠️ waitFor 返回 CLOSED 但 isClosed() 滞后为 false → 不得判成超时")
    void 事件集已关闭时不得判超时() throws Exception {
        ChannelExec channel = channelStub(
                EnumSet.of(
                        ClientChannelEvent.CLOSED,
                        ClientChannelEvent.EOF,
                        ClientChannelEvent.EXIT_STATUS,
                        ClientChannelEvent.OPENED),
                0,
                false);
        ClientSession session = mock(ClientSession.class);
        // ⚠️ `createExecChannel` 返回 **ChannelExec**（ClientChannel 的子接口），
        //    `thenReturn(ClientChannel)` 泛型不匹配 —— 用 doReturn 绕过静态类型
        doReturn(channel).when(session).createExecChannel(anyString());

        CommandResult result = SshTransport.runCommand(session, CommandRequest.of("uptime"));

        assertThat(result.exitCode())
                .as("命令已执行完（exit=0），不得因为 isClosed() 滞后而抛超时")
                .isZero();
    }

    @Test
    @DisplayName("waitFor 超时（事件集不含 CLOSED）→ 必须抛 SERVER_COMMAND_TIMEOUT")
    void 事件集不含关闭时必须判超时() throws Exception {
        // ⚠️ 空集 = 30 秒内什么都没发生 —— 这才是真超时
        ChannelExec channel = channelStub(EnumSet.noneOf(ClientChannelEvent.class), -1, false);
        ClientSession session = mock(ClientSession.class);
        doReturn(channel).when(session).createExecChannel(anyString());

        assertThatThrownBy(() ->
                SshTransport.runCommand(session, CommandRequest.of("sleep 999")))
                .as("真超时不能被「改用事件集」一起放过")
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("命令执行超时");
    }
}
