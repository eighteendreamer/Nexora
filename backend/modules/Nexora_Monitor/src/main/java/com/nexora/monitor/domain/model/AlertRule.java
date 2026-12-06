package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 告警规则聚合根（{@code 02-domain-model.md} §四）。
 *
 * <h2>⚠️⚠️ 不变式 1：{@code source} 与它的字段必须<u>恰好</u>匹配</h2>
 * <p>{@code METRIC} ⇔ 有 {@code metricKind}/{@code comparator}/{@code threshold}
 * 且<strong>没有</strong> {@code probeId}；{@code PROBE} ⇔ 反之。
 * 两者都填或都不填会让「这条规则到底在判什么」<strong>没有唯一答案</strong> ——
 * 而它<strong>不报错</strong>，只表现为「告警有时响有时不响」。
 *
 * <h2>⚠️⚠️ 不变式 2：{@code channels} 非空且去重 —— <u>只能</u>在领域层守</h2>
 * <p>PG <strong>不允许</strong>在 CHECK 里写子查询（实测报
 * {@code cannot use subquery in check constraint}），因此库层<strong>写不出</strong>
 * 「数组里没有重复」这条约束（{@code MEMORY.md} 3.6 第 ① 条）。
 * 重复渠道会让同一条告警<strong>发两次</strong>（与 M20 的渠道重复同一族）。
 * → <strong>库层只守「非空」，去重由本构造器 + 一条守卫测试守。</strong>
 *
 * <h2>⚠️ 渠道取值是<u>不透明字符串</u>，不是本模块的枚举</h2>
 * <p>{@code 02} §六 写「复用 M20 的渠道枚举」，而实测 M20 的
 * {@code NotificationChannel} 在 {@code domain/model} 包（<strong>不在 api 包</strong>），
 * 且 M20 的对外契约 {@code NotificationRequest.channels} <strong>刻意用裸
 * {@code List<String>}</strong>。
 * → 本模块<strong>不 import M20 的 domain 类型</strong>（{@code AGENTS.md} 硬约束），
 * 也<strong>不自造</strong>一份渠道封闭集（那会是同一规则的<strong>第二份实现</strong>）。
 * 取值合法性由 M20 在<strong>投递时</strong>判（它的 {@code parse} 会拒）。
 * ⚠️ <strong>已登记回写</strong>：{@code 04} §四 的第 12 号错误码描述因此收窄为「为空 / 重复」。
 *
 * <h2>⚠️ 「比较符与指标相容」这条不变式<u>由类型系统保证</u></h2>
 * <p>{@code 02} §4.2 第 2 条的理由逐字是「阈值型告警只有 {@code >} / {@code <} 两种有意义」
 * —— 而 {@link Comparator} <strong>只有</strong>这两个取值，因此它<strong>已经在类型上成立</strong>。
 * 剩下的只有「用户传了 {@code !=}」这一种失败，那是<strong>解析层</strong>的
 * {@code MONITOR_RULE_COMPARATOR_INVALID}（与 {@code severity} 同一形态）。
 */
public class AlertRule {

    /** 规则名上限，与库层 {@code name varchar(128)} 一致。 */
    public static final int NAME_MAX_LENGTH = 128;

    /** Runbook 链接上限，与库层 {@code runbook_url varchar(512)} 一致。 */
    public static final int RUNBOOK_URL_MAX_LENGTH = 512;

    /** 连续不满足次数下限（0 次去抖 = 不去抖，那应该显式写 1）。 */
    public static final int MIN_CONSECUTIVE_BREACHES = 1;

    /** 告警标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。<strong>不可变</strong>。 */
    private final long tenantId;

    /** 规则名（租户内唯一，库层 {@code uk_rule_name}）。 */
    private String name;

    /** 触发来源。<strong>不可变</strong> —— 换来源等于换一条规则。 */
    private final AlertSource source;

    /** 指标（仅 {@code METRIC}）。 */
    private MetricKind metricKind;

    /** 比较符（仅 {@code METRIC}）。 */
    private Comparator comparator;

    /** 阈值（仅 {@code METRIC}）。 */
    private BigDecimal threshold;

    /** 探测项（仅 {@code PROBE}）。 */
    private Long probeId;

    /** 指定生效服务器（仅 {@code METRIC} 可选；{@code null} 表示全部服务器）。 */
    private Long serverId;

