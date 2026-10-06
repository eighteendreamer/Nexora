package com.nexora.server.domain.service;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 危险命令策略（{@code 01-module-design.md} D4 / §58）。
 *
 * <h2>⚠️ 判定是<u>纯函数</u></h2>
 * <p>{@link #decide(String)} 不碰数据库、不碰网络、不读线程上下文 ——
 * 因此它可以被<strong>逐条枚举测试</strong>（{@code 09-test-plan.md} §2.1 的 18 个用例），
 * 且<strong>两侧（平台与 Agent）用同一份实现</strong>（{@code 00-scope.md} §2.3 的「策略同源」）。
 *
 * <h2>⚠️⚠️ 它的能力边界：<u>只做字面匹配，不试图理解语义</u></h2>
 * <p>{@code echo "rm -rf /"} <strong>是安全的</strong>（只是打印一个字符串），
 * 而正则<strong>无法区分</strong>「执行」与「引用」。
 *
 * <p>{@code 09-test-plan.md} 用例 16 的取舍是：<strong>放行它</strong>。
 * 理由是试图理解语义（比如解析引号）会引入一个<strong>不完整的 shell 解析器</strong>，
 * 而它<strong>在边界上一定出错</strong>（shell 的语法比任何实现者想的都复杂）。
 * <strong>宁可漏报，也不误报</strong> ——
 * 误报会让用户学会「换个写法绕过」，而那时他绕过的是<strong>真正的危险命令</strong>。
 *
 * <p>⚠️ <strong>这一点必须写进界面文案</strong>：
 * <em>不能让用户以为「平台能拦住所有危险命令」。</em>
 *
 * <h2>⚠️ 归一化先于匹配</h2>
 * <p>见 {@link #normalize(String)}：`sudo rm -rf /`、`rm  -rf   /`、`\rm -rf /`、
 * `/bin/rm -rf /` 必须<strong>全部命中同一条规则</strong>（用例 10–15）。
 *
 * @param rules       规则列表（<strong>顺序有意义：先匹配先返回</strong>，因此是 {@code List} 不是 {@code Set}）
 * @param defaultMode 未命中任何规则时的处置（内置策略为 {@code ALLOW}）
 */
public record CommandPolicy(List<CommandRule> rules, PolicyMode defaultMode) {

    /**
     * 构造并归一。
     *
     * @param rules       规则列表
     * @param defaultMode 未命中时的处置
     */
    public CommandPolicy {
        if (rules == null || rules.isEmpty()) {
            throw new IllegalArgumentException("命令策略至少需要一条规则");
        }
        if (defaultMode == null) {
            defaultMode = PolicyMode.ALLOW;
        }
        rules = List.copyOf(rules);
    }

    /**
     * 判定一条命令。
     *
     * <p>⚠️ <strong>逐条按顺序匹配，返回第一条命中的规则</strong> ——
     * 因此「同时命中两条规则」时返回的是<strong>先匹配的那条</strong>
     * （{@code 09-test-plan.md} 用例 23–30）。
     *
     * <p>⚠️ <strong>永不返回 {@code null}</strong>：未命中时返回
     * {@code defaultMode} 对应的判定。
     *
     * @param commandText 命令原文（<strong>长度上限由 {@code CommandText} 值对象保证</strong>，
     *                    见其类注释：超长输入可能让正则回溯爆炸，也可能被用来藏危险命令）
     * @return 判定结果
     */
    public CommandDecision decide(String commandText) {
        String normalized = normalize(commandText);
        for (CommandRule rule : rules) {
            if (rule.pattern().matcher(normalized).find()) {
                return new CommandDecision(rule.id(), rule.mode(), rule.reason());
            }
        }
        return new CommandDecision(null, defaultMode, "未命中任何危险命令规则");
    }

    /**
     * 归一化命令文本（<strong>纯函数</strong>）。
     *
     * <p>四步，缺一步就会有「换个写法就绕过」的漏洞：
     * <ol>
     *   <li>空白折叠：`rm  -rf   /` → `rm -rf /`（用例 11）；</li>
     *   <li>去掉前导 `sudo`（可重复）：`sudo rm -rf /` → `rm -rf /`（用例 10）；</li>
     *   <li>去掉前导反斜杠转义：`\rm -rf /` → `rm -rf /`（用例 14）；</li>
     *   <li>去掉首词的绝对路径：`/bin/rm -rf /` → `rm -rf /`（用例 15）。</li>
     * </ol>
     *
     * <p>⚠️ <strong>只处理「命令位置」，不处理参数位置</strong> ——
     * 这正是用例 16 放行 `echo "rm -rf /"` 的机制：
     * 引号里的 `rm` <strong>不在命令位置</strong>，因此不归一化也不匹配。
     *
     * @param commandText 命令原文，可为 {@code null}
     * @return 归一化后的文本（{@code null} 输入返回空串）
     */
    static String normalize(String commandText) {
        if (commandText == null) {
            return "";
        }
        String text = commandText.replaceAll("\\s+", " ").trim();
        while (text.startsWith("sudo ")) {
            text = text.substring(5).trim();
        }
        while (text.startsWith("\\")) {
            text = text.substring(1).trim();
        }
        int space = text.indexOf(' ');
        String head = space < 0 ? text : text.substring(0, space);
        String rest = space < 0 ? "" : text.substring(space);
        int slash = head.lastIndexOf('/');
        if (slash >= 0 && slash < head.length() - 1) {
            head = head.substring(slash + 1);
        }
        return head + rest;
    }

    /**
     * 内置默认策略：§58 的九条危险命令，<strong>全部 {@code CONFIRM}</strong>。
     *
     * <p>⚠️ <strong>九条都是 {@code CONFIRM} 而不是 {@code DENY}</strong> ——
     * 依据是 {@code 09-test-plan.md} §2.1 的逐条枚举
     * （它比 {@code 01-module-design} §2.4 的一句概述更具体，
     * 按「以逐字列出取值的那份为准」的判据取它）。
     *
     * <p>顺序即优先级：`rm` 在最前（它的模式最具体）。
     *
     * @return 默认策略
     */
    public static CommandPolicy defaultPolicy() {
        return new CommandPolicy(
                List.of(
                        rule("RM_RECURSIVE_ROOT",
                                "^rm\\s+(?=[^\\n]*-[a-zA-Z]*r)(?=[^\\n]*-[a-zA-Z]*f)[^\\n]*\\s/\\S*",
                                "递归强制删除绝对路径（如 rm -rf /）"),
                        rule("MKFS", "^mkfs(?:\\.[a-z0-9]+)?(?:\\s|$)",
                                "格式化文件系统（如 mkfs.ext4 /dev/sda）"),
                        rule("DD", "^dd(?:\\s|$)",
                                "裸设备写入（如 dd if=/dev/zero of=/dev/sda）"),
                        rule("SHUTDOWN", "^shutdown(?:\\s|$)",
                                "关闭主机"),
                        rule("REBOOT", "^reboot(?:\\s|$)",
                                "重启主机"),
                        rule("IPTABLES_FLUSH", "^iptables\\b[^\\n]*(?:\\s-F\\b|\\bflush\\b)",
                                "清空防火墙规则（会立刻切断所有网络访问）"),
                        rule("DOCKER_SYSTEM_PRUNE", "^docker\\s+system\\s+prune\\b",
                                "清理全部未使用的镜像 / 容器 / 卷"),
                        rule("DROP_DATABASE", "(?i)\\bdrop\\s+database\\b",
                                "删除数据库"),
                        rule("TRUNCATE_TABLE", "(?i)(?:^truncate\\b|\\btruncate\\s+table\\b)",
                                "清空表数据")),
                PolicyMode.ALLOW);
    }

    /**
     * 构造一条 {@code CONFIRM} 规则。
     *
     * @param id      规则标识
     * @param regex   正则
     * @param reason  说明
     * @return 规则
     */
    private static CommandRule rule(String id, String regex, String reason) {
        return new CommandRule(id, Pattern.compile(regex), PolicyMode.CONFIRM, reason);
    }
}
