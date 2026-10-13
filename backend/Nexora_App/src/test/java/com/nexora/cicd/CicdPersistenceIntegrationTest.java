package com.nexora.cicd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.BranchName;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.CronExpression;
import com.nexora.cicd.domain.model.GitProviderKind;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.PipelineName;
import com.nexora.cicd.domain.model.PipelineRevision;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.PipelineTriggers;
import com.nexora.cicd.domain.model.RepositoryName;
import com.nexora.cicd.domain.model.RepoUrl;
import com.nexora.cicd.domain.model.RunLogKind;
import com.nexora.cicd.domain.model.RunLogSegment;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.SecretKey;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.model.VariableKey;
import com.nexora.cicd.domain.model.VariableValue;
import com.nexora.cicd.domain.model.WebhookToken;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M14 持久化层集成测试（{@code 09-test-plan.md} §4.1 的落点，用例 1181–1200）。
 *
 * <h2>⚠️ 三条纪律（照 M17 的同名测试）</h2>
 * <ul>
 *   <li><strong>不加类级 {@code @Transactional}</strong>：一条 CHECK 违例会让整个事务 aborted，
 *       后续用例全 ERROR（2.10）；</li>
 *   <li><strong>库层 CHECK 只能用原生 SQL 测</strong>（仓储写不出非法对象——构造器挡在前面；
 *       而 CHECK 的意义正是「挡住绕过领域层的写」）；</li>
 *   <li><strong>显式清理</strong>：jdbc 直插不在任何回滚里（D9.3 的 FlexTransactionManager 事实）。</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M14 持久化层（09 §4.1 库层形状 + 仓储往返 + 并发闸门）")
class CicdPersistenceIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_980_001L;

    private static final long OTHER_TENANT = 9_980_002L;

    private static final Instant AT = Instant.parse("2026-10-13T06:00:00Z");

    @Autowired
    private GitRepositoryRepository repositoryRepository;

    @Autowired
    private CiPipelineRepository pipelineRepository;

    @Autowired
    private PipelineRevisionRepository revisionRepository;

    @Autowired
    private CiVariableRepository variableRepository;

    @Autowired
    private CiSecretRepository secretRepository;

    @Autowired
    private PipelineRunRepository runRepository;

    @Autowired
    private CiRunLogRepository runLogRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** 显式清理（子表在前——本模块无外键，但保持同一习惯）。 */
    @AfterEach
    void 清理() {
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbc.update("DELETE FROM devops.ci_run_log WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_run WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_pipeline_revision WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_pipeline WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_variable WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_secret WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_repository WHERE tenant_id = ?", tenant);
        }
    }

    @Nested
    @DisplayName("§4.1 库层形状（关键项——39 项预实测转永久）")
    class Constraints {

        @Test
        void 合法行全部通过() {
            long repoId = 直插仓库(TENANT, "合法仓库", 哈希(1));
            long pipelineId = 直插流水线(TENANT, repoId, "合法流水线");
            assertThat(repoId).isPositive();
            assertThat(pipelineId).isPositive();
        }

        @Test
        void token明文被形状CHECK拒() {
            assertThatThrownBy(() -> 直插仓库(TENANT, "明文token", "whk_plaintext"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_ci_repository_token_shape");
        }

        @Test
        void token全局唯一_跨租户复用被拒() {
            String hash = 哈希(3);
            直插仓库(TENANT, "甲", hash);
            // ⚠️ webhook 路由的承重墙：token 必须全局唯一定位一个仓库
            assertThatThrownBy(() -> 直插仓库(OTHER_TENANT, "乙", hash))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("uk_ci_repository_token");
        }

        @Test
        void 软删释放名字() {
            直插仓库(TENANT, "可复用名", 哈希(4));
            assertThatThrownBy(() -> 直插仓库(TENANT, "可复用名", 哈希(5)))
                    .isInstanceOf(DataIntegrityViolationException.class);

            jdbc.update(
                    "UPDATE devops.ci_repository SET deleted_at = now() WHERE tenant_id = ? AND name = ?",
                    TENANT, "可复用名");
            直插仓库(TENANT, "可复用名", 哈希(6)); // 释放后可重建
        }

        @Test
        void parsed必须是jsonb对象_数组被拒() {
            long repoId = 直插仓库(TENANT, "仓库", 哈希(7));
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO devops.ci_pipeline (tenant_id, repository_id, name, yaml_text,"
                                    + " parsed_json, revision_no, triggers, runner_server_id, enabled,"
                                    + " version, created_at, updated_at)"
                                    + " VALUES (?, ?, '数组快照', 'stages: []', ?::jsonb, 1, ?::jsonb, 1, true, 0, now(), now())",
                            TENANT, repoId, "[]", "{\"manual\": true}"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_ci_pipeline_parsed_object");
        }

        @Test
        void 秘密明文前缀被拒() {
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO devops.ci_secret (tenant_id, secret_key, encrypted_value,"
                                    + " key_version, rotation_no, version, created_at, updated_at)"
                                    + " VALUES (?, 'TOKEN', 'plaintext', 'v1', 0, 0, now(), now())",
                            TENANT))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_ci_secret_prefix");
        }

        @Test
        void 变量作用域键唯一_COALESCE索引对NULL生效() {
            // 租户级（pipeline_id = NULL）同键第二次 → 被 COALESCE(pipeline_id, 0) 表达式索引拒
            直插变量(TENANT, null, "BRANCH");
            assertThatThrownBy(() -> 直插变量(TENANT, null, "BRANCH"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("uk_ci_variable_key");

            // 不同作用域可同名（pipeline 级）
            long pipelineId = 直插流水线(TENANT, 直插仓库(TENANT, "仓库2", 哈希(8)), "线");
            直插变量(TENANT, pipelineId, "BRANCH");
        }

        @Test
        void run并发闸门_第二条活跃被部分唯一索引拦() {
            long pipelineId = 直插流水线(TENANT, 直插仓库(TENANT, "仓库3", 哈希(9)), "线2");
            直插运行(TENANT, pipelineId, "RUNNING", null);
            assertThatThrownBy(() -> 直插运行(TENANT, pipelineId, "PENDING", null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("uk_ci_run_active");

            // 终态不占位
            直插运行(TENANT, pipelineId, "SUCCEEDED", null);
        }

        @Test
        void run双向形状_五态违例全拒() {
            long pipelineId = 直插流水线(TENANT, 直插仓库(TENANT, "仓库4", 哈希(11)), "线3");
            // RUNNING 缺 started_at
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO devops.ci_run (tenant_id, pipeline_id, pipeline_name_snapshot,"
                                    + " repository_id, revision_no, runner_server_id, trigger_kind, triggered_by,"
                                    + " status, cancel_requested, created_at, updated_at)"
                                    + " VALUES (?, ?, '线3', 1, 1, 1, 'MANUAL', 'tester', 'RUNNING', false, now(), now())",
                            TENANT, pipelineId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_ci_run_status_shape");
            // FAILED 缺 failed_step_name
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO devops.ci_run (tenant_id, pipeline_id, pipeline_name_snapshot,"
                                    + " repository_id, revision_no, runner_server_id, trigger_kind, triggered_by,"
                                    + " status, started_at, finished_at, cancel_requested, created_at, updated_at)"
                                    + " VALUES (?, ?, '线3', 1, 1, 1, 'MANUAL', 'tester', 'FAILED', now(), now(), false, now(), now())",
                            TENANT, pipelineId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_ci_run_status_shape");
        }

        @Test
        void 日志段_同run序号唯一() {
            long pipelineId = 直插流水线(TENANT, 直插仓库(TENANT, "仓库5", 哈希(13)), "线4");
            long runId = 直插运行(TENANT, pipelineId, "SUCCEEDED", null);
            jdbc.update(
                    "INSERT INTO devops.ci_run_log (tenant_id, run_id, seq, kind, payload, truncated, created_at)"
                            + " VALUES (?, ?, 1, 'RUN_META', '开始', false, now())",
                    TENANT, runId);
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO devops.ci_run_log (tenant_id, run_id, seq, kind, payload, truncated, created_at)"
                                    + " VALUES (?, ?, 1, 'RUN_META', '重复', false, now())",
                            TENANT, runId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("uk_ci_run_log_seq");
        }
    }

    @Nested
    @DisplayName("仓储往返（真库）")
    class RoundTrip {

        @Test
        void 仓库_全字段往返_乐观锁_软删() {
            GitRepository created = repositoryRepository.insert(新仓库(TENANT, "往返仓库"));
            assertThat(created.id()).isPositive();

            GitRepository loaded = repositoryRepository.findById(TENANT, created.id()).orElseThrow();
            assertThat(loaded.name().value()).isEqualTo("往返仓库");
            assertThat(loaded.providerKind()).isEqualTo(GitProviderKind.GITEA);
            assertThat(loaded.webhookTokenHash()).hasSize(64);
            assertThat(loaded.checkoutSecretKey()).isEqualTo("GIT_TOKEN");
            assertThat(loaded.enabled()).isTrue();

            loaded.rename(new RepositoryName("往返仓库-改"), "bob", AT);
            GitRepository updated = repositoryRepository.updateWithVersion(loaded).orElseThrow();
            assertThat(updated.version()).isEqualTo(1L);
            assertThat(updated.name().value()).isEqualTo("往返仓库-改");

            // 旧版本再更新 → 0 行（乐观锁）
            assertThat(repositoryRepository.updateWithVersion(loaded)).isEmpty();

            assertThat(repositoryRepository.softDelete(TENANT, created.id(), 1L, AT, "bob")).isTrue();
            assertThat(repositoryRepository.findById(TENANT, created.id())).isEmpty();
        }

        @Test
        void 仓库_token哈希点查_无租户() {
            GitRepository created = repositoryRepository.insert(新仓库(TENANT, "路由仓库"));
            Optional<GitRepository> found =
                    repositoryRepository.findByTokenHash(created.webhookTokenHash());
            assertThat(found).isPresent();
            assertThat(found.orElseThrow().tenantId()).isEqualTo(TENANT);
        }

        @Test
        void 流水线_jsonb往返与修订() {
            GitRepository repo = repositoryRepository.insert(新仓库(TENANT, "管道仓库"));
            CiPipeline created = pipelineRepository.insert(新流水线(TENANT, repo.id(), "往返流水线"));
            assertThat(created.revisionNo()).isEqualTo(1);

            CiPipeline loaded = pipelineRepository.findById(TENANT, created.id()).orElseThrow();
            // ⚠️ jsonb 往返：parsed（定义）与 triggers（含 cron 裸字符串）都要逐字段相等
            assertThat(loaded.parsed()).isEqualTo(created.parsed());
            assertThat(loaded.triggers()).isEqualTo(created.triggers());
            assertThat(loaded.yamlText()).isEqualTo(created.yamlText());

            // 保存（revisionNo+1 落库）
            loaded.update(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo v2\n",
                    手动触发(), 9L, "bob", AT);
            CiPipeline updated = pipelineRepository.updateWithVersion(loaded).orElseThrow();
            assertThat(updated.revisionNo()).isEqualTo(2);
            assertThat(pipelineRepository.findById(TENANT, created.id()).orElseThrow().runnerServerId())
                    .isEqualTo(9L);
        }

        @Test
        void 流水线_启用集与调度候选() {
            GitRepository repo = repositoryRepository.insert(新仓库(TENANT, "调度仓库"));
            CiPipeline withSchedule = pipelineRepository.insert(带调度(TENANT, repo.id(), "定时线"));
            pipelineRepository.insert(新流水线(TENANT, repo.id(), "手动线"));

            List<CiPipeline> enabled = pipelineRepository.findEnabledByRepository(TENANT, repo.id());
            assertThat(enabled).extracting(pipeline -> pipeline.name().value())
                    .containsExactlyInAnyOrder("定时线", "手动线");

            // 调度候选：只有配了 schedule 的那条（jsonb 存在性判定下推到 SQL）
            assertThat(pipelineRepository.findAllSchedulable())
                    .extracting(CiPipeline::id)
                    .contains(withSchedule.id());
        }

        @Test
        void 修订_追加与点查() {
            GitRepository repo = repositoryRepository.insert(新仓库(TENANT, "修订仓库"));
            CiPipeline pipeline = pipelineRepository.insert(新流水线(TENANT, repo.id(), "修订线"));

            revisionRepository.insert(PipelineRevision.create(
                    TENANT, pipeline.id(), 1, pipeline.yamlText(), "alice", AT));
            revisionRepository.insert(PipelineRevision.create(
                    TENANT, pipeline.id(), 2, "stages: []", "bob", AT.plusSeconds(60)));

            PipelineRevision found =
                    revisionRepository.findByPipelineAndRevision(pipeline.id(), 1).orElseThrow();
            assertThat(found.yamlText()).isEqualTo(pipeline.yamlText());
            assertThat(found.createdBy()).isEqualTo("alice");
        }

        @Test
        void 变量与秘密_作用域点查与轮换() {
            CiVariable tenantScoped = variableRepository.insert(new CiVariable(
                    TENANT, null, new VariableKey("BRANCH"), new VariableValue("main"), "alice", AT));
            CiVariable pipelineScoped = variableRepository.insert(new CiVariable(
                    TENANT, 42L, new VariableKey("BRANCH"), new VariableValue("hotfix"), "alice", AT));

            assertThat(variableRepository.findByKey(TENANT, null, new VariableKey("BRANCH")))
                    .isPresent();
            assertThat(variableRepository.findByKey(TENANT, 42L, new VariableKey("BRANCH")))
                    .isPresent();
            // 执行期注入：租户级 + 指定 pipeline 级都返回（同名覆盖是调用方的解析优先级）
            assertThat(variableRepository.findForScope(TENANT, 42L))
                    .extracting(variable -> variable.value().value())
                    .containsExactlyInAnyOrder("main", "hotfix");

            tenantScoped.updateValue(new VariableValue("release"), "bob", AT);
            assertThat(variableRepository.updateWithVersion(tenantScoped).orElseThrow().version())
                    .isEqualTo(1L);

            assertThat(variableRepository.delete(TENANT, pipelineScoped.id())).isTrue();
            assertThat(variableRepository.findByKey(TENANT, 42L, new VariableKey("BRANCH"))).isEmpty();

            // 秘密：只有密文往返 + 轮换涨 rotationNo
            CiSecret secret = secretRepository.insert(new CiSecret(
                    TENANT, null, new SecretKey("TOKEN"), "v1:AAAA", "v1", "alice", AT));
            CiSecret loadedSecret = secretRepository.findByKey(TENANT, null, new SecretKey("TOKEN"))
                    .orElseThrow();
            assertThat(loadedSecret.encryptedValue()).isEqualTo("v1:AAAA");

            loadedSecret.rotate("v1:BBBB", "v1", "bob", AT.plusSeconds(60));
            CiSecret rotated = secretRepository.updateWithVersion(loadedSecret).orElseThrow();
            assertThat(rotated.rotationNo()).isEqualTo(1);
            assertThat(secretRepository.findByKey(TENANT, null, new SecretKey("TOKEN"))
                            .orElseThrow().encryptedValue())
                    .isEqualTo("v1:BBBB");
        }

        @Test
        void 运行_并发闸门翻译_条件更新_终态落库() {
            GitRepository repo = repositoryRepository.insert(新仓库(TENANT, "运行仓库"));
            CiPipeline pipeline = pipelineRepository.insert(新流水线(TENANT, repo.id(), "运行线"));

            PipelineRun first = runRepository.insert(new PipelineRun(
                    TENANT, pipeline.id(), "运行线", repo.id(), 1, 7L, TriggerKind.MANUAL,
                    "alice", null, AT));

            // ⚠️ 并发闸门：第二条活跃 run → 翻译成 CI_RUN_ALREADY_RUNNING，且消息带在跑 run 的 id
            assertThatThrownBy(() -> runRepository.insert(new PipelineRun(
                            TENANT, pipeline.id(), "运行线", repo.id(), 1, 7L, TriggerKind.MANUAL,
                            "bob", null, AT)))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> {
                        assertThat(((NexoraException) error).getErrorCode())
                                .isEqualTo(CiErrorCode.CI_RUN_ALREADY_RUNNING);
                        assertThat(error.getMessage()).contains("#" + first.id());
                    });

            // 条件更新：第一次命中；第二次（已 RUNNING）0 行——竞态输了不是异常
            assertThat(runRepository.markRunningIfPending(TENANT, first.id(), AT.plusSeconds(1)))
                    .isTrue();
            assertThat(runRepository.markRunningIfPending(TENANT, first.id(), AT.plusSeconds(2)))
                    .isFalse();

            // 取消位：活跃命中
            assertThat(runRepository.markCancelRequested(TENANT, first.id())).isTrue();

            // 终态落库（FAILED 带步名）
            PipelineRun running = runRepository.findById(TENANT, first.id()).orElseThrow();
            running.markFailed("compile", AT.plusSeconds(30));
            assertThat(runRepository.updateState(running)).isTrue();

            PipelineRun finished = runRepository.findById(TENANT, first.id()).orElseThrow();
            assertThat(finished.status()).isEqualTo(RunStatus.FAILED);
            assertThat(finished.failedStepName()).isEqualTo("compile");
            assertThat(finished.cancelRequested()).isTrue();

            // 终态后：取消位不再命中；同 pipeline 可以再插新 run（闸门释放）
            assertThat(runRepository.markCancelRequested(TENANT, first.id())).isFalse();
            runRepository.insert(new PipelineRun(
                    TENANT, pipeline.id(), "运行线", repo.id(), 1, 7L, TriggerKind.RETRY,
                    "alice", first.id(), AT.plusSeconds(60)));
        }

        @Test
        void 日志段_增量拉取() {
            long pipelineId = 直插流水线(TENANT, 直插仓库(TENANT, "日志仓库", 哈希(15)), "日志线");
            long runId = 直插运行(TENANT, pipelineId, "SUCCEEDED", null);

            runLogRepository.insert(RunLogSegment.create(
                    TENANT, runId, 1, RunLogKind.RUN_META, null, "运行开始", false, AT));
            runLogRepository.insert(RunLogSegment.create(
                    TENANT, runId, 2, RunLogKind.STEP_OUTPUT, "s", "输出一", false, AT));

            assertThat(runLogRepository.findByRunId(TENANT, runId)).hasSize(2);
            assertThat(runLogRepository.findByRunIdAfterSeq(TENANT, runId, 1))
                    .singleElement()
                    .satisfies(segment -> assertThat(segment.seq()).isEqualTo(2));
        }

        @Test
        void 租户隔离_跨租户不可见() {
            GitRepository created = repositoryRepository.insert(新仓库(TENANT, "隔离仓库"));
            assertThat(repositoryRepository.findById(OTHER_TENANT, created.id())).isEmpty();
            assertThat(repositoryRepository.findByName(OTHER_TENANT, new RepositoryName("隔离仓库")))
                    .isEmpty();
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /** 合法 hex 的 token 哈希（`^[0-9a-f]{64}$`——**g-z 不是 hex**，形状 CHECK 会拒）。 */
    private static String 哈希(int seed) {
        return String.format("%064x", seed);
    }

    private GitRepository 新仓库(long tenant, String name) {
        return new GitRepository(
                tenant, new RepositoryName(name), GitProviderKind.GITEA,
                new RepoUrl("https://git.example.com/team/app.git"), new BranchName("main"),
                WebhookToken.generate(), "GIT_TOKEN", "alice", AT);
    }

    private static PipelineTriggers 手动触发() {
        return new PipelineTriggers(true, null, null);
    }

    private CiPipeline 新流水线(long tenant, long repoId, String name) {
        return new CiPipeline(
                tenant, repoId, new PipelineName(name),
                "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo hi\n",
                手动触发(), 7L, "alice", AT);
    }

    private CiPipeline 带调度(long tenant, long repoId, String name) {
        return new CiPipeline(
                tenant, repoId, new PipelineName(name),
                "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo hi\n",
                new PipelineTriggers(
                        true, null,
                        new PipelineTriggers.ScheduleTriggers(new CronExpression("0 2 * * *"))),
                7L, "alice", AT);
    }

    private long 直插仓库(long tenant, String name, String tokenHash) {
        jdbc.update(
                "INSERT INTO devops.ci_repository (tenant_id, name, provider_kind, repo_url,"
                        + " default_branch, webhook_token_hash, enabled, version, created_at, updated_at)"
                        + " VALUES (?, ?, 'GITEA', 'https://git.example.com/a.git', 'main', ?, true, 0, now(), now())",
                tenant, name, tokenHash);
        return jdbc.queryForObject(
                "SELECT id FROM devops.ci_repository WHERE tenant_id = ? AND name = ?"
                        + " AND deleted_at IS NULL",
                Long.class, tenant, name);
    }

    private long 直插流水线(long tenant, long repoId, String name) {
        jdbc.update(
                "INSERT INTO devops.ci_pipeline (tenant_id, repository_id, name, yaml_text,"
                        + " parsed_json, revision_no, triggers, runner_server_id, enabled, version,"
                        + " created_at, updated_at)"
                        + " VALUES (?, ?, ?, 'stages: []', '{}'::jsonb, 1, '{\"manual\": true}'::jsonb, 1, true, 0, now(), now())",
                tenant, repoId, name);
        return jdbc.queryForObject(
                "SELECT id FROM devops.ci_pipeline WHERE tenant_id = ? AND name = ?",
                Long.class, tenant, name);
    }

    private void 直插变量(long tenant, Long pipelineId, String key) {
        jdbc.update(
                "INSERT INTO devops.ci_variable (tenant_id, pipeline_id, variable_key, variable_value,"
                        + " version, created_at, updated_at) VALUES (?, ?, ?, 'v', 0, now(), now())",
                tenant, pipelineId, key);
    }

    private long 直插运行(long tenant, long pipelineId, String status, String failedStep) {
        String startedAt = "PENDING".equals(status) ? null : "now()";
        jdbc.update(
                "INSERT INTO devops.ci_run (tenant_id, pipeline_id, pipeline_name_snapshot, repository_id,"
                        + " revision_no, runner_server_id, trigger_kind, triggered_by, status, failed_step_name,"
                        + " cancel_requested, started_at, finished_at, created_at, updated_at)"
                        + " VALUES (?, ?, '夹具线', 1, 1, 1, 'MANUAL', 'tester', ?, ?, false,"
                        + " CASE WHEN ? THEN now() ELSE NULL END,"
                        + " CASE WHEN ? IN ('SUCCEEDED','FAILED','CANCELLED') THEN now() ELSE NULL END,"
                        + " now(), now())",
                tenant, pipelineId, status, failedStep,
                !"PENDING".equals(status), status);
        return jdbc.queryForObject(
                "SELECT id FROM devops.ci_run WHERE tenant_id = ? AND pipeline_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, tenant, pipelineId);
    }
}
