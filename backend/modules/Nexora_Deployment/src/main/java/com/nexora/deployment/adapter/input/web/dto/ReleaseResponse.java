package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.ReleaseView;
import java.time.Instant;

/**
 * 发布响应（{@code 04} §2.3 端点 9 / 10 / 11 / 13 / 14 / 15 / 16 / 17）。
 *
 * <p>⚠️ 快照字段（`targetNameSnapshot` / `environmentNameSnapshot` / `protectionSnapshot`）
 * <strong>原样回显</strong>，不是「当前值」—— 历史必须解释「当时是什么保护级别」。
 *
 * @param id                      标识
 * @param targetId                目标
 * @param targetNameSnapshot      目标名快照
 * @param environmentId           环境
 * @param environmentNameSnapshot 环境名快照
 * @param protectionSnapshot      保护级别快照
 * @param versionLabel            版本号
 * @param artifactRef             制品引用（可空）
 * @param kind                    类型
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
public record ReleaseResponse(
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
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static ReleaseResponse from(ReleaseView view) {
        return new ReleaseResponse(
                view.id(),
                view.targetId(),
                view.targetNameSnapshot(),
                view.environmentId(),
                view.environmentNameSnapshot(),
                view.protectionSnapshot(),
                view.versionLabel(),
                view.artifactRef(),
                view.kind(),
                view.rollbackOfReleaseId(),
                view.status(),
                view.requestedBy(),
                view.requestedAt(),
                view.approvedBy(),
                view.approvedAt(),
                view.rejectReason(),
                view.startedAt(),
                view.finishedAt(),
                view.failedStage());
    }
}
