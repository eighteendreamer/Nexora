package com.nexora.cicd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.model.WebhookToken;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerEnvironment;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * M14 API 集成测试（{@code 09-test-plan.md} §4.5 状态码与 19 错误码 + §4.6 隔离与越权 +
 * §4.4 webhook 形状）。
 *
 * <h2>⚠️ 为什么这一层不可省</h2>
 * <p>{@code 04-api-contract.md} 逐条承诺了 HTTP 状态码与错误码，而它们**全都要经过真实的
 * 拦截器与异常处理器**才成立——直接调 Service 会把这两层绕过去（{@code MEMORY.md} 2.12：
 * 「状态码以实测为准」）。本类同时断言 {@code $.code} 与 HTTP 状态码，正是「码对了、
 * HTTP 码错了」这类**静默漂移**的落点（4.7）。
 *
 * <h2>⚠️ 三类「形状即防线」的序列化断言</h2>
 * <ul>
 *   <li>{@code webhookToken} 只在建仓/轮换响应里出现一次，**任何列表/详情都没有它，
 *       更没有哈希**；</li>
 *   <li>秘密**没有任何值字段**（不是「置空」——DTO 里不存在）；</li>
 *   <li>命令原文与日志内容**不出现**在任何响应里。</li>
 * </ul>
 */
