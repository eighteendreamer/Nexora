package com.nexora.task.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.task.application.TaskAttachmentCommandService;
import com.nexora.task.application.TaskAttachmentQueryService;
import com.nexora.task.application.TaskChangeLogQueryService;
import com.nexora.task.application.TaskCommandService;
import com.nexora.task.application.TaskCommentCommandService;
import com.nexora.task.application.TaskCommentQueryService;
import com.nexora.task.application.TaskCustomFieldService;
import com.nexora.task.application.TaskDetailQueryService;
import com.nexora.task.application.TaskHierarchyCommandService;
import com.nexora.task.application.TaskHierarchyQueryService;
import com.nexora.task.application.TaskLinkCommandService;
import com.nexora.task.application.TaskQueryService;
import com.nexora.task.application.TaskRequirementSummaryQueryService;
import com.nexora.task.application.TaskTransitionService;
import com.nexora.task.application.TaskWorkLogCommandService;
import com.nexora.task.application.TaskWorkLogQueryService;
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
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §12 的 35 行一致。
 *
 * <p><strong>为什么值得单独测路由</strong>：路径写错（少个 s、层级不对、动词路径拼错）
 * 不会编译失败，也不会让应用起不来，只在前端调用时 404——而 404 的信息量极低。
 * M05 / M06 / M07 的同类测试都曾抓到过「路由与契约不一致」
 * （{@code 09-test-plan.md} §7 坑 #7）。
 *
 * <p><strong>两个易错点在这里被显式覆盖</strong>：
 * <ol>
 *   <li>{@code GET /api/v1/projects/{projectId}/issues} 存在——它是一个
 *       「看起来属于 M06 的路径」（前缀是 {@code /projects}）但内容是 M08 的。
 *       漏了它不会报错，只是缺陷列表 404；</li>
 *   <li>{@code DELETE /api/v1/tasks/{taskId}} <strong>不存在</strong>——任务被引用
 *       （用例 / 工时 / 变更记录 / 审计），「不要这个任务了」用 {@code cancel} 表达
 *       （契约 §3.8）。</li>
 * </ol>
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        TaskController taskController() {
            return new TaskController(
                    mock(TaskCommandService.class),
                    mock(TaskQueryService.class),
                    mock(TaskRequirementSummaryQueryService.class),
                    mock(TaskDetailQueryService.class));
        }

        @Bean
        TaskTransitionController taskTransitionController() {
            return new TaskTransitionController(mock(TaskTransitionService.class));
        }

        @Bean
        TaskHierarchyController taskHierarchyController() {
            return new TaskHierarchyController(mock(TaskHierarchyCommandService.class));
        }

        @Bean
        TaskProjectController taskProjectController() {
            return new TaskProjectController(
                    mock(TaskQueryService.class), mock(TaskHierarchyQueryService.class));
        }

        @Bean
        TaskCommentController taskCommentController() {
            return new TaskCommentController(
                    mock(TaskCommentQueryService.class), mock(TaskCommentCommandService.class));
        }

        @Bean
        TaskAttachmentController taskAttachmentController() {
            return new TaskAttachmentController(
                    mock(TaskAttachmentQueryService.class),
                    mock(TaskAttachmentCommandService.class));
        }

        @Bean
        TaskLinkController taskLinkController() {
            return new TaskLinkController(
                    mock(TaskDetailQueryService.class), mock(TaskLinkCommandService.class));
        }

        @Bean
        TaskWorkLogController taskWorkLogController() {
            return new TaskWorkLogController(
                    mock(TaskWorkLogQueryService.class), mock(TaskWorkLogCommandService.class));
        }

        @Bean
        TaskChangeLogController taskChangeLogController() {
            return new TaskChangeLogController(mock(TaskChangeLogQueryService.class));
        }

        @Bean
        TaskCustomFieldController taskCustomFieldController() {
            return new TaskCustomFieldController(mock(TaskCustomFieldService.class));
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
    void 任务主体与状态流转路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/tasks",
                        "GET /api/v1/tasks",
                        "GET /api/v1/tasks/{taskId}",
                        "PATCH /api/v1/tasks/{taskId}",
                        "POST /api/v1/tasks/{taskId}/type",
                        "PUT /api/v1/tasks/{taskId}/assignee",
                        "PUT /api/v1/tasks/{taskId}/parent",
                        // 一动作一端点：7 条状态机端点
                        "POST /api/v1/tasks/{taskId}/start",
                        "POST /api/v1/tasks/{taskId}/submit-review",
                        "POST /api/v1/tasks/{taskId}/complete",
                        "POST /api/v1/tasks/{taskId}/request-changes",
                        "POST /api/v1/tasks/{taskId}/cancel",
                        "POST /api/v1/tasks/{taskId}/reopen",
                        "POST /api/v1/tasks/{taskId}/verify"));
    }

    @Test
    void 需求关联汇总路由与契约一致() {
        assertAllPresent(List.of("GET /api/v1/tasks/requirement-summary"));
    }

    @Test
    void 项目内视图路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/projects/{projectId}/tasks",
                        // 易错点 1：前缀是 /projects，内容是本模块的缺陷列表
                        "GET /api/v1/projects/{projectId}/issues",
                        "GET /api/v1/projects/{projectId}/tasks/overview",
                        "GET /api/v1/projects/{projectId}/tasks/tree",
                        "GET /api/v1/projects/{projectId}/tasks/board"));
    }

    @Test
    void 从属资源路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/tasks/{taskId}/comments",
                        "POST /api/v1/tasks/{taskId}/comments",
                        "DELETE /api/v1/tasks/{taskId}/comments/{commentId}",
                        "GET /api/v1/tasks/{taskId}/attachments",
                        "POST /api/v1/tasks/{taskId}/attachments",
                        "DELETE /api/v1/tasks/{taskId}/attachments/{attachmentId}",
                        "GET /api/v1/tasks/{taskId}/requirements",
                        "PUT /api/v1/tasks/{taskId}/requirements",
                        "GET /api/v1/tasks/{taskId}/labels",
                        "PUT /api/v1/tasks/{taskId}/labels",
                        "GET /api/v1/tasks/{taskId}/work-logs",
                        "POST /api/v1/tasks/{taskId}/work-logs",
                        "PATCH /api/v1/tasks/{taskId}/work-logs/{workLogId}",
                        "DELETE /api/v1/tasks/{taskId}/work-logs/{workLogId}",
                        "GET /api/v1/tasks/{taskId}/change-logs",
                        "GET /api/v1/tasks/{taskId}/custom-fields",
                        "PUT /api/v1/tasks/{taskId}/custom-fields"));
    }

    @Test
    void 任务不提供硬删除接口() {
        Set<String> routes = registeredRoutes();
        // 任务走状态机（取消）而不是硬删除——硬删除会让用例 / 工时 / 变更记录
        // 与审计失去归属，而审计需要「这条任务存在过」这个事实（契约 §3.8）
        for (String route : List.of("DELETE /api/v1/tasks/{taskId}")) {
            assertTrue(!routes.contains(route), "不应存在硬删除任务的接口（走状态机而非删除）：" + route);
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
