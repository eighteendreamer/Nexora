package com.nexora.cicd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 三聚合的行为测试（{@code 09-test-plan.md} §3.4/§3.5 的落点，用例 1106–1145）。
 */
class CiAggregatesTest {

    private static final Instant T0 = Instant.parse("2026-10-13T08:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);

    private static PipelineTriggers 手动触发() {
        return new PipelineTriggers(true, null, null);
    }

    private static String 最小Yaml() {
        return "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo hi\n";
    }

    @Nested
    @DisplayName("GitRepository")
    class 仓库 {

        private GitRepository 新仓库() {
            return new GitRepository(
                    1L,
                    new RepositoryName("主应用"),
                    GitProviderKind.GITEA,
                    new RepoUrl("https://git.example.com/team/app.git"),
                    new BranchName("main"),
                    new WebhookToken("whk_test_token_0001"),
                    "GIT_TOKEN",
                    "alice",
                    T0);
        }

        @Test
        void 创建即签发token_库里只有哈希() {
            GitRepository repository = 新仓库();
            assertThat(repository.webhookTokenHash())
                    .isEqualTo(WebhookToken.sha256Hex("whk_test_token_0001"))
                    .doesNotContain("whk_test");
            assertThat(repository.enabled()).isTrue();
            assertThat(repository.checkoutSecretKey()).isEqualTo("GIT_TOKEN");
        }

        @Test
        void 轮换token_旧哈希立即失效() {
            GitRepository repository = 新仓库();
            String oldHash = repository.webhookTokenHash();

            repository.rotateWebhookToken(new WebhookToken("whk_rotated_0002"), "bob", T1);

            assertThat(repository.webhookTokenHash()).isNotEqualTo(oldHash)
                    .isEqualTo(WebhookToken.sha256Hex("whk_rotated_0002"));
            assertThat(repository.updatedBy()).isEqualTo("bob");
        }

        @Test
        void 启停幂等_重复不touch() {
            GitRepository repository = 新仓库();
            repository.disable("bob", T1);
            assertThat(repository.updatedAt()).isEqualTo(T1);

            repository.disable("bob", T1.plusSeconds(60)); // no-op
            assertThat(repository.updatedAt()).isEqualTo(T1);
            assertThat(repository.isUsable()).isFalse();
        }

        @Test
        void 软删幂等_写行为拒() {
            GitRepository repository = 新仓库();
            repository.softDelete(T1);
            repository.softDelete(T1.plusSeconds(60)); // no-op

            assertThat(repository.deletedAt()).isEqualTo(T1);
            assertThatThrownBy(() -> repository.rename(new RepositoryName("x"), "bob", T1))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_REPOSITORY_NOT_FOUND));
        }