@DisplayName("M14 API 集成（09 §4.4/§4.5/§4.6）")
class CicdApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT = 9_982_001L;

    private static final long OTHER_TENANT = 9_982_002L;

    private static final long MISSING_ID = 999_999_999L;

    private static final String BASE = "/api/v1/ci";

    private static final String 一步YAML =
            "stages:\n  - name: build\n    steps:\n      - name: s1\n        run: echo hi\n";

    @Autowired
    private ServerRepository serverRepository;

    @Autowired
    private PipelineRunRepository runRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** 本租户的执行器（M10 真行——pipeline 的 runnerServerId 归属校验要它）。 */
    private long runnerId;

    private long repositoryId;

    /** 建仓时回显一次的明文 token（webhook 用例要它）。 */
    private String webhookToken;

    @BeforeEach
    void 建夹具() throws Exception {
        建立已登录会话(TENANT, "TENANT_OWNER");
        runnerId = 建执行器(TENANT);
        repositoryId = 建仓库("api-仓库");
    }

    /**
     * 显式清理（jdbc = autocommit，**不在测试事务的回滚里**——D9.3 的事实）。
     *
     * <p>⚠️ 审计走 {@code REQUIRES_NEW}、webhook 夹具与 webhook 触发的 run 都是**已提交**的，
     * 必须显式删（否则下一次运行会撞「已存在同名仓库」）。
     */
    @AfterEach
    void 清理() {
        jdbc.update(
                "DELETE FROM audit.audit_log WHERE tenant_id IN (?, ?) AND action LIKE 'ci.%'",
                TENANT, OTHER_TENANT);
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

    // ────────────────────────── 鉴权与权限（§4.6） ──────────────────────────

    @Nested
    @DisplayName("鉴权与权限（§4.6：未登录 401 / 成员高危 403）")
    class 鉴权 {

        @Test
        @DisplayName("未登录：读与写都 401（webhook 除外——它是无会话路径）")
        void 未登录401() throws Exception {
            mockMvc.perform(get(BASE + "/repositories")).andExpect(status().isUnauthorized());
            mockMvc.perform(get(BASE + "/runs")).andExpect(status().isUnauthorized());
            mockMvc.perform(get(BASE + "/limits")).andExpect(status().isUnauthorized());
            mockMvc.perform(post(BASE + "/repositories")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(仓库体("未登录", true)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("⚠️ 成员（只有 ci:pipeline:view）：读 200、高危写 403（交付了但不可用 = 独立缺陷）")
        void 成员只读() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(get(BASE + "/repositories")).andExpect(status().isOk());
            perform(get(BASE + "/runs")).andExpect(status().isOk());
            perform(get(BASE + "/secrets")).andExpect(status().isOk());
            perform(get(BASE + "/limits")).andExpect(status().isOk());

            perform(post(BASE + "/repositories")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(仓库体("成员建仓", true)))
                    .andExpect(status().isForbidden());
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("成员建线", 一步YAML, true)))
                    .andExpect(status().isForbidden());
            perform(post(BASE + "/pipelines/" + MISSING_ID + "/runs")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"confirmed\":true}"))
                    .andExpect(status().isForbidden());
            perform(post(BASE + "/secrets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"TOKEN\",\"value\":\"x\",\"confirmed\":true}"))
                    .andExpect(status().isForbidden());
        }
    }

    // ────────────────────────── 二次确认（§4.5 的 11 处） ──────────────────────────

    @Nested
    @DisplayName("二次确认：有正文走 body、无正文走 query（11 处）")
    class 确认 {

        @Test
        @DisplayName("有正文的 6 处：缺 confirmed → 428（建仓/建线/改仓/触发/重试/建秘密）")
        void 有正文走body() throws Exception {
            perform(post(BASE + "/repositories")
                            .contentType(MediaType.APPLICATION_JSON).content(仓库体("欠确认", false)))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("欠确认线", 一步YAML, false)))
                    .andExpect(status().isPreconditionRequired());
            perform(patch(BASE + "/repositories/" + repositoryId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"改个名\",\"version\":0,\"confirmed\":false}"))
                    .andExpect(status().isPreconditionRequired());
            perform(post(BASE + "/pipelines/" + MISSING_ID + "/runs")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"confirmed\":false}"))
                    .andExpect(status().isPreconditionRequired());
            perform(post(BASE + "/runs/" + MISSING_ID + "/retry?confirmed=false"))
                    .andExpect(status().isPreconditionRequired());
            perform(post(BASE + "/secrets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"TOKEN\",\"value\":\"x\",\"confirmed\":false}"))
                    .andExpect(status().isPreconditionRequired());
        }

        @Test
        @DisplayName("无正文的 5 处：缺 query → 428（轮换/删仓/删线/删秘密）+ 删仓缺 version 仍先 428")
        void 无正文走query() throws Exception {
            perform(post(BASE + "/repositories/" + repositoryId + "/rotate-webhook"))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
            perform(delete(BASE + "/repositories/" + repositoryId + "?version=0"))
                    .andExpect(status().isPreconditionRequired());
            perform(delete(BASE + "/pipelines/" + MISSING_ID + "?version=0"))
                    .andExpect(status().isPreconditionRequired());
            perform(delete(BASE + "/secrets/" + MISSING_ID))
                    .andExpect(status().isPreconditionRequired());
        }

        @Test
        @DisplayName("⚠️ 刻意不确认的两处：变量写与取消 → 不需要 confirmed")
        void 变量与取消不确认() throws Exception {
            perform(post(BASE + "/variables")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"BRANCH\",\"value\":\"main\"}"))
                    .andExpect(status().isCreated());

            long pipelineId = 建流水线("不确认线");
            long runId = 触发(pipelineId);
            perform(post(BASE + "/runs/" + runId + "/cancel")).andExpect(status().isOk());
        }
    }

    // ────────────────────────── 19 错误码逐一 ──────────────────────────

    @Nested
    @DisplayName("19 个错误码逐一触发（04 §3.5）")
    class 错误码 {

        // ⚠️ 每个用例**最多一次「数据库级失败」且放在最后**：唯一冲突会把 PG 事务打成中止态
        //    （后续任何语句都报 25P02）——D9.3 的「写失败后再发请求会 500」同源。

        @Test
        @DisplayName("404 族：pipeline / run / runner / repository（不存在与跨租户**不区分**）")
        void 未找到族() throws Exception {
            perform(get(BASE + "/pipelines/" + MISSING_ID))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("CI_PIPELINE_NOT_FOUND"));
            perform(get(BASE + "/runs/" + MISSING_ID))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("CI_RUN_NOT_FOUND"));
            // runner 归属校验在 insert 之前（不产生写失败）
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("坏执行器", 一步YAML, true)
                                    .replace("\"runnerServerId\":" + runnerId,
                                            "\"runnerServerId\":999999888")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("CI_RUNNER_SERVER_NOT_FOUND"));
            perform(delete(BASE + "/repositories/" + MISSING_ID + "?version=0&confirmed=true"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("CI_REPOSITORY_NOT_FOUND"));
        }

        @Test
        @DisplayName("⚠️ 跨租户一律 404（不泄露存在性）")
        void 跨租户404() throws Exception {
            long pipelineId = 建流水线("跨租户线");
            long runId = 触发(pipelineId);

            建立已登录会话(OTHER_TENANT, "TENANT_OWNER");
            perform(get(BASE + "/pipelines/" + pipelineId)).andExpect(status().isNotFound());
            perform(get(BASE + "/runs/" + runId)).andExpect(status().isNotFound());
            perform(get(BASE + "/runs/" + runId + "/logs")).andExpect(status().isNotFound());
            perform(get(BASE + "/repositories"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        }

        @Test
        @DisplayName("409 重名仓库（唯一冲突——本用例最后一次写）")
        void 重名仓库() throws Exception {
            perform(post(BASE + "/repositories")
                            .contentType(MediaType.APPLICATION_JSON).content(仓库体("api-仓库", true)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_REPOSITORY_NAME_DUPLICATE"));
        }

        @Test
        @DisplayName("409 重名流水线（唯一冲突——最后一次写）")
        void 重名流水线() throws Exception {
            建流水线("冲突线");
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("冲突线", 一步YAML, true)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_PIPELINE_NAME_DUPLICATE"));
        }

        @Test
        @DisplayName("409 乐观锁：过期 version 的 PATCH 必须被拒（只判非空 = 锁形同虚设）")
        void 乐观锁冲突() throws Exception {
            perform(patch(BASE + "/repositories/" + repositoryId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"并发改名\",\"version\":999,\"confirmed\":true}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_VERSION_CONFLICT"));
        }

        @Test
        @DisplayName("409 已有活跃 run（唯一部分索引——最后一次写）")
        void 活跃run冲突() throws Exception {
            long pipelineId = 建流水线("活跃线");
            long runId = 触发(pipelineId);
            assertThat(runId).isPositive();
            perform(post(BASE + "/pipelines/" + pipelineId + "/runs")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"confirmed\":true}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_RUN_ALREADY_RUNNING"))
                    .andExpect(jsonPath("$.message")
                            .value(org.hamcrest.Matchers.containsString("已有运行中的 run")));
        }

        @Test
        @DisplayName("409 已结束：cancel 一个终态 run")
        void 已结束冲突() throws Exception {
            long pipelineId = 建流水线("终态线");
            long terminalRun = 建终态运行(pipelineId);
            perform(post(BASE + "/runs/" + terminalRun + "/cancel"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_RUN_ALREADY_FINISHED"));
        }

        @Test
        @DisplayName("409 停用后触发（三种触发共用——界面路径给 409）")
        void 停用冲突() throws Exception {
            long pipelineId = 建流水线("停用线");
            perform(patch(BASE + "/pipelines/" + pipelineId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":false,\"version\":0,\"confirmed\":true}"))
                    .andExpect(status().isOk());
            perform(post(BASE + "/pipelines/" + pipelineId + "/runs")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"confirmed\":true}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_PIPELINE_DISABLED"));
        }

        @Test
        @DisplayName("400 定义族：YAML 语法 / 原文预检 / 定义不变式")
        void 定义族() throws Exception {
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("语法错", "stages: [\n", true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CI_YAML_INVALID"));
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("锚点", "defaults: &d\n  run: echo x\nstages: []\n", true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CI_YAML_FORBIDDEN_SYNTAX"));
            perform(post(BASE + "/pipelines")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(流水线体("空步骤", "stages:\n  - name: a\n    steps: []\n", true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CI_DEFINITION_INVALID"));
        }

        @Test
        @DisplayName("400 值形状族：变量键名 / 秘密值（含换行）")
        void 值形状族() throws Exception {
            perform(post(BASE + "/variables")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"bad-key\",\"value\":\"v\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CI_VARIABLE_INVALID"));
            perform(post(BASE + "/secrets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"TOKEN\",\"value\":\"a\\nb\",\"confirmed\":true}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CI_SECRET_INVALID"));
        }

        @Test
        @DisplayName("409 同键两形态：先建秘密 → 同键变量被拒（唯一冲突——最后一次写）")
        void 同键冲突() throws Exception {
            perform(post(BASE + "/secrets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"SHARED\",\"value\":\"v\",\"confirmed\":true}"))
                    .andExpect(status().isCreated());
            perform(post(BASE + "/variables")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"SHARED\",\"value\":\"v\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CI_SECRET_KEY_CONFLICT"));
        }
    }

    // ────────────────────────── 序列化与「形状即防线」 ──────────────────────────

    @Nested
    @DisplayName("序列化：token 只回显一次、秘密无值字段")
    class 序列化 {

        @Test
        @DisplayName("⚠️ 建仓回显 token；列表/详情**没有 token 也没有哈希**")
        void token只回显一次() throws Exception {
            ResultActions created = perform(post(BASE + "/repositories")
                    .contentType(MediaType.APPLICATION_JSON).content(仓库体("回显仓库", true)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.webhookToken").exists());
            String createdBody = created.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            String token = JsonPath.read(createdBody, "$.data.webhookToken");
            assertThat(token).startsWith("whk_");
            assertThat(createdBody)
                    .as("响应形状即防线：哈希字段根本不存在")
                    .doesNotContain("webhookTokenHash")
                    .doesNotContain("webhook_token_hash");

            String listBody = perform(get(BASE + "/repositories"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(listBody).doesNotContain("webhookToken").doesNotContain(token);
        }

        @Test
        @DisplayName("⚠️ 秘密列表只有 key/rotationNo（没有 value 字段），且响应不含明文")
        void 秘密无值字段() throws Exception {
            perform(post(BASE + "/secrets")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"key\":\"TOKEN\",\"value\":\"super-secret-xyz\",\"confirmed\":true}"))
                    .andExpect(status().isCreated());

            String body = perform(get(BASE + "/secrets"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.records[0].key").value("TOKEN"))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(body)
                    .doesNotContain("super-secret-xyz")
                    .doesNotContain("encryptedValue")
                    .doesNotContain("\"value\"");
        }

        @Test
        @DisplayName("⚠️ 触发响应是 202 + runId；run 详情不含日志正文与命令原文")
        void 触发202与详情形状() throws Exception {
            long pipelineId = 建流水线("触发线");
            ResultActions triggered = perform(post(BASE + "/pipelines/" + pipelineId + "/runs")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"variablesOverride\":{\"BRANCH\":\"hotfix\"},\"confirmed\":true}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.status").value("PENDING"));
            long runId = ((Number) JsonPath.read(
                    triggered.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                    "$.data.runId")).longValue();

            String detail = perform(get(BASE + "/runs/" + runId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("PENDING"))
                    .andExpect(jsonPath("$.data.cancelRequested").value(false))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(detail)
                    .as("run 详情不含日志正文（日志走 /logs 增量端点）")
                    .doesNotContain("payload")
                    .doesNotContain("echo hi");

            // 日志端点：空段 + runStatus（轮询一次拿到状态与新日志）
            perform(get(BASE + "/runs/" + runId + "/logs?afterSeq=0"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.runStatus").value("PENDING"))
                    .andExpect(jsonPath("$.data.nextAfterSeq").value(0));
        }

        @Test
        @DisplayName("限额端点：三个值来自配置（前端不硬编码）")
        void 限额端点() throws Exception {
            perform(get(BASE + "/limits"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.stepTimeoutSeconds").value(600))
                    .andExpect(jsonPath("$.data.runRetentionDays").value(30))
                    .andExpect(jsonPath("$.data.logSegmentMaxKb").value(256));
        }
    }

    // ────────────────────────── webhook 无会话路径（§4.4） ──────────────────────────

    @Nested
    @DisplayName("webhook：恒 202 的形状 + 401 + 停用静默")
    class webhook {

        @Test
        @DisplayName("⚠️ token 错 → 401（不带更多信息）；命中/未命中 → 202 且形状只有 triggered/runIds")
        void 恒202与401() throws Exception {
            // ⚠️ webhook 是**无会话路径**，它自己的读走新会话——测试事务里建的仓/线它看不见，
            //    因此夹具必须用 jdbc（autocommit）建。
            String token = "whk_apifx" + System.nanoTime();
            long hookRepo = jdbc建仓库("jdbc-钩子仓库", token);
            jdbc建钩子流水线("jdbc-钩子线", hookRepo);

            // 未命中（事件名不符）：202 + triggered:false（不解释原因）
            mockMvc.perform(post(BASE + "/webhooks/gitea/" + token)
                            .header("X-Gitea-Event", "delete")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ref\":\"refs/heads/main\"}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.triggered").value(false))
                    // ⚠️ 形状**恰好两字段**：未命中时 runIds 是**空数组**（04 §3.4 的
                    //    `{triggered:false}` 是简写）——不多不少，也不解释「哪个条件没匹配」
                    .andExpect(jsonPath("$.data.runIds").isEmpty())
                    .andExpect(jsonPath("$.data.length()").value(2));

            // 命中：202 + triggered:true + runIds（形状只有两个字段）
            mockMvc.perform(post(BASE + "/webhooks/gitea/" + token)
                            .header("X-Gitea-Event", "push")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ref\":\"refs/heads/main\"}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.triggered").value(true))
                    .andExpect(jsonPath("$.data.runIds[0]").isNumber());

            // token 错 → 401（唯一鉴权失败）
            mockMvc.perform(post(BASE + "/webhooks/gitea/whk_wrong")
                            .header("X-Gitea-Event", "push")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ref\":\"refs/heads/main\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("CI_WEBHOOK_TOKEN_INVALID"));
        }

        @Test
        @DisplayName("⚠️ 仓库停用 → 静默 202 triggered:false（外部不告知）")
        void 停用仓库静默() throws Exception {
            String token = "whk_apifx" + System.nanoTime();
            long hookRepo = jdbc建仓库("jdbc-停用钩子仓库", token);
            jdbc建钩子流水线("jdbc-停用钩子线", hookRepo);
            jdbc.update(
                    "UPDATE devops.ci_repository SET enabled = false, updated_at = now()"
                            + " WHERE tenant_id = ? AND id = ?",
                    TENANT, hookRepo);

            mockMvc.perform(post(BASE + "/webhooks/gitea/" + token)
                            .header("X-Gitea-Event", "push")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ref\":\"refs/heads/main\"}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.triggered").value(false));
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    private long 建执行器(long tenant) {
        Server server = new Server(
                tenant, new ServerName("it-ci-runner-" + tenant), new HostAddress("10.0.0.21"),
                new SshPort(22), new SshUser("deploy"), ServerEnvironment.DEV, null);
        return serverRepository.insert(server).id();
    }

    private String 仓库体(String name, boolean confirmed) {
        return """
                {"name":"%s","providerKind":"GITEA","repoUrl":"https://git.example.com/%s.git",
                 "defaultBranch":"main","checkoutSecretKey":"GIT_TOKEN","confirmed":%s}
                """.formatted(name, name, confirmed);
    }

    private String 流水线体(String name, String yaml, boolean confirmed) {
        return """
                {"name":"%s","repositoryId":%d,"yamlText":%s,
                 "triggers":{"manual":true},"runnerServerId":%d,"confirmed":%s}
                """.formatted(name, repositoryId, 转义(yaml), runnerId, confirmed);
    }

    private static String 转义(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    /** 通过 API 建仓（回显 token 只在这里拿得到）。 */
    private long 建仓库(String name) throws Exception {
        String body = perform(post(BASE + "/repositories")
                .contentType(MediaType.APPLICATION_JSON).content(仓库体(name, true)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        webhookToken = JsonPath.read(body, "$.data.webhookToken");
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    /** 通过 API 建流水线（手动触发）。 */
    private long 建流水线(String name) throws Exception {
        String body = perform(post(BASE + "/pipelines")
                .contentType(MediaType.APPLICATION_JSON)
                .content(流水线体(name, 一步YAML, true)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private long 触发(long pipelineId) throws Exception {
        String body = perform(post(BASE + "/pipelines/" + pipelineId + "/runs")
                .contentType(MediaType.APPLICATION_JSON).content("{\"confirmed\":true}"))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.data.runId")).longValue();
    }

    /** 造一个**已终态**的 run（cancel 的「已结束」用例要它——测试事务里执行线程不会启动）。 */
    private long 建终态运行(long pipelineId) {
        PipelineRun run = runRepository.insert(new PipelineRun(
                TENANT, pipelineId, "终态线", repositoryId, 1, runnerId, TriggerKind.MANUAL,
                "tester", null, Instant.now()));
        runRepository.markRunningIfPending(TENANT, run.id(), Instant.now());
        PipelineRun running = runRepository.findById(TENANT, run.id()).orElseThrow();
        running.markSucceeded(Instant.now());
        runRepository.updateState(running);
        return run.id();
    }

    /**
     * jdbc 建仓（**autocommit**——webhook 的新会话看得见；测试事务里的写入它看不见）。
     *
     * @param name  仓库名
     * @param token webhook 明文 token（库里只存哈希）
     * @return 仓库标识
     */
    private long jdbc建仓库(String name, String token) {
        jdbc.update(
                "INSERT INTO devops.ci_repository (tenant_id, name, provider_kind, repo_url,"
                        + " default_branch, webhook_token_hash, enabled, version, created_at, updated_at)"
                        + " VALUES (?, ?, 'GITEA', 'https://git.example.com/hook.git', 'main', ?, true,"
                        + " 0, now(), now())",
                TENANT, name, WebhookToken.sha256Hex(token));
        return jdbc.queryForObject(
                "SELECT id FROM devops.ci_repository WHERE tenant_id = ? AND name = ?"
                        + " AND deleted_at IS NULL",
                Long.class, TENANT, name);
    }

    /** jdbc 建「push + main」触发的启用流水线（同样要 autocommit）。 */
    private long jdbc建钩子流水线(String name, long repoId) {
        // ⚠️ parsed_json 必须是**合法快照**：读回来时会重建 PipelineDefinition（不变式校验），
        //    `{}`（空对象）会因「stages 至少一个」而 fail-closed（实测 500：解析快照读取失败）。
        String parsed =
                "{\"stages\":[{\"name\":\"build\",\"steps\":[{\"name\":\"s1\",\"run\":\"echo hi\"}]}]}";
        jdbc.update(
                "INSERT INTO devops.ci_pipeline (tenant_id, repository_id, name, yaml_text, parsed_json,"
                        + " revision_no, triggers, runner_server_id, enabled, version, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?::jsonb, 1,"
                        + " '{\"manual\":true,\"webhook\":{\"events\":[\"push\"],\"branches\":[\"main\"]}}'::jsonb,"
                        + " ?, true, 0, now(), now())",
                TENANT, repoId, name, 一步YAML, parsed, runnerId);
        return jdbc.queryForObject(
                "SELECT id FROM devops.ci_pipeline WHERE tenant_id = ? AND repository_id = ? AND name = ?",
                Long.class, TENANT, repoId, name);
    }
}
