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
 * <h2>⚠️⚠️ 本类目前只覆盖契约 14 条里的 <u>4</u> 条（如实登记，不冒充已覆盖）</h2>
 * <p>{@code 04-api-contract} §二 列了 <strong>14 条路径</strong>，而本轮只实现了
 * <strong>4 条读端点</strong>。⚠️ 因此 {@link #EXPECTED_ROUTES} 只列已实现的那些 ——
 * <strong>每加一条都要回来改它</strong>（这正是「恰好」断言的价值）。
 * <p>⚠️ <strong>未实现的 10 条</strong>（探测项 4 + 探测记录 1 + 告警 3 + 规则 2）：
 * 其中「新建/修改探测项」与「规则增改」需要<strong>命令服务</strong>，
 * 而「告警的确认 / 静默」需要<strong>告警状态机推进</strong> —— 见 {@code 00-scope} §9.1。
 *
 * <h2>⚠️ 本模块的读端点<u>全部</u>要 {@code monitor:view}</h2>
 * <p>与 M20 的收件箱<strong>刻意不同</strong>：收件箱是「我自己的通知」（固有能力），
 * 而监控数据是「租户的服务器状态」—— 租户<strong>有理由</strong>决定谁能看
 * （{@code 04} §1.1）。⚠️ 这条断言与「不能多要权限」是<strong>两个方向</strong>：
 * 只测一个方向，另一个方向的错误会静默通过。
 *
 * <h2>⚠️ 为什么用反射而不是 Spring 的映射表</h2>
 * <p>启动一个 Web 上下文只为了读路由，代价远大于收益 ——
 * 而这里要验的（「有哪些路径 + 各自要什么权限」）<strong>注解上全都有</strong>。
 */
@DisplayName("M12 路由与权限点守卫（09-test-plan §六）")
class RouteRegistrationTest {

    /** 本模块已实现的控制器。 */
    private static final List<Class<?>> CONTROLLERS = List.of(MonitorMetricController.class);

    /** ⚠️ 已实现的端点（{@code 04} §二 的 1–4）—— <strong>「恰好」</strong>。 */
    private static final Set<String> EXPECTED_ROUTES = new TreeSet<>(Set.of(
            "GET /api/v1/monitor/overview",
            "GET /api/v1/monitor/servers/{serverId}/metrics",
            "GET /api/v1/monitor/servers/{serverId}/latest",
            "GET /api/v1/monitor/metric-kinds"));

    @Test
    @DisplayName("⚠️ 路由**恰好**是已实现的那 4 条（加端点时必须回来改这里）")
    void routesAreExactlyAsImplemented() {
        assertThat(collectRoutes()).isEqualTo(EXPECTED_ROUTES);
    }

    @Test
    @DisplayName("⚠️ 每一个端点都要 `monitor:view`（监控数据是租户的，不是「我的」）")
    void everyEndpointRequiresView() {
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
                        .containsExactly("monitor:view");
            }
        }
    }

    @Test
    @DisplayName("⚠️ 非空守卫：本类**真的扫到了**控制器（包名写错会空匹配、静默通过）")
    void scanIsNotEmpty() {
        // ⚠️ `MEMORY.md` 2.1：包名/类名写错时 `noClasses()` 式空匹配与「规则成立」
        //    输出**完全一样** → 每条守卫都要配一条非空断言。
        assertThat(collectRoutes()).as("扫不到路由说明本类的 CONTROLLERS 写错了").hasSize(4);
    }

    @Test
    @DisplayName("本模块的端点前缀统一是 `/api/v1/monitor`（不做 `monitor-<资源>` 的散落命名）")
    void prefixIsUnified() {
        assertThat(collectRoutes()).allSatisfy(route -> assertThat(route)
                .as("04 §一 定了统一前缀")
                .contains(" /api/v1/monitor"));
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
