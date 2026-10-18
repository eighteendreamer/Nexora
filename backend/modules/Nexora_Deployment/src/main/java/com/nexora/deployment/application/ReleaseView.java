package com.nexora.deployment.application;

import com.nexora.deployment.domain.model.DeploymentRelease;
import java.time.Instant;

/**
 * 发布单的对外视图（{@code 04} §2.3 端点 9 / 11 的返回元素）。
 *
 * <p>⚠️ 快照字段（{@code targetNameSnapshot} / {@code environmentNameSnapshot} /
 * {@code protectionSnapshot}）<strong>原样回显</strong>，不是「当前值」——
 * 历史必须解释「当时是什么保护级别」，而不是「现在是」。
 *
 * @param id                      标识
 * @param targetId                目标
 * @param targetNameSnapshot      目标名快照
 * @param environmentId           环境
 * @param environmentNameSnapshot 环境名快照
 * @param protectionSnapshot      保护级别快照
 * @param versionLabel            版本号
 * @param artifactRef             制品引用（可空）
 * @param kind                    类型（`DEPLOY` / `ROLLBACK`）
 * @param rollbackOfReleaseId     被回滚的发布（可空）
 * @param status                  状态
 * @param requestedBy             发起人
 * @param requestedAt             发起时间
 * @param approvedBy              审批人（可空）
 * @param approvedAt              审批时间（可空）
 * @param rejectReason            拒绝理由（可空）
 * @param startedAt               开始时间（可空）
 * @param finishedAt              结束时间（可空）
 * @param failedStage             失败阶段（可空）
 */
public record ReleaseView(
        long id,
        long targetId,
        String targetNameSnapshot,
        long environmentId,
        String environmentNameSnapshot,
        String protectionSnapshot,
        String versionLabel,
        String artifactRef,
        String kind,
        Long rollbackOfReleaseId,
        String status,
        String requestedBy,
        Instant requestedAt,
        String approvedBy,
        Instant approvedAt,
        String rejectReason,
        Instant startedAt,
        Instant finishedAt,
        String failedStage) {

    /**
     * 由聚合构造。
     *
     * @param release 聚合
     * @return 视图
     */
    public static ReleaseView of(DeploymentRelease release) {
        return new ReleaseView(
                release.id(),
                release.targetId(),
                release.targetNameSnapshot(),
                release.environmentId(),
                release.environmentNameSnapshot(),
                release.protectionSnapshot().name(),
                release.versionLabel().value(),
                release.artifactRef() == null ? null : release.artifactRef().value(),
                release.kind().name(),
                release.rollbackOfReleaseId(),
                release.status().name(),
                release.requestedBy(),
                release.requestedAt(),
                release.approvedBy(),
                release.approvedAt(),
                release.rejectReason(),
                release.startedAt(),
                release.finishedAt(),
                release.failedStage() == null ? null : release.failedStage().name());
    }
}
