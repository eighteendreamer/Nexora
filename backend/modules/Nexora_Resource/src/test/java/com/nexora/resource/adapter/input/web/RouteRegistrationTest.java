package com.nexora.resource.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.resource.application.DiscoveryService;
import com.nexora.resource.application.ResourceOperationService;
import com.nexora.resource.application.ResourceQueryService;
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
 * 路由契约测试（<strong>17 个 REST 端点</strong>）。
 *
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §2 逐行一致。
 *
 * <h2>为什么值得单独测路由</h2>
 * <p>路径写错（少个 s、层级不对、动词路径拼错）<strong>不会编译失败</strong>，
 * 也不会让应用起不来，只在前端调用时 404 —— 而 404 的信息量极低。
 * M05–M10 的同类测试都曾抓到过「路由与契约不一致」。
 *
 * <p>⚠️ <strong>本模块尤其需要它</strong>：M11 的收尾审计发现「契约写了
 * {@code GET /resources/applications} 而实现根本没有这个端点」
 * （见 {@code 04-api-contract.md} §八 8.2 第 2 条）——
 * 那正是本测试会直接拦住的一类。
 *
 * <h2>本模块的四个易错点在这里被显式覆盖</h2>
 * <ol>
 *   <li>⚠️ <strong>没有「容器终端」与 {@code docker exec} 的路由</strong> ——
 *       它们<strong>绕过 M10 的命令审计</strong>（{@code 00-scope} §五 第 9 条）：
 *       审计只记「在宿主机上执行了 {@code docker exec …}」，
 *       容器里做了什么<strong>完全没有记录</strong>。
 *       终端复用 M10 的 {@code /servers/{id}/terminal}；</li>
 *   <li>⚠️ <strong>没有「取消发现」的路由</strong>（契约 §六）——
 *       命令已经在远端跑了，取消只意味着「不等结果」。
 *       <strong>给一个做不到的按钮比不给更坏</strong>；</li>
 *   <li>⚠️ <strong>没有「自动关联」的路由</strong>（{@code 00-scope} D3）——
 *       关联<strong>必须人工确认</strong>，一个「自动关联」端点会把它变回
 *       「平台替你决定」；</li>
 *   <li>⚠️ <strong>没有 {@code /servers/{id}/applications}</strong> ——
 *       「某台服务器上的应用」由 {@code GET /servers/{id}/resources} 一并返回，
 *       而「跨服务器的应用清单」是 {@code /resources/applications}。
 *       两条路径会让前端不知道该用哪一条。</li>
 * </ol>
 *
 * <p>⚠️ 本测试<strong>不覆盖</strong>「哪些操作需要二次确认」——
 * 那是 {@code confirmed} 参数的事，由集成测试与契约 §五 覆盖。
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        DiscoveryController discoveryController() {
            return new DiscoveryController(
                    mock(DiscoveryService.class), mock(ResourceQueryService.class));
        }

        @Bean
        ResourceController resourceController() {
            return new ResourceController(
                    mock(ResourceQueryService.class), mock(ResourceOperationService.class));
        }

        @Bean
        ResourceApplicationController resourceApplicationController() {
            return new ResourceApplicationController(mock(ResourceQueryService.class));
        }

        @Bean
        ResourceContainerController resourceContainerController() {
            return new ResourceContainerController(mock(ResourceOperationService.class));
        }

        @Bean
        ServerResourceOperationController serverResourceOperationController() {
            return new ServerResourceOperationController(mock(ResourceOperationService.class));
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
    void 发现路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/servers/{serverId}/discovery-runs",
                        "GET /api/v1/servers/{serverId}/discovery-runs",
                        "GET /api/v1/discovery-runs/{runId}"));
    }

    @Test
    void 资源读路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/servers/{serverId}/resources",
                        "GET /api/v1/resources/containers",
                        // ⚠️ 易错点 4：**跨服务器**的应用清单，不是 /servers/{id}/applications
                        "GET /api/v1/resources/applications",
                        "GET /api/v1/servers/{serverId}/processes"));
    }

    @Test
    void 应用关联路由与契约一致() {
        assertAllPresent(
                List.of(
                        "PUT /api/v1/resource-applications/{applicationId}/project",
                        "DELETE /api/v1/resource-applications/{applicationId}/project"));
    }

    @Test
    void 容器操作路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/resource-containers/{containerId}/start",
                        "POST /api/v1/resource-containers/{containerId}/stop",
                        "POST /api/v1/resource-containers/{containerId}/restart",
                        "DELETE /api/v1/resource-containers/{containerId}",
                        "POST /api/v1/resource-containers/{containerId}/rebuild",
                        "GET /api/v1/resource-containers/{containerId}/logs",
                        "GET /api/v1/resource-containers/{containerId}/inspect"));
    }

    @Test
    void 服务器级操作路由与契约一致() {
        assertAllPresent(List.of("POST /api/v1/servers/{serverId}/clean"));
    }

    @Test
    void 恰好十七个端点() {
        // ⚠️ 精确计数是刻意的：它让「多/少一个端点」成为一次**显式**改动。
        //    契约 §2 的清单是 17 个（3 发现 + 3 资源读 + 2 关联 + 7 容器操作 + 2 服务器级）。
        Set<String> routes = registeredRoutes();
        assertTrue(
                routes.size() == 17,
                "契约 §2 要求恰好 17 个端点，实际 " + routes.size() + " 个：" + routes);
    }

    @Test
    void 不提供容器终端与dockerExec的路由() {
        Set<String> routes = registeredRoutes();
        // 00-scope §五 第 9 条：docker exec 绕过 M10 的命令审计 ——
        // 审计只记「在宿主机上执行了 docker exec …」，容器里做了什么完全没有记录。
        // 终端复用 M10 的 /servers/{id}/terminal
        assertFalse(routes.contains("POST /api/v1/resource-containers/{containerId}/exec"),
                "不应存在 docker exec 端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/resource-containers/{containerId}/terminal"),
                "不应存在容器终端端点（复用 M10 的宿主机终端）；实际注册：" + routes);
    }

    @Test
    void 不提供取消发现的路由() {
        Set<String> routes = registeredRoutes();
        // 契约 §六：命令已经在远端跑了，「取消」只意味着「不等结果」——
        // 而用户会以为「它停了」。宁可没有这个按钮。
        assertFalse(routes.contains("POST /api/v1/discovery-runs/{runId}/cancel"),
                "不应存在取消发现的端点；实际注册：" + routes);
        assertFalse(routes.contains("DELETE /api/v1/discovery-runs/{runId}"),
                "不应存在取消发现的端点；实际注册：" + routes);
    }

    @Test
    void 不提供自动关联与部署的路由() {
        Set<String> routes = registeredRoutes();
        // 00-scope D3：关联**必须人工确认** —— 一个「自动关联」端点会把它变回「平台替你决定」
        assertFalse(routes.contains("POST /api/v1/resource-applications/{id}/auto-link"),
                "不应存在自动关联的端点；实际注册：" + routes);
        // 部署归 M15（00-scope D8）
        assertFalse(routes.contains("POST /api/v1/resource-containers/{containerId}/deploy"),
                "部署归 M15；实际注册：" + routes);
        // 端口复用 M10 的 server_port（00-scope D6），不另开端点
        assertFalse(routes.contains("GET /api/v1/resources/ports"),
                "端口复用 M10，不另开端点；实际注册：" + routes);
    }

    @Test
    void 没有按服务器列应用的第二条路径() {
        Set<String> routes = registeredRoutes();
        // 「某台服务器上的应用」由 GET /servers/{id}/resources 一并返回 ——
        // 两条路径会让前端不知道该用哪一条（且它们可能分叉）
        assertFalse(routes.contains("GET /api/v1/servers/{serverId}/applications"),
                "应用清单只有 /resources/applications 一条路径；实际注册：" + routes);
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
