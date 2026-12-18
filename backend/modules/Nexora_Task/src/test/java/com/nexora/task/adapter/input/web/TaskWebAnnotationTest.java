package com.nexora.task.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexora.core.security.RequiresPermission;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * Web 层注解契约测试（架构测试，{@code 09-test-plan.md} §4 用例 215–220）。
 *
 * <p>用反射扫描 {@code adapter/input/web} 下的控制器，断言三件事：
 * <ol>
 *   <li><strong>每个映射方法都有 {@code @RequiresPermission}</strong>——漏一个就是
 *       一个<strong>无权限保护的接口</strong>，而它不会编译失败也不会启动失败；</li>
 *   <li><strong>注解值都在 15 个权限点里、且分布与 {@code 05-permission-matrix.md}
 *       §5.2 一致</strong>——拼写错误（{@code task:veiw}）会让权限点永远无人持有，
 *       而表现只是「这个接口所有人都 403」；</li>
 *   <li><strong>路径参数名不在缩写黑名单里</strong>（契约 §1.10）——
 *       {@code {tid}} 在 OpenAPI 文档里无法自解释（M07 的契约曾为此被修正）。</li>
 * </ol>
 *
 * <p><strong>本测试是「权限点没登记」这类缺陷的最后一道门</strong>：
 * 另一个方向（权限点注册了但没人持有）由 {@code IamPermissionCatalogTest} 守住
 * （{@code 09-test-plan.md} §7 坑 #6）。
 *
 * <p><strong>数量断言来自契约 §12 的逐行对照表，不是该节的汇总数字</strong>：
 * 契约 §12 的汇总写 {@code task:view} 用了 15 次，但逐行表里只有 13 行是
 * {@code task:view}（总数 35 是对的）。以逐行表为准——它才是「哪个端点挂哪个权限点」
 * 的权威（已登记进 {@code docs/CHECKLIST.md}）。
 */
class TaskWebAnnotationTest {

    /** 本模块的 15 个权限点（{@code 05-permission-matrix.md} §3.1）。 */
    private static final Set<String> PERMISSION_POINTS = Set.of(
            "task:view",
            "task:create",
            "task:update",
            "task:assign",
            "task:move",
            "task:cancel",
            "task:reopen",
            "task:verify",
            "task:comment",
            "task:comment:delete",
            "task:attachment",
            "task:attachment:delete",
            "task:link:manage",
            "task:worklog",
            "task:custom-field:manage");

    /** 路径参数缩写的黑名单（契约 §1.10）。 */
    private static final Set<String> PATH_VARIABLE_BLACKLIST =
            Set.of("tid", "pid", "cid", "aid", "wid", "rid");

    /** 本模块的控制器。 */
    private static final List<Class<?>> CONTROLLERS = List.of(
            TaskController.class,
            TaskTransitionController.class,
            TaskHierarchyController.class,
            TaskProjectController.class,
            TaskCommentController.class,
            TaskAttachmentController.class,
            TaskWorkLogController.class,
            TaskLinkController.class,
            TaskChangeLogController.class,
            TaskCustomFieldController.class);

    /** 映射注解类型（一个方法有其中之一即是一个端点）。 */
    private static final List<Class<? extends Annotation>> MAPPING_ANNOTATIONS = List.of(
            GetMapping.class,
            PostMapping.class,
            PatchMapping.class,
            PutMapping.class,
            DeleteMapping.class);

    @Test
    @DisplayName("每个映射方法都有 @RequiresPermission（无遗漏）")
    void 每个映射方法都有权限注解() {
        List<String> missing = new ArrayList<>();
        for (Method method : mappedMethods()) {
            if (method.getAnnotation(RequiresPermission.class) == null) {
                missing.add(method.getDeclaringClass().getSimpleName() + "#" + method.getName());
            }
        }
        assertTrue(missing.isEmpty(), "以下端点缺少 @RequiresPermission：" + missing);
    }

    @Test
    @DisplayName("权限注解值都在 15 个权限点里，且没有 issue: 前缀")
    void 权限注解值合法() {
        for (Method method : mappedMethods()) {
            for (String value : permissionValues(method)) {
                assertTrue(
                        PERMISSION_POINTS.contains(value),
                        "端点 " + method.getName() + " 的权限点不在契约的 15 个里：" + value);
                assertTrue(
                        !value.startsWith("issue:"),
                        "M08 不定义任何 issue: 权限点（05-permission-matrix.md §3.3）：" + value);
            }
        }
    }

