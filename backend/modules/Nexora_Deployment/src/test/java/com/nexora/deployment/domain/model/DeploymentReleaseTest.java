package com.nexora.deployment.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 发布单的状态机（{@code 02} §4.2 / §4.5 —— 本模块最承重的领域规则）。
 *
 * <p>⚠️ 断言的是<strong>状态迁移与副作用字段</strong>（`approvedBy` / `startedAt` /
 * `failedStage`），不只是「状态变了」——「状态对了但字段没写」在库里会被 CHECK 拒绝，
 * 而那时错误已经离开领域层了。
 */
class DeploymentReleaseTest {

    private static final String ALICE = "12";

    private static final String BOB = "9";

    private static final Instant LATER = DeployFixtures.NOW.plusSeconds(60);

    // ── 工厂：初始状态由保护级别决定 ──────────────────────────

    @Test
    @DisplayName("PROTECTED 环境发起 → PENDING_APPROVAL（无审批字段）")
    void 受保护环境落待审批() {
        DeploymentRelease release = DeployFixtures.pendingRelease(ALICE);
        assertThat(release.status()).isEqualTo(ReleaseStatus.PENDING_APPROVAL);
        assertThat(release.approvedBy()).isNull();
        assertThat(release.approvedAt()).isNull();
        assertThat(release.protectionSnapshot()).isEqualTo(ProtectionLevel.PROTECTED);
    }

    @Test
    @DisplayName("⚠️ NORMAL 环境发起 → APPROVED，且 approvedBy == requestedBy（如实记录「免审批」）")
    void 常规环境免审批() {
        DeploymentRelease release = DeployFixtures.approvedRelease(ALICE);
        assertThat(release.status()).isEqualTo(ReleaseStatus.APPROVED);
        assertThat(release.approvedBy()).isEqualTo(ALICE);
        assertThat(release.approvedAt()).isEqualTo(release.requestedAt());
    }

    @Test
    @DisplayName("⚠️ 回滚类但目标没有回滚命令 → 400（工厂里就拒，不是执行期）")
    void 回滚类必须有回滚命令() {
        assertThatThrownBy(() -> DeploymentRelease.request(
                        DeployFixtures.targetWithoutRollback(),
                        DeployFixtures.normalEnvironment(),
                        "1.0.0",
                        null,
                        ReleaseKind.ROLLBACK,
                        99L,
                        ALICE,
                        DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("没有配置回滚命令");
    }

    @Test
    @DisplayName("⚠️ 回滚类必须指明被回滚的发布（双向形状）")
    void 回滚类必须带被回滚发布() {
        assertThatThrownBy(() -> DeploymentRelease.request(
                        DeployFixtures.fullTarget(),
                        DeployFixtures.normalEnvironment(),
                        "1.0.0",
                        null,
                        ReleaseKind.ROLLBACK,
                        null,
                        ALICE,
                        DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("必须指明被回滚的发布");
    }

    @Test
    @DisplayName("⚠️ 普通部署不能带被回滚的发布（另一个方向 —— 只写一半会留下自相矛盾的记录）")
    void 普通部署不能带被回滚发布() {
        assertThatThrownBy(() -> DeploymentRelease.request(
                        DeployFixtures.fullTarget(),
                        DeployFixtures.normalEnvironment(),
                        "1.0.0",
                        null,
                        ReleaseKind.DEPLOY,
                        99L,
                        ALICE,
                        DeployFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不能指定被回滚的发布");
    }

    // ── 审批 ─────────────────────────────────────────────────

    @Test
    @DisplayName("审批通过 → APPROVED + 审批人 / 时间落位")
    void 审批通过() {
        DeploymentRelease approved = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L)
                .approve(BOB, LATER);
        assertThat(approved.status()).isEqualTo(ReleaseStatus.APPROVED);
        assertThat(approved.approvedBy()).isEqualTo(BOB);
        assertThat(approved.approvedAt()).isEqualTo(LATER);
        assertThat(approved.requestedBy()).isEqualTo(ALICE);
    }

    @Test
    @DisplayName("⚠️ 自批 → 409 DEPLOY_SELF_APPROVAL（四眼原则）")
    void 不能自批() {
        DeploymentRelease release = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L);
        assertThatThrownBy(() -> release.approve(ALICE, LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_SELF_APPROVAL));
    }

    @Test
    @DisplayName("⚠️ 拒绝也要过四眼（否则发起人可以自己「拒」掉来绕过审批记录）")
    void 不能自拒() {
        DeploymentRelease release = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L);
        assertThatThrownBy(() -> release.reject(ALICE, "不想发", LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_SELF_APPROVAL));
    }

    @Test
    @DisplayName("拒绝 → REJECTED + 理由（必填）")
    void 拒绝带理由() {
        DeploymentRelease rejected = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L)
                .reject(BOB, "  灰度未完成  ", LATER);
        assertThat(rejected.status()).isEqualTo(ReleaseStatus.REJECTED);
        assertThat(rejected.rejectReason()).isEqualTo("灰度未完成");
        assertThat(rejected.approvedBy()).isNull();
    }

    @Test
    @DisplayName("拒绝理由为空 → 400（不是 500，也不是静默接受）")
    void 拒绝理由必填() {
        DeploymentRelease release = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L);
        assertThatThrownBy(() -> release.reject(BOB, "   ", LATER))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("拒绝理由不能为空");
    }

    @Test
    @DisplayName("⚠️ approve 不幂等：第二次 → 409（「谁批的」是事实）")
    void 重复审批被拒() {
        DeploymentRelease approved = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L)
                .approve(BOB, LATER);
        assertThatThrownBy(() -> approved.approve("77", LATER))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不能审批");
    }

