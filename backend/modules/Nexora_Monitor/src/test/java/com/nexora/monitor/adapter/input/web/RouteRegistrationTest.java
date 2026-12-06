package com.nexora.monitor.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.security.RequiresPermission;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 路由与权限点的守卫（{@code 09-test-plan.md} §六）。
 *
 * <h2>⚠️ 断言「<u>恰好</u>这些」，而不是「至少这些」</h2>
 * <p>「至少」会让「实现悄悄少了一条」也通过；而「恰好」在<strong>加端点时必须回来改这里</strong> ——
 * 那次修改会提醒人「契约里的清单变了没有」。
 *
 * <h2>⚠️ 本类覆盖<u>全部已实现</u>的端点（16 条路由）</h2>
 * <p>{@code 04-api-contract} §二 的 15 条路径（含 PATCH）+ §2.6 的容器端点
 * （{@code 00-scope} D5，2026-10-12 补）—— ⚠️ {@link #EXPECTED_ROUTES} 列的是
 * <strong>恰好</strong>这一组，<strong>每加一条都要回来改它</strong>
 * （这正是「恰好」断言的价值：那次修改会提醒人「契约里的清单变了没有」）。
 *
 * <h2>⚠️ 权限点必须<u>恰好</u>是已注册的那四个</h2>
 * <p>写错一个（例如 {@code monitor:probes:manage} 多了一个 {@code s}）会得到一个
 * <strong>没人持有的权限点</strong> → <strong>所有人都 403</strong>，而<strong>不报错</strong>。
 * ⚠️ 另一条断言钉住「三个探测写端点必须是 {@code probe:manage}」——
 * 用 {@code view} 会让<strong>只读用户变成一个扫描器</strong>。
 *
 * <h2>⚠️ 为什么用反射而不是 Spring 的映射表</h2>
 * <p>启动一个 Web 上下文只为了读路由，代价远大于收益 ——
 * 而这里要验的（「有哪些路径 + 各自要什么权限」）<strong>注解上全都有</strong>。
 */
@DisplayName("M12 路由与权限点守卫（09-test-plan §六）")
class RouteRegistrationTest {

    /** 本模块已实现的控制器。 */
    private static final List<Class<?>> CONTROLLERS = List.of(
            MonitorMetricController.class,
            MonitorProbeController.class,
            MonitorAlertController.class,
            MonitorRuleController.class,
            MonitorContainerController.class);

    /** ⚠️ 已实现的端点（{@code 04} §二 + §2.6）—— <strong>「恰好」</strong>。 */
    private static final Set<String> EXPECTED_ROUTES = new TreeSet<>(Set.of(
            // 指标（4）
            "GET /api/v1/monitor/overview",
            "GET /api/v1/monitor/servers/{serverId}/metrics",
            "GET /api/v1/monitor/servers/{serverId}/latest",
            "GET /api/v1/monitor/metric-kinds",
            // 容器（1，D5 落地）
            "GET /api/v1/monitor/servers/{serverId}/containers",
            // 探测项（5）
            "GET /api/v1/monitor/probes",
            "POST /api/v1/monitor/probes",
            "PATCH /api/v1/monitor/probes/{id}",
            "POST /api/v1/monitor/probes/{id}/run",
            "GET /api/v1/monitor/probes/{id}/results",
            // 告警（4：含历史事件轨迹）
            "GET /api/v1/monitor/alerts",
            "GET /api/v1/monitor/alerts/{id}/events",
            "POST /api/v1/monitor/alerts/{id}/silence",
            "POST /api/v1/monitor/alerts/{id}/ack",
            // 规则（3：§二 把 14 与 PATCH 合并计数）
            "GET /api/v1/monitor/rules",
            "POST /api/v1/monitor/rules",
            "PATCH /api/v1/monitor/rules/{id}"));

    /**
     * ⚠️ 本模块**已注册**的四个权限点（{@code 05-permission-matrix} §一）。
     *
     * <p>⚠️ 断言「端点用的权限点<strong>恰好</strong>在这四个里」——
     * 写错一个（例如 `monitor:probes:manage` 多了一个 s）会得到一个
     * <strong>没人持有的权限点</strong>，于是<strong>所有人都 403</strong>，而<strong>不报错</strong>。
     */
    private static final Set<String> DECLARED_PERMISSIONS = Set.of(
            "monitor:view", "monitor:probe:manage", "monitor:rule:manage", "monitor:alert:handle");

    /** ⚠️ 必须用 {@code probe:manage} 的三个写端点（只读用户不能触发出站请求）。 */
    private static final Set<String> PROBE_WRITE_ROUTES = Set.of(
            "POST /api/v1/monitor/probes",
            "PATCH /api/v1/monitor/probes/{id}",
            "POST /api/v1/monitor/probes/{id}/run");

    /**
     * ⚠️ 必须用 {@code rule:manage} 的两个写端点。
     *
     * <p>用 {@code view} 会让<strong>任何能看的人都能改告警规则</strong> ——
     * 而那会<strong>静默改变告警行为</strong>。
     */
    private static final Set<String> RULE_WRITE_ROUTES = Set.of(
            "POST /api/v1/monitor/rules", "PATCH /api/v1/monitor/rules/{id}");

    @Test
    @DisplayName("⚠️ 路由**恰好**是已实现的那 17 条（加端点时必须回来改这里）")
    void routesAreExactlyAsImplemented() {
        assertThat(collectRoutes()).isEqualTo(EXPECTED_ROUTES);
    }

    @Test
    @DisplayName("⚠️ 每个端点都要一个**已注册**的权限点（写错一个 = 所有人都 403，且不报错）")
    void everyEndpointDeclaresAKnownPermission() {
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (mappingOf(method) == null) {
                    continue;
                }
                RequiresPermission permission = method.getAnnotation(RequiresPermission.class);
                assertThat(permission)
                        .as("%s.%s 缺 @RequiresPermission", controller.getSimpleName(), method.getName())
                        .isNotNull();
                // ⚠️ `RequiresPermission.value()` 是 **String[]**（实测：直接断言 String
                //    会得到 `expected: "monitor:view" but was: ["monitor:view"]`）。
                //    用 containsExactly 而不是 contains —— 多要一个权限点也要红。
                assertThat(permission.value())
                        .as("%s.%s", controller.getSimpleName(), method.getName())
                        .hasSize(1)
                        .allSatisfy(code -> assertThat(DECLARED_PERMISSIONS)
                                .as("未注册的权限点：%s", code)
                                .contains(code));
            }
        }
    }

    @Test
    @DisplayName("⚠️ 三个探测写端点必须是 `monitor:probe:manage`（`view` 会让只读用户变成扫描器）")
    void probeWriteRoutesRequireManage() {
        for (String route : PROBE_WRITE_ROUTES) {
            assertThat(permissionOf(route))
                    .as("%s 的权限点", route)
                    .containsExactly("monitor:probe:manage");
        }
    }

    @Test
    @DisplayName("⚠️ 两个规则写端点必须是 `monitor:rule:manage`（用 view 会让任何能看的人都能改告警）")
    void ruleWriteRoutesRequireManage() {
        for (String route : RULE_WRITE_ROUTES) {
            assertThat(permissionOf(route))
                    .as("%s 的权限点", route)
                    .containsExactly("monitor:rule:manage");
        }
    }

    @Test
    @DisplayName("⚠️ 非空守卫：本类**真的扫到了**控制器（包名写错会空匹配、静默通过）")
    void scanIsNotEmpty() {
        // ⚠️ `MEMORY.md` 2.1：包名/类名写错时 `noClasses()` 式空匹配与「规则成立」
        //    输出**完全一样** → 每条守卫都要配一条非空断言。
        assertThat(collectRoutes()).as("扫不到路由说明本类的 CONTROLLERS 写错了").hasSize(17);
    }

    @Test
    @DisplayName("本模块的端点前缀统一是 `/api/v1/monitor`（不做 `monitor-<资源>` 的散落命名）")
    void prefixIsUnified() {
        assertThat(collectRoutes()).allSatisfy(route -> assertThat(route)
                .as("04 §一 定了统一前缀")
                .contains(" /api/v1/monitor"));
    }

    /**
     * 取某条路由上的权限点。
     *
     * @param route 路由（{@code "METHOD /path"}）
     * @return 权限点
     */
    private static Set<String> permissionOf(String route) {
        String[] parts = route.split(" ", 2);
        for (Class<?> controller : CONTROLLERS) {
            String base = controller.getAnnotation(RequestMapping.class) == null
                    ? ""
                    : first(controller.getAnnotation(RequestMapping.class).value());
            for (Method method : controller.getDeclaredMethods()) {
                String[] paths = mappingOf(method);
                if (paths == null || !httpMethod(method).equals(parts[0])) {
                    continue;
                }
                for (String path : paths) {
                    if ((base + path).equals(parts[1])) {
                        RequiresPermission permission =
                                method.getAnnotation(RequiresPermission.class);
                        return permission == null ? Set.of() : Set.of(permission.value());
                    }
                }
            }
        }
        return Set.of();
    }

    /**
     * 扫出全部路由（{@code "METHOD /path"}）。
     *
     * @return 路由集合
     */
    private static Set<String> collectRoutes() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> controller : CONTROLLERS) {
            String base = controller.getAnnotation(RequestMapping.class) == null
                    ? ""
                    : first(controller.getAnnotation(RequestMapping.class).value());
            for (Method method : controller.getDeclaredMethods()) {
                String[] paths = mappingOf(method);
                if (paths == null) {
                    continue;
                }
                for (String path : paths) {
                    routes.add(httpMethod(method) + " " + base + path);
                }
            }
        }
        return routes;
    }

    /**
     * 取方法上的映射路径（没有映射注解时返回 {@code null}）。
     *
     * @param method 方法
     * @return 路径数组，无映射时为 {@code null}
     */
    private static String[] mappingOf(Method method) {
        for (Annotation annotation : method.getAnnotations()) {
            if (annotation instanceof GetMapping mapping) {
                return mapping.value().length == 0 ? new String[] {""} : mapping.value();
            }
            if (annotation instanceof PostMapping mapping) {
                return mapping.value().length == 0 ? new String[] {""} : mapping.value();
            }
            if (annotation instanceof PatchMapping mapping) {
                return mapping.value().length == 0 ? new String[] {""} : mapping.value();
            }
            if (annotation instanceof PutMapping mapping) {
                return mapping.value().length == 0 ? new String[] {""} : mapping.value();
            }
            if (annotation instanceof DeleteMapping mapping) {
                return mapping.value().length == 0 ? new String[] {""} : mapping.value();
            }
        }
        return null;
    }

    /**
     * 取方法对应的 HTTP 动词。
     *
     * @param method 方法
     * @return 动词
     */
    private static String httpMethod(Method method) {
        if (method.isAnnotationPresent(PostMapping.class)) {
            return "POST";
        }
        if (method.isAnnotationPresent(PatchMapping.class)) {
            return "PATCH";
        }
        if (method.isAnnotationPresent(PutMapping.class)) {
            return "PUT";
        }
        if (method.isAnnotationPresent(DeleteMapping.class)) {
            return "DELETE";
        }
        return "GET";
    }

    /**
     * 取数组首元素（空数组时返回空串）。
     *
     * @param values 数组
     * @return 首元素
     */
    private static String first(String[] values) {
        return values.length == 0 ? "" : values[0];
    }
}
