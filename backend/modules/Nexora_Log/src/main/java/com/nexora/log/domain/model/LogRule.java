package com.nexora.log.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 日志规则聚合根（{@code 02-domain-model.md} §五）—— 条件 + 阈值 + 冷却 + 渠道。
 *
 * <h2>⚠️ 不变式（全部在构造器与领域方法里强制）</h2>
 * <ol>
 *   <li>⚠️⚠️ <strong>{@code conditionKind} 与 {@code pattern} <u>恰好</u>匹配</strong>：
 *       {@code VOLUME} 必须没有 pattern；{@code KEYWORD}/{@code REGEX} 必须有；</li>
 *   <li>⚠️ <strong>{@code REGEX} 的 pattern 必须可编译</strong>（{@code Pattern.compile}）——
 *       存一个编译不过的正则 → 每次评估都抛异常 → <strong>整个评估轮崩</strong>（其它规则被连坐），
 *       而错误现场离原因很远。
 *       ⚠️ <strong>登记一处已知边界</strong>：Java 的校验**不等于 Loki 的 RE2 兼容**
 *       （lookaround / 反向引用在 Java 合法、在 RE2 非法）→ 评估服务对
 *       <strong>单条规则</strong>的查询失败要「记 WARN + 跳过」，<strong>不能连坐整轮</strong>；</li>
 *   <li>{@code pattern} 长度 ≤ 512（防正则回溯爆炸）；</li>
 *   <li>{@code windowSeconds} ∈ [60, 3600]（下限 = 评估周期）；</li>
 *   <li>{@code threshold} ∈ [1, 100000]；</li>
 *   <li>{@code silenceMinutes} ∈ [0, 1440]（{@code 0} = 持续期间<strong>不重发</strong>）；</li>
 *   <li>⚠️ <strong>{@code channels} 非空、去重</strong>（重复**被拒绝**而不是静默去重）——
 *       ⚠️ 「无重复」<strong>库层拦不住</strong>（PG 不允许 CHECK 里写子查询）→
 *       本构造器是<strong>唯一防线</strong>（{@code 03} §4.3 实测）。</li>
 * </ol>
 *
 * <h2>⚠️ KEYWORD 的大小写语义：<u>不敏感</u>（与检索页默认一致）</h2>
 * <p>检索页的 {@code caseSensitive} 默认 {@code false}（运维查日志的常态）；
 * 规则若默认敏感，会出现「页面上搜得到、规则却不响」——<strong>同一平台的同一词应有同一语义</strong>。
 * 需要严格区分大小写时用 {@code REGEX}（自写 {@code (?i)} 与否完全由用户控制）。
 */
public class LogRule {

    /** 规则名长度上限（与库层 {@code varchar(64)} 一致）。 */
    public static final int NAME_MAX_LENGTH = 64;

    /** pattern 长度上限（{@code 02} §5.2 不变式 3）。 */
    public static final int PATTERN_MAX_LENGTH = 512;

    /** 单个渠道的长度上限（与库层 {@code varchar(16)[]} 一致）。 */
    public static final int CHANNEL_MAX_LENGTH = 16;

    /** 窗口下限（秒）—— 评估周期。 */
    public static final int MIN_WINDOW_SECONDS = 60;

    /** 窗口上限（秒）。 */
    public static final int MAX_WINDOW_SECONDS = 3600;

    /** 阈值上限。 */
    public static final int MAX_THRESHOLD = 100000;

    /** 冷却上限（分钟）。 */
    public static final int MAX_SILENCE_MINUTES = 1440;

