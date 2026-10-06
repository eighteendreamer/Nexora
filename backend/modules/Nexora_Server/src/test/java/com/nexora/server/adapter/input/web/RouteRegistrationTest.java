package com.nexora.server.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.server.application.ServerCommandService;
import com.nexora.server.application.ServerConnectionService;
import com.nexora.server.application.ServerCredentialCommandService;
import com.nexora.server.application.ServerCredentialQueryService;
import com.nexora.server.application.ServerFileService;
import com.nexora.server.application.ServerGroupCommandService;
import com.nexora.server.application.ServerGroupQueryService;
import com.nexora.server.application.ServerObservationQueryService;
import com.nexora.server.application.ServerQueryService;
import com.nexora.server.application.ServerTagCommandService;
import com.nexora.server.application.ServerTagQueryService;
import com.nexora.server.application.ServerTerminalService;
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
 * 路由契约测试（<strong>32 个 REST 端点</strong>）。
 *
 * <p>断言控制器注册出来的路由与 {@code 04-api-contract.md} §1 逐行一致。
 *
 * <h2>为什么值得单独测路由</h2>
 * <p>路径写错（少个 s、层级不对、动词路径拼错）<strong>不会编译失败</strong>，
 * 也不会让应用起不来，只在前端调用时 404 —— 而 404 的信息量极低。
 * M05–M09 的同类测试都曾抓到过「路由与契约不一致」。
 *
 * <h2>本模块的四个易错点在这里被显式覆盖</h2>
 * <ol>
 *   <li>⚠️ <strong>没有「读凭据内容」的路由</strong> ——
 *       既没有 {@code GET /server-credentials/{id}}，也没有 {@code /secret} 子路径。
 *       这不是「还没做」，是<strong>刻意不做</strong>（{@code 00-scope} §2.2：
 *       「不存在」比「置空」强）；</li>
 *   <li>⚠️ <strong>文件管理没有删除 / 移动 / 改权限</strong>（{@code 00-scope} D8）——
 *       那些操作<strong>绕过命令审计</strong>；</li>
 *   <li>⚠️ <strong>没有「手动触发指标采集」的路由</strong>（契约 §六）——
 *       它会让「谁在什么时候采的」变得模糊，而指标的价值在于<strong>等间隔</strong>；</li>
 *   <li>⚠️ <strong>重启是一个一等端点</strong>而不是走通用命令执行 ——
 *       §13 明列了 {@code server:restart} 权限点，<strong>没有端点就没有它的落点</strong>。</li>
 * </ol>
 *
 * <p>⚠️ 本测试<strong>不覆盖 WebSocket 端点</strong>
 * （{@code /ws/servers/{id}/terminal}）—— 它不走 {@code RequestMappingHandlerMapping}，
 * 由 {@code ServerTerminalWebSocketHandler} 注册。见 {@code 09-test-plan.md} §5.3。
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        ServerController serverController() {
            return new ServerController(
                    mock(ServerCommandService.class),
                    mock(ServerQueryService.class),
                    mock(ServerTagQueryService.class),
                    mock(ServerObservationQueryService.class));
        }

        @Bean
        ServerOperationController serverOperationController() {
            return new ServerOperationController(
                    mock(ServerConnectionService.class),
                    mock(ServerTerminalService.class),
                    mock(ServerFileService.class));
        }

        @Bean
        ServerObservationController serverObservationController() {
            return new ServerObservationController(mock(ServerObservationQueryService.class));
        }

        @Bean
        ServerCredentialController serverCredentialController() {
            return new ServerCredentialController(
                    mock(ServerCredentialCommandService.class),
                    mock(ServerCredentialQueryService.class));
        }

        @Bean
        ServerGroupController serverGroupController() {
            return new ServerGroupController(
                    mock(ServerGroupCommandService.class), mock(ServerGroupQueryService.class));
        }

        @Bean
        ServerTagController serverTagController() {
            return new ServerTagController(
                    mock(ServerTagCommandService.class), mock(ServerTagQueryService.class));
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
    void 服务器主体路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/servers",
                        "POST /api/v1/servers",
                        "GET /api/v1/servers/{serverId}",
                        "PATCH /api/v1/servers/{serverId}",
                        "DELETE /api/v1/servers/{serverId}",
                        "PUT /api/v1/servers/{serverId}/credential",
                        "PUT /api/v1/servers/{serverId}/group",
                        "GET /api/v1/servers/{serverId}/tags",
                        "PUT /api/v1/servers/{serverId}/tags"));
    }

    @Test
    void 观测路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/servers/{serverId}/ports",
                        "GET /api/v1/servers/{serverId}/metrics",
                        "GET /api/v1/servers/{serverId}/commands"));
    }

    @Test
    void 连接类操作路由与契约一致() {
        assertAllPresent(
                List.of(
                        "POST /api/v1/servers/{serverId}/connection-test",
                        "POST /api/v1/servers/{serverId}/host-key/confirm",
                        // 易错点 4：重启是一等端点，**不是** /commands 的别名
                        "POST /api/v1/servers/{serverId}/restart",
                        "POST /api/v1/servers/{serverId}/commands",
                        "POST /api/v1/servers/{serverId}/terminal-ticket",
                        "GET /api/v1/servers/{serverId}/files",
                        "GET /api/v1/servers/{serverId}/files/content",
                        "POST /api/v1/servers/{serverId}/files/upload"));
    }

    @Test
    void 凭据路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/server-credentials",
                        "POST /api/v1/server-credentials",
                        "POST /api/v1/server-credentials/{id}/rotate",
                        "POST /api/v1/server-credentials/{id}/retire"));
    }

    @Test
    void 分组路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/server-groups",
                        "POST /api/v1/server-groups",
                        "PATCH /api/v1/server-groups/{id}",
                        "DELETE /api/v1/server-groups/{id}"));
    }

    @Test
    void 标签路由与契约一致() {
        assertAllPresent(
                List.of(
                        "GET /api/v1/server-tags",
                        "POST /api/v1/server-tags",
                        "PATCH /api/v1/server-tags/{id}",
                        "DELETE /api/v1/server-tags/{id}"));
    }

    @Test
    void 不提供读取凭据内容的路由() {
        Set<String> routes = registeredRoutes();
        // 00-scope §2.2 的判据：「不存在」比「置空」强 ——
        // 一个「返回空密钥」的端点**将来可能被改成返回真密钥**，而不存在的端点不会
        assertFalse(routes.contains("GET /api/v1/server-credentials/{id}"),
                "不应存在按 id 读凭据的端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/server-credentials/{id}/secret"),
                "不应存在读凭据明文的端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/server-credentials/{id}/content"),
                "不应存在读凭据密文的端点；实际注册：" + routes);
    }

    @Test
    void 文件管理不提供删除与移动() {
        Set<String> routes = registeredRoutes();
        // 00-scope D8：这些操作**绕过命令审计**。
        // 要删文件请走命令执行（那样有 CommandPolicy 与审计）
        assertFalse(routes.contains("DELETE /api/v1/servers/{serverId}/files"),
                "不应存在删除文件的端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/servers/{serverId}/files/delete"),
                "不应存在删除文件的端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/servers/{serverId}/files/move"),
                "不应存在移动文件的端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/servers/{serverId}/files/chmod"),
                "不应存在改权限的端点；实际注册：" + routes);
    }

    @Test
    void 不提供手动触发指标采集的路由() {
        Set<String> routes = registeredRoutes();
        // 契约 §六：采集由心跳任务驱动。手动触发会让「谁在什么时候采的」变得模糊，
        // 而指标的价值在于**等间隔**
        assertFalse(routes.contains("POST /api/v1/servers/{serverId}/metrics/collect"),
                "不应存在手动触发采集的端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/servers/{serverId}/collect"),
                "不应存在手动触发采集的端点；实际注册：" + routes);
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
