package com.nexora.task;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.repository.RequirementRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * O-35 的<strong>守卫测试</strong>：树的 {@code rootId} 必须属于 URL 上的 {@code projectId}。
 *
 * <p><strong>为什么必须有这条测试</strong>：O-35 的缺陷形态是
 * 「URL 声明项目 A，响应里出现项目 B 的资源」——
 * 可见性判定是<strong>按用户</strong>做的，不按项目约束，因此
 * {@code findByIdVisible} 会正常放行一个属于其它项目的根节点。
 * 也就是说：**这个缺陷不会被任何「权限」测试发现**，因为没有权限被绕过，
 * 只是接口的<strong>作用域</strong>没被尊重。它只能靠「构造跨项目的参数」测出来。
 *
 * <p>走真实 HTTP（不直接调服务层）：这个缺陷在「URL 参数有没有真的参与校验」这一环上，
 * 与 O-19 / O-23 / O-24 同类——**单元测试测不出接线**。
 *
 * <p><strong>M07 / M08 两侧都覆盖</strong>：两处是同一个写法。
 * 只修一侧会让它变成「一处修、一处漏」（M08 联调报告已踩过这个形态）。
 *
 * <p>断言口径：不符返回 <strong>404</strong>（不是 400）——与「不可见一律 404」一致，
 * 避免「这个 id 存在但不在该项目下」变成可被探测的信息。
 * 每个用例都带<strong>反向对照</strong>（在正确的项目下必须可用），
 * 防止「校验写太严把合法请求也拒了」而测试仍然绿。
 */
class TaskTreeProjectScopeContractTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_901L;
    private static final long ORGANIZATION_ID = 7_700_901L;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private RequirementRepository requirementRepository;

    @Test
    @DisplayName("O-35：任务树传别项目的 rootTaskId 必须 404，不是 200（M08）")
    void 任务树拒绝跨项目根() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long 项目一 = 建项目("TREEA", "树作用域项目一");
        long 项目二 = 建项目("TREEB", "树作用域项目二");

        long 项目二的任务 = 建任务(项目二, "项目二的任务");

        // 前置：不带 rootTaskId 时，项目一自己的树里不该有项目二的任务。
        // 先钉住正常路径，避免「本来就返回空」被误读成「校验生效」
        perform(get("/api/v1/projects/" + 项目一 + "/tasks/tree")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // ★ 核心断言：用项目二的 rootTaskId 请求项目一的树 —— 必须被拒
        perform(get("/api/v1/projects/" + 项目一 + "/tasks/tree")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .queryParam("rootTaskId", String.valueOf(项目二的任务)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));

        // 反向对照：在它真正的项目下，同一个 rootTaskId 必须可用
        // （否则「一律 404」也能让上面的断言通过）
        perform(get("/api/v1/projects/" + 项目二 + "/tasks/tree")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .queryParam("rootTaskId", String.valueOf(项目二的任务)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(项目二的任务));
    }

    @Test
    @DisplayName("O-35：需求树传别项目的 rootId 必须 404，不是 200（M07 同款）")
    void 需求树拒绝跨项目根() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long 项目一 = 建项目("TREEC", "需求树项目一");
        long 项目二 = 建项目("TREED", "需求树项目二");

        long 项目二的需求 = 建需求(项目二, "TREE970901");

        // ★ 核心断言：跨项目的 rootId 必须被拒
        perform(get("/api/v1/projects/" + 项目一 + "/requirements/tree")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .queryParam("rootId", String.valueOf(项目二的需求)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REQUIREMENT_NOT_FOUND"));

        // 反向对照：在它真正的项目下必须可用
        perform(get("/api/v1/projects/" + 项目二 + "/requirements/tree")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .queryParam("rootId", String.valueOf(项目二的需求)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    /**
     * 建一个项目并返回其标识。
     *
     * @param code 项目编码（租户内唯一，故各用例取不同值）
     * @param name 项目名称
     * @return 项目标识
     */
    private long 建项目(String code, String name) {
        Project project = Project.create(
                TENANT_ID, ORGANIZATION_ID, new ProjectCode(code), new ProjectName(name),
                null, null, null, null, "integration-test");
        return projectRepository.save(project).id();
    }

    /**
     * 在指定项目下建一个任务。
     *
     * @param projectId 项目标识
     * @param title     标题
     * @return 任务标识
     * @throws Exception 请求失败
     */
    private long 建任务(long projectId, String title) throws Exception {
        MvcResult result = perform(post("/api/v1/tasks")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"%s","taskType":"TASK"}
                                """.formatted(projectId, title)))
                .andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("建任务失败：状态=" + result.getResponse().getStatus()
                    + "，响应=" + result.getResponse().getContentAsString());
        }
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        return id.longValue();
    }

    /**
     * 直接落库建一条属于指定项目的需求。
     *
     * <p>走仓储而非 HTTP：本用例只关心「树的作用域」，不关心需求的生命周期；
     * 而需求要经提交才能通过 HTTP 进入项目，那条链路已有自己的测试。
     * 这里要的是一个<strong>确定属于项目二</strong>的行。
     *
     * @param projectId 项目标识
     * @param code      需求编码（租户内唯一）
     * @return 需求标识
     */
    private long 建需求(long projectId, String code) {
        Requirement requirement = Requirement.createDraft(
                TENANT_ID,
                new RequirementCode(code),
                new RequirementTitle("树作用域需求"),
                null,
                RequirementType.STORY,
                null,
                projectId,
                null,
                0,
                null,
                null,
                "integration-test",
                970_901L);
        return requirementRepository.insert(requirement).id();
    }
}
