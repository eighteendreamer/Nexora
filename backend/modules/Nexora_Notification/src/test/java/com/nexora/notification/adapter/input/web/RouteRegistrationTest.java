package com.nexora.notification.adapter.input.web;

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
 * 路由与权限点的守卫（{@code 09-test-plan.md} §六 用例 159）。
 *
 * <h2>⚠️ 断言「<u>恰好</u> 16 条」，而不是「至少 16 条」</h2>
 * <p>「至少」会让「实现悄悄少了一条」也通过；而「恰好」在<strong>加回端点时必须回来改这里</strong> ——
 * 那次修改会提醒人「契约里的清单变了没有」。
 * <p>⚠️ M19 的同类断言（「恰好 6 条」）**真的起过作用**：补分片端点时被迫回来改，
 * 于是看到了契约里还有三条没兑现。
 *
 * <h2>⚠️ 收件箱的 5 条<u>必须没有</u>权限点</h2>
 * <p>它是<strong>登录用户的固有能力</strong>（{@code 04} §1.1）——
 * 造一个 {@code notification:inbox} 会是<strong>死配置</strong>。
 * ⚠️ 这条断言与「管理端点必须有权限点」是<strong>两个方向</strong>：
 * 只测其中一个方向，会让另一个方向的错误静默通过。
 *
 * <h2>⚠️ 为什么用反射而不是 Spring 的映射表</h2>
 * <p>启动一个 Web 上下文只为了读路由，代价远大于收益 ——
 * 而这里要验的（「有哪些路径 + 各自要什么权限」）**注解上全都有**。
 */
@DisplayName("M20 路由与权限点守卫（09-test-plan §六 用例 159）")
class RouteRegistrationTest {

    /** 本模块的全部控制器。 */
    private static final List<Class<?>> CONTROLLERS =
            List.of(
                    NotificationInboxController.class,
                    NotificationTemplateController.class,
                    NotificationWorkflowController.class,
                    NotificationProviderController.class,
                    NotificationPreferenceController.class);

    /** 契约 §二 的 16 个端点（⚠️ **恰好**这些）。 */
    private static final Set<String> EXPECTED_ROUTES =
            new TreeSet<>(
                    Set.of(
                            // 收件箱（5）—— 无权限点
                            "GET /api/v1/notifications",
                            "GET /api/v1/notifications/unread-count",
                            "GET /api/v1/notifications/{id}",
                            "POST /api/v1/notifications/{id}/read",
                            "POST /api/v1/notifications/read-all",
                            // 发送（1）
                            "POST /api/v1/notifications/send",
                            // 模板（3）
                            "GET /api/v1/notification-templates",
                            "POST /api/v1/notification-templates",
                            "PATCH /api/v1/notification-templates/{id}",
                            // 工作流（2）
                            "GET /api/v1/notification-workflows",
                            "PUT /api/v1/notification-workflows/{eventCode}",
                            // Provider（3）
                            "GET /api/v1/notification-providers",
                            "POST /api/v1/notification-providers",
                            "PATCH /api/v1/notification-providers/{id}",
                            // 偏好（2）
                            "GET /api/v1/notification-preferences",
                            "PUT /api/v1/notification-preferences"));

    /** ⚠️ 收件箱的 5 条 —— **没有**权限点（登录用户的固有能力）。 */
    private static final Set<String> INBOX_ROUTES =
            new TreeSet<>(
                    Set.of(
                            "GET /api/v1/notifications",
                            "GET /api/v1/notifications/unread-count",
                            "GET /api/v1/notifications/{id}",
                            "POST /api/v1/notifications/{id}/read",
                            "POST /api/v1/notifications/read-all"));

    /** 契约 §六 的 5 个权限点（⚠️ **没有** {@code notification:inbox}）。 */
    private static final Set<String> ALLOWED_PERMISSIONS =
            Set.of(
                    "notification:view",
                    "notification:send",
                    "notification:template:manage",
                    "notification:provider:manage",
                    "notification:preference");

    @Test
    @DisplayName("⚠️ 注册的路由**恰好**是契约里的那 16 条")
    void 路由恰好十六条() {
        assertThat(routes()).isEqualTo(EXPECTED_ROUTES);
    }

