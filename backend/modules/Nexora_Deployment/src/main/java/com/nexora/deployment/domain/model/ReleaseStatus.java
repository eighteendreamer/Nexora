package com.nexora.deployment.domain.model;

import java.util.Set;

/**
 * 发布的八态状态机（{@code 02-domain-model.md} §4.2）。
 *
 * <pre>
 *                  ┌─────────────── reject ──────────────&gt; REJECTED  (终)
 *                  │
 * NORMAL 环境 ──&gt; APPROVED ──start──&gt; RUNNING ──ok──&gt; SUCCEEDED (终)
 *                  │                    ├──fail（无 rollbackCommand）──&gt; FAILED (终)
 * PROTECTED ──&gt; PENDING_APPROVAL       └──fail（回滚成功）────────────&gt; ROLLED_BACK (终)
 *                  │
 *                  ├──cancel──&gt; CANCELLED (终)
 *                  └──approve──&gt; APPROVED
 * APPROVED ──cancel──&gt; CANCELLED (终)
 * </pre>
 *
 * <h2>⚠️⚠️ `RUNNING` <strong>不可取消</strong></h2>
 * <p>部署执行到一半时取消，会留下「目标机上不知道是哪个版本」的半成品状态 ——
 * 比让它跑完再回滚<strong>更危险</strong>。要撤销请在结束后<strong>发起回滚</strong>
 * （{@code kind=ROLLBACK} 的新发布）。
 *
 * <h2>⚠️ `APPROVED` 是独立状态</h2>
 * <p>审批与执行分开 ——「批了但今天不发」合法；执行者可以是另一个人。
 */
public enum ReleaseStatus {

    /** 待审批（仅 `PROTECTED` 环境的发起）。 */
    PENDING_APPROVAL,

    /** 已批准（`NORMAL` 环境免审批也落这里 —— `approvedBy == requestedBy`）。 */
    APPROVED,

    /** 执行中（**不可取消**）。 */
    RUNNING,

    /** 成功（终态）。 */
    SUCCEEDED,

    /** 失败且未回滚（终态）。 */
    FAILED,

    /** 失败且同单内自动回滚成功（终态）。 */
    ROLLED_BACK,

    /** 被拒（终态；`rejectReason` 必填）。 */
    REJECTED,

    /** 已取消（终态）。 */
    CANCELLED;

    /** **五个**终态（`SUCCEEDED` / `FAILED` / `ROLLED_BACK` / `REJECTED` / `CANCELLED`）。 */
    private static final Set<ReleaseStatus> TERMINAL =
            Set.of(SUCCEEDED, FAILED, ROLLED_BACK, REJECTED, CANCELLED);

    /**
     * 是否终态。
     *
     * <p>⚠️ 注意终态有<strong>五个</strong>（`SUCCEEDED` / `FAILED` / `ROLLED_BACK` /
     * `REJECTED` / `CANCELLED`）——「三个执行终态」是另一组
     * （{@link #EXECUTION_TERMINAL}），别把两者混用。
     *
     * @return {@code true} 表示已结束
     */
    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /**
     * 是否<strong>活跃</strong>（占用并发闸门 —— 与库层部分唯一索引的条件逐字一致）。
     *
     * <p>⚠️ 库层 {@code uk_deployment_release_active} 的条件是
     * {@code status IN ('PENDING_APPROVAL','APPROVED','RUNNING')} ——
     * 本方法与它<strong>必须同时改</strong>，否则「库层拦住但应用层以为可以」，
     * 用户看到的是 409 {@code DEPLOY_RELEASE_ALREADY_ACTIVE} 却找不到那条活跃发布。
     *
     * @return {@code true} 表示活跃
     */
    public boolean isActive() {
        return this == PENDING_APPROVAL || this == APPROVED || this == RUNNING;
    }

    /**
     * 三个<strong>执行</strong>终态（有 `startedAt` / `finishedAt` 的那三个）。
     *
     * @return {@code true} 表示执行过并结束
     */
    public boolean isExecutionTerminal() {
        return this == SUCCEEDED || this == FAILED || this == ROLLED_BACK;
    }

    /**
     * 是否已有审批记录（决定 `approvedBy` / `approvedAt` 的「必有」）。
     *
     * <p>⚠️ `CANCELLED` <strong>刻意不在内</strong>：它可能来自 `PENDING_APPROVAL`
     * （没批过）也可能来自 `APPROVED`（免审批后取消）—— 两种都合法，
     * 因此库层对 `CANCELLED` 的两列<strong>不做约束</strong>（{@code 03} 的注释）。
     *
     * @return {@code true} 表示必须有审批字段
     */
    public boolean requiresApprovalRecord() {
        return this == APPROVED || isExecutionTerminal();
    }

    /**
     * 解析查询过滤里的状态（`null` / 空白 → {@code null}；非法值 → 400）。
     *
     * <p>⚠️ 不用 {@code valueOf} 直接解析：它的 {@code IllegalArgumentException}
     * 会被全局异常处理器兜成 <strong>500</strong>（{@code MEMORY.md} 4.6）。
     *
     * @param raw 原始值
     * @return 枚举或 {@code null}
     */
    public static ReleaseStatus parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim());
        } catch (IllegalArgumentException error) {
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "状态过滤值非法：" + raw);
        }
    }
}
