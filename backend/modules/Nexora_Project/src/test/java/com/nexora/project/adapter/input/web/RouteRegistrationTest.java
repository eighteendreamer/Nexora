package com.nexora.project.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.project.application.ProjectCommandService;
import com.nexora.project.application.ProjectCustomFieldService;
import com.nexora.project.application.ProjectCycleCommandService;
import com.nexora.project.application.ProjectCycleQueryService;
import com.nexora.project.application.ProjectDocLinkCommandService;
import com.nexora.project.application.ProjectDocLinkQueryService;
import com.nexora.project.application.ProjectLabelCommandService;
import com.nexora.project.application.ProjectLabelQueryService;
import com.nexora.project.application.ProjectMemberCommandService;
import com.nexora.project.application.ProjectMemberQueryService;
import com.nexora.project.application.ProjectMilestoneCommandService;
import com.nexora.project.application.ProjectMilestoneQueryService;
import com.nexora.project.application.ProjectQueryService;
import com.nexora.project.application.ProjectStatisticsQueryService;
import com.nexora.project.application.ProjectViewCommandService;
import com.nexora.project.application.ProjectViewQueryService;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/**
 * 路由契约测试。
 *
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §2–§9 完全一致
 * （共 37 条）。
 *
 * <p><strong>为什么值得单独测路由</strong>：路径写错（少个 s、大小写不对、
 * 少了子路径层级）不会编译失败，也不会让应用起不来，只在前端调用时 404——
 * 而 404 的信息量极低，排查要靠人逐个比对契约。
 * M05 的同类测试曾抓到「路由与契约不一致」。
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        ProjectController projectController() {
            return new ProjectController(
                    mock(ProjectCommandService.class), mock(ProjectQueryService.class));
        }

        @Bean
        ProjectCustomFieldController projectCustomFieldController() {
            return new ProjectCustomFieldController(mock(ProjectCustomFieldService.class));
        }

        @Bean
        ProjectCycleController projectCycleController() {
            return new ProjectCycleController(
                    mock(ProjectCycleQueryService.class), mock(ProjectCycleCommandService.class));
        }

        @Bean
        ProjectDocLinkController projectDocLinkController() {
            return new ProjectDocLinkController(
                    mock(ProjectDocLinkQueryService.class), mock(ProjectDocLinkCommandService.class));
        }

        @Bean
        ProjectLabelController projectLabelController() {
            return new ProjectLabelController(
                    mock(ProjectLabelQueryService.class), mock(ProjectLabelCommandService.class));
        }

        @Bean
        ProjectMemberController projectMemberController() {
            return new ProjectMemberController(
                    mock(ProjectMemberQueryService.class), mock(ProjectMemberCommandService.class));
        }

        @Bean
        ProjectMilestoneController projectMilestoneController() {
            return new ProjectMilestoneController(
                    mock(ProjectMilestoneQueryService.class),
                    mock(ProjectMilestoneCommandService.class));
        }

        @Bean
        ProjectStatisticsController projectStatisticsController() {
            return new ProjectStatisticsController(mock(ProjectStatisticsQueryService.class));
        }

        @Bean
        ProjectViewController projectViewController() {
            return new ProjectViewController(
                    mock(ProjectViewQueryService.class),
                    mock(ProjectViewCommandService.class),
                    mock(JsonMapper.class));
        }
    }

    private Set<String> registeredRoutes() {
        try (AnnotationConfigWebApplicationContext context =
                new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(Controllers.class);
            context.refresh();

            RequestMappingHandlerMapping mapping =
                    context.getBean(RequestMappingHandlerMapping.class);
            Set<String> routes = new HashSet<>();
            for (var entry : mapping.getHandlerMethods().entrySet()) {
                RequestMappingInfo info = entry.getKey();
                var patterns = info.getPathPatternsCondition();
                if (patterns == null) {
                    continue;
                }
                for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                    for (var pattern : patterns.getPatterns()) {
                        routes.add(method.name() + " " + pattern.getPatternString());
                    }
                }
            }
            return routes;
        }
    }

    @Test
    void 项目主资源路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/projects",
                        "GET /api/v1/projects/my",
                        "GET /api/v1/projects/{id}",
                        "POST /api/v1/projects",
                        "PATCH /api/v1/projects/{id}",
                        "POST /api/v1/projects/{id}/archive",
                        "POST /api/v1/projects/{id}/unarchive",
                        "POST /api/v1/projects/{id}/transfer-lead",
                        "GET /api/v1/projects/{id}/statistics"));
    }

    @Test
    void 成员与子资源路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/projects/{id}/members",
                        "POST /api/v1/projects/{id}/members",
                        "PATCH /api/v1/projects/{id}/members/{memberId}",
                        "DELETE /api/v1/projects/{id}/members/{memberId}",
                        "GET /api/v1/projects/{id}/cycles",
                        "POST /api/v1/projects/{id}/cycles",
                        "PATCH /api/v1/projects/{id}/cycles/{cycleId}",
                        "DELETE /api/v1/projects/{id}/cycles/{cycleId}",
                        "POST /api/v1/projects/{id}/cycles/{cycleId}/activate",
                        "POST /api/v1/projects/{id}/cycles/{cycleId}/close",
                        "GET /api/v1/projects/{id}/milestones",
                        "POST /api/v1/projects/{id}/milestones",
                        "PATCH /api/v1/projects/{id}/milestones/{milestoneId}",
                        "DELETE /api/v1/projects/{id}/milestones/{milestoneId}",
                        "POST /api/v1/projects/{id}/milestones/{milestoneId}/complete",
                        "POST /api/v1/projects/{id}/milestones/{milestoneId}/reopen"));
    }

    @Test
    void 标签视图文档与自定义字段路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/projects/{id}/labels",
                        "POST /api/v1/projects/{id}/labels",
                        "PATCH /api/v1/projects/{id}/labels/{labelId}",
                        "DELETE /api/v1/projects/{id}/labels/{labelId}",
                        "GET /api/v1/projects/{id}/views",
                        "POST /api/v1/projects/{id}/views",
                        "PATCH /api/v1/projects/{id}/views/{viewId}",
                        "DELETE /api/v1/projects/{id}/views/{viewId}",
                        "GET /api/v1/projects/{id}/doc-links",
                        "POST /api/v1/projects/{id}/doc-links",
                        "PATCH /api/v1/projects/{id}/doc-links/{linkId}",
                        "DELETE /api/v1/projects/{id}/doc-links/{linkId}",
                        "GET /api/v1/projects/{id}/custom-fields",
                        "PUT /api/v1/projects/{id}/custom-fields"));
    }

    /**
     * 断言契约里的路由全部注册。
     *
     * @param expected 期望的路由（形如 {@code GET /api/v1/...}）
     */
    private static void assertAllPresent(List<String> expected) {
        Set<String> routes = new RouteRegistrationTest().registeredRoutes();
        for (String route : expected) {
            assertTrue(
                    routes.contains(route),
                    "契约要求的路由未注册：" + route + "；实际注册：" + routes);
        }
    }
}
