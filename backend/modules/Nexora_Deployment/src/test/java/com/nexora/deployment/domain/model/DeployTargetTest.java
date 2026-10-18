package com.nexora.deployment.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 部署目标的不变式与 PATCH 语义（{@code 02} §3.2 / §3.3）。
 */
class DeployTargetTest {

    private static final TargetLimits LIMITS = TargetLimits.defaults();

    private static final Instant LATER = DeployFixtures.NOW.plusSeconds(60);

    @Test
    @DisplayName("⚠️⚠️ 健康检查预算用「常量 30 秒 + 间隔」，不是 600 秒的部署超时")
    void 健康检查预算() {
        // 默认 3 次 × (30 + 5) = 105 ≤ 300 —— 保存得了（设计稿原式 3×(600+5) 会拒绝一切）
        DeployTarget ok = DeployFixtures.target(
                "/srv/app", null, null, "echo d", "curl -sf http://127.0.0.1/", null);
        assertThat(ok.healthCheckRetries()).isEqualTo(DeployTarget.DEFAULT_HEALTH_RETRIES);
        assertThat(ok.healthCheckIntervalSeconds())
                .isEqualTo(DeployTarget.DEFAULT_HEALTH_INTERVAL_SECONDS);
    }

    @Test
    @DisplayName("⚠️ 重试 10 × 间隔 60 = 900 > 300 → 400（这正是这条不变式要挡的情形）")
    void 总时长超限被拒() {
        assertThatThrownBy(() -> DeployTarget.create(
                        7L, 11L, 31L, "web", "/srv/app", null, null, "echo d", "curl -sf x", null,
                        10, 60, LIMITS, DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_TARGET_HEALTH_INVALID))
                .hasMessageContaining("超过上限");
    }

    @Test
    @DisplayName("重试 / 间隔越界 → 400")
    void 参数越界被拒() {
        assertThatThrownBy(() -> DeployTarget.create(
                        7L, 11L, 31L, "web", "/srv/app", null, null, "echo d", null, null,
                        0, 5, LIMITS, DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("重试次数");
        assertThatThrownBy(() -> DeployTarget.create(
                        7L, 11L, 31L, "web", "/srv/app", null, null, "echo d", null, null,
                        3, 61, LIMITS, DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("间隔");
    }

    @Test
    @DisplayName("⚠️ 部署目录必须绝对路径、不含 `..`、不含换行")
    void 目录形状() {
        assertThatThrownBy(() -> DeployFixtures.target("srv/app", null, null, "echo d", null, null))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_TARGET_PATH_INVALID));
        assertThatThrownBy(() -> DeployFixtures.target("/srv/../etc", null, null, "echo d", null, null))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("`..`");
        assertThatThrownBy(() -> DeployFixtures.target("/srv/a\nb", null, null, "echo d", null, null))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("换行");
    }

    @Test
    @DisplayName("部署命令必填；含 NUL → 400")
    void 部署命令必填() {
        // ⚠️ 必须走 create（restore 是「从库里读回」的路径 —— 不校验形状，
        //    否则这个用例会在 restore 上通过而证明不了任何事）
        assertThatThrownBy(() -> DeployTarget.create(
                        7L, 11L, 31L, "web", "/srv/app", null, null, "   ", null, null, null, null,
                        LIMITS, DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID));
        assertThatThrownBy(() -> DeployTarget.create(
                        7L, 11L, 31L, "web", "/srv/app", null, null, "echo a\0b", null, null, null, null,
                        LIMITS, DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("NUL");
    }

    @Test
    @DisplayName("名称被 trim（库层有 btrim(name) = name —— 不 trim 会变成看不懂的 400）")
    void 名称trim() {
        DeployTarget target = DeployTarget.create(
                7L, 11L, 31L, "  web  ", "/srv/app", null, null, "echo d", null, null, null, null,
                LIMITS, DeployFixtures.NOW);
        assertThat(target.name().value()).isEqualTo("web");
    }

    // ── PATCH 语义（MEMORY 2.14）────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ PATCH 的 null = 不改（只改目录不该抹掉五段命令）")
    void null表示不改() {
        DeployTarget target = DeployFixtures.fullTarget();
        DeployTarget updated = target.update(
                null, "/srv/app2", null, null, null, null, null, null, null, LIMITS, LATER);
        assertThat(updated.deployPath().value()).isEqualTo("/srv/app2");
        assertThat(updated.preCheckCommand().value()).contains("ls -la");
        assertThat(updated.backupCommand().value()).contains("tar czf");
        assertThat(updated.deployCommand().value()).contains("echo deploy");
        assertThat(updated.healthCheckCommand().value()).contains("curl -sf");
        assertThat(updated.rollbackCommand().value()).contains("echo rollback");
        assertThat(updated.name().value()).isEqualTo("web");
    }

    @Test
    @DisplayName("⚠️ 空串 = 清空可空段（与 null 的语义必须分开）")
    void 空串表示清空() {
        DeployTarget updated = DeployFixtures.fullTarget()
                .update(null, null, "", "", null, "", "", null, null, LIMITS, LATER);
        assertThat(updated.preCheckCommand()).isNull();
        assertThat(updated.backupCommand()).isNull();
        assertThat(updated.healthCheckCommand()).isNull();
        assertThat(updated.rollbackCommand()).isNull();
        assertThat(updated.deployCommand()).isNotNull();
    }

    @Test
    @DisplayName("⚠️ 清空必填的部署命令 → 400（它没有「没有」这个状态）")
    void 不能清空部署命令() {
        assertThatThrownBy(() -> DeployFixtures.fullTarget()
                        .update(null, null, null, null, "", null, null, null, null, LIMITS, LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID));
    }

    @Test
    @DisplayName("启停幂等：已是目标态时返回自身（时间不推进）")
    void 启停幂等() {
        DeployTarget target = DeployFixtures.fullTarget();
        assertThat(target.setEnabled(true, LATER)).isSameAs(target);
        DeployTarget disabled = target.setEnabled(false, LATER);
        assertThat(disabled.enabled()).isFalse();
        assertThat(disabled.updatedAt()).isEqualTo(LATER);
        assertThat(disabled.setEnabled(false, LATER.plusSeconds(1))).isSameAs(disabled);
    }

    @Test
    @DisplayName("软删后可发布判据为 false（历史仍可读 —— 发布单存了名称快照）")
    void 软删后不可发布() {
        DeployTarget deleted = DeployFixtures.fullTarget().softDelete(LATER);
        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.releasable()).isFalse();
        assertThat(deleted.name().value()).isEqualTo("web");
    }
}
