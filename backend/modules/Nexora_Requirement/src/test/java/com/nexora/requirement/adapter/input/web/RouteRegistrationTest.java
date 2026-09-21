package com.nexora.requirement.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.requirement.application.RequirementAttachmentCommandService;
import com.nexora.requirement.application.RequirementAttachmentQueryService;
import com.nexora.requirement.application.RequirementChangeLogQueryService;
import com.nexora.requirement.application.RequirementCommandService;
import com.nexora.requirement.application.RequirementCommentCommandService;
import com.nexora.requirement.application.RequirementCommentQueryService;
import com.nexora.requirement.application.RequirementCustomFieldService;
import com.nexora.requirement.application.RequirementHierarchyQueryService;
import com.nexora.requirement.application.RequirementMoveCommandService;
import com.nexora.requirement.application.RequirementQueryService;
import com.nexora.requirement.application.RequirementReviewCommandService;
import com.nexora.requirement.application.RequirementTemplateCommandService;
import com.nexora.requirement.application.RequirementTemplateQueryService;
import com.nexora.requirement.application.RequirementTransitionService;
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

/**
 * 路由契约测试。
 *
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §2–§9 一致。
 *
 * <p><strong>为什么值得单独测路由</strong>：路径写错（少个 s、层级不对、动词路径拼错）
 * 不会编译失败，也不会让应用起不来，只在前端调用时 404——而 404 的信息量极低。
 * M05 与 M06 的同类测试都曾抓到过「路由与契约不一致」。
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        RequirementController requirementController() {
            return new RequirementController(
                    mock(RequirementCommandService.class), mock(RequirementQueryService.class));
        }

        @Bean
        RequirementTransitionController requirementTransitionController() {
            return new RequirementTransitionController(
                    mock(RequirementTransitionService.class), mock(RequirementQueryService.class));
        }

        @Bean
        RequirementReviewController requirementReviewController() {
            return new RequirementReviewController(
                    mock(RequirementReviewCommandService.class), mock(RequirementQueryService.class));
        }

        @Bean
        RequirementHierarchyController requirementHierarchyController() {
            return new RequirementHierarchyController(
                    mock(RequirementMoveCommandService.class),
                    mock(RequirementHierarchyQueryService.class));
        }

        @Bean
        RequirementProjectController requirementProjectController() {
            return new RequirementProjectController(
                    mock(RequirementQueryService.class), mock(RequirementHierarchyQueryService.class));
        }

        @Bean
        RequirementCommentController requirementCommentController() {
            return new RequirementCommentController(
                    mock(RequirementCommentQueryService.class),
                    mock(RequirementCommentCommandService.class));
        }

        @Bean
        RequirementAttachmentController requirementAttachmentController() {
            return new RequirementAttachmentController(
                    mock(RequirementAttachmentQueryService.class),
                    mock(RequirementAttachmentCommandService.class));
        }

        @Bean
        RequirementChangeLogController requirementChangeLogController() {
            return new RequirementChangeLogController(mock(RequirementChangeLogQueryService.class));
        }

        @Bean
        RequirementCustomFieldController requirementCustomFieldController() {
            return new RequirementCustomFieldController(mock(RequirementCustomFieldService.class));
        }

        @Bean
        RequirementTemplateController requirementTemplateController() {
            return new RequirementTemplateController(
                    mock(RequirementTemplateQueryService.class),
                    mock(RequirementTemplateCommandService.class));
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
    void 需求主体与状态流转路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/requirements",
                        "GET /api/v1/requirements/{id}",
                        "POST /api/v1/requirements",
                        "PATCH /api/v1/requirements/{id}",
                        // 8 态流转：提交 → 评审 → 批准/驳回 → 开始 → 完成 / 重开 / 取消 / 重新提交
                        "POST /api/v1/requirements/{id}/submit",
                        "POST /api/v1/requirements/{id}/start-review",
                        "POST /api/v1/requirements/{id}/approve",
                        "POST /api/v1/requirements/{id}/reject",
                        "POST /api/v1/requirements/{id}/start",
                        "POST /api/v1/requirements/{id}/complete",
                        "POST /api/v1/requirements/{id}/reopen",
                        "POST /api/v1/requirements/{id}/cancel",
                        "POST /api/v1/requirements/{id}/resubmit",
                        "POST /api/v1/requirements/{id}/move"));
    }

    @Test
    void 评论附件变更记录与自定义字段路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/requirements/{id}/comments",
                        "POST /api/v1/requirements/{id}/comments",
                        "DELETE /api/v1/requirements/{id}/comments/{commentId}",
                        "GET /api/v1/requirements/{id}/attachments",
                        "POST /api/v1/requirements/{id}/attachments",
                        "PATCH /api/v1/requirements/{id}/attachments/{attachmentId}",
                        "DELETE /api/v1/requirements/{id}/attachments/{attachmentId}",
                        "GET /api/v1/requirements/{id}/change-logs",
                        "GET /api/v1/requirements/{id}/custom-fields",
                        "PUT /api/v1/requirements/{id}/custom-fields"));
    }

    @Test
    void 需求不提供硬删除接口() {
        Set<String> routes = registeredRoutes();
        // 需求走状态机（取消/关闭）而不是硬删除——硬删除会让变更记录与
        // 附件失去归属，而审计需要「这条需求存在过」这个事实
        for (String route : List.of("DELETE /api/v1/requirements/{id}")) {
            assertTrue(
                    !routes.contains(route),
                    "不应存在硬删除需求的接口（走状态机而非删除）：" + route);
        }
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