    /** 应急处置手册链接（可选）。 */
    private String runbookUrl;

    /** 连续 N 次满足才 {@code FIRING}（去抖）。 */
    private int consecutiveBreaches;

    /** 级别。 */
    private AlertSeverity severity;

    /** 沉默期（分钟），0 = 不沉默。 */
    private int silenceMinutes;

    /** 通知渠道（<strong>归一化后</strong>的不透明字符串）。 */
    private List<String> channels;

    /** 是否启用。 */
    private boolean enabled;

    /** 创建人 / 创建时刻 / 更新人 / 更新时刻。 */
    private final String createdBy;
    private final Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一条指标阈值规则。
     *
     * @param tenantId            租户标识（&gt; 0）
     * @param name                规则名
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param consecutiveBreaches 连续 N 次满足才触发
     * @param severity            级别
     * @param silenceMinutes      沉默期（分钟）
     * @param channels            通知渠道
     * @param operator            操作人
     * @param now                 时刻
     * @throws NexoraException 任一不变式不成立
     */
    public AlertRule(
            long tenantId,
            String name,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        this(
                tenantId,
                name,
                metricKind,
                comparator,
                threshold,
                null,
                null,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                operator,
                now);
    }

    /**
     * 新建一条指标阈值规则（支持指定服务器范围与 Runbook 链接）。
     *
     * @param tenantId            租户标识（&gt; 0）
     * @param name                规则名
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param serverId            指定生效服务器，{@code null} 表示全部服务器
     * @param runbookUrl          Runbook 链接，可为 {@code null}
     * @param consecutiveBreaches 连续 N 次满足才触发
     * @param severity            级别
     * @param silenceMinutes      沉默期（分钟）
     * @param channels            通知渠道
     * @param operator            操作人
     * @param now                 时刻
     */
    public AlertRule(
            long tenantId,
            String name,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long serverId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        this(
                tenantId,
                name,
                AlertSource.METRIC,
                metricKind,
                comparator,
                threshold,
                null,
                serverId,
                runbookUrl,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                operator,
                now);
    }

    /**
     * 新建一条探测失败规则。
     *
     * @param tenantId            租户标识（&gt; 0）
     * @param name                规则名
     * @param probeId             探测项
     * @param consecutiveBreaches 连续 N 次失败才触发
     * @param severity            级别
     * @param silenceMinutes      沉默期（分钟）
     * @param channels            通知渠道
     * @param operator            操作人
     * @param now                 时刻
     * @throws NexoraException 任一不变式不成立
     */
    public AlertRule(
            long tenantId,
            String name,
            // ⚠️⚠️ 必须是**装箱** `Long`（2026-10-22 实测）：写成 `long` 时，
            //    调用方传 null 会在**调用点**抛 NPE → 500，
            //    而「PROBE 规则必须绑定探测项」这条不变式在 `applyConditions` 里**根本没机会执行**。
            //    装箱之后 null 能传进去，由领域层抛 MONITOR_RULE_SOURCE_MISMATCH（**400**）。
            Long probeId,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        this(
                tenantId,
                name,
                probeId,
                null,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                operator,
                now);
    }

    /**
     * 新建一条探测失败规则（支持 Runbook 链接）。
     *
     * @param tenantId            租户标识（&gt; 0）
     * @param name                规则名
     * @param probeId             探测项
     * @param runbookUrl          Runbook 链接，可为 {@code null}
     * @param consecutiveBreaches 连续 N 次失败才触发
     * @param severity            级别
     * @param silenceMinutes      沉默期（分钟）
     * @param channels            通知渠道
     * @param operator            操作人
     * @param now                 时刻
     */
    public AlertRule(
            long tenantId,
            String name,
            Long probeId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        this(
                tenantId,
                name,
                AlertSource.PROBE,
                null,
                null,
                null,
                probeId,
                null,
                runbookUrl,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                operator,
                now);
    }

