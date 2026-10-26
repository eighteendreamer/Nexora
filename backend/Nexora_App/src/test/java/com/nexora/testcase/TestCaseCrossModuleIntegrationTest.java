package com.nexora.testcase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M09 <strong>跨模块关联的集成测试</strong>（`09-test-plan.md`「集成：」清单块承诺的
 * {@code TestCaseCrossModuleIntegrationTest}，用例 <b>159–165</b>）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>实测（2026-10-26）：`Nexora_TestCase/09-test-plan.md` 的「集成：」清单块**逐字承诺**了 5 个集成测试类，
 * 其中 {@code TestCaseCrossModuleIntegrationTest} 是**最后一个**（其余 4 个已补齐，
 * 登记在 {@code OPEN-DECISIONS.md} 的 <b>O-63</b>）。
 * ⚠️ 同批补的 4 个里**有 2 个各自抓出一个真缺口** ⇒ 这类测试值得逐条补齐。
 *
 * <h2>本类守的是「跨模块关联」的<u>三个判定与顺序</u></h2>
 * <p>{@code RequirementFacadeAdapter.requireLinkable} 的注释**逐字写明**顺序**不可调换**：
 * <pre>
 * ① findById 拿快照                     不存在 → 404 TEST_CASE_LINK_TARGET_NOT_FOUND
 * ② 快照 projectId ≠ 用例 projectId      跨项目 → 409 TEST_CASE_LINK_CROSS_PROJECT
 * ③ isRequirementWritable 为 false      不可写 → 409 TEST_CASE_LINK_TARGET_NOT_WRITABLE
 * </pre>
 * <p>⚠️ <b>为什么 ① 必须单独判</b>：{@code isRequirementWritable} 对「不存在」也返回 {@code false}，
 * 若只调它，用户会看到「目标不可写」而真实原因是「这个 id 根本不存在」——
 * <b>错误消息指向错误的字段</b>（M07 的 O-27 教训）。⇒ 本类的 164 就是守这条。
 *
 * <h2>覆盖的 7 条</h2>
 * <table border="1">
 *   <caption>用例与判据</caption>
 *   <tr><th>用例</th><th>场景</th><th>要求</th></tr>
 *   <tr><td>159</td><td>关联可写的需求</td><td>成功</td></tr>
 *   <tr><td>160</td><td>需求不可写</td><td><b>409</b> <code>TEST_CASE_LINK_TARGET_NOT_WRITABLE</code>（⚠️ 09 曾写 403，已按契约更正）</td></tr>
 *   <tr><td>161</td><td>任务不可写</td><td><b>409</b>（<b>同一错误码</b>）</td></tr>
 *   <tr><td>162</td><td><b>M07 门面抛异常</b></td><td><b>失败</b>（fail-closed，不是「跳过校验」）</td></tr>
 *   <tr><td>163</td><td><b>M08 门面抛异常</b></td><td><b>失败</b></td></tr>
 *   <tr><td>164</td><td><b>M07 返回「查不到」</b></td><td>★ <b>404</b>（<b>不是</b>「不可写」）—— 错误消息要指向正确的字段</td></tr>
 *   <tr><td>165</td><td>关联别的项目的需求</td><td><b>409</b> <code>TEST_CASE_LINK_CROSS_PROJECT</code></td></tr>
 * </table>
 *
 * <h2>⚠️ 桩法要点（前三轮踩过的坑，这里一次性避开）</h2>
 * <ul>
 *   <li>{@code @MockitoBean} 是<b>整体替换</b> bean ⇒ <b>必须先给「正常」默认桩</b>
 *       （否则连建用例都会 404）；</li>
 *   <li>桩异常要抛 <b>{@code NexoraException}</b>（门面的真实异常类型）——
 *       适配器只 catch 具体类型（checkstyle 禁 catch 泛型）；</li>
 *   <li>M06 的项目标识<b>用 {@code save} 的返回值</b>（自增，不是硬编码常量）。</li>
 * </ul>
 */
class TestCaseCrossModuleIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_900_501L;

    private static final long ORGANIZATION_ID = 77_000_501L;

    /** M07 需求查询门面（桩）。 */
    @MockitoBean
    private RequirementQueryFacade requirementQueryFacade;

    /** M08 任务查询门面（桩）。 */
    @MockitoBean
    private TaskQueryFacade taskQueryFacade;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TestProjectRepository testProjectRepository;

    /** M06 项目标识（由 `save` 返回，自增）。 */
    private long m06ProjectId;

    private long testProjectId;

    /**
     * 建 M06 项目 + 测试项目 + 会话 + **正常默认桩**。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        m06ProjectId = projectRepository.save(Project.create(
                TENANT_ID, ORGANIZATION_ID,
                new ProjectCode("TXMD"), new ProjectName("跨模块集成测试项目"),
                null, null, null, null, "integration-test")).id();
        testProjectId = testProjectRepository.insert(TestProject.create(
                TENANT_ID, m06ProjectId, "跨模块测试项目", null, "tester", Instant.now())).id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // ⚠️ **默认桩 = 「一切正常」**（`@MockitoBean` 整体替换 bean，不给默认值会让正常路径失败）。
        // 本项目的需求 / 任务快照：projectId 与用例同项目、状态可写。
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(需求快照(m06ProjectId)));
        when(requirementQueryFacade.isRequirementWritable(anyLong(), anyLong())).thenReturn(true);
        when(taskQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(任务快照(m06ProjectId)));
        when(taskQueryFacade.isTaskWritable(anyLong(), anyLong())).thenReturn(true);
    }

    // ── 159：关联可写的需求 → 成功 ────────────────────────────────────

    @Test
    @DisplayName("⚠️ 159 关联**可写**的需求 → 成功，且回读能看到关联")
    void 关联可写需求成功() throws Exception {
        long caseId = 建用例("关联需求成功");

        关联需求(caseId, 456L, true).andExpect(status().isOk());

        // ⚠️ 写 2xx **不等于**关联上了 —— 必须回读
        String detail = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(detail, "$.data.requirementId")).longValue())
                .as("回读应看到关联的需求 id")
                .isEqualTo(456L);
    }

    // ── 160 / 161：目标不可写 → 403（同一错误码）──────────────────────

    @Test
    @DisplayName("⚠️ 160 需求**不可写** → **409** TEST_CASE_LINK_TARGET_NOT_WRITABLE")
    void 需求不可写() throws Exception {
        long caseId = 建用例("需求不可写");
        when(requirementQueryFacade.isRequirementWritable(anyLong(), anyLong())).thenReturn(false);

        // ⚠️ **409 不是 403**（2026-10-27 核实）：`04-api-contract.md` §2.2 的**错误码表**
        //    **逐字写着** `TEST_CASE_LINK_TARGET_NOT_WRITABLE` → **409**。而 **09 测试计划写 403**
        //    ⇒ ⚠️ **两份文档冲突**，按 `MEMORY.md` 1.8「选权威来源并回写另一处」：
        //    **契约是权威**（它给了完整的码→HTTP 表）；**09 那两行已更正**。
        String body = 关联需求(caseId, 456L, true)
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();
        assertThat(body)
                .as("错误码必须是 TEST_CASE_LINK_TARGET_NOT_WRITABLE")
                .contains("TEST_CASE_LINK_TARGET_NOT_WRITABLE");
    }

    @Test
    @DisplayName("⚠️ 161 任务**不可写** → **409**（**同一错误码**，文案区分）")
    void 任务不可写() throws Exception {
        long caseId = 建用例("任务不可写");
        when(taskQueryFacade.isTaskWritable(anyLong(), anyLong())).thenReturn(false);

        String body = 关联任务(caseId, 789L, true)
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();
        assertThat(body)
                .as("★ 与需求侧**同一个错误码**（契约要求「同一错误码、文案区分」）；HTTP 同样是 409")
                .contains("TEST_CASE_LINK_TARGET_NOT_WRITABLE");
    }

    // ── 162 / 163：门面抛异常 → 失败（fail-closed）────────────────────

    @Test
    @DisplayName("⚠️⚠️ 162 **M07 门面抛异常** → **失败**（fail-closed，不是「跳过校验」）")
    void M07门面异常_失败() throws Exception {
        long caseId = 建用例("M07 异常");
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenThrow(依赖不可用());

        // ⚠️ 断言的是「**失败**」而不是某个具体码：契约要求 fail-closed。
        //    ⚠️ 若实现把异常吞掉当「校验通过」，这里会得到 200 —— 那才是缺陷。
        关联需求(caseId, 456L, true).andExpect(status().is5xxServerError());
    }

    @Test
    @DisplayName("⚠️⚠️ 163 **M08 门面抛异常** → **失败**（同上）")
    void M08门面异常_失败() throws Exception {
        long caseId = 建用例("M08 异常");
        when(taskQueryFacade.findById(anyLong(), anyLong()))
                .thenThrow(依赖不可用());

        关联任务(caseId, 789L, true).andExpect(status().is5xxServerError());
    }

    // ── 164：门面返回「查不到」→ 404（不是「不可写」）─────────────────

    @Test
    @DisplayName("⚠️⚠️ 164 M07 返回 **Optional.empty()** → **404**（★ 不是「不可写」—— 消息要指向正确字段）")
    void 需求查不到_404而非不可写() throws Exception {
        long caseId = 建用例("需求查不到");
        when(requirementQueryFacade.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        String body = 关联需求(caseId, 456L, true)
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertThat(body)
                .as("★ 必须是 TEST_CASE_LINK_TARGET_NOT_FOUND —— 若报「不可写」，"
                        + "用户会去查状态而真实原因是「这个 id 根本不存在」（M07 的 O-27 教训）")
                .contains("TEST_CASE_LINK_TARGET_NOT_FOUND");
    }

    // ── 165：跨项目 → 409 ─────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 165 关联**别的项目**的需求 → 409 TEST_CASE_LINK_CROSS_PROJECT")
    void 跨项目需求_409() throws Exception {
        long caseId = 建用例("跨项目需求");
        // 快照的 projectId 指向**另一个项目**
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(需求快照(m06ProjectId + 9_999L)));

        String body = 关联需求(caseId, 456L, true)
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();
        assertThat(body)
                .as("跨项目必须是 TEST_CASE_LINK_CROSS_PROJECT")
                .contains("TEST_CASE_LINK_CROSS_PROJECT");
    }

    @Test
    @DisplayName("⚠️ 165b 需求的 projectId 为 **null**（DRAFT 未定项目）→ 409（不能证明它在本项目里）")
    void 需求无项目_409() throws Exception {
        long caseId = 建用例("需求无项目");
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(需求快照(null)));

        关联需求(caseId, 456L, true).andExpect(status().isConflict());
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 构造一个需求快照。
     *
     * @param projectId 所属 M06 项目（可为 {@code null}）
     * @return 快照
     */
    private static RequirementSnapshot 需求快照(Long projectId) {
        return new RequirementSnapshot(
                456L, TENANT_ID, projectId, "REQ-001", "登录超时", "ACTIVE", "STORY", null, null,
                null, "2026-01-01", "2026-01-01");
    }

    /**
     * 构造一个任务快照。
     *
     * @param projectId 所属 M06 项目
     * @return 快照
     */
    private static TaskSnapshot 任务快照(Long projectId) {
        return new TaskSnapshot(
                789L, TENANT_ID, projectId, "TASK-001", "修复登录", "TODO", "TASK",
                null, null, null, null, "2026-01-01", "2026-01-01");
    }

    /**
     * 「依赖不可用」的错误（门面的真实异常类型）。
     *
     * @return 异常
     */
    private static NexoraException 依赖不可用() {
        return new NexoraException(TestCaseApiErrorCode.API_DEPENDENCY_MISSING, "模拟跨模块依赖不可用");
    }

    /**
     * 关联需求（version 自动读）。
     *
     * @param caseId        用例标识
     * @param requirementId 需求标识
     * @param present       关联（true）/ 解除（false）
     * @return 结果动作
     * @throws Exception 请求失败
     */
    private org.springframework.test.web.servlet.ResultActions 关联需求(
            long caseId, long requirementId, boolean present) throws Exception {
        int version = 读版本(caseId);
        return perform(put("/api/v1/test-cases/" + caseId + "/requirement")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requirementId\":" + requirementId + ",\"present\":" + present
                        + ",\"version\":" + version + "}"));
    }

    /**
     * 关联任务（version 自动读）。
     *
     * @param caseId 用例标识
     * @param taskId 任务标识
     * @param present 关联（true）/ 解除（false）
     * @return 结果动作
     * @throws Exception 请求失败
     */
    private org.springframework.test.web.servlet.ResultActions 关联任务(
            long caseId, long taskId, boolean present) throws Exception {
        int version = 读版本(caseId);
        return perform(put("/api/v1/test-cases/" + caseId + "/task")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskId\":" + taskId + ",\"present\":" + present
                        + ",\"version\":" + version + "}"));
    }

    /**
     * 读用例当前版本号。
     *
     * @param caseId 用例标识
     * @return 版本号
     * @throws Exception 请求失败
     */
    private int 读版本(long caseId) throws Exception {
        String detail = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(detail, "$.data.version")).intValue();
    }

    /**
     * 建一个用例（走 HTTP），返回用例标识。
     *
     * @param title 标题
     * @return 用例标识
     * @throws Exception 请求失败
     */
    private long 建用例(String title) throws Exception {
        MvcResult result = perform(post("/api/v1/test-projects/" + testProjectId + "/test-cases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
    }
}