    // ── 取消 ─────────────────────────────────────────────────

    @Test
    @DisplayName("取消（PENDING_APPROVAL）→ CANCELLED")
    void 待审批可取消() {
        DeploymentRelease cancelled = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L)
                .cancel(BOB, LATER);
        assertThat(cancelled.status()).isEqualTo(ReleaseStatus.CANCELLED);
        assertThat(cancelled.startedAt()).isNull();
    }

    @Test
    @DisplayName("取消（APPROVED）→ CANCELLED，且保留免审批记录")
    void 已批准可取消() {
        DeploymentRelease cancelled = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .cancel(BOB, LATER);
        assertThat(cancelled.status()).isEqualTo(ReleaseStatus.CANCELLED);
        assertThat(cancelled.approvedBy()).isEqualTo(ALICE);
    }

    @Test
    @DisplayName("⚠️⚠️ RUNNING 不可取消 —— 文案要指「结束后可回滚」（不是「不允许」）")
    void 执行中不可取消() {
        DeploymentRelease running = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .markRunning(LATER);
        assertThatThrownBy(() -> running.cancel(BOB, LATER))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("结束后可发起回滚");
    }

    // ── 执行 ─────────────────────────────────────────────────

    @Test
    @DisplayName("开始执行 → RUNNING + startedAt")
    void 开始执行() {
        DeploymentRelease running = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .markRunning(LATER);
        assertThat(running.status()).isEqualTo(ReleaseStatus.RUNNING);
        assertThat(running.startedAt()).isEqualTo(LATER);
        assertThat(running.finishedAt()).isNull();
    }

    @Test
    @DisplayName("⚠️ 未批准的发布不能开始执行（PROTECTED 的审批闸门）")
    void 待审批不能执行() {
        DeploymentRelease release = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L);
        assertThatThrownBy(() -> release.markRunning(LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID));
    }

    @Test
    @DisplayName("成功 → SUCCEEDED + finishedAt，failedStage 为空")
    void 成功终态() {
        DeploymentRelease succeeded = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .markRunning(LATER)
                .markSucceeded(LATER.plusSeconds(30));
        assertThat(succeeded.status()).isEqualTo(ReleaseStatus.SUCCEEDED);
        assertThat(succeeded.failedStage()).isNull();
        assertThat(succeeded.finishedAt()).isEqualTo(LATER.plusSeconds(30));
    }

    @Test
    @DisplayName("失败 → FAILED + 失败阶段")
    void 失败终态() {
        DeploymentRelease failed = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .markRunning(LATER)
                .markFailed(DeployStage.DEPLOY, LATER.plusSeconds(30));
        assertThat(failed.status()).isEqualTo(ReleaseStatus.FAILED);
        assertThat(failed.failedStage()).isEqualTo(DeployStage.DEPLOY);
    }

    @Test
    @DisplayName("⚠️ 自动回滚成功 → ROLLED_BACK，failedStage 记「失败的那一段」（不是 ROLLBACK）")
    void 已回滚终态() {
        DeploymentRelease rolledBack = DeployFixtures.withId(DeployFixtures.approvedRelease(ALICE), 1L)
                .markRunning(LATER)
                .markRolledBack(DeployStage.HEALTH_CHECK, LATER.plusSeconds(30));
        assertThat(rolledBack.status()).isEqualTo(ReleaseStatus.ROLLED_BACK);
        assertThat(rolledBack.failedStage())
                .as("在哪一段失败才是用户要的信息 —— 回滚是否成功由 status 表达")
                .isEqualTo(DeployStage.HEALTH_CHECK);
    }

    // ── 终态守卫（逐态 × 逐动作）────────────────────────────

    @Test
    @DisplayName("⚠️ 五个终态 × 任何动作 → 全拒（40 组合）")
    void 终态拒绝任何动作() {
        List<ReleaseStatus> terminal = List.of(
                ReleaseStatus.SUCCEEDED,
                ReleaseStatus.FAILED,
                ReleaseStatus.ROLLED_BACK,
                ReleaseStatus.REJECTED,
                ReleaseStatus.CANCELLED);
        for (ReleaseStatus status : terminal) {
            DeploymentRelease release = terminalRelease(status);
            assertThatThrownBy(() -> release.approve(BOB, LATER))
                    .as("%s × approve", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.reject(BOB, "理由", LATER))
                    .as("%s × reject", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.cancel(BOB, LATER))
                    .as("%s × cancel", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.markRunning(LATER))
                    .as("%s × start", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.markSucceeded(LATER))
                    .as("%s × succeed", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.markFailed(DeployStage.DEPLOY, LATER))
                    .as("%s × fail", status)
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> release.markRolledBack(DeployStage.DEPLOY, LATER))
                    .as("%s × rolled-back", status)
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Test
    @DisplayName("⚠️ 自转换：PENDING_APPROVAL × approve 两次 → 第二次拒（不是「幂等成功」）")
    void 自转换被拒() {
        DeploymentRelease once = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L)
                .approve(BOB, LATER);
        assertThatThrownBy(() -> once.approve("77", LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID));
    }

    @Test
    @DisplayName("活跃态 = PENDING_APPROVAL / APPROVED / RUNNING（与库层部分唯一索引逐字一致）")
    void 活跃态判据() {
        assertThat(ReleaseStatus.PENDING_APPROVAL.isActive()).isTrue();
        assertThat(ReleaseStatus.APPROVED.isActive()).isTrue();
        assertThat(ReleaseStatus.RUNNING.isActive()).isTrue();
        for (ReleaseStatus status : ReleaseStatus.values()) {
            if (status.isActive()) {
                continue;
            }
            assertThat(status.isTerminal())
                    .as("%s 既不是活跃态就必须是终态（不能有第三种）", status)
                    .isTrue();
        }
    }

    /** 构造一个处于指定终态的发布（用于「终态 × 动作」的穷举）。 */
    private static DeploymentRelease terminalRelease(ReleaseStatus status) {
        DeploymentRelease base = DeployFixtures.withId(DeployFixtures.pendingRelease(ALICE), 1L);
        return switch (status) {
            case SUCCEEDED -> base.approve(BOB, LATER).markRunning(LATER).markSucceeded(LATER);
            case FAILED -> base.approve(BOB, LATER).markRunning(LATER)
                    .markFailed(DeployStage.DEPLOY, LATER);
            case ROLLED_BACK -> base.approve(BOB, LATER).markRunning(LATER)
                    .markRolledBack(DeployStage.DEPLOY, LATER);
            case REJECTED -> base.reject(BOB, "理由", LATER);
            case CANCELLED -> base.cancel(BOB, LATER);
            default -> throw new IllegalStateException("不是终态：" + status);
        };
    }
}
