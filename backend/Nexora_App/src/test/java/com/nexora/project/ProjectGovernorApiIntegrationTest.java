package com.nexora.project;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * 缺陷 O-25 的<strong>端到端回归</strong>：走 HTTP、以真实租户 owner 身份，
 * 断言「项目详情报告治理者」与「写操作被放行」<strong>两件事一致</strong>。
 *
 * <p>这正是缺陷的原始形状：后端按治理者规则（决策 D78）放行写操作，
 * 而项目详情不返回该标记 —— <strong>同一个身份，curl 能建需求、界面却点不动按钮</strong>。
 * 两条断言必须成对出现：
 *
 * <ul>
 *   <li>{@code GET /api/v1/projects/{id}} → {@code data.governor = true}
 *       （界面据此放行按钮）；</li>
 *   <li>{@code POST /api/v1/requirements} → {@code 201}
 *       （后端确实放行）。</li>
 * </ul>
 *
 * <p>只断言其中一个都会漏掉这条缺陷：只测接口会得到「后端是对的」，
 * 只测响应字段会得到「标记有了」，而两者不一致才是真正的故障。
 *
 * <p>身份用真实登录接口建立（{@link AuthenticatedApiIntegrationTest}），
 * 角色取 {@code TENANT_OWNER}——它的数据范围是 {@code ALL}，即治理者。
 * 刻意<strong>不</strong>直接调服务层：O-17 / O-18 / O-23 / O-24 的共同教训是
 * 「逻辑对不对」有测试覆盖，「接线通不通」没有。
 */
class ProjectGovernorApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_500_701L;
    private static final long ORGANIZATION_ID = 7_700_301L;

    @Autowired
    private ProjectRepository projectRepository;

    /**
     * 建一个项目并返回其标识。
     *
     * @param code 项目编码
     * @return 项目标识
     */
    private long 建项目(String code) {
        Project project = Project.create(
                TENANT_ID, ORGANIZATION_ID, new ProjectCode(code), new ProjectName("项目 " + code),
                null, null, null, null, "integration-test");
        return projectRepository.save(project).id();
    }

    @Test
    @DisplayName("租户 owner：项目详情返回 governor=true，且同一身份能成功创建需求（两者一致）")
    void 治理者标记与写操作放行一致() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long projectId = 建项目("GOV1");

        perform(get("/api/v1/projects/" + projectId).header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                // 界面就是靠这个标记决定「新建需求」按钮能不能点
                .andExpect(jsonPath("$.data.governor").value(true));

        String body =
                """
                {"projectId":%d,"title":"O-25 回归：治理者应当能建需求"}
                """.formatted(projectId);

        perform(post("/api/v1/requirements")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").isNumber())
                // O-56：创建响应必须给出乐观锁版本 —— 否则「创建后立刻流转」拿不到
                // TransitionRequest 的必填 field，只能再 GET 一次详情
                .andExpect(jsonPath("$.data.version").value(0))
                // 而 allowedActions 说「可以 submit / cancel」—— 两个字段必须同时在场
                .andExpect(jsonPath("$.data.allowedActions").isArray());
    }
}
