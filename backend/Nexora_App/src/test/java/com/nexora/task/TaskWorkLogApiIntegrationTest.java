package com.nexora.task;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.organization.application.EmployeeCommandService;
import com.nexora.organization.application.command.OnboardEmployeeCommand;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 工时接口的端到端测试 —— <b>补 {@code O-36} 留下的那个缺口</b>。
 *
 * <h2>⚠️⚠️ 为什么这条用例必须存在</h2>
 * <p>{@code O-36}（工时 {@code PATCH} 返回过期的 {@code version}）已经修好了，
 * 但当时<b>没有</b>任何用例能证明它修好了 —— 原有断言打在 <b>DB 行</b>上
 * （{@code TaskPersistenceIntegrationTest.工时更新与删除} 断言 {@code row.version() == 1}），
 * 而「领域自增 + 仓储不自增」与「领域不自增 + 仓储自增」在<b>库</b>这一侧
 * <b>完全等价</b>，差别只在<b>响应</b>。
 *
 * <p>所以：把 {@code TaskWorkLog.update} 的 {@code version + 1} 改回去，
 * 上面那条持久化用例<b>依然全绿</b>。本类就是那个「会红的人」。
 *
 * <h2>⚠️ 断言的是<b>后果</b>，不是字段值</h2>
 * <p>「响应里 version 等于 1」只是中间量。真正伤到用户的是：
 * <b>前端按响应里的 version 再发一次修改会 409</b>。
 * 所以本类的主用例一路走到底 —— 用响应里的 version <b>再改一次</b>，必须成功。
 */
@DisplayName("O-36：工时 PATCH 返回的 version 必须能直接用于下一次修改")
class TaskWorkLogApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_901L;

    private static final String OPERATOR = "integration-test";

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private EmployeeCommandService employeeCommandService;

    private long projectId;

    private long employeeId;

    @BeforeEach
    void 准备() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // ⚠️ 工时登记人必须是**本租户在职员工**（TaskWorkLogPolicy#requireActiveEmployee）——
        //    所以必须先造企业、再造员工、再办入职（Employee.create 出来是 PENDING）
        long organizationId = organizationRepository.save(Organization.create(
                        TENANT_ID,
                        OrganizationCode.of("twl-org"),
                        OrganizationName.of("工时接口测试企业"),
                        null,
                        null,
                        null,
                        OPERATOR))
                .getId();
        Employee employee = employeeRepository.save(Employee.create(
                TENANT_ID,
                organizationId,
                EmployeeNo.of("W-LOG-1"),
                EmployeeName.of("工时登记人"),
                Email.of("wlog@example.com"),
                null,
                null,
                OPERATOR));
        employeeCommandService.onboardEmployee(
                TENANT_ID,
                organizationId,
                employee.getId(),
                new OnboardEmployeeCommand(LocalDate.now()),
                OPERATOR);
        employeeId = employee.getId();

        Project project = Project.create(
                TENANT_ID,
                organizationId,
                new ProjectCode("TWLOG"),
                new ProjectName("工时接口测试项目"),
                null,
                null,
                null,
                null,
                OPERATOR);
        projectId = projectRepository.save(project).id();
    }

    // ------------------------------------------------------------ 夹具

    private long 建任务() throws Exception {
        MvcResult result = perform(post("/api/v1/tasks")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"工时宿主任务"}
                                """.formatted(projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    private MvcResult 登记工时(long taskId) throws Exception {
        // ⚠️ 工作日期必须在过去：TaskWorkLogPolicy#requireValid 拒绝未来日期
        String body = """
                {"employeeId":%d,"workDate":"%s","hours":2.5,"note":"初稿"}
                """.formatted(employeeId, LocalDate.now().minusDays(1));
        return perform(post("/api/v1/tasks/" + taskId + "/work-logs")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private ResultActions 修改工时(long taskId, long workLogId, String hours, long version)
            throws Exception {
        String body = """
                {"workDate":"%s","hours":%s,"note":"改过","version":%d}
                """.formatted(LocalDate.now().minusDays(1), hours, version);
        return perform(patch("/api/v1/tasks/" + taskId + "/work-logs/" + workLogId)
                .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static long 读版本(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(
                        result.getResponse().getContentAsString(), "$.data.version"))
                .longValue();
    }

    // ------------------------------------------------------------ 用例

    @Test
    @DisplayName("修改后响应里的 version 是新的，且能直接用于下一次修改（O-36 的核心）")
    void 修改后版本号可直接复用() throws Exception {
        long taskId = 建任务();
        MvcResult created = 登记工时(taskId);
        long workLogId = ((Number) JsonPath.read(
                        created.getResponse().getContentAsString(), "$.data.id"))
                .longValue();
        long initialVersion = 读版本(created);
        org.assertj.core.api.Assertions.assertThat(initialVersion)
                .as("新建工时版本从 0 开始")
                .isZero();

        // 第一次修改：用新建时拿到的 version
        MvcResult first = 修改工时(taskId, workLogId, "3.5", initialVersion)
                
                .andExpect(status().isOk())
                // ⚠️ 这一条就是 O-36：修之前这里返回的是**旧值** 0
                .andExpect(jsonPath("$.data.version").value(initialVersion + 1))
                .andReturn();

        // ⚠️ 真正的后果：前端把响应里的 version 存起来，下一次修改直接用它
        long afterFirst = 读版本(first);
        MvcResult second = 修改工时(taskId, workLogId, "4", afterFirst)
                
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(afterFirst + 1))
                .andExpect(jsonPath("$.data.hours").value(4))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(读版本(second))
                .as("连续两次修改必须都能成功 —— 修之前第二次必然 409")
                .isEqualTo(afterFirst + 1);
    }

    @Test
    @DisplayName("反例：用过期 version 修改 → 409，且数据没有被改")
    void 过期版本被拒且数据未变() throws Exception {
        long taskId = 建任务();
        MvcResult created = 登记工时(taskId);
        long workLogId = ((Number) JsonPath.read(
                        created.getResponse().getContentAsString(), "$.data.id"))
                .longValue();
        long initialVersion = 读版本(created);

        // 先用当前版本改一次，把它推进到 initialVersion + 1
        修改工时(taskId, workLogId, "3.5", initialVersion).andExpect(status().isOk());

        // 再用**过期**的版本改：必须 409
        修改工时(taskId, workLogId, "9", initialVersion)
                
                .andExpect(status().isConflict());

        // ⚠️ 只断言 409 不够 —— 要回读确认「冲突的这次没有写进去」
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                        "/api/v1/tasks/" + taskId + "/work-logs")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].hours").value(3.5))
                .andExpect(jsonPath("$.data.items[0].version").value(initialVersion + 1));
    }
}