    @Test
    @DisplayName("权限点分布与 05-permission-matrix.md §5.2 的逐行对照一致")
    void 权限点分布与契约一致() {
        Map<String, Integer> expected = new LinkedHashMap<>();
        expected.put("task:view", 14);
        expected.put("task:create", 1);
        expected.put("task:update", 6);
        expected.put("task:assign", 1);
        expected.put("task:move", 1);
        expected.put("task:cancel", 1);
        expected.put("task:reopen", 1);
        expected.put("task:verify", 1);
        expected.put("task:comment", 1);
        expected.put("task:comment:delete", 1);
        expected.put("task:attachment", 1);
        expected.put("task:attachment:delete", 1);
        expected.put("task:link:manage", 2);
        expected.put("task:worklog", 3);
        expected.put("task:custom-field:manage", 1);

        Map<String, Integer> actual = new LinkedHashMap<>();
        for (String point : PERMISSION_POINTS) {
            actual.put(point, 0);
        }
        for (Method method : mappedMethods()) {
            for (String value : permissionValues(method)) {
                actual.merge(value, 1, Integer::sum);
            }
        }

        assertEquals(expected, actual, "权限点的使用次数与契约 §12 的逐行对照表不一致");
        assertEquals(36, mappedMethods().size(), "契约 §12 共 36 个端点");
    }

    @Test
    void 项目任务概览要求查看任务权限() throws Exception {
        assertPermission(TaskProjectController.class, "overview", "task:view");
    }

    @Test
    @DisplayName("状态流转端点用的是各自的动作权限点，而不是 task:update")
    void 状态流转权限点未被误用() throws Exception {
        assertPermission(TaskTransitionController.class, "verify", "task:verify");
        assertPermission(TaskTransitionController.class, "cancel", "task:cancel");
        assertPermission(TaskTransitionController.class, "reopen", "task:reopen");
        // 开始 / 提交评审 / 完成 / 请求修改 复用 task:update（契约 §12 第 8–11 行）
        assertPermission(TaskTransitionController.class, "start", "task:update");
        assertPermission(TaskTransitionController.class, "submitReview", "task:update");
        assertPermission(TaskTransitionController.class, "complete", "task:update");
        assertPermission(TaskTransitionController.class, "requestChanges", "task:update");
    }

    @Test
    @DisplayName("缺陷列表端点挂的是 task:view（易错点 1）")
    void 缺陷列表权限点正确() throws Exception {
        assertPermission(TaskProjectController.class, "issues", "task:view");
    }

    @Test
    @DisplayName("路径参数名不在缩写黑名单里")
    void 路径参数名不使用缩写() {
        List<String> offenders = new ArrayList<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                for (var parameter : method.getParameters()) {
                    PathVariable pathVariable = parameter.getAnnotation(PathVariable.class);
                    if (pathVariable == null) {
                        continue;
                    }
                    String name = pathVariable.value().isEmpty()
                            ? parameter.getName()
                            : pathVariable.value();
                    if (PATH_VARIABLE_BLACKLIST.contains(name)) {
                        offenders.add(controller.getSimpleName() + "#" + method.getName()
                                + " → {" + name + "}");
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(), "路径参数名使用了缩写（契约 §1.10 要求描述性命名）：" + offenders);
    }

    /**
     * 收集所有映射方法。
     *
     * @return 映射方法列表
     */
    private static List<Method> mappedMethods() {
        List<Method> methods = new ArrayList<>();
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                for (Class<? extends Annotation> mapping : MAPPING_ANNOTATIONS) {
                    if (method.getAnnotation(mapping) != null) {
                        methods.add(method);
                        break;
                    }
                }
            }
        }
        return methods;
    }

    /**
     * 取方法的权限注解值。
     *
     * @param method 方法
     * @return 权限点列表；无注解时为空列表
     */
    private static List<String> permissionValues(Method method) {
        RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
        return annotation == null ? List.of() : List.of(annotation.value());
    }

    /**
     * 断言指定方法的权限注解值。
     *
     * @param controller 控制器类型
     * @param methodName 方法名
     * @param expected   期望的权限点
     * @throws Exception 方法不存在
     */
    private static void assertPermission(
            Class<?> controller, String methodName, String expected) throws Exception {
        Method method = controller.getDeclaredMethod(methodName, methodParameterTypes(controller,
                methodName));
        RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
        assertNotNull(annotation, methodName + " 缺少 @RequiresPermission");
        assertEquals(expected, annotation.value()[0], methodName + " 的权限点不正确");
    }

    /**
     * 取同名方法的参数类型（本模块内方法名唯一）。
     *
     * @param controller 控制器类型
     * @param methodName 方法名
     * @return 参数类型数组
     */
    private static Class<?>[] methodParameterTypes(Class<?> controller, String methodName) {
        for (Method method : controller.getDeclaredMethods()) {
            if (method.getName().equals(methodName)) {
                return method.getParameterTypes();
            }
        }
        throw new IllegalStateException("找不到方法：" + methodName);
    }
}
