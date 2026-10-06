package com.nexora.server.domain.service;

/**
 * 一次命令判定的结果（{@code 01-module-design.md} D4）。
 *
 * <h2>⚠️ 它<u>不</u>含「脱敏摘要」</h2>
 * <p>摘要（{@code CommandText.digest()}）与整条的 SHA-256 由<strong>调用方</strong>
 * 在需要时取（审计 / 命令日志 / 403 响应）。
 * 本记录只回答<strong>「命中哪条规则、怎么处置」</strong>这一个问题 ——
 * 把摘要塞进来会让「判定」与「记录」两个关注点混在一起，
 * 而它们的调用时机不同（判定在<u>执行前</u>，摘要在<u>执行前后都要</u>）。
 *
 * @param ruleId 命中的规则标识；<strong>未命中任何规则时为 {@code null}</strong>
 * @param mode   处置模式
 * @param reason 说明（未命中时是兜底说明）
 */
public record CommandDecision(String ruleId, PolicyMode mode, String reason) {

    /**
     * 是否被直接拒绝。
     *
     * @return {@code true} 表示 {@code DENY}
     */
    public boolean denied() {
        return mode == PolicyMode.DENY;
    }

    /**
     * 是否需要二次确认。
     *
     * @return {@code true} 表示 {@code CONFIRM}
     */
    public boolean needsConfirmation() {
        return mode == PolicyMode.CONFIRM;
    }

    /**
     * 是否放行。
     *
     * @return {@code true} 表示 {@code ALLOW}
     */
    public boolean allowed() {
        return mode == PolicyMode.ALLOW;
    }

    /**
     * 是否命中了某条规则（用于「未命中」与「命中 ALLOW 规则」的区分）。
     *
     * @return {@code true} 表示命中了一条具名规则
     */
    public boolean matched() {
        return ruleId != null;
    }
}
