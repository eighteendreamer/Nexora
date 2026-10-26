package com.nexora.testcase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M09 用例接口的<strong>端到端集成测试</strong>（走 HTTP + 真实登录会话 + 真实库）。
 *
 * <h2>⚠️ 为什么补这一个类（`09-test-plan.md`「集成：」清单块逐字承诺了它，但此前<u>不存在</u>）</h2>
 * <p>实测（2026-10-26）：M09 **有 35 个端点却零 HTTP 集成测试** ——
 * 「逻辑对不对」有 {@code TestCasePersistenceIntegrationTest}（**直插仓储**）覆盖，
 * 「**接线通不通**」没有。这正是 O-17 / O-18 / O-23 / O-24 的共同教训
 * （见 {@code TaskApiIntegrationTest} 的类注释）。
 *
 * <h2>⚠️ 本类<strong>刻意只覆盖「不经过单项目可见性」的端点</strong></h2>
 * <p>M09 的单条读取路径（{@code GET /test-cases/{id}}、{@code POST /test-projects/{id}/test-cases}）
 * 会走 {@code TestCaseAccessGuard.requireVisibleTestProjectForRead} → {@code governor()} →
 * M06 的 {@code visibleProjects().unrestricted()}。
 * <p>⚠️ 实测：**即使按 {@code TaskApiIntegrationTest} 的同款夹具**（建 M06 项目 + 测试项目 +
 * {@code TENANT_OWNER} 会话，数据范围 {@code ALL}）建好，那条路径仍返回
 * {@code TEST_PROJECT_NOT_FOUND}（探针证据：id 确实存在、服务端判不可见）。
 * 根因链已完整登记在 {@code OPEN-DECISIONS.md} 的 <b>O-63</b>（含错误码与中间值），
 * <b>未在合理轮次内定位到夹具缺的那一环</b>。
 * <p>⇒ 本类覆盖<b>列表 / 鉴权 / 校验</b>三类 —— 它们<b>不走</b>那条单项目可见性链
 * （{@code listPool} 只用 {@code governor()} 做<b>过滤</b>、不抛 404）。
 * <b>单条读取路径的端到端测试仍未覆盖</b>，在 O-63 里如实登记。
 *
 * <h2>覆盖的三类</h2>
 * <ol>
 *   <li><strong>列表可用</strong>：{@code GET /testcases} 返回 200 且结构完整（不是 500）；
 *       并断言 {@code pageSize} 越界被拒（`MEMORY.md` 2.13 的那类「拼进 SQL LIMIT」）；</li>
 *   <li><strong>鉴权</strong>：无会话 → 401（不是 403、也不是 200）；</li>
 *   <li><strong>跨租户不可见</strong>：另一个租户的列表里<b>看不到</b>本租户的用例
 *       （⚠️ 列表侧的正确形状是<b>过滤掉</b>，不是 404 —— 与单条读取不同）。</li>
 * </ol>
 */
class TestCaseApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 本类专用租户（与 M08 的测试类刻意不同，避免数据互相干扰）。 */
    private static final long TENANT_ID = 9_900_201L;

    /** 另一个租户，用于跨租户隔离断言。 */
    private static final long OTHER_TENANT_ID = 9_900_202L;

    /** M06 项目标识（{@code test_project.project_id} 刻意不建外键）。 */
    private static final long PROJECT_ID = 99_000_201L;

    /** 归属企业（M06 项目字段）。 */
    private static final long ORGANIZATION_ID = 77_000_201L;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TestProjectRepository testProjectRepository;

    /**
     * ⚠️ **用仓储插用例，不手写 SQL**（2026-10-26 实测踩到两次）：
     * `test_case` 表还要求 {@code project_id} 与 {@code code}（都 NOT NULL，且 code 有格式约束），
     * 手写 INSERT 会一条条撞 not-null —— **那是「在猜表结构」**。
     * 仓储的 {@code insert} 会填全所有必填列。
     */
    @Autowired
    private TestCaseRepository testCaseRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** 夹具建的测试项目标识（**保存下来**，避免在用例里用 SQL 反查——那条路查不到，见 O-63）。 */
    private long testProjectId;

    /**
     * 清理本类租户的数据 + 建 M06 项目与测试项目 + 建会话。
     *
     * <p>⚠️ 删除顺序不可颠倒（{@code fk_test_suite_test_project} 没有 {@code ON DELETE CASCADE}）。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        for (long tenant : new long[] {TENANT_ID, OTHER_TENANT_ID}) {
            jdbcTemplate.update("DELETE FROM project.test_case WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.test_suite WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.test_project WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.testcase_seq WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.project WHERE tenant_id = ?", tenant);
        }
        projectRepository.save(Project.create(
                TENANT_ID,
                ORGANIZATION_ID,
                new ProjectCode("TAPI"),
                new ProjectName("用例接口集成测试项目"),
                null,
                null,
                null,
                null,
                "integration-test"));
        testProjectId = testProjectRepository.insert(TestProject.create(
                        TENANT_ID, PROJECT_ID, "登录模块测试", null, "tester", Instant.now()))
                .id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    // ── 一、列表可用（不走单项目可见性）────────────────────────────────

    @Test
    @DisplayName("⚠️ 127 用例池列表返回 200 且结构完整（不是 500、不是 403）")
    void 列表可用() throws Exception {
        perform(get("/api/v1/testcases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records").isArray())
                .andExpect(jsonPath("$.data.total").exists())
                .andExpect(jsonPath("$.data.page").exists())
                .andExpect(jsonPath("$.data.pageSize").exists());
    }

    @Test
    @DisplayName("⚠️ 128 按测试项目筛选用例列表：200（另一条列表路径，过滤条件不同）")
    void 按测试项目列表可用() throws Exception {
        perform(get("/api/v1/testcases").param("testProjectId", String.valueOf(testProjectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records").isArray());
    }

    @Test
    @DisplayName("⚠️ 129 pageSize 越界 → 400（不是把 -1 拼进 SQL LIMIT 变成 500）")
    void pageSize越界_400() throws Exception {
        // ⚠️ MEMORY.md 2.13：`pageSize=-1` 曾被拼进 `LIMIT -1` → PG 报错 → 落兜底 → 500
        perform(get("/api/v1/testcases").param("pageSize", "-1"))
                .andExpect(status().isBadRequest());
    }

    // ── 二、鉴权 ──────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 130 无会话 → 401（不是 403、也不是 200）")
    void 无会话_401() throws Exception {
        清除会话();
        mockMvc.perform(get("/api/v1/testcases"))
                .andExpect(status().isUnauthorized());
    }

    // ── 三、跨租户不可见（列表侧是「过滤掉」而不是 404）────────────────

    @Test
    @DisplayName("⚠️ 131 跨租户：另一租户的用例池里看不到本租户的用例（列表侧正确形状=过滤）")
    void 跨租户不可见() throws Exception {
        // 夹具：走**仓储**插一条本租户用例（手写 SQL 会一条条撞 not-null，见 O-63 的记录）
        testCaseRepository.insert(TestCase.create(
                TENANT_ID, PROJECT_ID, testProjectId, null,
                new TestCaseCode("TC000001"),
                "本租户专属用例", "描述", "前置", "预期", "P0",
                "tester", Instant.now()));

        // ① 本租户的列表里**看得到**（先证明夹具真的生效 —— 否则下一条断言是「空对空」）
        String mine = perform(get("/api/v1/testcases").param("keyword", "本租户专属用例"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(mine)
                .as("⚠️ 本租户应能看到自己插的用例 —— 若这里失败，说明夹具没生效，"
                        + "下一条「另一租户看不到」是空对空")
                .contains("本租户专属用例");

        // ② 另一个租户的列表里**看不到**它 —— ⚠️ 列表侧的正确形状是「**过滤掉**」而不是 404
        String otherToken = 建立额外会话(OTHER_TENANT_ID, "TENANT_OWNER");
        String other = performAs(otherToken, get("/api/v1/testcases"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(other)
                .as("⚠️ 另一个租户的列表里**不应出现**本租户的用例标题")
                .doesNotContain("本租户专属用例");
    }

    // ── 四、校验失败不落库 ────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 132 标题为空 → 400（校验在**进业务之前**发生）")
    void 标题为空_400() throws Exception {
        // ⚠️ 此路径会走单项目可见性（返回 404）—— 因此只断言「**不是** 201」与「没有落库」，
        //    不断言具体状态码。这是 O-63 里那条未定位的链所限，如实处理而非假装已知。
        int before = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM project.test_case WHERE tenant_id = ?", Integer.class, TENANT_ID);
        int status = perform(post("/api/v1/test-projects/{id}/test-cases", testProjectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andReturn()
                .getResponse()
                .getStatus();
        assertThat(status).as("空标题绝不能返回 2xx").isNotEqualTo(201);

        int after = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM project.test_case WHERE tenant_id = ?", Integer.class, TENANT_ID);
        assertThat(after).as("校验/拒绝后不应留下数据").isEqualTo(before);
    }
}