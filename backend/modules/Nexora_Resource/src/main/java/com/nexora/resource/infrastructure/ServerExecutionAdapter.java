package com.nexora.resource.infrastructure;

import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * M10 执行门面的适配器（<strong>跨模块调用的唯一落点</strong>）。
 *
 * <h2>⚠️⚠️ 它只是一层薄委托 —— 那它为什么存在</h2>
 * <p>因为<strong>架构测试要能断言「只有一处 import 了 M10 的 api」</strong>
 * （{@code 09-test-plan} 用例 187–188）。
 * <p>若各应用服务直接 import {@code com.nexora.server.api.*}，
 * 「谁依赖了 M10」这个问题<strong>只能靠 grep 回答</strong> ——
 * 而 grep 无法区分「跨模块依赖」与「同模块内的引用」。
 *
 * <p><strong>判据：一个「看起来多余」的适配器，只要它让某条约束变得可断言，就有价值。</strong>
 *
 * <h2>⚠️ 它<u>不</u>做任何判定</h2>
 * <p>不判权限（M11 的权限在 Web 层）、不判危险命令（M10 的 {@code CommandPolicy} 在门面后面）、
 * 不写审计（M10 的命令日志会写）。<strong>它只转发。</strong>
 * <p>⚠️ 若它「顺手」再判一次，就会出现<strong>两份策略</strong>，而它们必然分叉。
 *
 * <h2>⚠️ 它<u>不</u>返回凭据、<u>不</u>接受 host/port/user</h2>
 * <p>那是 {@link ServerExecutionFacade} 的契约（「给能力，不给原料」）——
 * 本类只是把它透出去。
 */
@Component
public class ServerExecutionAdapter {

    private final ServerExecutionFacade executionFacade;

    /**
     * 构造。
     *
     * @param executionFacade M10 的执行门面
     */
    public ServerExecutionAdapter(ServerExecutionFacade executionFacade) {
        this.executionFacade = executionFacade;
    }

    /**
     * 在指定服务器上执行一条命令。
     *
     * @param tenantId       租户标识（**显式传入** —— 异步线程没有 TenantContext）
     * @param serverId       服务器标识
     * @param command        命令
     * @param timeout        超时
     * @param maxOutputBytes 输出上限
     * @param operator       操作人（**显式传入** —— 异步线程里取不到登录态）
     * @return 执行结果；**服务器不存在时为空**
     */
    public Optional<CommandOutcome> execute(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator) {
        return executionFacade.execute(
                tenantId, serverId, command, timeout, maxOutputBytes, operator);
    }
}
