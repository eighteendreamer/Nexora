package com.nexora.monitor.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Monitor 的错误码（{@code 04-api-contract.md} §四，**20 个**）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是<strong>平台级通用错误码</strong>，24 个模块的错误码堆进去会让 Core
 * 变成一个巨大的枚举垃圾桶（{@code AGENTS.md}：不把 Common 变成业务垃圾桶）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— 请求本身不合法（形状非法、区间非法、两个参数互斥）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（乐观锁 / 状态机不允许的流转 / 唯一约束）。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 两类情形<u>刻意不做成错误码</u>（{@code 04} §4.1）</h2>
 * <ol>
 *   <li><strong>探测连不上 / 超时 / DNS 失败</strong> —— 那是
 *       {@code ProbeResult.failureReason}，**不是错误码**：
 *       「连不上」正是探测<strong>要测的东西</strong>，不是「请求不合法」。
 *       ⚠️ 若做成 4xx，调用方<strong>分不清</strong>「我的请求有问题」与「目标不通」；</li>
 *   <li><strong>窗口内没有数据</strong> —— 返回 {@code points: []} 或 {@code avg: null}，
 *       **不报 404**：报 404 会让前端把它当成**异常**。</li>
 * </ol>
 *
 * <p>⚠️ <strong>不定义 {@code MONITOR_CONFIRMATION_REQUIRED}</strong>：
 * 平台已有同义的 {@code CONFIRMATION_REQUIRED}（{@code CommandSupport.requireConfirmed}
 * 抛的就是它），<strong>复用</strong>而不是新造（{@code MEMORY.md} 4.5）。
 */
public enum MonitorErrorCode implements NexoraError {

    // ── 探测项 ────────────────────────────────────────────────
    /** 探测项不存在（或不属于本租户）。 */
    MONITOR_PROBE_NOT_FOUND("MONITOR_PROBE_NOT_FOUND", "探测项不存在", HttpStatus.NOT_FOUND),
    /** 目标形状非法（URL 语法 / {@code host:port}）。 */
    MONITOR_PROBE_TARGET_INVALID(
            "MONITOR_PROBE_TARGET_INVALID", "探测目标格式非法", HttpStatus.BAD_REQUEST),
    /** 探测间隔不在 [10, 3600] 秒。 */
    MONITOR_PROBE_INTERVAL_INVALID(
            "MONITOR_PROBE_INTERVAL_INVALID", "探测间隔必须在 10 到 3600 秒之间", HttpStatus.BAD_REQUEST),
    /** ⚠️ 超时必须<strong>短于</strong>间隔，否则上一轮没结束下一轮就开始。 */
    MONITOR_PROBE_TIMEOUT_INVALID(
            "MONITOR_PROBE_TIMEOUT_INVALID", "超时必须短于探测间隔", HttpStatus.BAD_REQUEST),
    /** 连续失败阈值不在 [1, 10]。 */
    MONITOR_PROBE_THRESHOLD_INVALID(
            "MONITOR_PROBE_THRESHOLD_INVALID", "连续失败阈值必须在 1 到 10 之间", HttpStatus.BAD_REQUEST),
    /** ⚠️ {@code TCP} / {@code PORT} 探测**必须**有归属服务器（HTTP 可以没有）。 */
    MONITOR_PROBE_SERVER_REQUIRED(
            "MONITOR_PROBE_SERVER_REQUIRED", "该类型的探测必须指定服务器", HttpStatus.BAD_REQUEST),
    /** 同租户 + 同类型 + 同目标已存在。 */
    MONITOR_PROBE_TARGET_DUPLICATE(
            "MONITOR_PROBE_TARGET_DUPLICATE", "该探测目标已存在", HttpStatus.CONFLICT),
    /**
     * ⚠️ 目标解析到<strong>内网 / 回环 / 链路本地</strong>段（SSRF 防护）。
     *
     * <p>判定在 {@code com.nexora.core.common.net.OutboundAddressPolicy}
     * （{@code ROADMAP} §5.5 的 TD-12 上提后的<strong>唯一实现</strong>）。
     */
    MONITOR_PROBE_TARGET_BLOCKED(
            "MONITOR_PROBE_TARGET_BLOCKED", "探测目标解析到内网地址，已拒绝", HttpStatus.BAD_REQUEST),
    /**
     * ⚠️⚠️ 请求试图**修改探测类型**（{@code kind}）。
     *
     * <p>{@code Probe} 的类注释逐字：「{@code kind} 不可变 —— 要换类型 = 新建探测 + 停用旧的」。
     * ⚠️ 本码是 **2026-10-12 联调实测**补上的：此前接线层**收下 {@code kind} 但静默忽略**，
     * 且会用<strong>旧 kind</strong> 校验新 target，报出「探测 URL 语法非法」
     * 这种<strong>指向错误方向</strong>的消息（实测：HTTP→TCP 的编辑得到的就是它）。
     */
    MONITOR_PROBE_KIND_IMMUTABLE(
            "MONITOR_PROBE_KIND_IMMUTABLE", "探测类型不可修改", HttpStatus.BAD_REQUEST),