    /**
     * 全字段构造（<strong>唯一</strong>的校验入口）。
     *
     * @param tenantId            租户
     * @param name                规则名
     * @param source              来源
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param probeId             探测项
     * @param serverId            指定服务器
     * @param runbookUrl          Runbook 链接
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     * @param operator            操作人
     * @param now                 时刻
     */
    private AlertRule(
            long tenantId,
            String name,
            AlertSource source,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            Long serverId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.source = Objects.requireNonNull(source, "触发来源不可为空");
        this.createdBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedBy = operator;
        this.updatedAt = now;
        this.enabled = true;
        this.version = 0L;
        applyConditions(
                name,
                metricKind,
                comparator,
                threshold,
                probeId,
                serverId,
                runbookUrl,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels);
    }

    /**
     * 从持久化状态还原（仍然<strong>逐条重跑</strong>不变式）。
     *
     * @param id                  标识
     * @param tenantId            租户
     * @param name                规则名
     * @param source              来源
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param probeId             探测项
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     * @param enabled             是否启用
     * @param createdBy           创建人
     * @param createdAt           创建时刻
     * @param updatedBy           更新人
     * @param updatedAt           更新时刻
     * @param version             版本
     * @return 聚合
     */
    public static AlertRule restore(
            Long id,
            long tenantId,
            String name,
            AlertSource source,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        return restore(
                id,
                tenantId,
                name,
                source,
                metricKind,
                comparator,
                threshold,
                probeId,
                null,
                null,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                enabled,
                createdBy,
                createdAt,
                updatedBy,
                updatedAt,
                version);
    }

