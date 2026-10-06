package com.nexora.server.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.security.RequiresPermission;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 权限注解守卫测试（{@code 05-permission-matrix.md} §三的 23 个权限点）。
 *
 * <h2>⚠️⚠️ 为什么这条必须写成测试</h2>
 * <p>「漏写 {@code @RequiresPermission}」的后果是
 * <strong>接口对任何登录用户开放</strong>，而它：
 * <ul>
 *   <li>不会编译失败；</li>
 *   <li>不会让应用起不来；</li>
 *   <li>不会让任何已有测试变红（除非专门写这条断言）；</li>
 *   <li>在代码审查里<strong>极难发现</strong>——缺一个注解不显眼，
 *       而周围 31 个方法都有。</li>
 * </ul>
 *
 * <p>这是本模块<strong>最贵的一类静默缺陷</strong>：
 * {@code server:command:execute} 漏了注解，等于<strong>任何登录用户都能对生产机执行任意命令</strong>。
 *
 * <h2>⚠️ 断言「集合相等」而不是「包含」</h2>
 * <p>用 {@code containsExactlyInAnyOrderElementsOf} 而非 {@code contains}：
 * 后者放得过「多了一个不该有的权限点」（例如某处误用了 {@code server:delete}）。
 * 集合相等同时守住<strong>少了</strong>与<strong>多了</strong>两个方向。
 */
class ServerPermissionAnnotationTest {

    /** 本模块的 6 个控制器（**新增控制器必须加进来**）。 */
    private static final List<Class<?>> CONTROLLERS = List.of(
            ServerController.class,
            ServerOperationController.class,
            ServerObservationController.class,
            ServerCredentialController.class,
            ServerGroupController.class,
            ServerTagController.class);

    /** {@code 05-permission-matrix.md} §三 逐字列出的 23 个权限点。 */
    private static final Set<String> EXPECTED_PERMISSIONS = Set.of(
            "server:view",
            "server:create",
            "server:update",
            "server:delete",
            "server:test",
            "server:terminal",
            "server:restart",
            "server:command:execute",
            "server:file:read",
            "server:file:write",
            "server:credential:view",
            "server:credential:create",
            "server:credential:rotate",
            "server:credential:retire",
            "server:credential:assign",
            "server:group:create",
            "server:group:update",
            "server:group:delete",
            "server:tag:create",
            "server:tag:update",
            "server:tag:delete",
            "server:tag:replace",
            "server:hostkey:confirm");

    /**
     * 收集控制器里所有端点方法的 {@code @RequiresPermission} 取值。
     *
     * <p>⚠️ {@code value()} 是 {@code String[]}（注解支持一个方法要求多个权限点，
     * 配合 {@code logical} 表达 AND / OR），因此这里逐个展开 ——
     * 只取 {@code [0]} 会<strong>漏掉组合权限</strong>，而漏掉的正是最严的那部分。
     *
     * @return 权限点集合
     */
    private static Set<String> declaredPermissions() {
        Set<String> permissions = new LinkedHashSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
                if (annotation != null) {
                    permissions.addAll(List.of(annotation.value()));
                }
            }
        }
        return permissions;
    }

    @Test
    @DisplayName("23 个权限点全部被端点使用，且没有多出未登记的")
    void 权限点集合与权限矩阵一致() {
        assertThat(declaredPermissions())
                .as("与 05-permission-matrix.md §三 的 23 个权限点逐字一致")
                .containsExactlyInAnyOrderElementsOf(EXPECTED_PERMISSIONS);
    }

    @Test
    @DisplayName("每个端点方法都声明了权限点（漏写 = 接口对任何登录用户开放）")
    void 每个端点都有权限注解() {
        Set<String> unprotected = new LinkedHashSet<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!isEndpoint(method)) {
                    continue;
                }
                if (method.getAnnotation(RequiresPermission.class) == null) {
                    unprotected.add(controller.getSimpleName() + "#" + method.getName());
                }
            }
        }
        assertThat(unprotected)
                .as("以下端点没有 @RequiresPermission —— 它们对任何登录用户开放，且不会有任何报错")
                .isEmpty();
    }

    @Test
    @DisplayName("权限点全部是 2–3 段（四段无法注册，且报错发生在启动时）")
    void 权限点段数合法() {
        for (String permission : EXPECTED_PERMISSIONS) {
            assertThat(permission.split(":"))
                    .as("权限点 %s 的段数（PermissionCode 的正则只允许 2–3 段）", permission)
                    .hasSizeBetween(2, 3);
        }
    }

    /**
     * 判断一个方法是不是端点（带任一映射注解）。
     *
     * @param method 方法
     * @return {@code true} 表示是端点方法
     */
    private static boolean isEndpoint(Method method) {
        return method.isAnnotationPresent(GetMapping.class)
                || method.isAnnotationPresent(PostMapping.class)
                || method.isAnnotationPresent(PutMapping.class)
                || method.isAnnotationPresent(PatchMapping.class)
                || method.isAnnotationPresent(DeleteMapping.class)
                || method.isAnnotationPresent(RequestMapping.class);
    }
}
