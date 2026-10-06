package com.nexora.resource.domain.model;

/**
 * 一条发现命令的执行结果（{@code 02-domain-model.md} §4.2）。
 *
 * <h2>⚠️⚠️ 为什么需要它（合成一条脚本之后）</h2>
 * <p>9 条命令被合成<strong>一条复合脚本</strong>（{@code 04-api-contract} §1.2，
 * 依据：M10 的 {@code execute} 每次都新建 SSH 会话）。
 * <p>而合成之后，<strong>整条命令只有一个退出码</strong> ——
 * 但 {@code PARTIAL} 语义需要<strong>逐条</strong>的成功/失败。
 * <p>因此脚本里每节自己回显 {@code rc=$?}，解析后落在这里。
 *
 * <h2>⚠️⚠️ {@code SKIPPED} 与 {@code FAILED} 必须分开</h2>
 * <p>连接失败时，<strong>剩下的命令没有被执行过</strong> ——
 * 把它们记成 {@code FAILED} 是<strong>一个未经验证的断言</strong>。
 * <p><strong>判据：「没做」与「做了但失败」是两个不同的答案</strong>
 * （与 M10 的「未知 ≠ 离线」同源）。
 *
 * <h2>⚠️⚠️ {@code UNPARSEABLE} 与「真的没有资源」必须分开</h2>
 * <p>两者都是「0 条」，但用户要做的事<strong>完全不同</strong>：
 * <ul>
 *   <li>{@code OK} + 0 条 → 「这台机器上确实没有」——<strong>正常</strong>；</li>
 *   <li>{@code UNPARSEABLE} → 「输出格式不认识」——<strong>要改解析器</strong>（Docker 升级了）。</li>
 * </ul>
 * <p>判据：命令成功（退出码 0）且<strong>输出非空</strong>却解析不出条目 → {@code UNPARSEABLE}。
 *
 * @param key          命令键
 * @param status       状态
 * @param exitCode     退出码（**未执行时为 {@code null}**）
 * @param failureKind  失败分类（成功时为 {@code null}）
 * @param itemCount    解析出的条目数
 * @param durationMs   耗时
 * @param stderrExcerpt stderr 的截断摘要（可为 {@code null}）
 */
public record RunCommandOutcome(
        DiscoveryCommandKey key,
        CommandStatus status,
        Integer exitCode,
        FailureKind failureKind,
        int itemCount,
        int durationMs,
        String stderrExcerpt) {

    /** 一条命令的状态。 */
    public enum CommandStatus {
        /** 成功（退出码 0）且解析成功。 */
        OK("OK"),
        /** 执行失败（退出码非 0）。 */
        FAILED("FAILED"),
        /** **执行成功但输出解析不出条目**（格式变了）。 */
        UNPARSEABLE("UNPARSEABLE"),
        /** **没有被执行**（前一条就失败了，后面的被跳过）。 */
        SKIPPED("SKIPPED");

        private final String code;

        CommandStatus(String code) {
            this.code = code;
        }

        /**
         * 库层与接口的取值。
         *
         * @return 取值
         */
        public String code() {
            return code;
        }

        /**
         * 是否算「成功」（用于推出轮次状态）。
         *
         * <p>⚠️ 只有 {@code OK} 算成功 —— {@code UNPARSEABLE} <strong>不算</strong>
         * （它意味着这一类资源<strong>没有拿到</strong>）。
         *
         * @return {@code true} 仅当状态是 {@code OK}
         */
        public boolean isSuccess() {
            return this == OK;
        }
    }

    /** 失败的分类（**分类而不是原始报错**）。 */
    public enum FailureKind {
        /** 命令不存在（退出码 127）。 */
        NOT_INSTALLED("NOT_INSTALLED"),
        /** 权限不足。 */
        PERMISSION_DENIED("PERMISSION_DENIED"),
        /** Docker 守护进程没在跑。 */
        DAEMON_NOT_RUNNING("DAEMON_NOT_RUNNING"),
        /** 超时。 */
        TIMEOUT("TIMEOUT"),
        /** 其它。 */
        OTHER("OTHER");

        private final String code;

        FailureKind(String code) {
            this.code = code;
        }

        /**
         * 库层与接口的取值。
         *
         * @return 取值
         */
        public String code() {
            return code;
        }
    }
}
