package com.nexora.server.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.server.api.CommandGateFacade;
import com.nexora.server.domain.service.CommandPolicy;
import com.nexora.server.domain.service.CommandRule;
import com.nexora.server.domain.service.PolicyMode;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link CommandGateFacadeImpl} 的委托验证（{@code MEMORY.md} 2.15：
 * 「提取型重构『真的在委托』也要靠探针证明」）。
 *
 * <p>打的是**生产会走的路径**：危险命令 → 命中内置规则（CONFIRM + ruleId）；
 * 普通命令 → ALLOW；被收紧的规则（DENY）→ 原样报告。
 */
class CommandGateFacadeImplTest {

    @Test
    @DisplayName("内置策略：危险命令命中 CONFIRM（带 ruleId），普通命令 ALLOW")
    void 委托内置策略的判定() {
        CommandGateFacade facade = new CommandGateFacadeImpl(CommandPolicy.defaultPolicy());

        // 内置九条全部是 CONFIRM（PolicyMode 的注释逐字）——挑一条最典型的
        CommandGateFacade.CommandGateDecision denied =
                facade.decide("rm -rf / --no-preserve-root");
        assertThat(denied.verdict()).isEqualTo(CommandGateFacade.GateVerdict.CONFIRM);
        assertThat(denied.ruleId()).isNotNull();
        assertThat(denied.reason()).isNotBlank();

        CommandGateFacade.CommandGateDecision allowed = facade.decide("echo hello");
        assertThat(allowed.verdict()).isEqualTo(CommandGateFacade.GateVerdict.ALLOW);
        assertThat(allowed.ruleId()).isNull();
    }

    @Test
    @DisplayName("被收紧的规则（DENY）原样报告——映射不丢信息")
    void 委托收紧后的策略() {
        CommandPolicy tightened = new CommandPolicy(
                List.of(new CommandRule(
                        "CUSTOM_DENY", Pattern.compile("^forbidden\\b.*"), PolicyMode.DENY, "自定义拒绝")),
                PolicyMode.ALLOW);
        CommandGateFacade facade = new CommandGateFacadeImpl(tightened);

        CommandGateFacade.CommandGateDecision decision = facade.decide("forbidden thing");
        assertThat(decision.verdict()).isEqualTo(CommandGateFacade.GateVerdict.DENY);
        assertThat(decision.ruleId()).isEqualTo("CUSTOM_DENY");
        assertThat(decision.reason()).isEqualTo("自定义拒绝");
    }
}
