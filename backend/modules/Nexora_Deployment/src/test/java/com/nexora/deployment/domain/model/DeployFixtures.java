package com.nexora.deployment.domain.model;

import java.time.Instant;

/**
 * 测试夹具（{@code domain} 层单元测试共用 —— package-private，不跨包）。
 *
 * <p>⚠️ 用 {@code restore} 而不是 {@code create}：聚合的工厂要求 `id` 为空，
 * 而 {@link DeploymentRelease#request} 要用 `target.id()` / `environment.id()`
 * （发布单必须记下「部署到哪」）。测试需要一个<strong>已持久化形态</strong>的聚合。
 */
public final class DeployFixtures {

    /** 固定时间（断言可读）。 */
    public static final Instant NOW = Instant.parse("2026-10-18T02:00:00Z");

    private DeployFixtures() {
    }

    /**
     * 一个 `NORMAL` 环境。
     *
     * @return 环境
     */
    public static DeployEnvironment normalEnvironment() {
        return environment(ProtectionLevel.NORMAL);
    }

    /**
     * 一个 `PROTECTED` 环境。
     *
     * @return 环境
     */
    public static DeployEnvironment protectedEnvironment() {
        return environment(ProtectionLevel.PROTECTED);
    }

    /**
     * 指定保护级别的环境。
     *
     * @param level 级别
     * @return 环境
     */
    public static DeployEnvironment environment(ProtectionLevel level) {
        return DeployEnvironment.restore(
                11L, 7L, "prod", level, null, 0L, NOW, NOW);
    }

    /**
     * 一个配置齐全的目标（五段命令都有）。
     *
     * @return 目标
     */
    public static DeployTarget fullTarget() {
        return target("/srv/app", "ls -la \"$NX_DEPLOY_PATH\"", "tar czf /tmp/b.tgz .",
                "set -e; echo deploy", "curl -sf http://127.0.0.1/health", "set -e; echo rollback");
    }

    /**
     * 一个没有回滚命令的目标。
     *
     * @return 目标
     */
    public static DeployTarget targetWithoutRollback() {
        return target("/srv/app", null, null, "echo deploy", null, null);
    }

    /**
     * 自定义目标。
     *
     * @param path     部署目录
     * @param preCheck 前置检查
     * @param backup   备份
     * @param deploy   部署
     * @param health   健康检查
     * @param rollback 回滚
     * @return 目标
     */
    @SuppressWarnings("ParameterNumber")
    public static DeployTarget target(
            String path, String preCheck, String backup, String deploy, String health, String rollback) {
        return DeployTarget.restore(
                21L,
                7L,
                11L,
                31L,
                "web",
                path,
                preCheck,
                backup,
                deploy,
                health,
                rollback,
                DeployTarget.DEFAULT_HEALTH_RETRIES,
                DeployTarget.DEFAULT_HEALTH_INTERVAL_SECONDS,
                true,
                0L,
                NOW,
                NOW,
                null);
    }

    /**
     * 一个待审批的发布（`PROTECTED` 环境）。
     *
     * @param operator 发起人
     * @return 发布
     */
    public static DeploymentRelease pendingRelease(String operator) {
        return DeploymentRelease.request(
                fullTarget(),
                protectedEnvironment(),
                "1.2.3",
                null,
                ReleaseKind.DEPLOY,
                null,
                operator,
                NOW);
    }

    /**
     * 一个已批准的发布（`NORMAL` 环境免审批）。
     *
     * @param operator 发起人
     * @return 发布
     */
    public static DeploymentRelease approvedRelease(String operator) {
        return DeploymentRelease.request(
                fullTarget(),
                normalEnvironment(),
                "1.2.3",
                null,
                ReleaseKind.DEPLOY,
                null,
                operator,
                NOW);
    }

    /**
     * 把发布的 `id` 补上（{@code request} 之后、状态迁移之前 —— 仓储会给它）。
     *
     * @param release 发布
     * @param id      标识
     * @return 带标识的发布
     */
    public static DeploymentRelease withId(DeploymentRelease release, long id) {
        return DeploymentRelease.restore(
                id,
                release.tenantId(),
                release.targetId(),
                release.targetNameSnapshot(),
                release.environmentId(),
                release.environmentNameSnapshot(),
                release.protectionSnapshot(),
                release.versionLabel().value(),
                release.artifactRef() == null ? null : release.artifactRef().value(),
                release.kind(),
                release.rollbackOfReleaseId(),
                release.status(),
                release.requestedBy(),
                release.requestedAt(),
                release.approvedBy(),
                release.approvedAt(),
                release.rejectReason(),
                release.startedAt(),
                release.finishedAt(),
                release.failedStage(),
                release.createdAt(),
                release.updatedAt());
    }
}
