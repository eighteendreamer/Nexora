package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 自然语言 → SQL 的提案（{@code 02} §4.4 —— <b>本模块唯一有演进的状态机</b>）。
 *
 * <h2>⚠️⚠️ {@link #requireExecutable()} 必须在<b>执行那一刻</b>再判一次</h2>
 * <p>「落库时校验通过」不等于「现在还能执行」：
 * <ul>
 *   <li>落库到执行之间可能过了很久（人去看了一眼才点）；</li>
 *   <li>更重要的是 —— <b>不信自己写的那条记录</b>：
 *       如果某天有人给 {@code validationPassed} 写了 {@code true}（bug / 手工改库），
 *       执行时再判一次是最后一道门。</li>
 * </ul>
 * → 与 M21「execute 时再判状态」同一纪律（`MEMORY.md` 2.2③：状态码证明不了「写对了哪一行」）。
 */
public final class SqlProposal {

    /** 自然语言长度上限（与库层 {@code VARCHAR(2000)} 一致）。 */
    public static final int MAX_NL_LENGTH = 2000;

    /** SQL 长度上限（与 {@code 02} §二 的 {@code SqlText} 一致）。 */
    public static final int MAX_SQL_LENGTH = 20_000;

    private final Long id;
    private final long tenantId;
    private final long connectionId;
    private final String naturalLanguage;
    private final String generatedSql;
    private final boolean validationPassed;
    private final String validationMessage;
    private final ProposalStatus status;
    private final Integer executedRows;
    private final long invocationId;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    @SuppressWarnings("ParameterNumber")
    private SqlProposal(
            Long id,
            long tenantId,
            long connectionId,
            String naturalLanguage,
            String generatedSql,
            boolean validationPassed,
            String validationMessage,
            ProposalStatus status,
            Integer executedRows,
            long invocationId,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.connectionId = connectionId;
        this.naturalLanguage = naturalLanguage;
        this.generatedSql = generatedSql;
        this.validationPassed = validationPassed;
        this.validationMessage = validationMessage;
        this.status = status;
        this.executedRows = executedRows;
        this.invocationId = invocationId;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建提案（未落库，状态 {@code PROPOSED}）。
     *
     * @param tenantId         租户
     * @param connectionId     M17 的连接标识
     * @param naturalLanguage  自然语言
     * @param generatedSql     模型生成的 SQL
     * @param validationPassed 本地只读校验结果
     * @param validationMessage 校验不通过的原因（通过时为 {@code null}）
     * @param invocationId     产生它的调用
     * @param now              时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static SqlProposal create(
            long tenantId,
            long connectionId,
            String naturalLanguage,
            String generatedSql,
            boolean validationPassed,
            String validationMessage,
            long invocationId,
            Instant now) {
        if (connectionId <= 0) {
            throw new NexoraException(AiErrorCode.AI_SQL_EXECUTION_FAILED, "必须指定数据库连接");
        }
        if (naturalLanguage == null || naturalLanguage.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "自然语言描述不能为空");
        }
        String nl = naturalLanguage.trim();
        if (nl.length() > MAX_NL_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_CONTEXT_TOO_LARGE, "自然语言描述最长 " + MAX_NL_LENGTH + " 字符");
        }
        if (generatedSql == null || generatedSql.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型没有生成 SQL");
        }
        String sql = generatedSql.trim();
        if (sql.length() > MAX_SQL_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "SQL 最长 " + MAX_SQL_LENGTH + " 字符");
        }
        // ⚠️ 校验不通过必须有原因（与库层 ck_ai_proposal_validation 同源）
        if (!validationPassed && (validationMessage == null || validationMessage.isBlank())) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "只读校验不通过时必须给出原因");
        }
        return new SqlProposal(
                null, tenantId, connectionId, nl, sql, validationPassed,
                validationPassed ? null : validationMessage.trim(), ProposalStatus.PROPOSED,
                null, invocationId, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id               标识
     * @param tenantId         租户
     * @param connectionId     连接
     * @param naturalLanguage  自然语言
     * @param generatedSql     SQL
     * @param validationPassed 校验结果
     * @param validationMessage 校验原因
     * @param status           状态
     * @param executedRows     行数
     * @param invocationId     调用
     * @param version          版本
     * @param createdAt        创建
     * @param updatedAt        更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static SqlProposal restore(
            Long id,
            long tenantId,
            long connectionId,
            String naturalLanguage,
            String generatedSql,
            boolean validationPassed,
            String validationMessage,
            ProposalStatus status,
            Integer executedRows,
            long invocationId,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new SqlProposal(
                id, tenantId, connectionId, naturalLanguage, generatedSql, validationPassed,
                validationMessage, status, executedRows, invocationId, version, createdAt, updatedAt);
    }

    /**
     * ⚠️ 执行前的**最终**判断（不信库里的 `validationPassed`，见类注释）。
     *
     * @throws NexoraException 状态不是 PROPOSED（409）/ 只读校验没过（400）
     */
    public void requireExecutable() {
        if (status != ProposalStatus.PROPOSED) {
            throw new NexoraException(
                    AiErrorCode.AI_ILLEGAL_TRANSITION,
                    "提案当前状态是 " + status + "，只有 PROPOSED 可以执行");
        }
        if (!validationPassed) {
            throw new NexoraException(
                    AiErrorCode.AI_SQL_NOT_READ_ONLY,
                    "该提案未通过只读校验：" + (validationMessage == null ? "（无原因）" : validationMessage));
        }
    }

    /**
     * 标记已执行。
     *
     * @param rows 返回行数
     * @param now  时间
     * @return 新实例
     */
    public SqlProposal markExecuted(int rows, Instant now) {
        status.requireTransitionTo(ProposalStatus.EXECUTED);
        if (rows < 0) {
            throw new NexoraException(AiErrorCode.AI_SQL_EXECUTION_FAILED, "返回行数不能为负");
        }
        return new SqlProposal(
                id, tenantId, connectionId, naturalLanguage, generatedSql, validationPassed,
                validationMessage, ProposalStatus.EXECUTED, rows, invocationId, version,
                createdAt, now);
    }

    /**
     * 标记执行失败（⚠️ 终态 —— 要重跑请重新生成提案）。
     *
     * @param now 时间
     * @return 新实例
     */
    public SqlProposal markFailed(Instant now) {
        status.requireTransitionTo(ProposalStatus.FAILED);
        return new SqlProposal(
                id, tenantId, connectionId, naturalLanguage, generatedSql, validationPassed,
                validationMessage, ProposalStatus.FAILED, null, invocationId, version,
                createdAt, now);
    }

    /**
     * 拒绝。
     *
     * @param now 时间
     * @return 新实例
     */
    public SqlProposal reject(Instant now) {
        status.requireTransitionTo(ProposalStatus.REJECTED);
        return new SqlProposal(
                id, tenantId, connectionId, naturalLanguage, generatedSql, validationPassed,
                validationMessage, ProposalStatus.REJECTED, null, invocationId, version,
                createdAt, now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 连接 */
    public long connectionId() {
        return connectionId;
    }

    /** @return 自然语言 */
    public String naturalLanguage() {
        return naturalLanguage;
    }

    /** @return SQL */
    public String generatedSql() {
        return generatedSql;
    }

    /** @return 校验是否通过 */
    public boolean validationPassed() {
        return validationPassed;
    }

    /** @return 校验原因（通过时为 null） */
    public String validationMessage() {
        return validationMessage;
    }

    /** @return 状态 */
    public ProposalStatus status() {
        return status;
    }

    /** @return 行数（未执行时为 null） */
    public Integer executedRows() {
        return executedRows;
    }

    /** @return 调用 */
    public long invocationId() {
        return invocationId;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