    // ── 服务器（容器监控的前置）────────────────────────────────
    /**
     * 服务器不存在（或不属于本租户）—— 容器指标端点的前置
     * （{@code 04-api-contract} §2.6，2026-10-12 随 D5 落地）。
     *
     * <p>⚠️ 与「指标」端点<strong>刻意不同</strong>（如实登记这处不一致）：
     * {@code metrics} / {@code latest} 对未知 {@code serverId} 返回<strong>空</strong>
     * （它们把问题转给 M10 的样本表，「没有样本」是合法结果）；
     * 而容器指标<strong>必须先取到服务器的 host</strong> 才能去抓 cAdvisor ——
     * 服务器不存在时<strong>连尝试都无法开始</strong>，因此是 404 而不是空列表。
     */
    MONITOR_SERVER_NOT_FOUND(
            "MONITOR_SERVER_NOT_FOUND", "服务器不存在或不属于本租户", HttpStatus.NOT_FOUND),

    // ── 告警规则 ──────────────────────────────────────────────
    /** 规则不存在（或不属于本租户）。 */
    MONITOR_RULE_NOT_FOUND("MONITOR_RULE_NOT_FOUND", "告警规则不存在", HttpStatus.NOT_FOUND),
    /** 规则名在租户内重复。 */
    MONITOR_RULE_NAME_DUPLICATE(
            "MONITOR_RULE_NAME_DUPLICATE", "规则名已存在", HttpStatus.CONFLICT),
    /**
     * ⚠️⚠️ {@code source} 与它的字段<strong>不恰好匹配</strong>
     * （{@code METRIC} 却带 {@code probeId}，或 {@code PROBE} 却带 {@code metricKind}）。
     */
    MONITOR_RULE_SOURCE_MISMATCH(
            "MONITOR_RULE_SOURCE_MISMATCH",
            "规则类型与它的条件字段不匹配",
            HttpStatus.BAD_REQUEST),
    /** 渠道为空 / 重复 / 取值不在 M20 的渠道枚举内。 */
    MONITOR_RULE_CHANNEL_INVALID(
            "MONITOR_RULE_CHANNEL_INVALID", "通知渠道非法（不能为空，也不能重复）",
            HttpStatus.BAD_REQUEST),
    /** 比较符与指标不相容（阈值型告警只有 {@code >} 与 {@code <} 有意义）。 */
    MONITOR_RULE_COMPARATOR_INVALID(
            "MONITOR_RULE_COMPARATOR_INVALID", "比较符与指标不相容", HttpStatus.BAD_REQUEST),
    /** 级别不在 {@code {WARNING, CRITICAL}}。 */
    MONITOR_SEVERITY_INVALID(
            "MONITOR_SEVERITY_INVALID", "告警级别非法", HttpStatus.BAD_REQUEST),

    // ── 告警 ──────────────────────────────────────────────────
    /** 告警不存在（或不属于本租户）。 */
    MONITOR_ALERT_NOT_FOUND("MONITOR_ALERT_NOT_FOUND", "告警不存在", HttpStatus.NOT_FOUND),
    /** 告警状态机不允许的流转（{@code 02} §5.2 的 4 条非法边）。 */
    MONITOR_ALERT_STATE_INVALID(
            "MONITOR_ALERT_STATE_INVALID", "告警状态不允许该流转", HttpStatus.CONFLICT),

    // ── 指标查询 ──────────────────────────────────────────────
    /** 指标未知 / {@code dimension} 不适用 / {@code maxPoints} 与 {@code granularity} 同时给 / 区间非法。 */
    MONITOR_METRIC_QUERY_INVALID(
            "MONITOR_METRIC_QUERY_INVALID", "指标查询参数非法", HttpStatus.BAD_REQUEST),

    // ── 通用 ──────────────────────────────────────────────────
    /** 乐观锁冲突。 */
    MONITOR_VERSION_CONFLICT(
            "MONITOR_VERSION_CONFLICT", "记录已被他人修改，请刷新后重试", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    MonitorErrorCode(String code, String message, HttpStatus httpStatus) {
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
