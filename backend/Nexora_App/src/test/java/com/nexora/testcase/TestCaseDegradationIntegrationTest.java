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
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M09 <strong>依赖降级的集成测试</strong>（契约 §1.7）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>第九十八轮之前的收官记录里一直挂着一条待办：「M09 的详情类端点是否补
 * {@code degradations}（需逐端点对照契约）」。核对的结论是——<strong>确实没有</strong>：
 * {@code Nexora_TestCase} 的 web 层有 35 处 {@code Result.success(...)}，
 * <strong>没有一处</strong>传第二个参数。适配器里的降级记录被记下来了，
 * 却<strong>没有通道送到响应</strong>。
 *
 * <p>这和第 94 轮修 M08 {@code TaskController#detail} 是同一个缺陷形态：
 * 「降级在适配器里被记录，却到不了响应 ⇒ 前端看到空值，无从区分
 * 「本来就没有」与「依赖挂了」」。
 *
 * <h2>覆盖的 6 条（对应契约 §1.7 的四行影响）</h2>
 * <table border="1">
 *   <caption>用例与判据</caption>
 *   <tr><th>行</th><th>场景</th><th>要求</th></tr>
 *   <tr><td>§1.7-1</td><td>M02 读员工失败 → <b>详情</b></td>
 *       <td>{@code createdByName} 为 {@code null} + {@code degradations} 有 {@code organization} 一条，接口 <b>200</b></td></tr>
 *   <tr><td>§1.7-1</td><td>M02 读员工失败 → <b>版本列表</b> / <b>变更记录</b> / <b>测试项目列表</b></td>
 *       <td>同上（三个端点各自独立验证通道）</td></tr>
 *   <tr><td>§1.7-4</td><td>M07 读需求失败 → <b>详情</b></td>
 *       <td>{@code requirementTitle} 为 {@code null} + {@code degradations}，接口 <b>200</b></td></tr>
 *   <tr><td>§1.7-5</td><td>M08 读任务失败 → <b>详情</b></td>
 *       <td>{@code taskTitle} 为 {@code null} + {@code degradations}，接口 <b>200</b></td></tr>
 *   <tr><td>§1.7-1</td><td>M04 读优先级标签失败 → <b>用例列表</b></td>
 *       <td>{@code priorityLabel} 为 {@code null} + {@code degradations}，接口 <b>200</b></td></tr>
 * </table>
 *
 * <h2>⚠️ 三条桩法要点（前几轮踩过的坑，这里一次性避开）</h2>
 * <ul>
 *   <li><b>桩类型必须是 {@code DataAccessException}</b>——适配器只捕具体类型，
 *       桩 {@code NexoraException} 会绕过 catch 走全局处理器（180 / 183 各踩一次）；</li>
 *   <li><b>必须先让前置集合非空</b>——详情里的 {@code requirementTitle} 在
 *       {@code requirementId == null} 时根本不查 M07，桩永不触发（183 的同一个坑）；</li>
 *   <li><b>断言具体状态码</b>——{@code is5xxServerError()} 会把 500 也放过，
 *       而 500 正是这个缺陷原来的表现。</li>
 * </ul>
 *
 * <h2>⚠️ {@code @MockitoBean} 是整体替换</h2>
 * <p>被桩的门面不会再走真实实现，因此 {@link #准备()} 必须给出<strong>「一切正常」的默认桩</strong>，
 * 需要降级的用例再覆盖成抛异常。否则连「建用例」这种正常路径都会因拿到 {@code null} 而失败。
 */
class TestCaseDegradationIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_900_701L;

    private static final long ORGANIZATION_ID = 77_000_701L;

    /** M02 组织门面（桩）——详情的 createdByName / 版本 / 变更记录 / 测试项目都用它。 */
    @MockitoBean
    private OrganizationQueryFacade organizationQueryFacade;

    /** M07 需求门面（桩）。 */
    @MockitoBean
    private RequirementQueryFacade requirementQueryFacade;

    /** M08 任务门面（桩）。 */
    @MockitoBean
    private TaskQueryFacade taskQueryFacade;

    /** M04 系统字典门面（桩）——用例列表的 priorityLabel。 */
    @MockitoBean
    private DictionaryFacade dictionaryFacade;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TestProjectRepository testProjectRepository;

    /** M06 项目标识（由 {@code save} 返回，自增）。 */
    private long m06ProjectId;

    private long testProjectId;

    /**
     * 建 M06 项目 + 测试项目 + 会话 + <strong>正常默认桩</strong>。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        m06ProjectId = projectRepository.save(Project.create(
                TENANT_ID, ORGANIZATION_ID,
                new ProjectCode("TDGD"), new ProjectName("降级集成测试项目"),
                null, null, null, null, "integration-test")).id();
        testProjectId = testProjectRepository.insert(TestProject.create(
                TENANT_ID, m06ProjectId, "降级测试项目", null, "tester", Instant.now())).id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // ⚠️ 默认 = 「一切正常」：被桩的门面不再走真实实现，不给默认值会让正常路径也失败
        when(organizationQueryFacade.findEmployeeByUserId(anyLong(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(Optional.of(员工快照()));
        when(organizationQueryFacade.findEmployee(anyLong(), anyLong()))
                .thenReturn(Optional.of(员工快照()));
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(需求快照()));
        when(requirementQueryFacade.isRequirementWritable(anyLong(), anyLong())).thenReturn(true);
        when(taskQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(任务快照()));
        when(taskQueryFacade.isTaskWritable(anyLong(), anyLong())).thenReturn(true);
        when(dictionaryFacade.items(anyLong(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(List.of(
                        new DictionaryItemSnapshot(1L, "P1", "紧急", "P1", 1, true),
                        new DictionaryItemSnapshot(2L, "P2", "高", "P2", 2, true)));
    }

    // ── 一、详情：三类跨模块名字各自降级 ──────────────────────────────

    @Test
    @DisplayName("⚠️ M07 读需求失败 → 详情 requirementTitle 为 null + degradations，接口仍 200")
    void 详情需求标题降级() throws Exception {
        long caseId = 建用例("需求标题降级");
        // ⚠️ 必须先**真的挂上**一条需求：requirementId 为 null 时详情根本不查 M07，
        //    桩永不触发（183 踩过的同一个坑）
        关联需求(caseId, 456L).andExpect(status().isOk());

        // 关联已落库，现在让 M07 **读**失败（真实形态：数据访问异常）
        when(requirementQueryFacade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("M07 库不可用"));

        String body = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat((Object) JsonPath.read(body, "$.data.requirementTitle"))
                .as("标题降级为 null（前端显示「需求 #456」）")
                .isNull();
        assertThat(降级依赖(body))
                .as("必须有一条 requirement 降级：否则前端把「模块挂了」读成「本来没关联」")
                .contains("requirement");
    }

    @Test
    @DisplayName("⚠️ M08 读任务失败 → 详情 taskTitle 为 null + degradations，接口仍 200")
    void 详情任务标题降级() throws Exception {
        long caseId = 建用例("任务标题降级");
        关联任务(caseId, 789L).andExpect(status().isOk());

        when(taskQueryFacade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("M08 库不可用"));

        String body = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat((Object) JsonPath.read(body, "$.data.taskTitle")).isNull();
        assertThat(降级依赖(body)).contains("task");
    }

    @Test
    @DisplayName("⚠️ M02 读员工失败 → 详情 createdByName 为 null + degradations，接口仍 200")
    void 详情创建人姓名降级() throws Exception {
        long caseId = 建用例("创建人姓名降级");

        when(organizationQueryFacade.findEmployeeByUserId(anyLong(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new DataAccessResourceFailureException("M02 库不可用"));

        String body = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat((Object) JsonPath.read(body, "$.data.createdByName")).isNull();
        assertThat(降级依赖(body)).contains("organization");
    }

    // ── 二、其余三个读端点也要有通道（缺一个就是「有的接口提示、有的不提示」）──

    @Test
    @DisplayName("⚠️ M02 故障 → 版本列表带 degradations")
    void 版本列表降级通道() throws Exception {
        long caseId = 建用例("版本列表降级");
        // ⚠️ **必须先造出一条版本记录**：`TestCaseVersionQueryService#list` 是对
        //    `slice.items()` 做 stream —— 集合为空时**根本不调** employeeNameOfOperator，
        //    桩永不触发（183「空集合提前返回」的同一个坑）。
        //    版本只在「更新**会触发版本的字段**」时追加（创建不写版本；改标题不触发）。
        改前置条件(caseId, "前置条件-制造版本");

        when(organizationQueryFacade.findEmployeeByUserId(anyLong(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new DataAccessResourceFailureException("M02 库不可用"));

        String body = perform(get("/api/v1/test-cases/" + caseId + "/versions"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat((List<?>) JsonPath.read(body, "$.data.records"))
                .as("先有一条版本，否则 stream 为空、姓名解析不会跑")
                .isNotEmpty();
        assertThat(降级依赖(body)).contains("organization");
    }

    @Test
    @DisplayName("⚠️ M02 故障 → 变更记录带 degradations")
    void 变更记录降级通道() throws Exception {
        long caseId = 建用例("变更记录降级");
        // ⚠️ 同上：变更记录为空时不会解析操作人姓名，必须先制造一条
        改前置条件(caseId, "前置条件-制造变更记录");

        when(organizationQueryFacade.findEmployeeByUserId(anyLong(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new DataAccessResourceFailureException("M02 库不可用"));

        String body = perform(get("/api/v1/test-cases/" + caseId + "/change-logs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat((List<?>) JsonPath.read(body, "$.data.records")).isNotEmpty();
        assertThat(降级依赖(body)).contains("organization");
    }

    @Test
    @DisplayName("⚠️ M02 故障 → 测试项目列表带 degradations")
    void 测试项目列表降级通道() throws Exception {
        when(organizationQueryFacade.findEmployeeByUserId(anyLong(),
                org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new DataAccessResourceFailureException("M02 库不可用"));

        String body = perform(get("/api/v1/projects/" + m06ProjectId + "/test-projects"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(降级依赖(body)).contains("organization");
    }

    // ── 三、M04：优先级标签（此前 guard.degradations() 根本没汇总它）────────

    @Test
    @DisplayName("⚠️ M04 读优先级标签失败 → priorityLabel 为 null + degradations（system 一条）")
    void 用例列表优先级标签降级() throws Exception {
        // ⚠️ 这条守的是一个**真实缺口**：TestCaseAccessGuard#degradations() 只汇总
        //    四个门面（project / organization / requirement / task），**不含 M04**。
        //    若列表只转发 guard，优先级标签降级时响应里没有任何提示，
        //    用户看到「优先级显示成 P1 原始编码」却不知道为什么。
        //
        // ⚠️ 必须**先有一条用例**：列表为空时 toView 仍会调 priorityLabels，
        //    但断言 records[0] 会先失败，测不到真正要测的那一半。
        建用例("优先级标签降级");

        when(dictionaryFacade.items(anyLong(), org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new DataAccessResourceFailureException("M04 库不可用"));

        String body = perform(get("/api/v1/test-projects/" + testProjectId + "/test-cases"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<Map<String, Object>> records = JsonPath.read(body, "$.data.records");
        assertThat(records).as("先建一条用例，否则列表为空、标签解析根本不会跑").isNotEmpty();
        assertThat((Object) records.get(0).get("priorityLabel"))
                .as("标签解析失败时显示原始编码（null），而不是整页 500")
                .isNull();
        assertThat(降级依赖(body))
                .as("system 降级必须在响应里——guard 不含 M04，列表必须自己合并")
                .contains("system");
    }

    @Test
    @DisplayName("无降级时 degradations 不出现（不能每次都挂一条假提示）")
    void 一切正常时不产生降级() throws Exception {
        long caseId = 建用例("一切正常");

        String body = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 「读不到」与「确实没有」必须区分，否则每次正常响应都会带一条假提示
        assertThat(降级依赖(body)).isEmpty();
    }

    // ── 夹具 ──────────────────────────────────────────────────────────

    /**
     * 取响应里的降级依赖名集合（无降级时为空）。
     *
     * <p>⚠️ <strong>不能用 {@code JsonPath.read(body, "$.degradations[*]...")}</strong>：
     * {@code Result} 的契约是「{@code degradations} 仅在确有降级时出现」
     * （见 {@code Result} 类注释），无降级时该字段<strong>整个缺席</strong>，
     * JsonPath 会抛 {@code PathNotFoundException} 而不是返回空。
     * 把它读成「断言失败」会掩盖真正的缺陷方向——「无降级时不出现」本身是对的。
     *
     * @param body 响应体
     * @return 依赖名列表
     */
    @SuppressWarnings("unchecked")
    private static List<String> 降级依赖(String body) {
        Object raw;
        try {
            raw = JsonPath.read(body, "$.degradations");
        } catch (com.jayway.jsonpath.PathNotFoundException absent) {
            return List.of();
        }
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        return ((List<Map<String, Object>>) list).stream()
                .map(item -> String.valueOf(item.get("dependency")))
                .toList();
    }

    /**
     * 员工快照。
     *
     * @return 快照
     */
    private static EmployeeSnapshot 员工快照() {
        return new EmployeeSnapshot(
                1001L, TENANT_ID, ORGANIZATION_ID, "u-testcase-owner", "工号1001", "张三",
                null, null, null, "ACTIVE", true, null, null, null, null);
    }

    /**
     * 需求快照（与用例同项目、可写）。
     *
     * @return 快照
     */
    private RequirementSnapshot 需求快照() {
        return new RequirementSnapshot(
                456L, TENANT_ID, m06ProjectId, "REQ-001", "登录超时", "ACTIVE", "STORY",
                null, null, null, "2026-01-01", "2026-01-01");
    }

    /**
     * 任务快照（与用例同项目、可写）。
     *
     * @return 快照
     */
    private TaskSnapshot 任务快照() {
        return new TaskSnapshot(
                789L, TENANT_ID, m06ProjectId, "TASK-001", "修复登录", "TODO", "TASK",
                null, null, null, null, "2026-01-01", "2026-01-01");
    }

    /**
     * 建用例。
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

    /**
     * 关联需求（version 自动读）。
     *
     * @param caseId        用例标识
     * @param requirementId 需求标识
     * @return 结果动作
     * @throws Exception 请求失败
     */
    private org.springframework.test.web.servlet.ResultActions 关联需求(
            long caseId, long requirementId) throws Exception {
        int version = 读版本(caseId);
        return perform(put("/api/v1/test-cases/" + caseId + "/requirement")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requirementId\":" + requirementId + ",\"present\":true,"
                        + "\"version\":" + version + "}"));
    }

    /**
     * 关联任务（version 自动读）。
     *
     * @param caseId 用例标识
     * @param taskId 任务标识
     * @return 结果动作
     * @throws Exception 请求失败
     */
    private org.springframework.test.web.servlet.ResultActions 关联任务(
            long caseId, long taskId) throws Exception {
        int version = 读版本(caseId);
        return perform(put("/api/v1/test-cases/" + caseId + "/task")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskId\":" + taskId + ",\"present\":true,"
                        + "\"version\":" + version + "}"));
    }

    /**
     * 读用例当前乐观锁版本。
     *
     * @param caseId 用例标识
     * @return 版本号
     * @throws Exception 请求失败
     */
    private int 读版本(long caseId) throws Exception {
        String body = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.version")).intValue();
    }

    /**
     * 改一个<strong>会触发新版本</strong>的字段（前置条件）。
     *
     * <p>⚠️ 只有 {@code steps} / {@code precondition} / {@code expectedResult} 在
     * {@code TestCaseVersionPolicy.VERSION_TRIGGERING_FIELDS} 里——<strong>改标题不会产生版本</strong>。
     * 而版本 / 变更记录列表为空时它们的 stream 不执行，姓名解析根本不会跑，
     * 桩就永远不会触发（183「空集合提前返回」的同一个坑）。
     *
     * @param caseId 用例标识
     * @param text   新的前置条件
     * @throws Exception 请求失败
     */
    private void 改前置条件(long caseId, String text) throws Exception {
        int version = 读版本(caseId);
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/test-cases/" + caseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"precondition\":\"" + text + "\",\"version\":" + version + "}"))
                .andExpect(status().isOk());
    }
}