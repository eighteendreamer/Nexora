package com.nexora.server.infrastructure;

import com.nexora.server.api.CommandGateFacade;
import com.nexora.server.domain.service.CommandDecision;
import com.nexora.server.domain.service.CommandPolicy;
import org.springframework.stereotype.Component;

/**
 * 危险命令闸门门面的实现（{@code api/CommandGateFacade} 的唯一实现）。
 *
 * <h2>⚠️⚠️ 它委托给<strong>同一个</strong> {@code nexoraCommandPolicy} 实例</h2>
 * <p>「策略同源」在这里成为可断言的事实：注入的 {@link CommandPolicy} 就是
 * {@code ModuleConfiguration#nexoraCommandPolicy} 声明的那个单例（按类型注入——该类型
 * 只有一个 bean）；本类<strong>不新建</strong>策略、<strong>不缓存</strong>判定。
 * 委托的验证见 {@code CommandGateFacadeImplTest}（打生产会走的路径：危险命令 → CONFIRM）。
 */
@Component("serverCommandGateFacade")
public class CommandGateFacadeImpl implements CommandGateFacade {

    private final CommandPolicy commandPolicy;

    /**
     * 构造（按类型注入——平台唯一的 {@code CommandPolicy} 实例）。
     *
     * @param commandPolicy 危险命令策略（M10 的共享单例）
     */
    public CommandGateFacadeImpl(CommandPolicy commandPolicy) {
        this.commandPolicy = commandPolicy;
    }

    @Override
    public CommandGateDecision decide(String commandText) {
        CommandDecision decision = commandPolicy.decide(commandText);
        return new CommandGateDecision(
                decision.ruleId(),
                GateVerdict.valueOf(decision.mode().name()),
                decision.reason());
    }
}
