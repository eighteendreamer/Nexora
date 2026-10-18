package com.nexora.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployEnvironment;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployStepStatus;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.DeploymentStep;
import com.nexora.deployment.domain.model.ProtectionLevel;
import com.nexora.deployment.domain.model.ReleaseKind;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.model.TargetLimits;
import com.nexora.deployment.domain.repository.DeployEnvironmentRepository;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import com.nexora.deployment.domain.repository.DeploymentStepRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * M15 持久化集成测试（{@code 09} §六 —— 真库往返）。
 *
 * <h2>⚠️ 这组用例验的是「库层真的挡住了」</h2>
 * <p>领域层已经测过状态机与形状；这里验的是<strong>库层约束与条件更新</strong>：
 * 部分唯一索引（并发闸门 / 软删释放名字）、乐观锁的 0 行语义、
 * 双向 CHECK、append-only 的 {@code SKIPPED} 空值。
 *
 * <p>⚠️ 这些缺陷<strong>只在真库上暴露</strong>：H2 不支持部分唯一索引，
 * 而「CHECK 对 NULL 放行」这类坑在单测里根本看不见
 * （{@code 03} 的「真插一条」预实测已经抓过一个同族缺陷）。
 */
@Transactional
class DeploymentRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_150_001L;

    private static final Instant NOW = Instant.parse("2026-10-18T02:00:00Z");

    private static final TargetLimits LIMITS = TargetLimits.defaults();

    @Autowired
    private DeployEnvironmentRepository environmentRepository;

    @Autowired
    private DeployTargetRepository targetRepository;

    @Autowired
    private DeploymentReleaseRepository releaseRepository;

    @Autowired
    private DeploymentStepRepository stepRepository;

    @Test
    @DisplayName("环境往返 + 重名 409（库层唯一索引，不是「先查再插」）")
    void 环境往返与重名() {
        DeployEnvironment created = environmentRepository.insert(DeployEnvironment.create(
                TENANT, "prod-" + System.nanoTime(), ProtectionLevel.PROTECTED, "生产", NOW));
        assertThat(created.id()).isNotNull();
        assertThat(created.version()).isZero();

        DeployEnvironment loaded = environmentRepository
                .findById(TENANT, created.id())
                .orElseThrow();
        assertThat(loaded.protectionLevel()).isEqualTo(ProtectionLevel.PROTECTED);
        assertThat(loaded.description()).isEqualTo("生产");

        assertThatThrownBy(() -> environmentRepository.insert(DeployEnvironment.create(
                        TENANT, loaded.name().value(), ProtectionLevel.NORMAL, null, NOW)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_ENVIRONMENT_NAME_DUPLICATE));
    }

    @Test
    @DisplayName("⚠️ 乐观锁：过期 version 的更新返回空（不是「静默覆盖」）")
    void 乐观锁生效() {
        DeployEnvironment created = environmentRepository.insert(DeployEnvironment.create(
                TENANT, "env-lock-" + System.nanoTime(), ProtectionLevel.NORMAL, null, NOW));
        DeployEnvironment renamed = created.rename("env-lock-renamed", NOW);
        DeployEnvironment first =
                environmentRepository.updateWithVersion(renamed).orElseThrow();
        assertThat(first.version()).isEqualTo(1L);

        // 用旧版本（0）再更新一次 → 0 行 → 空
        Optional<DeployEnvironment> stale = environmentRepository.updateWithVersion(renamed);
        assertThat(stale).as("⚠️ 过期 version 必须更新 0 行（否则乐观锁形同虚设）").isEmpty();
    }

    @Test
    @DisplayName("⚠️ 软删释放目标名（部分唯一索引）+ 软删后查不到")
    void 软删释放名字() {
        DeployEnvironment env = newEnvironment();
        String name = "web-" + System.nanoTime();
        DeployTarget created = targetRepository.insert(target(env.id(), name));
        assertThat(created.id()).isNotNull();

        assertThat(targetRepository.softDelete(TENANT, created.id(), created.version(), NOW)).isTrue();
        assertThat(targetRepository.findById(TENANT, created.id()))
                .as("软删的目标对用户不存在")
                .isEmpty();

        // ⚠️ 名字被释放 → 可以再建同名
        DeployTarget again = targetRepository.insert(target(env.id(), name));
        assertThat(again.id()).isNotNull();

        // 但「两个未删的同名」不可能存在
        assertThatThrownBy(() -> targetRepository.insert(target(env.id(), name)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_TARGET_NAME_DUPLICATE));
    }

    @Test
    @DisplayName("⚠️⚠️ 并发闸门：同目标第二条活跃发布 → 409（部分唯一索引）")
    void 并发闸门() {
        DeployEnvironment env = newEnvironment();
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease first = releaseRepository.insert(
                DeploymentRelease.request(target, env, "1.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));
        assertThat(first.status()).isEqualTo(ReleaseStatus.APPROVED);

        // ⚠️⚠️ 这个断言必须是本用例的**最后一个数据库动作**：
        //     PG 的唯一冲突会把事务打成中止态（25P02），之后再发任何语句都会报
        //     「current transaction is aborted」而不是期望的错误码
        //     （MEMORY 2.24⑥：一个用例最多一次数据库级失败且收尾）。
        assertThatThrownBy(() -> releaseRepository.insert(DeploymentRelease.request(
                        target, env, "1.0.1", null, ReleaseKind.DEPLOY, null, "12", NOW)))
                .as("同一目标同时至多一条活跃发布")
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_RELEASE_ALREADY_ACTIVE));
    }

    @Test
    @DisplayName("⚠️ 终态后并发闸门释放（部分唯一索引的条件是「活跃三态」）")
    void 终态后闸门释放() {
        DeployEnvironment env = newEnvironment();
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease first = releaseRepository.insert(
                DeploymentRelease.request(target, env, "1.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));

        DeploymentRelease running = first.markRunning(NOW);
        assertThat(releaseRepository.transition(running, ReleaseStatus.APPROVED)).isTrue();
        DeploymentRelease succeeded = running.markSucceeded(NOW.plusSeconds(5));
        assertThat(releaseRepository.transition(succeeded, ReleaseStatus.RUNNING)).isTrue();

        // 前一条已终态 → 闸门释放，可以再发一条
        DeploymentRelease second = releaseRepository.insert(DeploymentRelease.request(
                target, env, "1.0.1", null, ReleaseKind.DEPLOY, null, "12", NOW));
        assertThat(second.id()).isNotNull();
        assertThat(second.status()).isEqualTo(ReleaseStatus.APPROVED);
    }

    @Test
    @DisplayName("⚠️ 条件更新：期望状态不匹配 → 0 行（不是报错 —— 调用方跳过）")
    void 条件更新() {
        DeployEnvironment env = newEnvironment();
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease release = releaseRepository.insert(
                DeploymentRelease.request(target, env, "1.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));

        // 它现在是 APPROVED，用 PENDING_APPROVAL 去迁移 → 0 行
        assertThat(releaseRepository.transition(release.markRunning(NOW), ReleaseStatus.PENDING_APPROVAL))
                .as("期望状态不匹配 = 被别人抢先 → 返回 false，不抛异常")
                .isFalse();
        assertThat(releaseRepository.findById(TENANT, release.id()).orElseThrow().status())
                .as("失败的条件更新不能改到任何东西")
                .isEqualTo(ReleaseStatus.APPROVED);
    }

    @Test
    @DisplayName("⚠️ 拒绝时把 approved_by 写成 NULL（ignoreNulls=false 的验证 —— 置空不能静默失效）")
    void 拒绝清空审批字段() {
        DeployEnvironment env = environmentRepository.insert(DeployEnvironment.create(
                TENANT, "prod-" + System.nanoTime(), ProtectionLevel.PROTECTED, null, NOW));
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease pending = releaseRepository.insert(
                DeploymentRelease.request(target, env, "1.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));
        assertThat(pending.status()).isEqualTo(ReleaseStatus.PENDING_APPROVAL);

        DeploymentRelease rejected = pending.reject("9", "灰度未完成", NOW);
        assertThat(releaseRepository.transition(rejected, ReleaseStatus.PENDING_APPROVAL)).isTrue();
        DeploymentRelease loaded = releaseRepository.findById(TENANT, rejected.id()).orElseThrow();
        assertThat(loaded.status()).isEqualTo(ReleaseStatus.REJECTED);
        assertThat(loaded.rejectReason()).isEqualTo("灰度未完成");
        assertThat(loaded.approvedBy()).isNull();
        assertThat(loaded.approvedAt()).isNull();
    }

    @Test
    @DisplayName("⚠️ 部署历史：SKIPPED 的退出码与输出都是 NULL；同 stage 可多条")
    void 部署历史往返() {
        DeployEnvironment env = newEnvironment();
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease release = releaseRepository.insert(
                DeploymentRelease.request(target, env, "1.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));

        stepRepository.insert(DeploymentStep.skipped(TENANT, release.id(), DeployStage.PRE_CHECK, NOW));
        stepRepository.insert(DeploymentStep.failed(
                TENANT, release.id(), DeployStage.HEALTH_CHECK, 1, "curl: (7)", false,
                NOW, NOW.plusSeconds(1)));
        stepRepository.insert(DeploymentStep.succeeded(
                TENANT, release.id(), DeployStage.HEALTH_CHECK, 0, "", false,
                NOW.plusSeconds(2), NOW.plusSeconds(3)));

        List<DeploymentStep> steps = stepRepository.findByRelease(TENANT, release.id());
        assertThat(steps).hasSize(3);
        assertThat(steps.get(0).status()).isEqualTo(DeployStepStatus.SKIPPED);
        assertThat(steps.get(0).exitCode()).isNull();
        assertThat(steps.get(0).output()).isNull();
        assertThat(steps.get(1).status()).isEqualTo(DeployStepStatus.FAILED);
        assertThat(steps.get(1).exitCode()).isEqualTo(1);
        assertThat(steps.get(2).status()).isEqualTo(DeployStepStatus.SUCCEEDED);
        assertThat(steps)
                .as("⚠️ 按 id 升序 —— 健康检查重试有多条，不能按 stage 分组")
                .isSortedAccordingTo((left, right) -> Long.compare(left.id(), right.id()));
    }

    @Test
    @DisplayName("⚠️ 上一次成功发布的版本号（NX_ROLLBACK_TO 的来源）")
    void 上一次成功发布() {
        DeployEnvironment env = newEnvironment();
        DeployTarget target = targetRepository.insert(target(env.id(), "web-" + System.nanoTime()));
        DeploymentRelease release = releaseRepository.insert(
                DeploymentRelease.request(target, env, "2.0.0", null, ReleaseKind.DEPLOY, null,
                        "12", NOW));
        assertThat(releaseRepository.findLastSucceeded(TENANT, target.id()))
                .as("还没成功过 → 空")
                .isEmpty();

        DeploymentRelease running = release.markRunning(NOW);
        releaseRepository.transition(running, ReleaseStatus.APPROVED);
        releaseRepository.transition(running.markSucceeded(NOW.plusSeconds(5)), ReleaseStatus.RUNNING);

        assertThat(releaseRepository.findLastSucceeded(TENANT, target.id())
                        .map(found -> found.versionLabel().value()))
                .contains("2.0.0");
    }

    // ────────────────────────── 夹具 ──────────────────────────

    private DeployEnvironment newEnvironment() {
        return environmentRepository.insert(DeployEnvironment.create(
                TENANT, "env-" + System.nanoTime(), ProtectionLevel.NORMAL, null, NOW));
    }

    private DeployTarget target(long environmentId, String name) {
        return DeployTarget.create(
                TENANT,
                environmentId,
                31L,
                name,
                "/srv/app",
                "test -d \"$NX_DEPLOY_PATH\"",
                "tar czf /tmp/backup.tgz \"$NX_DEPLOY_PATH\"",
                "echo deploy \"$NX_RELEASE_VERSION\"",
                "curl -sf http://127.0.0.1/health",
                "echo rollback",
                null,
                null,
                LIMITS,
                NOW);
    }
}
