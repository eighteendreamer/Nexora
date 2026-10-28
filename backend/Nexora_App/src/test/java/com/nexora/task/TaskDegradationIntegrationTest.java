package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.requirement.api.RequirementQueryFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M08 <strong>依赖降级 / fail-closed 的集成测试</strong>
 * （`09-test-plan.md`「集成：」清单块承诺的 {@code TaskDegradationIntegrationTest}，用例 <b>179–184</b>）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>实测（2026-10-26）：`Nexora_Task/09-test-plan.md` 的「集成：」清单块**逐字承诺**了 4 个集成测试类，
 * 其中 {@code TaskDegradationIntegrationTest} 与 {@code TaskEventIntegrationTest} **此前都不存在**
 * （登记在 `OPEN-DECISIONS.md` 的 <b>O-63</b>）。`TaskEventIntegrationTest` 已在上一轮补齐
 * —— ⚠️ 且**它一写就抓出一个真缺陷**（契约 D78 未兑现）。
 *
 * <h2>本类守的是<strong>「上游挂了怎么办」</strong>——两类方向相反的要求</h2>
 * <table border="1">
 *   <caption>用例与判据</caption>
 *   <tr><th>用例</th><th>场景</th><th>要求（★ = 错方向会越权/丢数据）</th></tr>
 *   <tr><td>181</td><td>M06 不可用 → <b>写</b>任务</td><td>★ <b>失败</b>（fail-closed）—— 不能「放行」</td></tr>
 *   <tr><td>180</td><td>M07 不可用 → <b>写</b>关联</td><td>★ <b>失败</b>（fail-closed）</td></tr>
 *   <tr><td>182</td><td>M06 不可用 → 读<b>任务池</b></td><td>★ <code>items == []</code> + <code>degradations</code> ——
 *       <b>绝不能返回全部</b>（那是越权）</td></tr>
 *   <tr><td>183</td><td>M06 的 <code>labelsOf</code> 抛异常 → 详情</td><td><code>labels == []</code> + <code>degradations</code>，但接口本身 <b>200</b></td></tr>
 *   <tr><td>184</td><td>M06 的 <code>cyclesOf</code> 抛异常 → 看板</td><td>迭代为 <code>null</code> + <code>degradations</code>，接口 <b>200</b></td></tr>
 *   <tr><td>186</td><td>M07 的 <code>findAllByIds</code> 抛异常 → 详情</td><td><code>requirements == []</code> + <code>degradations</code>，接口 <b>200</b></td></tr>
 * </table>
 *
 * <h2>⚠️ 为什么「读可降级、写必须失败」（`MEMORY.md` 4.3）</h2>
 * <p>读：拿不到可见性就<b>返回空</b>——方向指向「看得少」，用户看得见结果为空，<b>不越权</b>。
 * <p>写：拿不到可见性就<b>拒绝</b>——若放行，等于「依赖挂了 = 所有人可写任何项目」。
 * <p>⚠️ <b>两条方向必须分开断言</b>：只测「读降级」会漏掉「写放行」，只测「写拒绝」会漏掉「读返回全部」。
 *
 * <h2>⚠️ 桩法：{@code @MockitoBean}</h2>
 * <p>M08 的适配器用 {@code ObjectProvider<XxxFacade>} 注入 ⇒ 提供一个 mock bean 即可让
 * {@code getIfAvailable()} 拿到它、并在需要时抛异常（`MEMORY.md` 2.21）。
 * 与 {@code AiApiIntegrationTest} 同一手法。
 */
class TaskDegradationIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_601_001L;

    private static final long ORGANIZATION_ID = 7_701_001L;

    /** M06 查询门面（桩）。 */
    @MockitoBean
    private ProjectQueryFacade projectQueryFacade;

    /** M06 可见性门面（桩）。 */
    @MockitoBean
    private ProjectVisibilityFacade projectVisibilityFacade;

    /** M07 需求查询门面（桩）。 */
    @MockitoBean
    private RequirementQueryFacade requirementQueryFacade;

    @Autowired
    private ProjectRepository projectRepository;

    /** M06 项目标识 —— ⚠️ 由 {@code save} 返回（自增），不能硬编码（O-63 实测踩到）。 */
    private long projectId;

    /**
     * 建 M06 项目 + 建立会话。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        projectId = projectRepository.save(Project.create(
                TENANT_ID,
                ORGANIZATION_ID,
                new ProjectCode("TDEG"),
                new ProjectName("降级集成测试项目"),
                null,
                null,
                null,
                null,
                "integration-test")).id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // ⚠️⚠️ **必须先给「正常」的默认桩**（2026-10-26 实测踩到）：
        //    `@MockitoBean` 是**整体替换** bean（不是包一层），因此被桩的门面**不会**再走真实实现。
        //    若不给默认值，连「建任务」这种正常路径都会因为拿到 null 而 404。
        //    ⇒ 默认设为「一切正常」，需要降级的用例再**覆盖**成抛异常。
        when(projectQueryFacade.projectRoleOf(anyLong(), anyLong(), anyLong()))
                .thenReturn(java.util.Optional.of("OWNER"));
        when(projectQueryFacade.isProjectWritable(anyLong(), anyLong())).thenReturn(true);
        when(projectQueryFacade.labelsOf(anyLong(), anyLong())).thenReturn(java.util.List.of());
        when(projectQueryFacade.cyclesOf(anyLong(), anyLong())).thenReturn(java.util.List.of());
        when(projectQueryFacade.findById(anyLong(), anyLong()))
                .thenReturn(java.util.Optional.of(new com.nexora.project.api.ProjectSnapshot(
                        projectId, TENANT_ID, ORGANIZATION_ID, "TDEG", "降级集成测试项目",
                        "ACTIVE", null, null, null, null, "2026-01-01", "2026-01-01")));
        when(projectVisibilityFacade.visibleProjects(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(com.nexora.project.api.VisibleProjects.all());
        when(projectVisibilityFacade.isProjectVisible(anyLong(), anyLong(), anyLong()))
                .thenReturn(true);
    }

    // ── 一、写路径必须 fail-closed ────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 181 M06 不可用 → **写任务拒绝**（fail-closed，不是「放行」）")
    void M06不可用时写任务被拒() throws Exception {
        // ⚠️⚠️ 桩**必须打在实际会被调用的那个方法上**（2026-10-26 实测踩到）：
        //    ① 我最初桩 `projectRoleOf` ⇒ **不生效**：`TaskAccessGuard.actorOfProject` 用
        //       `employeeId.flatMap(...)`，而集成测试账号**没有员工身份** ⇒ 短路、方法不被调用；
        //    ② 即便被调用，`TENANT_OWNER` 是**治理者**（`governor() == true`）⇒ 按设计**绕过项目角色**。
        //    ⇒ 改桩 `isProjectWritable`：它是 `requireWritableProject` 的**唯一**判据、
        //      且在 `requireProjectCreatable`（创建路径第 2 个守卫）上必然被调用。
        when(projectQueryFacade.isProjectWritable(anyLong(), anyLong()))
                .thenThrow(new com.nexora.core.common.exception.NexoraException(
                        com.nexora.task.api.TaskApiErrorCode.API_DEPENDENCY_MISSING,
                        "模拟 M06 不可用"));

        perform(post("/api/v1/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"M06 挂了还想建任务","taskType":"TASK"}
                                """.formatted(projectId)))
                .andExpect(status().is5xxServerError());
    }

    @Test
    @DisplayName("⚠️⚠️ 180 M07 不可用 → **写关联拒绝**（fail-closed）")
    void M07不可用时写关联被拒() throws Exception {
        long taskId = 建任务("M07 挂了还想挂需求");
        // ⚠️ 桩类型必须是 **DataAccessException**（2026-10-29 更正）：
        //    原来抛的是 `NexoraException`，它**不经过**适配器的 catch，
        //    而是直接冒到全局处理器被映射成 503 —— 用例是绿的，但
        //    「门面调用抛数据访问异常」这条分支一次都没跑到（与 183 原桩类型错误同型）。
        when(requirementQueryFacade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException(
                        "模拟 M07 库不可用"));

        perform(put("/api/v1/tasks/" + taskId + "/requirements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requirementIds\":[1,2],\"version\":0}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("⚠️ 186 M07 的 findAllByIds 抛异常 → 详情 `requirements == []` + `degradations`，接口仍 200")
    void M07读取失败时详情关联需求降级() throws Exception {
        long taskId = 建任务("需求降级");
        // ⚠️ 必须先**真的挂上**一条关联需求：`requirementsOf` 在
        //    `requirementIds.isEmpty()` 时**提前返回**，根本不会调 M07，
        //    桩永不触发（183 踩过的同一个坑：先挂标签，才测得到标签降级）。
        when(requirementQueryFacade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.List.of(需求快照()));
        when(requirementQueryFacade.isRequirementWritable(anyLong(), anyLong())).thenReturn(true);
        perform(put("/api/v1/tasks/" + taskId + "/requirements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requirementIds\":[9001],\"version\":0}"))
                .andExpect(status().isOk());

        // 关联已落库，现在让 M07 **读**失败（真实形态：数据访问异常）
        when(requirementQueryFacade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException(
                        "M07 库不可用"));

        String body = perform(get("/api/v1/tasks/" + taskId))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // ★ 方向：关联区为空（看得少），接口仍 200 —— 不是整页 500
        assertThat((java.util.List<?>) JsonPath.read(body, "$.data.requirements"))
                .as("读路径降级：关联需求解析不出来 ⇒ 空列表，而不是让详情打不开")
                .isEmpty();
        assertThat(JsonPath.<java.util.List<?>>read(body, "$.degradations"))
                .as("空列表必须**配**一条降级记录，否则用户以为「这个任务本来就没关联需求」")
                .hasSize(1);
        assertThat(JsonPath.<String>read(body, "$.degradations[0].dependency"))
                .isEqualTo("requirement");
        assertThat(JsonPath.<String>read(body, "$.degradations[0].impact"))
                .isEqualTo("REQUIREMENT_READ_FAILED");
    }

    /**
     * 造一条与 {@code projectId} 同项目的需求快照。
     *
     * @return 需求快照
     */
    private com.nexora.requirement.api.RequirementSnapshot 需求快照() {
        return new com.nexora.requirement.api.RequirementSnapshot(
                9001L, TENANT_ID, projectId, "REQ-009001", "关联需求", "APPROVED",
                "STORY", null, null, null, "2026-01-01T00:00:00Z", "2026-01-01T00:00:00Z");
    }

    // ── 二、读路径必须降级（方向「看得少」）───────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 182 M06 不可用 → 任务池 `items == []` + `degradations`（★ 返回全部 = 越权）")
    void M06不可用时任务池返回空并降级() throws Exception {
        // ⚠️ 这里桩的是**可见性门面**（任务池用它算可见项目）
        // ⚠️ 抛 **NexoraException**（M06 门面的真实异常类型）—— 不是 `RuntimeException`：
        //    适配器只 catch 具体类型（checkstyle 禁 catch 泛型），抛泛型会绕过降级、直接 500。
        when(projectVisibilityFacade.visibleProjects(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenThrow(new com.nexora.core.common.exception.NexoraException(
                        com.nexora.task.api.TaskApiErrorCode.API_DEPENDENCY_MISSING,
                        "模拟 M06 不可用"));

        String body = perform(get("/api/v1/tasks"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // ★ 绝不能返回全部 —— 拿不到可见性时返回全部是明确的越权形状
        assertThat((java.util.List<?>) JsonPath.read(body, "$.data.records"))
                .as("★ M06 不可用 ⇒ 任务池必须是**空**，返回全部就是越权")
                .isEmpty();
        // ✅ 降级记录（`degradations`）此前**未达成**（`TaskQueryService.degradations()`
        //    是**无状态**的，只读 bean 存在性；「本次调用抛过异常」是**请求态**）。
        //    第八十七轮引入请求级 `DegradationCollector`、第九十二轮把 M06 适配器的
        //    「调用抛异常」分支接上之后，这一半**已达成** —— 于是从「如实断言现状」
        //    升级为「断言契约要求的完整行为」。
        // ⚠️ `hasSize(1)` 是**关键**：各模块的 `AccessGuard#degradations()` 是逐个适配器
        //    拼接的，而每个适配器都调 `DegradationCollector.merge(...)`。若 merge 不过滤
        //    `dependency`，同一条记录会被拼接 N 次（2026-10-28 实测到 2 条重复）。
        assertThat(JsonPath.<java.util.List<?>>read(body, "$.degradations"))
                .as("契约 §1.7 第 1 条：M06 不可用 ⇒ 空列表 **+ 一条**降级记录")
                .hasSize(1);
        assertThat(JsonPath.<String>read(body, "$.degradations[0].dependency"))
                .isEqualTo("project");
        assertThat(JsonPath.<String>read(body, "$.degradations[0].impact"))
                .as("impact 要能区分「可见范围读失败」与「模块整体不可用」")
                .isEqualTo("VISIBLE_SCOPE_UNAVAILABLE");
    }

    @Test
    @DisplayName("⚠️ 183 M06 的 labelsOf 抛异常 → 详情 `labels == []` + `degradations`，接口仍 200")
    void M06标签失效时详情降级() throws Exception {
        long taskId = 建任务("标签降级");
        // ⚠️ **先让任务真的挂上一个标签**：`TaskDetailQueryService#labelsOf` 在
        //    `labelIds` 为空时**提前返回**，根本不会调 M06 —— 少了这一步，
        //    本用例会「通过」但一次都没走到被守的分支（假绿，2026-10-28 实测发现）。
        when(projectQueryFacade.labelsOf(anyLong(), anyLong()))
                .thenReturn(java.util.List.of(
                        new com.nexora.project.api.ProjectLabelSnapshot(
                                9_701_001L, projectId, "BUG", "缺陷", "#f00")));
        perform(put("/api/v1/tasks/" + taskId + "/labels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"labelIds\":[9701001],\"version\":0}"))
                .andExpect(status().isOk());

        // 再让 M06 读标签失败。
        // ⚠️ 抛 **DataAccessException**（M06 读库失败时的真实异常类型）而不是
        //    `NexoraException`：读路径**只捕具体的数据访问异常**——把编程错误
        //    （参数写错抛的 `NexoraException`）也吞成「降级」会让缺陷静默。
        when(projectQueryFacade.labelsOf(anyLong(), anyLong()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("模拟库不可用"));

        String body = perform(get("/api/v1/tasks/" + taskId))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<java.util.List<?>>read(body, "$.data.labels"))
                .as("标签取不到 ⇒ 空数组（而不是 500，也不是「每个标签都已删除」）")
                .isEmpty();
        assertThat(JsonPath.<java.util.List<?>>read(body, "$.degradations"))
                .as("契约 §1.7 第 3 条：空标签列表 **+ 一条**降级")
                .hasSize(1);
        assertThat(JsonPath.<String>read(body, "$.degradations[0].impact"))
                .isEqualTo("LINK_METADATA_UNRESOLVED");
    }

    /**
     * ⚠️ 保留一个「降级记录确实会出现在**顶层**」的正向断言（防我把路径又写错）。
     *
     * <p>用**契约文档里的触发方式**（bean 缺失）不会在这里发生，因此只断言**结构约定**：
     * `degradations` 是 `Result` 的**顶层字段**、与 `data` 平级（不是 `data.degradations`）。
     */
    @Test
    @DisplayName("⚠️ 185 降级字段在**顶层**（`Result.degradations`，不是 `data.degradations`）")
    void 降级字段在顶层() throws Exception {
        // 无降级时该字段因 `@JsonInclude(NON_EMPTY)` **不序列化** —— 这本身就是契约 §1.7 的要求。
        String body = perform(get("/api/v1/tasks"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body)
                .as("无降级 ⇒ **不出现** `degradations` 字段（`@JsonInclude(NON_EMPTY)`，契约 §1.7）")
                .doesNotContain("\"degradations\"");
        assertThat(body)
                .as("⚠️ 它绝不是 `data` 的子字段 —— 路径写错会让所有降级断言静默失效")
                .doesNotContain("\"data\":{\"degradations\"");
    }

    @Test
    @DisplayName("⚠️ 184 M06 的 cyclesOf 抛异常 → 看板迭代为 null + `degradations`，接口 200")
    void M06迭代失效时看板降级() throws Exception {
        when(projectQueryFacade.cyclesOf(anyLong(), anyLong()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("模拟库不可用"));

        // ⚠️ 看板的 projectId 是 **@PathVariable**（`TaskProjectController` 的类级
        //    `@RequestMapping("/api/v1/projects/{projectId}")` + `@GetMapping("/tasks/board")`）
        // ⚠️ **必须带 `cycleId`**：`cycleView(...)` 在 `cycleId == null` 时直接返回 null，
        //    根本不会调 `cyclesOf` —— 少了这个参数本用例会「通过」但一次都没走到被守的分支
        //    （假绿，2026-10-28 实测发现）。
        String body = perform(get("/api/v1/projects/" + projectId + "/tasks/board")
                        .param("cycleId", "999"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<Object>read(body, "$.data.cycle"))
                .as("迭代取不到 ⇒ null（而不是 500）")
                .isNull();
        assertThat(JsonPath.<java.util.List<?>>read(body, "$.degradations"))
                .as("契约 §1.7 第 4 条：迭代不可解析 ⇒ **一条**降级")
                .hasSize(1);
        assertThat(JsonPath.<String>read(body, "$.degradations[0].impact"))
                .isEqualTo("LINK_METADATA_UNRESOLVED");
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 建一个任务（走 HTTP），返回任务标识。
     *
     * @param title 标题
     * @return 任务标识
     * @throws Exception 请求失败
     */
    private long 建任务(String title) throws Exception {
        MvcResult result = perform(post("/api/v1/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"%s","taskType":"TASK"}
                                """.formatted(projectId, title)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data.id")).longValue();
    }
}