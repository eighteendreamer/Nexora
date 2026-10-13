package com.nexora.database.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.database.application.ConnectionCommandService;
import com.nexora.database.application.ConnectionQueryService;
import com.nexora.database.application.ConnectionTestService;
import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.application.QueryHistoryQueryService;
import com.nexora.database.application.SchemaQueryService;
import com.nexora.database.infrastructure.DatabaseSettings;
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
 * 路由契约测试（<strong>{@code 04} §二 的 12 个端点</strong>）。
 *
 * <p>断言控制器注册出来的路由与契约逐行一致。
 *
 * <h2>为什么值得单独测路由</h2>
 * <p>路径写错（少个 s、层级不对）<strong>不会编译失败</strong>，也不会让应用起不来，
 * 只在前端调用时 404 —— 而 404 的信息量极低。M05–M13 的同类测试都抓到过「路由与契约不一致」。
 *
 * <h2>本模块的三组负断言（形状即防线）</h2>
 * <ol>
 *   <li>⚠️ <strong>没有任何读凭据的路由</strong>（{@code 01} D113：
 *       「不存在」比「置空」强——一个「返回空」的端点将来可能被改成返回真东西）；</li>
 *   <li>⚠️ <strong>执行只有一条路</strong>：{@code POST /database/query}（按 connectionId）——
 *       不存在「按连接执行」的别名路由（每条别名都是绕过意图的第二条路径）；</li>
 *   <li>⚠️ <strong>历史只读</strong>：没有 DELETE / 重跑类路由（append-only）。</li>
 * </ol>
 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        DatabaseConnectionController databaseConnectionController() {
            return new DatabaseConnectionController(
                    mock(ConnectionQueryService.class),
                    mock(ConnectionCommandService.class),
                    mock(ConnectionTestService.class),
                    mock(CurrentOperatorResolver.class));
        }

        @Bean
        DatabaseSchemaController databaseSchemaController() {
            return new DatabaseSchemaController(mock(SchemaQueryService.class));
        }

        @Bean
        DatabaseQueryController databaseQueryController() {
            return new DatabaseQueryController(
                    mock(QueryExecutionService.class), mock(DatabaseSettings.class));
        }

        @Bean
        DatabaseHistoryController databaseHistoryController() {
            return new DatabaseHistoryController(mock(QueryHistoryQueryService.class));
        }
    }

    @Test
    void 连接五端点与契约一致() {
        assertAllPresent(List.of(
                "GET /api/v1/database/connections",
                "POST /api/v1/database/connections",
                "PATCH /api/v1/database/connections/{id}",
                "DELETE /api/v1/database/connections/{id}",
                "POST /api/v1/database/connections/{id}/test"));
    }

    @Test
    void 元数据四端点与契约一致() {
        assertAllPresent(List.of(
                "GET /api/v1/database/connections/{id}/databases",
                "GET /api/v1/database/connections/{id}/schemas",
                "GET /api/v1/database/connections/{id}/tables",
                "GET /api/v1/database/connections/{id}/columns"));
    }

    @Test
    void 查询与限额两端点与契约一致() {
        assertAllPresent(List.of(
                "POST /api/v1/database/query",
                "GET /api/v1/database/limits"));
    }

    @Test
    void 历史端点与契约一致() {
        assertAllPresent(List.of("GET /api/v1/database/history"));
    }

    @Test
    void 不存在任何读取凭据的路由() {
        Set<String> routes = registeredRoutes();
        // 01 D113：「不存在」比「置空」强 —— 凭据只在连接读模型里以 name + rotationNo 出现
        assertFalse(routes.contains("GET /api/v1/database/credentials"),
                "不应存在凭据集合端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/database/connections/{id}/credential"),
                "不应存在按连接读凭据的端点；实际注册：" + routes);
        assertFalse(routes.contains("GET /api/v1/database/connections/{id}/secret"),
                "不应存在读凭据密文的端点；实际注册：" + routes);
    }

    @Test
    void 执行只有按连接的一种路径() {
        Set<String> routes = registeredRoutes();
        // 检查器是全模块唯一防线（D101 单一入口）——别名路由会开第二套链路
        assertFalse(routes.contains("POST /api/v1/database/connections/{id}/query"),
                "执行应只有 POST /api/v1/database/query；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/database/connections/{id}/execute"),
                "执行应只有 POST /api/v1/database/query；实际注册：" + routes);
    }

    @Test
    void 历史只读无删除与重跑路由() {
        Set<String> routes = registeredRoutes();
        assertFalse(routes.contains("DELETE /api/v1/database/history/{id}"),
                "历史是 append-only，不应存在删除端点；实际注册：" + routes);
        assertFalse(routes.contains("POST /api/v1/database/history/{id}/rerun"),
                "历史不提供重跑（重跑 = 新执行，走 /database/query）；实际注册：" + routes);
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
