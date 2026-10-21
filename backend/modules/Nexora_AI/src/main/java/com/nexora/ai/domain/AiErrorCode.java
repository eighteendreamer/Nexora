package com.nexora.ai.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_AI 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 16 个**）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— 请求本身有问题（上下文太长 / SQL 不是只读 / 执行报错）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 停用 / 状态机 / 乐观锁）；</li>
 *   <li>{@code 429} —— <strong>本模块唯一的「你被限流了」</strong>（重试一定还是 429）；</li>
 *   <li>{@code 502} —— 上游坏了（稍后重试<strong>可能</strong>好）；</li>
 *   <li>{@code 504} —— 上游太慢（重试大概率还是慢，该减上下文）。</li>
 * </ul>
 *
 * <h2>⚠️ 三处「必须分开」的码（{@code 02} §五）</h2>
 * <ol>
 *   <li>{@link #AI_TIMEOUT} 与 {@link #AI_UPSTREAM_ERROR} —— 「慢」与「坏」的排查方向不同；</li>
 *   <li>{@link #AI_CONTEXT_TOO_LARGE} 与 {@link #AI_OUTPUT_INVALID} —— 「你送多了」与「模型答歪了」；</li>
 *   <li>{@link #AI_SQL_NOT_READ_ONLY} 与 {@link #AI_SQL_EXECUTION_FAILED} —— 「压根没发出去」与「发出去了但库报错」。</li>
 * </ol>
 *
 * <h2>⚠️ 不做成错误码的两件事</h2>
 * <ol>
 *   <li><strong>分析历史为空</strong> → {@code 200 + []}（{@code MEMORY.md} 4.5：正常但没数据）；</li>
 *   <li><strong>provider 一个都没配</strong> → 这是「平台没准备好」，做成 {@link #AI_PROVIDER_UNAVAILABLE}（502）
 *       而不是 404 —— 用户没写错任何东西。</li>
 * </ol>
 */
public enum AiErrorCode implements NexoraError {

    // ── Provider（4 码）───────────────────────────────────────
    /** provider 不存在。 */
    AI_PROVIDER_NOT_FOUND("AI_PROVIDER_NOT_FOUND", "模型配置不存在", HttpStatus.NOT_FOUND),
    /** code 重复。 */
    AI_PROVIDER_DUPLICATE("AI_PROVIDER_DUPLICATE", "已存在同 code 的模型配置", HttpStatus.CONFLICT),
    /** 停用后仍发起调用。 */
    AI_PROVIDER_DISABLED(
            "AI_PROVIDER_DISABLED", "该模型配置已停用（请启用或换一个）", HttpStatus.CONFLICT),
    /** ⚠️ 平台一个可用 provider 都没有 —— 用户改不了。 */
    AI_PROVIDER_UNAVAILABLE(
            "AI_PROVIDER_UNAVAILABLE", "平台尚未配置可用的模型（请联系平台管理员）",
            HttpStatus.BAD_GATEWAY),

    // ── 记录（3 码）───────────────────────────────────────────
    /** 调用记录不存在。 */
    AI_INVOCATION_NOT_FOUND(
            "AI_INVOCATION_NOT_FOUND", "调用记录不存在", HttpStatus.NOT_FOUND),
    /** 分析不存在。 */
    AI_ANALYSIS_NOT_FOUND("AI_ANALYSIS_NOT_FOUND", "分析结果不存在", HttpStatus.NOT_FOUND),
    /** 提案不存在。 */
    AI_SQL_PROPOSAL_NOT_FOUND(
            "AI_SQL_PROPOSAL_NOT_FOUND", "SQL 提案不存在", HttpStatus.NOT_FOUND),

    // ── 限流 / 输入（2 码）────────────────────────────────────
    /** ⚠️ 租户当日调用上限（重试一定还是 429）。 */
    AI_CALL_LIMIT_EXCEEDED(
            "AI_CALL_LIMIT_EXCEEDED", "今日 AI 调用次数已达上限（明天再来，或请管理员调整上限）",
            HttpStatus.TOO_MANY_REQUESTS),
    /** 上下文超过字符上限（⚠️ 不静默截断）。 */
    AI_CONTEXT_TOO_LARGE(
            "AI_CONTEXT_TOO_LARGE", "上下文太长（请删减后重试）", HttpStatus.BAD_REQUEST),

    // ── 上游（3 码）───────────────────────────────────────────
    /** 上游 5xx / 连接失败。 */
    AI_UPSTREAM_ERROR(
            "AI_UPSTREAM_ERROR", "模型服务暂时不可用（稍后重试）", HttpStatus.BAD_GATEWAY),
    /** 上游超时。 */
    AI_TIMEOUT("AI_TIMEOUT", "模型响应超时（可减少上下文或换更快的模型）",
            HttpStatus.GATEWAY_TIMEOUT),
    /** 模型输出不合 schema。 */
    AI_OUTPUT_INVALID(
            "AI_OUTPUT_INVALID", "模型返回的内容无法解析（可重试）", HttpStatus.BAD_GATEWAY),

    // ── SQL（2 码）────────────────────────────────────────────
    /** 只读校验不通过。 */
    AI_SQL_NOT_READ_ONLY(
            "AI_SQL_NOT_READ_ONLY", "只允许执行只读 SQL（SELECT / WITH / EXPLAIN）",
            HttpStatus.BAD_REQUEST),
    /** M17 执行报错。 */
    AI_SQL_EXECUTION_FAILED(
            "AI_SQL_EXECUTION_FAILED", "SQL 执行失败（语法 / 权限 / 超时，详见返回信息）",
            HttpStatus.BAD_REQUEST),

    // ── 通用（2 码）───────────────────────────────────────────
    /** 状态机拒绝（含自转换）。 */
    AI_ILLEGAL_TRANSITION(
            "AI_ILLEGAL_TRANSITION", "当前状态不允许这个操作", HttpStatus.CONFLICT),
    /** 乐观锁冲突。 */
    AI_VERSION_CONFLICT(
            "AI_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT);

    private final String code;

    private final String defaultMessage;

    private final HttpStatus httpStatus;

    AiErrorCode(String code, String defaultMessage, HttpStatus httpStatus) {
        this.code = code;
        this.defaultMessage = defaultMessage;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return defaultMessage;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