        @Test
        void 恢复保留全状态() {
            GitRepository restored = GitRepository.restore(
                    9L, 1L, new RepositoryName("主应用"), GitProviderKind.GITLAB,
                    new RepoUrl("https://git.example.com/a.git"), new BranchName("develop"),
                    "a".repeat(64), null, false, 3L, T0, "alice", T1, "bob", null);

            assertThat(restored.id()).isEqualTo(9L);
            assertThat(restored.enabled()).isFalse();
            assertThat(restored.version()).isEqualTo(3L);
            assertThat(restored.defaultBranch().value()).isEqualTo("develop");
        }
    }

    @Nested
    @DisplayName("CiPipeline")
    class 流水线 {

        private CiPipeline 新流水线() {
            return new CiPipeline(
                    1L, 5L, new PipelineName("构建"), 最小Yaml(), 手动触发(), 7L, "alice", T0);
        }

        @Test
        void 创建_revision从1起_parsed与yaml同源() {
            CiPipeline pipeline = 新流水线();
            assertThat(pipeline.revisionNo()).isEqualTo(1);
            assertThat(pipeline.parsed().stages()).hasSize(1);
            assertThat(pipeline.isTriggerable()).isTrue();
        }

        @Test
        void 保存涨修订_解析失败则对象不变() {
            CiPipeline pipeline = 新流水线();
            pipeline.update(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo two\n",
                    手动触发(), 8L, "bob", T1);

            assertThat(pipeline.revisionNo()).isEqualTo(2);
            assertThat(pipeline.runnerServerId()).isEqualTo(8L);
            assertThat(pipeline.updatedBy()).isEqualTo("bob");

            // ⚠️ 解析失败 → 抛出且**对象不变**（先解析后赋值——02 §3.3 不变式 1）
            assertThatThrownBy(() -> pipeline.update(
                    "stages: [broken", 手动触发(), 8L, "bob", T1.plusSeconds(60)))
                    .isInstanceOf(NexoraException.class);
            assertThat(pipeline.revisionNo()).isEqualTo(2);
            assertThat(pipeline.yamlText()).contains("echo two");
        }

        @Test
        void 触发配置至少一种() {
            assertThatThrownBy(() -> new PipelineTriggers(false, null, null))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_DEFINITION_INVALID));
        }

        @Test
        void webhook必须给事件_空事件是死配置() {
            assertThatThrownBy(() -> new PipelineTriggers.WebhookTriggers(List.of(), List.of()))
                    .isInstanceOf(NexoraException.class);
            // branches 空 = 全部分支（合法）
            PipelineTriggers triggers = new PipelineTriggers(
                    false, new PipelineTriggers.WebhookTriggers(List.of("push"), null), null);
            assertThat(triggers.webhook().branches()).isEmpty();
        }

        @Test
        void 停用不冻结编辑_启停不涨修订() {
            CiPipeline pipeline = 新流水线();
            pipeline.disable("bob", T1);
            assertThat(pipeline.isTriggerable()).isFalse();

            pipeline.update(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo edit\n",
                    手动触发(), 7L, "bob", T1);
            assertThat(pipeline.revisionNo()).isEqualTo(2); // 保存涨修订（启停已不涨）
            assertThat(pipeline.isTriggerable()).isFalse(); // enabled 不因 update 而重置
        }

        @Test
        void 软删后保存拒() {
            CiPipeline pipeline = 新流水线();
            pipeline.softDelete(T1);
            assertThatThrownBy(() -> pipeline.update(最小Yaml(), 手动触发(), 7L, "bob", T1))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_PIPELINE_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("PipelineRun：状态机与双向形状")
    class 运行 {

        private PipelineRun 新运行() {
            return new PipelineRun(1L, 5L, "构建", 3L, 2, 7L, TriggerKind.MANUAL, "alice", null, T0);
        }

        @Test
        void 新建态_PENDING且两时间皆空() {
            PipelineRun run = 新运行();
            assertThat(run.status()).isEqualTo(RunStatus.PENDING);
            assertThat(run.startedAt()).isNull();
            assertThat(run.finishedAt()).isNull();
            assertThat(run.failedStepName()).isNull();
            assertThat(run.cancelRequested()).isFalse();
        }

        @Test
        void 合法链_推进到成功() {
            PipelineRun run = 新运行();
            run.markRunning(T0.plusSeconds(1));
            assertThat(run.status()).isEqualTo(RunStatus.RUNNING);
            assertThat(run.startedAt()).isNotNull();
            assertThat(run.finishedAt()).isNull();

            run.markSucceeded(T0.plusSeconds(30));
            assertThat(run.status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(run.finishedAt()).isNotNull();
            assertThat(run.failedStepName()).isNull();
            assertThat(run.isTerminal()).isTrue();
        }

        @Test
        void 失败必带步名_双向形状() {
            PipelineRun run = 新运行();
            run.markRunning(T0);
            run.markFailed("compile", T1);

            assertThat(run.status()).isEqualTo(RunStatus.FAILED);
            assertThat(run.failedStepName()).isEqualTo("compile");
            assertThat(run.startedAt()).isNotNull();
            assertThat(run.finishedAt()).isNotNull();

            assertThatThrownBy(() -> run.markFailed("  ", T1)).isInstanceOf(NexoraException.class);
        }

        @Test
        void 取消_PENDING也可_取消不是失败() {
            PipelineRun run = 新运行();
            run.markCancelled(T1);

            assertThat(run.status()).isEqualTo(RunStatus.CANCELLED);
            assertThat(run.startedAt()).isNull(); // 未启动前可取消（02 §4.3）
            assertThat(run.finishedAt()).isEqualTo(T1);
            assertThat(run.failedStepName()).isNull();
        }

        @Test
        void 终态到任何_全拒() {
            PipelineRun succeeded = 新运行();
            succeeded.markRunning(T0);
            succeeded.markSucceeded(T1);
            assertThatThrownBy(() -> succeeded.markRunning(T1))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_RUN_ALREADY_FINISHED));

            PipelineRun cancelled = 新运行();
            cancelled.markCancelled(T1);
            assertThatThrownBy(() -> cancelled.markSucceeded(T1))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_RUN_ALREADY_FINISHED));
        }

        @Test
        void 自转换与跳态_显式拒() {
            PipelineRun running = 新运行();
            running.markRunning(T0);
            // 自转换 RUNNING → RUNNING（5.10 的「最易漏」）
            assertThatThrownBy(() -> running.markRunning(T1))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_RUN_ALREADY_RUNNING));

            // 跳态 PENDING → SUCCEEDED
            PipelineRun pending = 新运行();
            assertThatThrownBy(() -> pending.markSucceeded(T1))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 取消请求_幂等且分终态处置() {
            PipelineRun run = 新运行();
            run.requestCancel();
            run.requestCancel(); // 幂等
            assertThat(run.cancelRequested()).isTrue();

            PipelineRun cancelled = 新运行();
            cancelled.markCancelled(T1);
            cancelled.requestCancel(); // 已 CANCELLED 再取消 → no-op（04 §一 逐字）
            assertThat(cancelled.cancelRequested()).isFalse();

            PipelineRun succeeded = 新运行();
            succeeded.markRunning(T0);
            succeeded.markSucceeded(T1);
            assertThatThrownBy(succeeded::requestCancel)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_RUN_ALREADY_FINISHED));
        }

        @Test
        void 快照与重试链_恢复保留() {
            PipelineRun retry = new PipelineRun(1L, 5L, "旧名", 3L, 1, 7L, TriggerKind.RETRY,
                    "alice", 88L, T0);
            assertThat(retry.retryOfRunId()).isEqualTo(88L);
            assertThat(retry.pipelineNameSnapshot()).isEqualTo("旧名");

            PipelineRun restored = PipelineRun.restore(
                    42L, 1L, 5L, "旧名", 3L, 2, 7L, TriggerKind.WEBHOOK, "webhook:3",
                    RunStatus.RUNNING, null, true, T0, null, null, T0, T1);
            assertThat(restored.id()).isEqualTo(42L);
            assertThat(restored.cancelRequested()).isTrue();
            assertThat(restored.isActive()).isTrue();
        }
    }
}
