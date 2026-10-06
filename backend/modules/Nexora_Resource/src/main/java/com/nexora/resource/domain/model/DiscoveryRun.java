package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * 发现轮次（{@code 02-domain-model.md} §四）—— 一个<strong>有状态机</strong>的聚合。
 *
 * <h2>⚠️ 状态机（4 态）</h2>
 * <pre>
 * RUNNING ──┬─→ SUCCEEDED   9 条命令全部成功且全部解析成功
 *           ├─→ PARTIAL     ≥1 条失败，但 ≥1 条成功
 *           └─→ FAILED      0 条成功（或连接失败）
 * </pre>
 *
 * <p>⚠️ <strong>终态不可回退</strong>（不变式 7）——
 * 轮次一旦结束，它的结果就是<strong>历史事实</strong>。
 * 允许回退会让「用户看到的结果」在刷新后变样。
 *
 * <h2>⚠️ 各资源的数量为什么要存</h2>
 * <p>它们进<strong>审计载荷</strong>（{@code 01-module-design} D9：
 * 审计只记<strong>数量</strong>，不记清单）。
 * <p>⚠️ 也用于事件载荷（{@code 06-event-contract} §3.1）——
 * 事件的暴露面是<strong>广播 + 审计</strong>，因此<strong>不能带资源清单</strong>。
 *
 * <h2>⚠️ 每条命令的结果不在本聚合里</h2>
 * <p>它们落在 {@code discovery_run_command} 表（{@code 03-database-design} §3.8），
 * 由仓储单独读写 —— 因为「一条轮次有 9 条命令结果」是<strong>一对多</strong>，
 * 而把它们塞进聚合会让「加载一轮」变成「一定要连 9 条一起加载」。
 */
public class DiscoveryRun {

    private Long id;
    private final long tenantId;
    private final long serverId;

    private DiscoveryRunStatus status;
    private final Instant startedAt;
    private Instant finishedAt;
    private final DiscoveryTriggerSource triggerSource;

    /** 各类资源的数量（审计与事件载荷用）。 */
    private final Map<ResourceType, Integer> counts;

    /** 有几条命令失败（{@code PARTIAL} 的原因摘要）。 */
    private int commandFailureCount;

    private final String triggeredBy;

    /**
     * 开始一轮发现。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param triggerSource 触发来源
     * @param triggeredBy   触发者
     */
    public DiscoveryRun(
            long tenantId, long serverId,
            DiscoveryTriggerSource triggerSource, String triggeredBy) {
        if (tenantId <= 0) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "租户标识必须为正数");
        }
        if (serverId <= 0) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "服务器标识必须为正数");
        }
        this.tenantId = tenantId;
        this.serverId = serverId;
        this.status = DiscoveryRunStatus.RUNNING;
        this.startedAt = Instant.now();
        this.finishedAt = null;
        this.triggerSource = triggerSource == null ? DiscoveryTriggerSource.MANUAL : triggerSource;
        this.counts = new EnumMap<>(ResourceType.class);
        this.commandFailureCount = 0;
        this.triggeredBy = triggeredBy;
    }

    /**
     * 从持久化状态重建（<strong>仓储专用</strong>）。
     *
     * @param id                  标识
     * @param tenantId            租户标识
     * @param serverId            服务器标识
     * @param status              状态
     * @param startedAt           开始时间
     * @param finishedAt          结束时间（可为 {@code null}）
     * @param triggerSource       触发来源
     * @param counts              各类资源数量
     * @param commandFailureCount 失败命令数
     * @param triggeredBy         触发者
     * @return 聚合
     */
    public static DiscoveryRun restore(
            Long id, long tenantId, long serverId, String status,
            Instant startedAt, Instant finishedAt, String triggerSource,
            Map<ResourceType, Integer> counts, int commandFailureCount, String triggeredBy) {
        DiscoveryRun run = new DiscoveryRun(
                tenantId, serverId, DiscoveryTriggerSource.valueOf(triggerSource), triggeredBy);
        run.id = id;
        run.status = DiscoveryRunStatus.valueOf(status);
        run.finishedAt = finishedAt;
        run.counts.clear();
        if (counts != null) {
            run.counts.putAll(counts);
        }
        run.commandFailureCount = commandFailureCount;
        return run;
    }

    /**
     * 结束这一轮。
     *
     * <p>⚠️ <strong>状态由「有几条命令成功」推出，不由调用方指定</strong> ——
     * 让调用方传状态会让「3 条成功 6 条失败」被判成 {@code SUCCEEDED}（而它不报错）。
     *
     * @param succeededCommands 成功的命令数
     * @param failedCommands    失败（含解析失败）的命令数
     * @param counts            各类资源数量
     * @throws NexoraException 已经结束时再次调用（**终态不可回退**）
     */
    public void finish(int succeededCommands, int failedCommands, Map<ResourceType, Integer> counts) {
        if (status.isTerminal()) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_DISCOVERY_FAILED,
                    "轮次 " + id + " 已经结束（" + status.code() + "），不能再次结束");
        }
        this.counts.clear();
        if (counts != null) {
            this.counts.putAll(counts);
        }
        this.commandFailureCount = failedCommands;
        if (succeededCommands == 0) {
            this.status = DiscoveryRunStatus.FAILED;
        } else if (failedCommands == 0) {
            this.status = DiscoveryRunStatus.SUCCEEDED;
        } else {
            // ⚠️ **常态**：一台没装 Docker 的机器上，docker ps 返回 127 而 nginx -T 成功
            this.status = DiscoveryRunStatus.PARTIAL;
        }
        this.finishedAt = Instant.now();
    }

    /**
     * 是否终态。
     *
     * @return {@code true} 表示已结束
     */
    public boolean isTerminal() {
        return status.isTerminal();
    }

    /**
     * 标识。
     *
     * @return 标识，未持久化时为 {@code null}
     */
    public Long id() {
        return id;
    }

    /**
     * 租户标识。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 服务器标识。
     *
     * @return 服务器标识
     */
    public long serverId() {
        return serverId;
    }

    /**
     * 状态。
     *
     * @return 状态
     */
    public DiscoveryRunStatus status() {
        return status;
    }

    /**
     * 开始时间。
     *
     * @return 开始时间
     */
    public Instant startedAt() {
        return startedAt;
    }

    /**
     * 结束时间。
     *
     * @return 结束时间；进行中时为 {@code null}
     */
    public Instant finishedAt() {
        return finishedAt;
    }

    /**
     * 触发来源。
     *
     * @return 触发来源
     */
    public DiscoveryTriggerSource triggerSource() {
        return triggerSource;
    }

    /**
     * 各类资源的数量（**不可变视图**）。
     *
     * @return 数量
     */
    public Map<ResourceType, Integer> counts() {
        return Map.copyOf(counts);
    }

    /**
     * 失败命令数。
     *
     * @return 失败命令数
     */
    public int commandFailureCount() {
        return commandFailureCount;
    }

    /**
     * 触发者。
     *
     * @return 触发者
     */
    public String triggeredBy() {
        return triggeredBy;
    }
}
