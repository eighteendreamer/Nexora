package com.nexora.cicd.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.cicd.application.LimitsQueryService;
import com.nexora.cicd.application.PipelineCommandService;
import com.nexora.cicd.application.PipelineQueryService;
import com.nexora.cicd.application.RepositoryCommandService;
import com.nexora.cicd.application.RepositoryQueryService;
import com.nexora.cicd.application.RunOrchestrationService;
import com.nexora.cicd.application.RunQueryService;
import com.nexora.cicd.application.RunnerQueryService;
import com.nexora.cicd.application.SecretCommandService;
import com.nexora.cicd.application.SecretQueryService;
import com.nexora.cicd.application.TriggerService;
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
 * 路由契约测试（<strong>{@code 04} §二 的 25 个端点</strong>——六类守卫的「路由注册」）。
 *
 * <p>路径写错（少个 s、层级不对）不会编译失败，只在前端调用时 404——信息量极低。
 *
 * <h2>本模块的四组负断言（形状即防线）</h2>
 * <ol>
 *   <li>⚠️ <strong>没有任何读秘密值的路由</strong>（write-only——DTO 里都没有值字段）；</li>
 *   <li>⚠️ <strong>触发只有一条路</strong>（{@code POST /ci/pipelines/{id}/runs}）——
 *       不存在「直接 POST /ci/runs」的别名（那会绕过 pipeline 装载与闸门）；</li>
 *   <li>⚠️ <strong>append-only 无删除</strong>（修订与日志没有 DELETE 路由）；</li>
 *   <li>⚠️ <strong>webhook 只有一条且是 POST</strong>（无会话路径不暴露读面）。</li>
 * </ol>
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        CiRepositoryController ciRepositoryController() {
            return new CiRepositoryController(
                    mock(RepositoryQueryService.class),
                    mock(RepositoryCommandService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        CiPipelineController ciPipelineController() {
            return new CiPipelineController(
                    mock(PipelineQueryService.class),
                    mock(PipelineCommandService.class),
                    mock(TriggerService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        CiRunController ciRunController() {
            return new CiRunController(
                    mock(RunQueryService.class),
                    mock(RunOrchestrationService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        CiWebhookController ciWebhookController() {
            return new CiWebhookController(mock(TriggerService.class));
        }

        @Bean
        CiVariableController ciVariableController() {
            return new CiVariableController(
                    mock(SecretQueryService.class),
                    mock(SecretCommandService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        CiSecretController ciSecretController() {
            return new CiSecretController(
                    mock(SecretQueryService.class),
                    mock(SecretCommandService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        CiRunnerController ciRunnerController() {
            return new CiRunnerController(
                    mock(RunnerQueryService.class), mock(LimitsQueryService.class));
        }
    }

    @Test
    void 仓库五端点与契约一致() {
        assertAllPresent(List.of(
                "GET /api/v1/ci/repositories",
                "POST /api/v1/ci/repositories",
                "PATCH /api/v1/ci/repositories/{id}",
                "DELETE /api/v1/ci/repositories/{id}",
                "POST /api/v1/ci/repositories/{id}/rotate-webhook"));
    }

    @Test
    void 流水线六端点与契约一致() {
        assertAllPresent(List.of(
                "GET /api/v1/ci/pipelines",
                "POST /api/v1/ci/pipelines",
                "GET /api/v1/ci/pipelines/{id}",
                "PATCH /api/v1/ci/pipelines/{id}",
                "DELETE /api/v1/ci/pipelines/{id}",
                "POST /api/v1/ci/pipelines/{id}/runs"));
    }

    @Test
    void 运行五端点与契约一致() {
        assertAllPresent(List.of(
                "GET /api/v1/ci/runs",
                "GET /api/v1/ci/runs/{id}",
                "GET /api/v1/ci/runs/{id}/logs",
                "POST /api/v1/ci/runs/{id}/cancel",
                "POST /api/v1/ci/runs/{id}/retry"));
    }

    @Test
    void webhook单端点与变量秘密执行器上限与契约一致() {
        assertAllPresent(List.of(
                "POST /api/v1/ci/webhooks/{provider}/{token}",
                "GET /api/v1/ci/variables",
                "POST /api/v1/ci/variables",
                "DELETE /api/v1/ci/variables/{id}",
                "GET /api/v1/ci/secrets",
                "POST /api/v1/ci/secrets",
                "DELETE /api/v1/ci/secrets/{id}",
                "GET /api/v1/ci/runners",
                "GET /api/v1/ci/limits"));
    }

    @Test
    void 不存在任何读取秘密值的路由() {
        Set<String> routes = registeredRoutes();
        // write-only：秘密的读面只有「键名 + 轮换号 + 更新时间」的列表
        assertFalse(routes.contains("GET /api/v1/ci/secrets/{id}"),
                "不应存在秘密详情端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/ci/secrets/{id}/value"),
                "不应存在读秘密值的端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/ci/repositories/{id}/webhook-token"),
                "不应存在读 webhook token 的端点（只回显一次）；实际注册：" + routes);
    }

    @Test
    void 触发只有经流水线的一条路() {
        Set<String> routes = registeredRoutes();
        // D101：三种触发收敛到同一个入口（pipeline 装载 + 闸门都在服务层）——别名会绕开它们
        assertFalse(routes.contains("POST /api/v1/ci/runs"),
                "触发应只有 POST /api/v1/ci/pipelines/{id}/runs；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/ci/pipelines/{id}/trigger"),
                "触发路径应为 /runs（04 §3.2）；实际注册：" + routes);
    }

    @Test
    void appendOnly无删除路由() {
        Set<String> routes = registeredRoutes();
        assertFalse(routes.contains("DELETE /api/v1/ci/runs/{id}"),
                "运行不软删（保留期滚动删除）——不应存在删除端点；实际注册：" + routes);
        assertFalse(routes.contains("DELETE /api/v1/ci/runs/{id}/logs"),
                "日志 append-only；实际注册：" + routes);
        assertFalse(routes.contains("DELETE /api/v1/ci/pipelines/{id}/revisions"),
                "修订 append-only；实际注册：" + routes);
    }

    @Test
    void webhook只有POST一条无会话路径() {
        Set<String> routes = registeredRoutes();
        assertTrue(routes.contains("POST /api/v1/ci/webhooks/{provider}/{token}"),
                "webhook 必须注册；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/ci/webhooks/{provider}/{token}"),
                "webhook 不暴露读面；实际注册：" + routes);
    }

    /**
     * 断言契约里的路由全部注册。
     *
     * @param expected 期望的路由（形如 {@code GET /api/v1/...}）
     */
    private static void assertAllPresent(List<String> expected) {
        Set<String> routes = registeredRoutes();
        for (String route : expected) {
            assertTrue(routes.contains(route), "契约要求的路由未注册：" + route + "；实际注册：" + routes);
        }
    }

    /**
     * 注册控制器并收集路由。
     *
     * @return 形如 {@code GET /api/v1/...} 的路由集合
     */
    private static Set<String> registeredRoutes() {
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
}
