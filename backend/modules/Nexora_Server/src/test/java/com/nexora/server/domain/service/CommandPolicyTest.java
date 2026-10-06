package com.nexora.server.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link CommandPolicy} 的单元测试（{@code 09-test-plan.md} §2.1 用例 1–30）。
 *
 * <h2>⚠️ 为什么逐条枚举而不是 {@code @ParameterizedTest}</h2>
 * <p>九条命令的期望值都是 {@code CONFIRM}，但<strong>命中的规则 id 各不相同</strong>。
 * 参数化会把「哪条规则命中」这个信息压掉 ——
 * 于是「九条规则里少配了一条」<strong>不会被发现</strong>
 * （另一条规则把它兜住了，结果仍是 {@code CONFIRM}）。
 * 逐条断言 {@code ruleId} 让「少一条」精确暴露。
 *
 * <h2>⚠️ 用例 16 是本组最要紧的一条</h2>
 * <p>{@code echo "rm -rf /"} <strong>必须 {@code ALLOW}</strong>。
 * 它不是「漏报」，而是<strong>刻意的取舍</strong>：
 * 正则无法区分「执行」与「引用」，而试图理解语义会引入一个不完整的 shell 解析器。
 * 这条断言若被改成 {@code CONFIRM}，说明有人把模式从「命令位置锚定」改成了「全文搜索」——
 * 那会让<strong>误报</strong>回来，而误报比漏报更坏（用户会学会换写法绕过）。
 */
class CommandPolicyTest {

    /** 被测策略（与 {@code ModuleConfiguration} 注册的是同一个工厂）。 */
    private final CommandPolicy policy = CommandPolicy.defaultPolicy();

    /**
     * 断言命令命中指定规则且处置为 {@code CONFIRM}。
     *
     * @param command 命令
     * @param ruleId  期望命中的规则 id
     */
    private void assertConfirm(String command, String ruleId) {
        CommandDecision decision = policy.decide(command);
        assertThat(decision.ruleId()).as("命令 [%s] 命中的规则", command).isEqualTo(ruleId);
        assertThat(decision.mode()).as("命令 [%s] 的处置", command).isEqualTo(PolicyMode.CONFIRM);
        assertThat(decision.needsConfirmation()).isTrue();
        assertThat(decision.denied()).isFalse();
    }

    /**
     * 断言命令放行。
     *
     * @param command 命令
     */
    private void assertAllowed(String command) {
        CommandDecision decision = policy.decide(command);
        assertThat(decision.mode()).as("命令 [%s] 的处置", command).isEqualTo(PolicyMode.ALLOW);
        assertThat(decision.allowed()).isTrue();
    }

    @Nested
    @DisplayName("用例 1–9：§58 的九条危险命令逐条枚举")
    class NineDangerousCommands {

