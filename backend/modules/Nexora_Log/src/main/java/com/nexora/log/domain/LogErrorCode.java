package com.nexora.log.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Log 的错误码（{@code 04-api-contract.md} §四，**恰好 14 个**）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是平台级通用错误码（与 M12 同一判据）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— 请求本身不合法（形状非法 / 取值越界 / 正编不过）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（乐观锁 / 唯一约束）。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 四类情形<u>刻意不做成错误码</u>（{@code 04} §4.1）</h2>
 * <ol>
 *   <li><strong>Loki 不可达（检索）</strong> —— 返回 {@code 200 + degradations}
 *       （{@code impact = LOG_STORAGE_UNAVAILABLE}）：「日志存储挂了」是**世界的状态**，
 *       报 4xx/5xx 会让页面把「存储挂了」与「查询写错了」混起来；</li>
 *   <li><strong>采集失败</strong>（服务器不可达 / 无凭据 / 命令被拒 / 推库失败）——
 *       那是 {@code collect} 的 {@code success:false + failureKind}：
 *       「连不上」<strong>正是采集要测的东西</strong>（M12 探测的判据逐字）；</li>
 *   <li><strong>没有匹配的日志</strong> —— {@code 200 + lines: []}：「没有数据」是正常结果；</li>
 *   <li><strong>缺 {@code confirmed}</strong> —— 复用平台码 {@code CONFIRMATION_REQUIRED}（428），
 *       <strong>不新造</strong>（{@code MEMORY.md} 4.5）。</li>
 * </ol>
 */
public enum LogErrorCode implements NexoraError {

    // ── 日志源 ────────────────────────────────────────────────
    /** 源不存在（或不属于本租户 —— **刻意不区分**）。 */
    LOG_SOURCE_NOT_FOUND("LOG_SOURCE_NOT_FOUND", "日志源不存在", HttpStatus.NOT_FOUND),
    /** 同一服务器内源名重复（⚠️ **不是**租户内 —— 不同服务器的同名源是正常的）。 */
    LOG_SOURCE_NAME_DUPLICATE(
            "LOG_SOURCE_NAME_DUPLICATE", "同一服务器内已存在同名日志源", HttpStatus.CONFLICT),
    /** {@code kind} 与三个配置字段**不恰好匹配**（{@code 02} §3.2 不变式 1）。 */
    LOG_SOURCE_KIND_MISMATCH(
            "LOG_SOURCE_KIND_MISMATCH", "日志类型与配置字段不匹配（按类型恰好填一个）",
            HttpStatus.BAD_REQUEST),
    /** unit / 路径 / 容器名的**形状或字符集**非法（{@code 02} §3.3 的三个值对象）。 */
    LOG_SOURCE_TARGET_INVALID(
            "LOG_SOURCE_TARGET_INVALID", "日志源的目标参数非法", HttpStatus.BAD_REQUEST),
    /** 采集间隔越界（30–3600 秒）。 */
    LOG_SOURCE_INTERVAL_INVALID(
            "LOG_SOURCE_INTERVAL_INVALID", "采集间隔必须在 30 到 3600 秒之间",
            HttpStatus.BAD_REQUEST),
    /**
     * ⚠️ 请求试图**修改日志类型**（{@code kind}）。
     *
     * <p>{@code LogSource} 的类注释逐字：「{@code kind} 不可变 —— 换类型 = 新建源 + 停用旧的」。
     * ⚠️ 本码**从第一天就有**（不像 M12 是联调时补的）：M12 的教训是
     * 「接线层收下 {@code kind} 但静默忽略」会让「为什么改不了」变成谜，
     * 且会用**旧 kind** 校验新参数、报出**指向错误方向**的消息。
     */
    LOG_SOURCE_KIND_IMMUTABLE(
            "LOG_SOURCE_KIND_IMMUTABLE", "日志类型不可修改（请新建一条并停用旧的）",
            HttpStatus.BAD_REQUEST),

    // ── 日志规则 ──────────────────────────────────────────────
    /** 规则不存在（或不属于本租户）。 */
    LOG_RULE_NOT_FOUND("LOG_RULE_NOT_FOUND", "日志规则不存在", HttpStatus.NOT_FOUND),
    /** 租户内规则名重复（规则是**租户级**资产 —— 与源的「服务器内唯一」刻意不同）。 */
    LOG_RULE_NAME_DUPLICATE(
            "LOG_RULE_NAME_DUPLICATE", "已存在同名日志规则", HttpStatus.CONFLICT),
    /** {@code conditionKind} 与 {@code pattern} 不恰好匹配（{@code 02} §5.2 不变式 1）。 */
    LOG_RULE_CONDITION_MISMATCH(
            "LOG_RULE_CONDITION_MISMATCH", "条件类型与匹配模式不匹配（VOLUME 不需要模式）",
            HttpStatus.BAD_REQUEST),
    /**
     * 正则**编译不过**或超长（≤ 512）。
     *
     * <p>⚠️ 必须**在写入时**拒绝：存一个编译不过的正则 → 每次评估都抛异常 →
     * <strong>整个评估轮崩</strong>（其它规则被连坐），而错误现场离原因很远。
     */
    LOG_RULE_PATTERN_INVALID(
            "LOG_RULE_PATTERN_INVALID", "匹配模式非法（正则编译失败或超长）", HttpStatus.BAD_REQUEST),
    /** window / threshold / silence 越界（{@code 02} §5.2 的取值表）。 */
    LOG_RULE_PARAM_INVALID(
            "LOG_RULE_PARAM_INVALID", "规则参数越界（窗口 60–3600 秒 / 阈值 1–100000 / 冷却 0–1440 分）",
            HttpStatus.BAD_REQUEST),
    /** 渠道为空 / 重复 / 超长（⚠️ 「重复」库层**拦不住** —— 应用层是唯一防线）。 */
    LOG_RULE_CHANNEL_INVALID(
            "LOG_RULE_CHANNEL_INVALID", "通知渠道非法（不能为空、不能重复、单个不超过 16 字符）",
            HttpStatus.BAD_REQUEST),

    // ── 检索 ──────────────────────────────────────────────────
    /**
     * 检索参数非法。
     *
     * <p>⚠️ 与「夹紧」的分界（{@code 09} §3.4 的判据）：
     * <strong>用户可控的错 → 拒绝</strong>（超跨度 / {@code to < from} / 正则编不过）；
     * <strong>不可控的资源边界 → 夹紧</strong>（保留期外的 {@code from}、limit）。
     */
    LOG_QUERY_INVALID(
            "LOG_QUERY_INVALID", "查询参数非法（时间区间或条数上限）", HttpStatus.BAD_REQUEST),

    // ── 通用 ──────────────────────────────────────────────────
    /** 乐观锁冲突（源 / 规则的 {@code version} 过期）。 */
    LOG_VERSION_CONFLICT("LOG_VERSION_CONFLICT", "数据已被他人修改，请刷新后重试", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    LogErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