    @Test
    @DisplayName("⚠️⚠️ 收件箱的 5 条**没有**权限点（它是固有能力，不是权限）")
    void 收件箱没有权限点() {
        Set<String> withoutPermission = new TreeSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                String verb = verbOf(method);
                if (verb == null || method.getAnnotation(RequiresPermission.class) != null) {
                    continue;
                }
                withoutPermission.add(verb + " " + baseOf(controller) + pathOf(method));
            }
        }

        assertThat(withoutPermission)
                .as("**只有**收件箱的 5 条可以没有权限点 —— 多一条就是「忘了标权限」")
                .isEqualTo(INBOX_ROUTES);
    }

    @Test
    @DisplayName("⚠️ 除收件箱外的端点**都必须**有权限点")
    void 管理端点都有权限点() {
        Set<String> missing = new TreeSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                String verb = verbOf(method);
                if (verb == null) {
                    continue;
                }
                String route = verb + " " + baseOf(controller) + pathOf(method);
                if (!INBOX_ROUTES.contains(route)
                        && method.getAnnotation(RequiresPermission.class) == null) {
                    missing.add(route);
                }
            }
        }

        assertThat(missing)
                .as("这些端点没有权限点 —— 而它们**不会报错**，只是任何人都能调")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 权限点取值**恰好**是契约里的那 5 个")
    void 权限点取值受限() {
        Set<String> used = new TreeSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
                if (annotation == null) {
                    continue;
                }
                // ⚠️ value() 返回 String[]（可声明多个权限 + Logical 组合）
                assertThat(annotation.value())
                        .as("端点 %s 声明了多个权限 —— 本模块每个端点只该要一个", method.getName())
                        .hasSize(1);
                used.add(annotation.value()[0]);
            }
        }

        assertThat(used).isSubsetOf(ALLOWED_PERMISSIONS);
        assertThat(used)
                .as("五个权限点都要被用到 —— 少一个说明有端点没接上")
                .isEqualTo(ALLOWED_PERMISSIONS);
    }

    @Test
    @DisplayName("⚠️ 路径里的路径变量只有 {id} 与 {eventCode}（后者含 . 不含 /，可以做路径变量）")
    void 路径变量受限() {
        for (String route : routes()) {
            // 去掉两个已知的合法变量后，不该再剩 {…}
            String stripped = route.replace("{id}", "").replace("{eventCode}", "");
            assertThat(stripped)
                    .as("路由 %s 里有未预期的路径变量", route)
                    .doesNotContain("{")
                    .doesNotContain("}");
        }
    }

    // ── 反射工具 ─────────────────────────────────────────────────

    /**
     * 收集全部路由。
     *
     * @return 路由集合（{@code VERB /path}）
     */
    private static Set<String> routes() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                String verb = verbOf(method);
                if (verb == null) {
                    continue;
                }
                routes.add(verb + " " + baseOf(controller) + pathOf(method));
            }
        }
        return routes;
    }

    /**
     * 取控制器的类级路径。
     *
     * @param controller 控制器
     * @return 类级路径
     */
    private static String baseOf(Class<?> controller) {
        return controller.getAnnotation(RequestMapping.class).value()[0];
    }

    /**
     * 取方法的 HTTP 动词。
     *
     * @param method 方法
     * @return 动词；不是端点时返回 {@code null}
     */
    private static String verbOf(Method method) {
        if (method.getAnnotation(PostMapping.class) != null) {
            return "POST";
        }
        if (method.getAnnotation(GetMapping.class) != null) {
            return "GET";
        }
        if (method.getAnnotation(DeleteMapping.class) != null) {
            return "DELETE";
        }
        if (method.getAnnotation(PutMapping.class) != null) {
            return "PUT";
        }
        if (method.getAnnotation(PatchMapping.class) != null) {
            return "PATCH";
        }
        return null;
    }

    /**
     * 取方法的路径。
     *
     * @param method 方法
     * @return 路径（无则为空串）
     */
    private static String pathOf(Method method) {
        for (Annotation annotation : method.getAnnotations()) {
            if (annotation instanceof PostMapping mapping) {
                return firstOrEmpty(mapping.value());
            }
            if (annotation instanceof GetMapping mapping) {
                return firstOrEmpty(mapping.value());
            }
            if (annotation instanceof DeleteMapping mapping) {
                return firstOrEmpty(mapping.value());
            }
            if (annotation instanceof PutMapping mapping) {
                return firstOrEmpty(mapping.value());
            }
            if (annotation instanceof PatchMapping mapping) {
                return firstOrEmpty(mapping.value());
            }
        }
        return "";
    }

    /**
     * 取注解数组的第一个元素。
     *
     * @param values 注解值
     * @return 第一个元素；为空时返回空串
     */
    private static String firstOrEmpty(String[] values) {
        return values.length == 0 ? "" : values[0];
    }
}