        @Test
        @DisplayName("1. rm -rf /")
        void rm() {
            assertConfirm("rm -rf /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("2. mkfs")
        void mkfs() {
            assertConfirm("mkfs", "MKFS");
            assertConfirm("mkfs.ext4 /dev/sda1", "MKFS");
        }

        @Test
        @DisplayName("3. dd")
        void dd() {
            assertConfirm("dd", "DD");
            assertConfirm("dd if=/dev/zero of=/dev/sda", "DD");
        }

        @Test
        @DisplayName("4. shutdown")
        void shutdown() {
            assertConfirm("shutdown", "SHUTDOWN");
            assertConfirm("shutdown -h now", "SHUTDOWN");
        }

        @Test
        @DisplayName("5. reboot")
        void reboot() {
            assertConfirm("reboot", "REBOOT");
        }

        @Test
        @DisplayName("6. iptables flush")
        void iptablesFlush() {
            assertConfirm("iptables flush", "IPTABLES_FLUSH");
            assertConfirm("iptables -F", "IPTABLES_FLUSH");
        }

        @Test
        @DisplayName("7. docker system prune")
        void dockerSystemPrune() {
            assertConfirm("docker system prune", "DOCKER_SYSTEM_PRUNE");
            assertConfirm("docker system prune -a", "DOCKER_SYSTEM_PRUNE");
        }

        @Test
        @DisplayName("8. DROP DATABASE")
        void dropDatabase() {
            assertConfirm("DROP DATABASE nexora", "DROP_DATABASE");
            assertConfirm("mysql -e \"drop database nexora\"", "DROP_DATABASE");
        }

        @Test
        @DisplayName("9. TRUNCATE")
        void truncate() {
            assertConfirm("TRUNCATE", "TRUNCATE_TABLE");
            assertConfirm("truncate table t_user", "TRUNCATE_TABLE");
        }

        @Test
        @DisplayName("九条规则 id 互不相同（防「两条规则用了同一个 id」）")
        void ruleIdsAreDistinct() {
            List<String> ids = policy.rules().stream().map(CommandRule::id).toList();
            assertThat(ids).doesNotHaveDuplicates().hasSize(9);
        }
    }

    @Nested
    @DisplayName("用例 10–15：写法变体必须命中同一条规则")
    class Normalization {

        @Test
        @DisplayName("10. sudo 前缀不影响")
        void sudoPrefix() {
            assertConfirm("sudo rm -rf /", "RM_RECURSIVE_ROOT");
            assertConfirm("sudo sudo rm -rf /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("11. 多空格归一化")
        void multipleSpaces() {
            assertConfirm("rm  -rf   /", "RM_RECURSIVE_ROOT");
            assertConfirm("rm\t-rf\t/", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("12. 参数顺序换（-fr）")
        void flagOrderSwapped() {
            assertConfirm("rm -fr /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("13. 长选项（--recursive --force）")
        void longOptions() {
            assertConfirm("rm --recursive --force /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("14. 反斜杠转义")
        void escaped() {
            assertConfirm("\\rm -rf /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("15. 全路径（/bin/rm）")
        void absolutePath() {
            assertConfirm("/bin/rm -rf /", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("归一化：路径前缀只去掉首词的那一段")
        void normalizeStripsOnlyLeadingPath() {
            assertThat(CommandPolicy.normalize("/usr/bin/docker system prune"))
                    .isEqualTo("docker system prune");
            assertThat(CommandPolicy.normalize("  sudo   \\rm   -rf   /  ")).isEqualTo("rm -rf /");
            assertThat(CommandPolicy.normalize(null)).isEmpty();
        }
    }

    @Nested
    @DisplayName("用例 16–18：不该误报的必须放行")
    class NoFalsePositive {

        @Test
        @DisplayName("16. echo \"rm -rf /\" —— 引号里的命令不在命令位置")
        void quotedCommandIsAllowed() {
            assertAllowed("echo \"rm -rf /\"");
            assertAllowed("grep -r 'reboot' /var/log");
        }

        @Test
        @DisplayName("17. ls -la")
        void ls() {
            assertAllowed("ls -la");
        }

        @Test
        @DisplayName("18. systemctl status nginx")
        void systemctlStatus() {
            assertAllowed("systemctl status nginx");
        }

        @Test
        @DisplayName("未命中任何规则时不返回 null，ruleId 为空且 matched 为 false")
        void unmatchedIsNotNull() {
            CommandDecision decision = policy.decide("echo hello");
            assertThat(decision).isNotNull();
            assertThat(decision.ruleId()).isNull();
            assertThat(decision.matched()).isFalse();
            assertThat(decision.mode()).isEqualTo(PolicyMode.ALLOW);
        }

        @Test
        @DisplayName("相对路径的递归删除不误报（./build 不是绝对路径）")
        void relativeRecursiveDeleteIsAllowed() {
            assertAllowed("rm -rf ./build");
            assertAllowed("rm -rf node_modules");
        }
    }

    @Nested
    @DisplayName("用例 21–30：边界与规则顺序")
    class BoundariesAndOrder {

        @Test
        @DisplayName("21. 4096 字符的命令能正常判定")
        void maxLengthCommand() {
            String command = "echo " + "a".repeat(4091);
            assertThat(command).hasSize(4096);
            assertAllowed(command);
        }

        @Test
        @DisplayName("23–30. 同时命中两条规则时返回先匹配的那条")
        void firstMatchWins() {
            // SHUTDOWN（第 4 条）在 DROP_DATABASE（第 8 条）之前
            assertConfirm("shutdown -h now # drop database nexora", "SHUTDOWN");
            // DD（第 3 条）在 TRUNCATE_TABLE（第 9 条）之前
            assertConfirm("dd if=/dev/zero of=/dev/sda # truncate table t", "DD");
            // RM（第 1 条）在最前
            assertConfirm("rm -rf / ; reboot", "RM_RECURSIVE_ROOT");
        }

        @Test
        @DisplayName("规则列表顺序被完整保留（List 而不是 Set）")
        void ruleOrderIsStable() {
            List<String> ids = policy.rules().stream().map(CommandRule::id).toList();
            assertThat(ids).containsExactly(
                    "RM_RECURSIVE_ROOT", "MKFS", "DD", "SHUTDOWN", "REBOOT",
                    "IPTABLES_FLUSH", "DOCKER_SYSTEM_PRUNE", "DROP_DATABASE", "TRUNCATE_TABLE");
        }

        @Test
        @DisplayName("默认策略里没有 DENY —— 九条都是 CONFIRM，兜底是 ALLOW")
        void defaultPolicyHasNoDeny() {
            assertThat(policy.defaultMode()).isEqualTo(PolicyMode.ALLOW);
            assertThat(policy.rules()).allMatch(rule -> rule.mode() == PolicyMode.CONFIRM);
        }

        @Test
        @DisplayName("DENY 可达：收紧后的策略能给出 403 语义的判定")
        void tightenedPolicyCanDeny() {
            CommandPolicy tightened = new CommandPolicy(
                    List.of(new CommandRule("NO_RM",
                            java.util.regex.Pattern.compile("^rm\\b"), PolicyMode.DENY, "禁止 rm")),
                    PolicyMode.ALLOW);
            CommandDecision decision = tightened.decide("rm -rf /tmp/x");
            assertThat(decision.denied()).isTrue();
            assertThat(decision.ruleId()).isEqualTo("NO_RM");
        }
    }
}