    private Long id;
    private final long tenantId;
    private String name;
    private final long sourceId;
    private ConditionKind conditionKind;
    private String pattern;
    private int windowSeconds;
    private int threshold;
    private AlertSeverity severity;
    private int silenceMinutes;
    private List<String> channels;
    private boolean enabled;
    private long version;
    private String createdBy;
    private Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /**
     * 新建（未持久化）。
     *
     * @param tenantId       租户标识
     * @param name           规则名
     * @param sourceId       盯的源（v1 一个）
     * @param conditionKind  条件类型
     * @param pattern        匹配模式（按 conditionKind 恰好匹配）
     * @param windowSeconds  回看窗口
     * @param threshold      窗口内命中 ≥ N 才告警
     * @param severity       级别
     * @param silenceMinutes 冷却（{@code 0} = 不重发）
     * @param channels       通知渠道
     * @param operator       创建人
     * @param now            当前时刻
     */
    @SuppressWarnings("ParameterNumber")
    public LogRule(
            long tenantId, String name, long sourceId, ConditionKind conditionKind, String pattern,
            int windowSeconds, int threshold, AlertSeverity severity, int silenceMinutes,
            List<String> channels, String operator, Instant now) {
        if (tenantId <= 0 || sourceId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "租户与源标识必须为正");
        }
        this.tenantId = tenantId;
        this.name = requireName(name);
        this.sourceId = sourceId;
        this.conditionKind = Objects.requireNonNull(conditionKind, "conditionKind");
        this.pattern = requirePatternShape(conditionKind, pattern);
        this.windowSeconds = requireWindow(windowSeconds);
        this.threshold = requireThreshold(threshold);
        this.severity = Objects.requireNonNull(severity, "severity");
        this.silenceMinutes = requireSilence(silenceMinutes);
        this.channels = requireChannels(channels);
        this.enabled = true;
        this.version = 0L;
        this.createdBy = operator;
        this.createdAt = now;
        this.updatedBy = operator;
        this.updatedAt = now;
    }

    /**
     * 从持久化恢复。
     *
     * @return 聚合（参数较多，逐项见字段表）
     */
    @SuppressWarnings("ParameterNumber")
    public static LogRule restore(
            Long id, long tenantId, String name, long sourceId, ConditionKind conditionKind,
            String pattern, int windowSeconds, int threshold, AlertSeverity severity,
            int silenceMinutes, List<String> channels, boolean enabled, long version,
            String createdBy, Instant createdAt, String updatedBy, Instant updatedAt) {
        LogRule rule = new LogRule(
                tenantId, name, sourceId, conditionKind, pattern, windowSeconds, threshold,
                severity, silenceMinutes, channels, createdBy, createdAt);
        rule.id = id;
        rule.enabled = enabled;
        rule.version = version;
        rule.updatedBy = updatedBy;
        rule.updatedAt = updatedAt;
        return rule;
    }

    /**
     * 改配置。
     *
     * <p>⚠️ {@code pattern} 的三种取值：{@code null} = <strong>不改</strong>；
     * 空串 = <strong>清空</strong>（配合把 {@code conditionKind} 改成 {@code VOLUME}）；
     * 非空 = 覆盖。
     *
     * @return 同上（参数较多）
     */
    @SuppressWarnings("ParameterNumber")
    public void update(
            String newName, ConditionKind newConditionKind, String newPattern, Integer newWindow,
            Integer newThreshold, AlertSeverity newSeverity, Integer newSilence,
            List<String> newChannels, Boolean newEnabled, String operator, Instant now) {
        if (newName != null) {
            this.name = requireName(newName);
        }
        if (newConditionKind != null || newPattern != null) {
            ConditionKind nextKind = newConditionKind != null ? newConditionKind : this.conditionKind;
            String nextPattern = newPattern != null ? newPattern : this.pattern;
            // ⚠️ 按**结果**校验「恰好匹配」：把 KEYWORD→VOLUME 但不给 pattern（=不改）
            //    会被这里拒掉 —— 这是对的：那个组合自相矛盾（无人在判什么）。
            String validated = requirePatternShape(nextKind, nextPattern);
            this.conditionKind = nextKind;
            this.pattern = validated;
        }
        if (newWindow != null) {
            this.windowSeconds = requireWindow(newWindow);
        }
        if (newThreshold != null) {
            this.threshold = requireThreshold(newThreshold);
        }
        if (newSeverity != null) {
            this.severity = Objects.requireNonNull(newSeverity, "severity");
        }
        if (newSilence != null) {
            this.silenceMinutes = requireSilence(newSilence);
        }
        if (newChannels != null) {
            this.channels = requireChannels(newChannels);
        }
        if (newEnabled != null) {
            this.enabled = newEnabled;
        }
        this.updatedBy = operator;
        this.updatedAt = now;
    }

    /**
     * 校验「条件类型与匹配模式恰好匹配」。
     *
     * @param kind    条件类型
     * @param pattern 模式
     * @return 规范化后的模式（{@code VOLUME} 为 {@code null}）
     * @throws NexoraException 不匹配（400 {@code LOG_RULE_CONDITION_MISMATCH}）
     *     或正则非法（400 {@code LOG_RULE_PATTERN_INVALID}）
     */
    public static String requirePatternShape(ConditionKind kind, String pattern) {
        boolean blank = pattern == null || pattern.isBlank();
        if (kind == ConditionKind.VOLUME) {
            if (!blank) {
                throw new NexoraException(
                        LogErrorCode.LOG_RULE_CONDITION_MISMATCH, "VOLUME 规则不能带匹配模式");
            }
            return null;
        }
        if (blank) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_CONDITION_MISMATCH,
                    kind + " 规则必须提供匹配模式");
        }
        String trimmed = pattern.trim();
        if (trimmed.length() > PATTERN_MAX_LENGTH) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_PATTERN_INVALID,
                    "匹配模式超长（最长 " + PATTERN_MAX_LENGTH + " 字符）");
        }
        if (kind == ConditionKind.REGEX) {
            try {
                Pattern.compile(trimmed);
            } catch (PatternSyntaxException ex) {
                throw new NexoraException(
                        LogErrorCode.LOG_RULE_PATTERN_INVALID,
                        "正则编译失败：" + ex.getDescription());
            }
        }
        return trimmed;
    }

    /**
     * 校验并规范化规则名。
     *
     * @param name 名字
     * @return 去空白后的名字
     */
    private static String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || trimmed.length() > NAME_MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "规则名称不能为空且不超过 " + NAME_MAX_LENGTH + " 字符");
        }
        return trimmed;
    }

    private static int requireWindow(int seconds) {
        if (seconds < MIN_WINDOW_SECONDS || seconds > MAX_WINDOW_SECONDS) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_PARAM_INVALID,
                    "回看窗口必须在 " + MIN_WINDOW_SECONDS + " 到 " + MAX_WINDOW_SECONDS + " 秒之间");
        }
        return seconds;
    }

    private static int requireThreshold(int threshold) {
        if (threshold < 1 || threshold > MAX_THRESHOLD) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_PARAM_INVALID, "阈值必须在 1 到 " + MAX_THRESHOLD + " 之间");
        }
        return threshold;
    }

    private static int requireSilence(int minutes) {
        if (minutes < 0 || minutes > MAX_SILENCE_MINUTES) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_PARAM_INVALID,
                    "冷却必须在 0 到 " + MAX_SILENCE_MINUTES + " 分钟之间");
        }
        return minutes;
    }

    /**
     * 校验并规范化渠道（非空、**拒绝重复**、单个 ≤ 16、去除空白）。
     *
     * @param channels 渠道
     * @return 规范化后的列表（保持输入顺序）
     */
    private static List<String> requireChannels(List<String> channels) {
        if (channels == null || channels.isEmpty()) {
            throw new NexoraException(LogErrorCode.LOG_RULE_CHANNEL_INVALID, "通知渠道不能为空");
        }
        List<String> normalized = new ArrayList<>(channels.size());
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String channel : channels) {
            String trimmed = channel == null ? "" : channel.trim();
            if (trimmed.isEmpty() || trimmed.length() > CHANNEL_MAX_LENGTH) {
                throw new NexoraException(
                        LogErrorCode.LOG_RULE_CHANNEL_INVALID,
                        "渠道不能为空且单个不超过 " + CHANNEL_MAX_LENGTH + " 字符：" + channel);
            }
            if (!seen.add(trimmed)) {
                // ⚠️ 拒绝而不是静默去重：静默去重会让「我明明配了两个」变成查不出的行为差异。
                throw new NexoraException(
                        LogErrorCode.LOG_RULE_CHANNEL_INVALID, "渠道重复：" + trimmed);
            }
            normalized.add(trimmed);
        }
        return normalized;
    }

    // ── 只读访问 ──────────────────────────────────────────────

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 规则名 */
    public String name() {
        return name;
    }

    /** @return 盯的源 */
    public long sourceId() {
        return sourceId;
    }

    /** @return 条件类型 */
    public ConditionKind conditionKind() {
        return conditionKind;
    }

    /** @return 匹配模式（{@code VOLUME} 时为 {@code null}） */
    public String pattern() {
        return pattern;
    }

    /** @return 回看窗口（秒） */
    public int windowSeconds() {
        return windowSeconds;
    }

    /** @return 阈值 */
    public int threshold() {
        return threshold;
    }

    /** @return 级别 */
    public AlertSeverity severity() {
        return severity;
    }

    /** @return 冷却（分钟） */
    public int silenceMinutes() {
        return silenceMinutes;
    }

    /** @return 渠道 */
    public List<String> channels() {
        return List.copyOf(channels);
    }

    /** @return 是否启用 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 创建时刻 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 更新时刻 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
