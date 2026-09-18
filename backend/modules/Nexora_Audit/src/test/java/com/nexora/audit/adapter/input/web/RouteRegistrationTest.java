package com.nexora.audit.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.audit.application.AuditArchiveService;
import com.nexora.audit.application.AuditExportService;
import com.nexora.audit.application.AuditQueryService;
import com.nexora.core.security.CurrentOperatorResolver;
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
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §3–§8 完全一致。
 *
 * <p><strong>为什么值得单独测路由</strong>：路径写错（少个 s、大小写不对）不会编译失败，
 * 也不会让应用起不来，只会在前端调用时 404——而 404 的信息量极低，
 * 排查要靠人逐个比对契约。把契约固化成断言，这类错在提交时就暴露。
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        AuditLogController auditLogController() {
            return new AuditLogController(mock(AuditQueryService.class));
        }

        @Bean
        AuditExportController auditExportController() {
            return new AuditExportController(mock(AuditExportService.class));
        }

        @Bean
        AuditArchiveController auditArchiveController() {
            return new AuditArchiveController(
                    mock(AuditArchiveService.class), mock(CurrentOperatorResolver.class));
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
    void 审计查询路由与契约一致() {
        Set<String> routes = registeredRoutes();
        List<String> expected =
                List.of(
                        "GET /api/v1/audit/logs",
                        "GET /api/v1/audit/logs/{id}",
                        "GET /api/v1/audit/login-logs",
                        "GET /api/v1/audit/high-risk-logs",
                        "GET /api/v1/audit/denied-logs",
                        "GET /api/v1/audit/platform/logs",
                        "GET /api/v1/audit/statistics");
        for (String route : expected) {
            assertTrue(routes.contains(route), "契约要求的路由未注册：" + route + "；实际注册：" + routes);
        }
    }

    @Test
    void 导出与归档路由与契约一致() {
        Set<String> routes = registeredRoutes();
        List<String> expected =
                List.of(
                        "POST /api/v1/audit/export",
                        "GET /api/v1/audit/archive-batches",
                        "GET /api/v1/audit/archive-batches/{batchId}",
                        "POST /api/v1/audit/archive-batches",
                        "POST /api/v1/audit/archive-batches/{batchId}/verify",
                        "POST /api/v1/audit/archive-batches/{batchId}/detach",
                        "POST /api/v1/audit/archive-batches/{batchId}/purge");
        for (String route : expected) {
            assertTrue(routes.contains(route), "契约要求的路由未注册：" + route + "；实际注册：" + routes);
        }
    }

    @Test
    void 不提供任何写审计的路由() {
        Set<String> routes = registeredRoutes();
        // 审计数据只增不改：开放「补写/修改审计」的接口等于允许篡改审计
        List<String> forbidden = List.of("POST /api/v1/audit/logs", "PUT /api/v1/audit/logs",
                "DELETE /api/v1/audit/logs", "PATCH /api/v1/audit/logs");
        for (String route : forbidden) {
            assertTrue(
                    !routes.contains(route),
                    "不应存在修改审计的路由（审计只增不改）：" + route);
        }
    }
}
