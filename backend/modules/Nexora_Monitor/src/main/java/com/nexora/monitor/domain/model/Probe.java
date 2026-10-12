package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 探测项聚合根（{@code 02-domain-model.md} §三）。
 *
 * <p>它是本模块<strong>唯一自己产生数据</strong>的地方（其它都是「读 M10 的样本」）。
 *
 * <h2>⚠️ 停用而不是删除</h2>
 * <p>历史 {@code probe_result} 指向本表 —— 删掉会让引用悬空，
 * 而「<strong>当时的探测记录是谁产生的</strong>」正是排障要回答的。
 * 因此只有 {@link #disable} / {@link #enable}，<strong>没有 delete</strong>
 * （与 M20 的 {@code NotificationTemplate} 同一条判据）。
 *
 * <h2>⚠️ {@code kind} 不可变</h2>
 * <p>目标字符串的<strong>形状由 {@code kind} 决定</strong>
 * （{@link ProbeTarget#parse}）—— 让两者一起改会产生一个
 * 「新 kind + 旧 target」的<strong>中间状态</strong>，而它在构造器里是非法的。
 * 且历史记录的语义会变（一条 TCP 探测的记录被读成 HTTP 的）。
 * <strong>要换类型 = 新建探测 + 停用旧的。</strong>
 */
public class Probe {

    /** 探测间隔下限（秒）—— 防「一秒探一次」把目标打挂。 */
    public static final int MIN_INTERVAL_SECONDS = 10;

    /** 探测间隔上限（秒）—— 防「一天一次」失去意义。 */
    public static final int MAX_INTERVAL_SECONDS = 3600;

    /** 连续失败阈值下限。 */
    public static final int MIN_FAILURE_THRESHOLD = 1;

    /** 连续失败阈值上限。 */
    public static final int MAX_FAILURE_THRESHOLD = 10;

    /** 探测标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。<strong>不可变</strong>。 */
    private final long tenantId;

    /** 探测类型。<strong>不可变</strong>（见类注释）。 */
    private final ProbeKind kind;

    /** 归属服务器；{@code HTTP} 时可为 {@code null}。 */
    private Long serverId;

    /** 目标（值对象，构造器已校验形状）。 */
    private ProbeTarget target;

    /** 探测间隔（秒）。 */
    private int intervalSeconds;

    /** 单次超时（毫秒）。 */
    private int timeoutMillis;

    /** 连续失败多少次才告警。 */
    private int failureThreshold;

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
     * 新建一个探测项（默认启用）。
     *
     * @param tenantId         租户标识（&gt; 0）
     * @param serverId         归属服务器，可为 {@code null}（仅 {@code HTTP} 允许）
     * @param kind             探测类型
     * @param targetRaw        目标字符串（由本构造器按 {@code kind} 解析）
     * @param intervalSeconds  间隔（秒）
     * @param timeoutMillis    超时（毫秒）
     * @param failureThreshold 连续失败阈值
     * @param operator         操作人
     * @param now              时刻
     * @throws NexoraException 任一不变式不成立
     */
    public Probe(
            long tenantId,
            Long serverId,
            ProbeKind kind,
            String targetRaw,
            int intervalSeconds,
            int timeoutMillis,
            int failureThreshold,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.kind = Objects.requireNonNull(kind, "探测类型不可为空");
        this.createdBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedBy = operator;
        this.updatedAt = now;
        this.enabled = true;
        this.version = 0L;
        applyConditions(serverId, targetRaw, intervalSeconds, timeoutMillis, failureThreshold);
    }

    /**
     * 从持久化状态还原（<strong>跳过「新建」的默认值</strong>）。
     *
     * <p>⚠️ 仍然<strong>逐条重跑不变式</strong> —— 否则一条被写坏的历史行
     * 会绕过所有校验进入内存（{@code MEMORY.md} 1.8：不变式要在<strong>所有入口</strong>生效）。
     *
     * @param id               标识
     * @param tenantId         租户
     * @param serverId         归属服务器
     * @param kind             类型
     * @param targetRaw        目标字符串
     * @param intervalSeconds  间隔
     * @param timeoutMillis    超时
     * @param failureThreshold 阈值
     * @param enabled          是否启用
     * @param createdBy        创建人
     * @param createdAt        创建时刻
     * @param updatedBy        更新人
     * @param updatedAt        更新时刻
     * @param version          版本
     * @return 聚合
     */
    public static Probe restore(
            Long id,
            long tenantId,
            Long serverId,
            ProbeKind kind,
            String targetRaw,
            int intervalSeconds,
            int timeoutMillis,
            int failureThreshold,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        Probe probe =
                new Probe(
                        tenantId,
                        serverId,
                        kind,
                        targetRaw,
                        intervalSeconds,
                        timeoutMillis,
                        failureThreshold,
                        createdBy,
                        createdAt);
        probe.id = id;
        probe.enabled = enabled;
        probe.updatedBy = updatedBy;
        probe.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        probe.version = version;
        return probe;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新可编辑字段（{@code kind} 不在其中 —— 见类注释）。
     *
     * @param serverId         归属服务器
     * @param targetRaw        目标字符串
     * @param intervalSeconds  间隔
     * @param timeoutMillis    超时
     * @param failureThreshold 阈值
     * @param operator         操作人
     * @param now              时刻
     * @throws NexoraException 任一不变式不成立
     */
    public void update(
            Long serverId,
            String targetRaw,
            int intervalSeconds,
            int timeoutMillis,
            int failureThreshold,
            String operator,
            Instant now) {
        applyConditions(serverId, targetRaw, intervalSeconds, timeoutMillis, failureThreshold);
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
        touch(operator, now);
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
        touch(operator, now);
        return true;
    }

    /**
     * 要求本探测项可用于调度。
     *
     * @throws NexoraException 已停用
     */
    public void requireEnabled() {
        if (!enabled) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测项已停用，不参与调度：" + id);
        }
    }

    /**
     * 全部条件的<strong>唯一</strong>校验入口（构造器与 {@link #update} 共用）。
     *
     * <p>⚠️ 抽成一个方法是为了让两条路径<strong>不可能漂移</strong> ——
     * 「构造器校验了、update 忘了」是「只在构造器里校验」的典型变体
     * （{@code MEMORY.md} 1.8）。
     *
     * @param serverId         归属服务器
     * @param targetRaw        目标字符串
     * @param intervalSeconds  间隔
     * @param timeoutMillis    超时
     * @param failureThreshold 阈值
     */
    private void applyConditions(
            Long serverId,
            String targetRaw,
            int intervalSeconds,
            int timeoutMillis,
            int failureThreshold) {
        // ⚠️ 第 5 条：TCP/PORT 必须有归属服务器；HTTP 可以没有。
        //    理由不是「技术上做不到」，而是**语义** —— TCP/PORT 探测的对象是
        //    **一台服务器**，而 HTTP 探测的对象是一个**服务**（可能在 LB 后面）。
        if (kind.requiresServer() && serverId == null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_SERVER_REQUIRED,
                    kind + " 探测必须指定归属服务器");
        }
        if (serverId != null && serverId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_SERVER_REQUIRED,
                    "归属服务器必须为正数，实际：" + serverId);
        }
        if (intervalSeconds < MIN_INTERVAL_SECONDS || intervalSeconds > MAX_INTERVAL_SECONDS) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_INTERVAL_INVALID,
                    "探测间隔必须在 " + MIN_INTERVAL_SECONDS + " 到 " + MAX_INTERVAL_SECONDS
                            + " 秒之间，实际：" + intervalSeconds);
        }
        if (timeoutMillis <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TIMEOUT_INVALID,
                    "超时必须为正数，实际：" + timeoutMillis);
        }
        // ⚠️ 超时必须**短于**间隔 —— 否则上一轮还没结束下一轮就开始
        //    （与 M10 心跳用 fixedDelay 而非 fixedRate 是同一条理由）。
        if (timeoutMillis >= intervalSeconds * 1000L) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TIMEOUT_INVALID,
                    "超时必须短于探测间隔：" + timeoutMillis + "ms >= " + intervalSeconds + "s");
        }
        if (failureThreshold < MIN_FAILURE_THRESHOLD
                || failureThreshold > MAX_FAILURE_THRESHOLD) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_THRESHOLD_INVALID,
                    "连续失败阈值必须在 " + MIN_FAILURE_THRESHOLD + " 到 " + MAX_FAILURE_THRESHOLD
                            + " 之间，实际：" + failureThreshold);
        }
        this.serverId = serverId;
        this.target = ProbeTarget.parse(kind, targetRaw);
        this.intervalSeconds = intervalSeconds;
        this.timeoutMillis = timeoutMillis;
        this.failureThreshold = failureThreshold;
    }

    /**
     * 记录一次修改的审计信息。
     *
     * @param operator 操作人
     * @param now      时刻
     */
    private void touch(String operator, Instant now) {
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
    }

    /**
     * 校验租户。
     *
     * @param tenantId 租户
     * @throws NexoraException 非正（租户 0 是平台，不能用租户级能力）
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "租户标识必须为正数，实际：" + tenantId);
        }
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 探测标识。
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
     * 归属服务器。
     *
     * @return 服务器 id，可为 {@code null}
     */
    public Long serverId() {
        return serverId;
    }

    /**
     * 探测类型。
     *
     * @return 类型
     */
    public ProbeKind kind() {
        return kind;
    }

    /**
     * 目标值对象。
     *
     * @return 目标
     */
    public ProbeTarget target() {
        return target;
    }

    /**
     * 探测间隔（秒）。
     *
     * @return 秒数
     */
    public int intervalSeconds() {
        return intervalSeconds;
    }

    /**
     * 单次超时（毫秒）。
     *
     * @return 毫秒数
     */
    public int timeoutMillis() {
        return timeoutMillis;
    }

    /**
     * 连续失败阈值。
     *
     * @return 次数
     */
    public int failureThreshold() {
        return failureThreshold;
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
