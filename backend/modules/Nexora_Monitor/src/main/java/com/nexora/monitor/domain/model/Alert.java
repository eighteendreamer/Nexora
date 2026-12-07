package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 告警聚合根（{@code 02-domain-model.md} §五，**四态状态机**）。
 *
 * <h2>⚠️⚠️ {@code consecutiveBreaches} 是<u>持久证据</u>，不是内存计数</h2>
 * <p>「曾经离开过某个状态」<strong>不能只看当前状态</strong> —— 回退型状态机里它会
 * <strong>再次成立</strong>（M20 的 {@code recomputeStatus} 因此四个用例同时红，
 * {@code MEMORY.md} 5.10）。
 * 本模块的落点：{@code consecutiveBreaches} <strong>是列</strong> ——
 * 求值时<strong>读它、加它、写它</strong>。
 * ⚠️ <strong>不靠「状态 + 时间戳」推断</strong>：{@code firstBreachAt} 只能告诉你
 * 「第一次坏是什么时候」，<strong>不能</strong>告诉你「连续坏了多少次」（中间可能恢复过）。
 *
 * <h2>⚠️ 时间戳与状态必须<u>一致</u>（与库层 {@code ck_alert_state_shape} 同源）</h2>
 * <table border="1">
 *   <caption>状态 ⇔ 时间戳</caption>
 *   <tr><th>状态</th><th>{@code firstBreachAt}</th><th>{@code startedAt}</th>
 *       <th>{@code resolvedAt}</th></tr>
 *   <tr><td>{@code OK}</td><td>null</td><td>null</td><td>null</td></tr>
 *   <tr><td>{@code PENDING}</td><td><strong>非 null</strong></td><td>null</td><td>null</td></tr>
 *   <tr><td>{@code FIRING}</td><td><strong>非 null</strong></td><td><strong>非 null</strong></td>
 *       <td>null</td></tr>
 *   <tr><td>{@code RESOLVED}</td><td>—</td><td><strong>非 null</strong></td>
 *       <td><strong>非 null</strong></td></tr>
 * </table>
 * ⚠️ <strong>双向</strong>：{@code OK} 却带着 {@code firstBreachAt} 是<strong>自相矛盾</strong>的行，
 * 它会让「这条告警到底响过没有」<strong>没有唯一答案</strong>（{@code 03} §4.5 实测用例 ⑪）。
 *
 * <h2>⚠️ 「确认」与「静默」<u>刻意分开</u></h2>
 * <p>{@link #acknowledge} <strong>不</strong>改变通知行为，{@link #silence} 才改变 ——
 * 合成一个「已处理」会让「我看到了但还没修」<strong>静默地停止后续通知</strong>，
 * 而那正是<strong>漏掉告警</strong>的常见原因（{@code 04} §3.4）。
 */
public class Alert {

    /** 告警对象键上限，与库层 {@code subject_key varchar(64)} 一致。 */
    public static final int SUBJECT_KEY_MAX_LENGTH = 64;

    /** 静默期上限（分钟）—— 7 天。 */
    public static final int MAX_SILENCE_MINUTES = 7 * 24 * 60;

    /** 告警标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。<strong>不可变</strong>。 */
    private final long tenantId;

    /** 规则标识。<strong>不可变</strong>。 */
    private final long ruleId;

    /** 告警对象（{@code "server:12"} / {@code "probe:34"}）。<strong>不可变</strong>。 */
    private final String subjectKey;

    /** 当前状态。 */
    private AlertState state;

    /** ⚠️ <strong>已连续不满足的次数</strong>（持久证据）。 */
    private int consecutiveBreaches;

    /** 第一次不满足的时刻（进入 {@code PENDING} 时置位）。 */
    private Instant firstBreachAt;

    /** 触发时刻（进入 {@code FIRING} 时置位）。 */
    private Instant startedAt;

    /** 恢复时刻（进入 {@code RESOLVED} 时置位）。 */
    private Instant resolvedAt;

    /** 沉默期截止。 */
    private Instant silencedUntil;

    /** ⚠️ 上次<strong>成功通知</strong>的时刻（防重复通知的持久证据）。 */
    private Instant notifiedAt;

    /** 「我看到了」的时刻（⚠️ <strong>不</strong>改变通知行为）。 */
    private Instant acknowledgedAt;

    /** 「我看到了」的人。 */
    private String acknowledgedBy;

    /** 创建时刻 / 更新时刻。 */
    private final Instant createdAt;
    private Instant updatedAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一条告警（初始 {@code OK}）。
     *
     * @param tenantId   租户标识（&gt; 0）
     * @param ruleId     规则标识（&gt; 0）
     * @param subjectKey 告警对象键
     * @param now        时刻
     * @throws NexoraException 租户 / 规则非正，或对象键非法
     */
    public Alert(long tenantId, long ruleId, String subjectKey, Instant now) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_NOT_FOUND, "租户标识必须为正数，实际：" + tenantId);
        }
        if (ruleId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_NOT_FOUND, "规则标识必须为正数，实际：" + ruleId);
        }
        this.tenantId = tenantId;
        this.ruleId = ruleId;
        this.subjectKey = requireSubjectKey(subjectKey);
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedAt = now;
        this.state = AlertState.OK;
        this.consecutiveBreaches = 0;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原（仍然<strong>逐条重跑</strong>不变式）。
     *
     * @param id                  标识
     * @param tenantId            租户
     * @param ruleId              规则
     * @param subjectKey          对象键
     * @param state               状态
     * @param consecutiveBreaches 已连续不满足次数
     * @param firstBreachAt       首次不满足时刻
     * @param startedAt           触发时刻
     * @param resolvedAt          恢复时刻
     * @param silencedUntil       沉默截止
     * @param notifiedAt          上次成功通知时刻
     * @param acknowledgedAt      确认时刻
     * @param acknowledgedBy      确认人
     * @param createdAt           创建时刻
     * @param updatedAt           更新时刻
     * @param version             版本
     * @return 聚合
     */
    public static Alert restore(
            Long id,
            long tenantId,
            long ruleId,
            String subjectKey,
            AlertState state,
            int consecutiveBreaches,
            Instant firstBreachAt,
            Instant startedAt,
            Instant resolvedAt,
            Instant silencedUntil,
            Instant notifiedAt,
            Instant acknowledgedAt,
            String acknowledgedBy,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        Alert alert = new Alert(tenantId, ruleId, subjectKey, createdAt);
        alert.id = id;
        alert.state = Objects.requireNonNull(state, "状态不可为空");
        if (consecutiveBreaches < 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "已连续不满足次数不能为负：" + consecutiveBreaches);
        }
        alert.consecutiveBreaches = consecutiveBreaches;
        alert.firstBreachAt = firstBreachAt;
        alert.startedAt = startedAt;
        alert.resolvedAt = resolvedAt;
        alert.silencedUntil = silencedUntil;
        alert.notifiedAt = notifiedAt;
        alert.acknowledgedAt = acknowledgedAt;
        alert.acknowledgedBy = acknowledgedBy;
        alert.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        alert.version = version;
        alert.requireShapeConsistent();
        return alert;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 把状态机推进到目标状态，并同步时间戳与计数。
     *
     * <p>⚠️ <strong>校验与副作用<u>分开</u></strong>：先 {@link AlertState#requireTransitionTo}
     * （非法转换在这里抛，<strong>改任何字段之前</strong>），再改字段 ——
     * 否则一次失败的流转会留下<strong>半改</strong>的对象。
     *
     * <p>⚠️ <strong>「进入」与「自转换」要分开处理</strong>：
     * {@code PENDING → PENDING}（连续不满足的第 2..N−1 次）<strong>不能</strong>重置
     * {@code firstBreachAt}，也<strong>不能</strong>把计数清零 ——
     * 那是「把去抖窗口无限延长」的实现，而它<strong>不报错</strong>，只表现为「告警永远不响」。
     *
     * @param target               目标状态
     * @param nextConsecutiveBreaches 推进后的连续不满足次数
     * @param now                  时刻
     * @return <strong>是否发生了变化</strong>
     * @throws NexoraException 该转换非法，或计数与目标状态不自洽
     */
    public boolean transitionTo(AlertState target, int nextConsecutiveBreaches, Instant now) {
        AlertState from = this.state;
        from.requireTransitionTo(target);
        Objects.requireNonNull(now, "时刻不可为空");
        if (nextConsecutiveBreaches < 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "已连续不满足次数不能为负：" + nextConsecutiveBreaches);
        }
        switch (target) {
            case OK -> {
                this.firstBreachAt = null;
                this.startedAt = null;
                this.resolvedAt = null;
                this.consecutiveBreaches = 0;
            }
            case PENDING -> {
                // ⚠️ 只有**进入** PENDING 才置 firstBreachAt；
                //    自转换（第 2..N−1 次）必须保留它。
                if (from != AlertState.PENDING) {
                    this.firstBreachAt = now;
                }
                // ⚠️ 必须清掉 resolvedAt / startedAt —— 库层对 PENDING 的形状要求是
                //    「firstBreachAt 非空 且 startedAt 为空」，而 FIRING 还要求 resolvedAt 为空。
                this.startedAt = null;
                this.resolvedAt = null;
                this.consecutiveBreaches = nextConsecutiveBreaches;
            }
            case FIRING -> {
                // ⚠️ 自转换（沉默期内刷新）**不**重置 startedAt —— 那会让
                //    「故障持续了多久」被算成「刚刚开始」。
                if (from != AlertState.FIRING) {
                    this.startedAt = now;
                }
                this.resolvedAt = null;
                this.consecutiveBreaches = nextConsecutiveBreaches;
            }
            case RESOLVED -> {
                this.resolvedAt = now;
                this.consecutiveBreaches = 0;
            }
            default -> throw new IllegalStateException("未覆盖的状态：" + target);
        }
        this.state = target;
        this.updatedAt = now;
        requireShapeConsistent();
        return from != target;
    }

    /**
     * 记录一次「成功通知」（防重复通知的持久证据）。
     *
     * @param now 时刻
     */
    public void markNotified(Instant now) {
        this.notifiedAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedAt = now;
    }

    /**
     * 静默一段时间（{@link #acknowledge} <strong>不</strong>做这件事）。
     *
     * @param minutes 静默分钟数（0–10080）
     * @param now     时刻
     * @return 沉默期截止时刻
     * @throws NexoraException 分钟数越界
     */
    public Instant silence(int minutes, Instant now) {
        Objects.requireNonNull(now, "时刻不可为空");
        if (minutes < 0 || minutes > MAX_SILENCE_MINUTES) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "静默时长必须在 0 到 " + MAX_SILENCE_MINUTES + " 分钟之间，实际：" + minutes);
        }
        this.silencedUntil = now.plus(Duration.ofMinutes(minutes));
        this.updatedAt = now;
        return this.silencedUntil;
    }

    /**
     * 确认「我看到了」（⚠️ <strong>不</strong>改变通知行为）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @throws NexoraException 操作人为空
     */
    public void acknowledge(String operator, Instant now) {
        if (operator == null || operator.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID, "确认人不可为空");
        }
        this.acknowledgedAt = Objects.requireNonNull(now, "时刻不可为空");
        this.acknowledgedBy = operator;
        this.updatedAt = now;
    }

    /**
     * 当前是否处于沉默期。
     *
     * <p>⚠️ 这是「要不要发通知」的判据，<strong>不是</strong>「要不要推进状态机」的判据 ——
     * 沉默期内状态<strong>照常推进</strong>（否则沉默期结束时会漏掉中间的变化）。
     *
     * @param now 时刻
     * @return 在沉默期内返回 {@code true}
     */
    public boolean isSilenced(Instant now) {
        return silencedUntil != null && silencedUntil.isAfter(now);
    }

    /**
     * 校验「状态 ⇔ 时间戳」的一致性（与库层 {@code ck_alert_state_shape} 同源）。
     *
     * @throws NexoraException 不自洽
     */
    private void requireShapeConsistent() {
        boolean ok =
                switch (state) {
                    case OK -> firstBreachAt == null && startedAt == null && resolvedAt == null;
                    case PENDING -> firstBreachAt != null && startedAt == null && resolvedAt == null;
                    case FIRING -> firstBreachAt != null && startedAt != null && resolvedAt == null;
                    case RESOLVED -> startedAt != null && resolvedAt != null;
                };
        if (!ok) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "状态与时间戳不自洽：state=" + state + ", firstBreachAt=" + firstBreachAt
                            + ", startedAt=" + startedAt + ", resolvedAt=" + resolvedAt);
        }
        if (resolvedAt != null && startedAt != null && resolvedAt.isBefore(startedAt)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "恢复时刻不能早于触发时刻：" + resolvedAt + " < " + startedAt);
        }
    }

    /**
     * 校验告警对象键。
     *
     * @param subjectKey 对象键
     * @return 去空白后的对象键
     * @throws NexoraException 为空或超长
     */
    private static String requireSubjectKey(String subjectKey) {
        if (subjectKey == null || subjectKey.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_NOT_FOUND, "告警对象不可为空");
        }
        String trimmed = subjectKey.trim();
        if (trimmed.length() > SUBJECT_KEY_MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_NOT_FOUND,
                    "告警对象不能超过 " + SUBJECT_KEY_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 构造一个服务器维度的告警对象键。
     *
     * <p>⚠️ <strong>两种来源共用一个键空间</strong> —— 用前缀区分
     * （{@code 02} §5.3），否则 {@code serverId=34} 与 {@code probeId=34} 会撞在一起。
     *
     * @param serverId 服务器 id
     * @return 形如 {@code "server:12"}
     */
    public static String serverSubject(long serverId) {
        return "server:" + serverId;
    }

    /**
     * 构造带维度的服务器告警对象键（磁盘挂载点 / 网卡 / 块设备）。
     *
     * <p>维度为空时退化为 {@link #serverSubject(long)}；超长维度截断并附 8 位稳定十六进制哈希，
     * 保证始终不超过 {@link #SUBJECT_KEY_MAX_LENGTH} 且不同长路径不撞键。
     *
     * @param serverId  服务器 id
     * @param dimension 维度名（可为空）
     * @return 形如 {@code "server:12:/data"}
     */
    public static String serverSubject(long serverId, String dimension) {
        String base = serverSubject(serverId);
        if (dimension == null || dimension.isBlank()) {
            return base;
        }
        String raw = base + ":" + dimension.trim();
        if (raw.length() <= SUBJECT_KEY_MAX_LENGTH) {
            return raw;
        }
        String suffix = "#" + String.format("%08x", dimension.trim().hashCode());
        int prefixLen = SUBJECT_KEY_MAX_LENGTH - suffix.length();
        return raw.substring(0, prefixLen) + suffix;
    }

    /**
     * 构造一个探测维度的告警对象键。
     *
     * @param probeId 探测项 id
     * @return 形如 {@code "probe:34"}
     */
    public static String probeSubject(long probeId) {
        return "probe:" + probeId;
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 告警标识。
     *
     * @return 标识，新建时为 {@code null}
     */
    public Long id() {
        return id;
    }

    /**
     * 租户标识。
     *
     * @return 租户
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 规则标识。
     *
     * @return 规则
     */
    public long ruleId() {
        return ruleId;
    }

    /**
     * 告警对象键。
     *
     * @return 对象键
     */
    public String subjectKey() {
        return subjectKey;
    }

    /**
     * 当前状态。
     *
     * @return 状态
     */
    public AlertState state() {
        return state;
    }

    /**
     * ⚠️ 已连续不满足的次数（<strong>持久证据</strong>）。
     *
     * @return 次数
     */
    public int consecutiveBreaches() {
        return consecutiveBreaches;
    }

    /**
     * 首次不满足时刻。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant firstBreachAt() {
        return firstBreachAt;
    }

    /**
     * 触发时刻。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant startedAt() {
        return startedAt;
    }

    /**
     * 恢复时刻。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant resolvedAt() {
        return resolvedAt;
    }

    /**
     * 沉默期截止。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant silencedUntil() {
        return silencedUntil;
    }

    /**
     * 上次成功通知的时刻。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant notifiedAt() {
        return notifiedAt;
    }

    /**
     * 确认时刻。
     *
     * @return 时刻，可为 {@code null}
     */
    public Instant acknowledgedAt() {
        return acknowledgedAt;
    }

    /**
     * 确认人。
     *
     * @return 操作人，可为 {@code null}
     */
    public String acknowledgedBy() {
        return acknowledgedBy;
    }

    /**
     * 创建时刻。
     *
     * @return 时刻
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 更新时刻。
     *
     * @return 时刻
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }
}
