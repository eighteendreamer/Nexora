package com.nexora.storage.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.security.RequiresPermission;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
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
 * 路由与权限契约测试（{@code 09-test-plan.md} 用例 127 / 128）。
 *
 * <h2>为什么值得单独测路由</h2>
 * <p>路径写错（少个 s、层级不对、动词拼错）<strong>不会编译失败</strong>，
 * 也不会让应用起不来，只在前端调用时 404 —— 而 404 的信息量极低。
 * ⚠️ <strong>M11 漏了这条守卫</strong>（{@code MEMORY.md} 2.15）。
 *
 * <h2>✅ 2026-10-09：契约 9 个端点全部兑现，另加 1 个按 key 的下载入口（O-46）</h2>
 * <p>此前它断言「恰好 6 个」，并注明<strong>加回那三个时必须回来改这里</strong>
 * （分片续签 / 列出已上传分片 / 完成分片，即端点 4/5/6）。
 * 那三条注释起的作用正是它该起的：<strong>改这里时提醒人「契约里还有三条没兑现」</strong>。
 * 现在 9 个端点全部实现。
 *
 * <p>⚠️ 这条断言的价值不变：写成「至少 9 个」会让「实现悄悄少了一个」也通过。
 */
class RouteRegistrationTest {

    /** 契约 §二 的 9 个端点 + 按 key 的下载入口（O-46，**共 10 个**）。 */
    private static final Set<String> EXPECTED_ROUTES =
            new TreeSet<>(
                    Set.of(
                            "POST /api/v1/storage/objects",
                            "GET /api/v1/storage/objects",
                            "GET /api/v1/storage/objects/{id}",
                            "POST /api/v1/storage/objects/{id}/parts",
                            "GET /api/v1/storage/objects/{id}/parts",
                            "POST /api/v1/storage/objects/{id}/complete",
                            "POST /api/v1/storage/objects/{id}/verify",
                            // ⚠️ 2026-10-09 新增（O-46）：按 key 签发下载地址，key 走 query
                            "GET /api/v1/storage/objects/download-url",
                            "GET /api/v1/storage/objects/{id}/download-url",
                            "DELETE /api/v1/storage/objects/{id}"));

    /** 契约 §六 的 4 个权限点（**没有 `storage:bucket:*`**）。 */
    private static final Set<String> ALLOWED_PERMISSIONS =
            Set.of("storage:view", "storage:upload", "storage:download", "storage:delete");

    @Test
    @DisplayName("⚠️ 注册的路由**恰好**是契约里的那 9 个 + 按 key 的下载入口")
    void 路由恰好十个() {
        assertThat(routes()).isEqualTo(EXPECTED_ROUTES);
    }

    @Test
    @DisplayName("⚠️ 每个端点都必须有 @RequiresPermission（漏一个就是未受保护的路由）")
    void 每个端点都有权限点() {
        List<String> missing = new ArrayList<>();
        for (Method method : StorageObjectController.class.getDeclaredMethods()) {
            if (!isEndpoint(method)) {
                continue;
            }
            if (method.getAnnotation(RequiresPermission.class) == null) {
                missing.add(method.getName());
            }
        }

        assertThat(missing)
                .as("这些端点没有权限点 —— 而它们**不会报错**，只是任何人都能调")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 权限点取值只允许契约里的那 4 个（不得出现 storage:bucket:*）")
    void 权限点取值受限() {
        Set<String> used = new TreeSet<>();
        for (Method method : StorageObjectController.class.getDeclaredMethods()) {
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

        assertThat(used).isSubsetOf(ALLOWED_PERMISSIONS);
        assertThat(used).isEqualTo(ALLOWED_PERMISSIONS);
    }

    @Test
    @DisplayName("⚠️ 路径里**不得**出现 {key} —— key 含 3 个 /，不能做路径变量")
    void 路径不含key变量() {
        assertThat(routes()).noneMatch(route -> route.contains("{key}"));
    }

    /** 收集控制器上的全部路由。 */
    private static Set<String> routes() {
        String base = StorageObjectController.class.getAnnotation(RequestMapping.class).value()[0];
        Set<String> routes = new TreeSet<>();
        for (Method method : StorageObjectController.class.getDeclaredMethods()) {
            String verb = verbOf(method);
            if (verb == null) {
                continue;
            }
            String path = pathOf(method);
            routes.add(verb + " " + base + path);
        }
        return routes;
    }

    private static boolean isEndpoint(Method method) {
        return verbOf(method) != null;
    }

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

    private static String firstOrEmpty(String[] values) {
        return values.length == 0 ? "" : values[0];
    }
}
