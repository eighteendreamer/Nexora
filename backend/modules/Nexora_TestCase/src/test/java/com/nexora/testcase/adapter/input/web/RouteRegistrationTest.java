package com.nexora.testcase.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.testcase.application.TestCaseAccessGuard;
import com.nexora.testcase.application.TestCaseAttachmentCommandService;
import com.nexora.testcase.application.TestCaseChangeLogQueryService;
import com.nexora.testcase.application.TestCaseCommandService;
import com.nexora.testcase.application.TestCaseDetailQueryService;
import com.nexora.testcase.application.TestCaseExternalLinkCommandService;
import com.nexora.testcase.application.TestCaseLinkCommandService;
import com.nexora.testcase.application.TestCaseQueryService;
import com.nexora.testcase.application.TestCaseTagCommandService;
import com.nexora.testcase.application.TestCaseTransitionService;
import com.nexora.testcase.application.TestCaseVersionQueryService;
import com.nexora.testcase.application.TestProjectCommandService;
import com.nexora.testcase.application.TestProjectQueryService;
import com.nexora.testcase.application.TestSuiteCommandService;
import com.nexora.testcase.application.TestSuiteQueryService;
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
 * 路由契约测试（34 个端点）。
 *
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §12 逐行一致。
 *
 * <p><strong>为什么值得单独测路由</strong>：路径写错（少个 s、层级不对、动词路径拼错）
 * 不会编译失败，也不会让应用起不来，只在前端调用时 404——而 404 的信息量极低。
 * M05 / M06 / M07 / M08 的同类测试都曾抓到过「路由与契约不一致」
 * （{@code 09-test-plan.md} §7 坑 #7）。
 *
 * <p><strong>三个易错点在这里被显式覆盖</strong>：
 * <ol>
 *   <li>{@code GET /api/v1/projects/{projectId}/testcases} 存在——它是一个
 *       「看起来属于 M06 的路径」（前缀是 {@code /projects}）但内容是 M09 的。
 *       漏了它不会报错，只是项目内用例页 404。⚠️ 注意它<strong>没有连字符</strong>
 *       （{@code testcases} 而不是 {@code test-cases}），
 *       而 {@code /test-projects/{id}/test-cases} <strong>有</strong>——
 *       两个路径的命名风格不同，这是契约里的既成事实，不能「统一」；</li>
 *   <li>{@code DELETE /api/v1/test-cases/{testCaseId}} <strong>不存在</strong>——
 *       用例走状态机（归档）而不是硬删除（契约 §4.7）；</li>
 *   <li>{@code GET /api/v1/testcases} <strong>没有连字符</strong>——
 *       池视图路径（契约 §4.3）。</li>
 * </ol>
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        TestProjectController testProjectController() {
            return new TestProjectController(
                    mock(TestProjectCommandService.class),
                    mock(TestProjectQueryService.class));
        }

        @Bean
        TestSuiteController testSuiteController() {
            return new TestSuiteController(
                    mock(TestSuiteCommandService.class),
                    mock(TestSuiteQueryService.class));
        }

        @Bean
        TestCaseController testCaseController() {
            return new TestCaseController(
                    mock(TestCaseCommandService.class),
                    mock(TestCaseQueryService.class),
                    mock(TestCaseDetailQueryService.class));
        }

        @Bean
        TestCaseTransitionController testCaseTransitionController() {
            return new TestCaseTransitionController(mock(TestCaseTransitionService.class));
        }

        @Bean
        TestCaseCollaborationController testCaseCollaborationController() {
            return new TestCaseCollaborationController(
                    mock(TestCaseTagCommandService.class),
                    mock(TestCaseExternalLinkCommandService.class),
                    mock(TestCaseAttachmentCommandService.class),
                    mock(TestCaseLinkCommandService.class),
                    mock(TestCaseDetailQueryService.class));
        }

        @Bean
        TestCaseHistoryController testCaseHistoryController() {
            return new TestCaseHistoryController(
                    mock(TestCaseVersionQueryService.class),
                    mock(TestCaseChangeLogQueryService.class));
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
    void 测试项目路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/projects/{projectId}/test-projects",
                        "POST /api/v1/projects/{projectId}/test-projects",
                        "GET /api/v1/test-projects/{testProjectId}",
                        "PATCH /api/v1/test-projects/{testProjectId}",
                        "POST /api/v1/test-projects/{testProjectId}/archive",
                        "DELETE /api/v1/test-projects/{testProjectId}"));
    }

    @Test
    void 测试套件路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/test-projects/{testProjectId}/test-suites",
                        "GET /api/v1/test-projects/{testProjectId}/test-suites/tree",
                        "PATCH /api/v1/test-suites/{testSuiteId}",
                        "POST /api/v1/test-suites/{testSuiteId}/move",
                        "GET /api/v1/test-suites/{testSuiteId}/deletion-impact",
                        "DELETE /api/v1/test-suites/{testSuiteId}"));
    }

    @Test
    void 用例列表三个入口与契约一致() {
        assertAllPresent(
                List.of(
                        // 易错点 1：前缀是 /projects，内容是 M09 的；且**没有连字符**
                        "GET /api/v1/projects/{projectId}/testcases",
                        // 易错点 3：池视图**没有连字符**
                        "GET /api/v1/testcases",
                        // ⚠️ 这一个**有**连字符——三个路径的命名风格不同是契约的既成事实
                        "GET /api/v1/test-projects/{testProjectId}/test-cases"));
    }

    @Test
    void 用例主体路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/test-projects/{testProjectId}/test-cases",
                        "GET /api/v1/test-cases/{testCaseId}",
                        "PATCH /api/v1/test-cases/{testCaseId}",
                        "PUT /api/v1/test-cases/{testCaseId}/steps"));
    }

    @Test
    void 用例状态流转路由与契约一致_一动作一端点() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/test-cases/{testCaseId}/activate",
                        "POST /api/v1/test-cases/{testCaseId}/deprecate",
                        "POST /api/v1/test-cases/{testCaseId}/archive"));
    }

    @Test
    void 用例协作路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/test-cases/{testCaseId}/tags",
                        "PUT /api/v1/test-cases/{testCaseId}/tags",
                        "GET /api/v1/test-cases/{testCaseId}/links",
                        "PUT /api/v1/test-cases/{testCaseId}/links",
                        "GET /api/v1/test-cases/{testCaseId}/attachments",
                        "POST /api/v1/test-cases/{testCaseId}/attachments",
                        // ⚠️ 2026-10-09 新增：确认上传完成（O-45 补的缺口）
                        "PATCH /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}",
                        "DELETE /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}",
                        "PUT /api/v1/test-cases/{testCaseId}/requirement",
                        "PUT /api/v1/test-cases/{testCaseId}/task"));
    }

    @Test
    void 用例历史路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/test-cases/{testCaseId}/versions",
                        "GET /api/v1/test-cases/{testCaseId}/versions/{versionNo}",
                        "GET /api/v1/test-cases/{testCaseId}/change-logs"));
    }

    @Test
    void 用例不提供硬删除接口() {
        Set<String> routes = registeredRoutes();
        // 用例走状态机（归档）而不是硬删除——硬删除会让版本历史 / 变更记录 /
        // 附件与审计失去归属，而 M13 的覆盖率报表需要「这条用例存在过」这个事实
        // （契约 §4.7 与 02-domain-model.md §3.2 的终态设计）
        assertFalse(
                routes.contains("DELETE /api/v1/test-cases/{testCaseId}"),
                "不应存在硬删除用例的接口（走状态机而非删除）；实际注册：" + routes);
    }

    @Test
    void 用例不提供批量删除接口() {
        Set<String> routes = registeredRoutes();
        // 批量删除是「一次不可逆操作、无法预览影响面」的典型——
        // 契约刻意不提供（01-module-design.md §9 的降级底线）
        assertFalse(routes.contains("DELETE /api/v1/test-cases"), "不应存在批量删除接口");
        assertFalse(routes.contains("DELETE /api/v1/testcases"), "不应存在批量删除接口");
    }

    @Test
    void 测试项目与套件都不提供取消归档接口() {
        Set<String> routes = registeredRoutes();
        // 02-domain-model.md §4.3：没有「取消归档」端点——
        // 归档是**读时判定**，若允许取消归档，就必须回答
        // 「哪些用例原本就是归档的」，而那个信息在批量更新后已经丢失
        assertFalse(routes.contains("POST /api/v1/test-projects/{testProjectId}/unarchive"),
                "不应存在取消归档接口");
        assertFalse(routes.contains("POST /api/v1/test-projects/{testProjectId}/restore"),
                "不应存在恢复接口");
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