    /**
     * 从持久化状态还原（含生效范围与 Runbook 链接）。
     *
     * @param id                  标识
     * @param tenantId            租户
     * @param name                规则名
     * @param source              来源
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param probeId             探测项
     * @param serverId            指定服务器
     * @param runbookUrl          Runbook 链接
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     * @param enabled             是否启用
     * @param createdBy           创建人
     * @param createdAt           创建时刻
     * @param updatedBy           更新人
     * @param updatedAt           更新时刻
     * @param version             版本
     * @return 聚合
     */
    public static AlertRule restore(
            Long id,
            long tenantId,
            String name,
            AlertSource source,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            Long serverId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        AlertRule rule =
                new AlertRule(
                        tenantId,
                        name,
                        source,
                        metricKind,
                        comparator,
                        threshold,
                        probeId,
                        serverId,
                        runbookUrl,
                        consecutiveBreaches,
                        severity,
                        silenceMinutes,
                        channels,
                        createdBy,
                        createdAt);
        rule.id = id;
        rule.enabled = enabled;
        rule.updatedBy = updatedBy;
        rule.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        rule.version = version;
        return rule;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新可编辑字段（{@code source} 不在其中 —— 换来源等于换一条规则）。
     *
     * <p>⚠️ 参数按<strong>来源</strong>分两组：{@code METRIC} 规则用前三项，
     * {@code PROBE} 规则用 {@code probeId}。调用方按 {@link #source()} 决定传什么。
     *
     * @param name                规则名
     * @param metricKind          指标（{@code METRIC}）
     * @param comparator          比较符（{@code METRIC}）
     * @param threshold           阈值（{@code METRIC}）
     * @param probeId             探测项（{@code PROBE}）
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     * @param operator            操作人
     * @param now                 时刻
     * @throws NexoraException 任一不变式不成立
     */
    public void update(
            String name,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        update(
                name,
                metricKind,
                comparator,
                threshold,
                probeId,
                this.serverId,
                this.runbookUrl,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels,
                operator,
                now);
    }

    /**
     * 更新可编辑字段（含指定服务器与 Runbook 链接）。
     *
     * @param name                规则名
     * @param metricKind          指标（{@code METRIC}）
     * @param comparator          比较符（{@code METRIC}）
     * @param threshold           阈值（{@code METRIC}）
     * @param probeId             探测项（{@code PROBE}）
     * @param serverId            指定生效服务器（仅 {@code METRIC} 可选）
     * @param runbookUrl          Runbook 链接（可选）
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     * @param operator            操作人
     * @param now                 时刻
     */
    public void update(
            String name,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            Long serverId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            String operator,
            Instant now) {
        applyConditions(
                name,
                metricKind,
                comparator,
                threshold,
                probeId,
                serverId,
                runbookUrl,
                consecutiveBreaches,
                severity,
                silenceMinutes,
                channels);
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
    }

    /**
     * 停用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean disable(String operator, Instant now) {
        if (!enabled) {
            return false;
        }
        this.enabled = false;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 启用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean enable(String operator, Instant now) {
        if (enabled) {
            return false;
        }
        this.enabled = true;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 全部条件的<strong>唯一</strong>校验入口（构造器与 {@link #update} 共用）。
     *
     * @param name                规则名
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param probeId             探测项
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            渠道
     */
    private void applyConditions(
            String name,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            Long serverId,
            String runbookUrl,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels) {
        this.name = requireName(name);
        // ⚠️⚠️ 不变式 1：**恰好**匹配 —— 两个方向都查。
        //    只查一个方向会让「PROBE 规则带着 metricKind」通过。
        boolean metricShaped =
                metricKind != null && comparator != null && threshold != null && probeId == null;
        boolean probeShaped =
                metricKind == null && comparator == null && threshold == null && probeId != null;
        boolean matches = (source == AlertSource.METRIC) ? metricShaped : probeShaped;
        if (!matches) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    source + " 规则的条件字段不匹配：metricKind=" + metricKind
                            + ", comparator=" + comparator + ", threshold=" + threshold
                            + ", probeId=" + probeId);
        }
        if (probeId != null && probeId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH, "探测项必须为正数：" + probeId);
        }
        if (serverId != null && source == AlertSource.PROBE) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    "探测规则已绑定探测项，不可再指定生效服务器");
        }
        if (serverId != null && serverId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    "指定生效服务器必须为正数：" + serverId);
        }
        // ⚠️⚠️ **需要维度的指标不能用在告警规则上**（2026-10-12 补，堵一个**静默失效**）
        //
        // 告警的**对象键**只有两种形态（`02` §5.3）：`server:<id>` / `probe:<id>` ——
        // ⚠️ **它<u>装不下</u>「哪一条维度」**（挂载点 / 网卡 / 设备）。
        //
        // 于是「磁盘 /data 用量 > 90%」这样的规则**根本表达不出来**：
        // 求值时只能拿到「这台服务器的磁盘用量」，而它有**多条**（每个挂载点一条）。
        //
        // ⚠️ 若**不拦**，这条规则会被正常创建，然后**永远求不出结果**（停在「未知」）——
        // 而**不报错**。运维会以为「它在盯着磁盘」，直到磁盘满了才发现。
        // **判据：一个「永远不会触发」的规则必须在<u>创建时</u>就被拒，而不是静默地存在。**
        if (metricKind != null && metricKind.needsDimension()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    metricKind + " 是按维度（挂载点 / 网卡 / 设备）细分的指标，"
                            + "而告警对象只能表达「一台服务器」—— 请改用不按维度细分的指标");
        }
        if (consecutiveBreaches < MIN_CONSECUTIVE_BREACHES) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    "连续触发次数至少为 " + MIN_CONSECUTIVE_BREACHES + "，实际：" + consecutiveBreaches);
        }
        if (severity == null) {
            // ⚠️ 用带错误码的异常，**不是** Objects.requireNonNull ——
            //    后者抛 NPE，会被通用异常处理器变成 **500**
            //    （MEMORY.md 4.6：客户端错误报成「服务器内部错误」会污染 5xx 告警）。
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_SEVERITY_INVALID, "告警级别不可为空");
        }
        this.severity = severity;
        if (silenceMinutes < 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH, "沉默期不能为负：" + silenceMinutes);
        }
        this.metricKind = metricKind;
        this.comparator = comparator;
        this.threshold = threshold;
        this.probeId = probeId;
        this.serverId = serverId;
        this.runbookUrl = normalizeRunbookUrl(runbookUrl);
        this.consecutiveBreaches = consecutiveBreaches;
        this.silenceMinutes = silenceMinutes;
        this.channels = normalizeChannels(channels);
    }

    /**
     * 归一化 Runbook 链接。
     *
     * @param raw 原始链接
     * @return 去空白后的链接，空串返 {@code null}
     */
    private static String normalizeRunbookUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > RUNBOOK_URL_MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_SOURCE_MISMATCH,
                    "Runbook 链接不能超过 " + RUNBOOK_URL_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 归一化渠道并<strong>去重</strong>（{@code 02} §4.2 第 3 条）。
     *
     * <p>⚠️ 归一化（trim + 大写）是去重的<strong>前提</strong> ——
     * 否则 {@code ["email", "EMAIL"]} 会被当成两个不同的渠道，
     * 而 M20 侧看到的是同一个 → <strong>同一条告警发两次</strong>。
     *
     * @param raw 原始渠道清单
     * @return 归一化且去重后的<strong>不可变</strong>清单
     * @throws NexoraException 为空 / 含空白项
     */
    private static List<String> normalizeChannels(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_CHANNEL_INVALID, "通知渠道不能为空");
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String channel : raw) {
            if (channel == null || channel.isBlank()) {
                throw new NexoraException(
                        MonitorErrorCode.MONITOR_RULE_CHANNEL_INVALID, "通知渠道不能含空白项");
            }
            distinct.add(channel.trim().toUpperCase(Locale.ROOT));
        }
        if (distinct.size() != raw.size()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_CHANNEL_INVALID,
                    "通知渠道不能重复（重复会让同一条告警发两次）：" + raw);
        }
        // ⚠️ 用不可变副本：库层是数组列，调用方之后改原 List 不该影响本聚合。
        return List.copyOf(new ArrayList<>(distinct));
    }

    /**
     * 校验规则名。
     *
     * @param name 规则名
     * @return 去空白后的规则名
     * @throws NexoraException 为空或超长
     */
    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_NAME_DUPLICATE, "规则名不可为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > NAME_MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_NAME_DUPLICATE,
                    "规则名不能超过 " + NAME_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 校验租户。
     *
     * @param tenantId 租户
     * @throws NexoraException 非正
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_NOT_FOUND, "租户标识必须为正数，实际：" + tenantId);
        }
    }

    /**
     * 判定一次<strong>探测</strong>结果是否满足本规则。
     *
     * <p>⚠️ 只有 {@code PROBE} 规则可以调用 —— {@code METRIC} 规则的判定走
     * {@code MetricValue} + {@link Comparator}（值可能是「未知」）。
     *
     * @param probeFailed 本次探测是否失败
     * @return 满足返回 {@code true}
     * @throws IllegalStateException 对 {@code METRIC} 规则调用
     */
    public boolean satisfiedByProbe(boolean probeFailed) {
        if (source != AlertSource.PROBE) {
            throw new IllegalStateException("只有 PROBE 规则可以用探测结果判定");
        }
        return probeFailed;
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 规则标识。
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
     * 规则名。
     *
     * @return 规则名
     */
    public String name() {
        return name;
    }

    /**
     * 触发来源。
     *
     * @return 来源
     */
    public AlertSource source() {
        return source;
    }

    /**
     * 指标。
     *
     * @return 指标，{@code PROBE} 规则时为 {@code null}
     */
    public MetricKind metricKind() {
        return metricKind;
    }

    /**
     * 比较符。
     *
     * @return 比较符，{@code PROBE} 规则时为 {@code null}
     */
    public Comparator comparator() {
        return comparator;
    }

    /**
     * 阈值。
     *
     * @return 阈值，{@code PROBE} 规则时为 {@code null}
     */
    public BigDecimal threshold() {
        return threshold;
    }

    /**
     * 探测项。
     *
     * @return 探测项 id，{@code METRIC} 规则时为 {@code null}
     */
    public Long probeId() {
        return probeId;
    }

    /**
     * 指定生效服务器。
     *
     * @return 服务器 id，{@code null} 表示全部服务器
     */
    public Long serverId() {
        return serverId;
    }

    /**
     * 应急处置手册链接。
     *
     * @return Runbook 链接，可为 {@code null}
     */
    public String runbookUrl() {
        return runbookUrl;
    }

    /**
     * 去抖次数。
     *
     * @return 连续 N 次满足才触发
     */
    public int consecutiveBreaches() {
        return consecutiveBreaches;
    }

    /**
     * 级别。
     *
     * @return 级别
     */
    public AlertSeverity severity() {
        return severity;
    }

    /**
     * 沉默期（分钟）。
     *
     * @return 分钟数，0 表示不沉默
     */
    public int silenceMinutes() {
        return silenceMinutes;
    }

    /**
     * 通知渠道。
     *
     * @return 归一化后的不可变清单
     */
    public List<String> channels() {
        return channels;
    }

    /**
     * 是否启用。
     *
     * @return 启用返回 {@code true}
     */
    public boolean enabled() {
        return enabled;
    }

    /**
     * 创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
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
     * 更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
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
