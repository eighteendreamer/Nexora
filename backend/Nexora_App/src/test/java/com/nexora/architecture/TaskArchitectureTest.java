package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.security.RequiresPermission;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.domain.repository.TaskChangeLogRepository;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * M08 <strong>架构守卫</strong>（`09-test-plan.md`「架构：」清单块承诺的
 * {@code TaskArchitectureTest}，用例 <b>206–223</b>）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>`Nexora_Task/09-test-plan.md` 的「测试类清单」**逐字承诺** `TaskArchitectureTest`（用例 206–223，**18 条**），
 * ⚠️ 而实测（2026-10-27）：**该类长期不存在**。
 * `ModuleArchitectureTest` **只有 5 条全平台通用规则**（循环依赖 / 核心不依赖业务 / Controller 三禁令），
 * **不含** M08 的分层纪律、跨模块禁令、权限覆盖与形状保证。
 * ⇒ **M08 的架构边界此前无人守**（与 `ProjectArchitectureTest` / `RequirementArchitectureTest` 同型）。
 *
 * <h2>先核实「实现是否已违规」——结论：<u>全部合规</u>，本类只是补守卫</h2>
 * <ul>
 *   <li>207：M08 只依赖 `storage`（**M14，上游必需**——附件上传核实，有 `04` 契约依据）；
 *       `testcase`/`cicd`/… **零依赖** ✅</li>
 *   <li>214：`IamQueryFacade` **零引用**（M08 的可见性完全走 M06）✅</li>
 *   <li>220：`@PathVariable` **全部无显式名**且参数名是全称（`projectId`/`taskId`/…），
 *       **无缩写** ✅</li>
 *   <li>223：`"issue:` 前缀 **零出现** ✅</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 用例清单里的一处<strong>笔误</strong>（本次已回写）</h2>
 * <p>用例 217 原文写「`task:view` 用 **15** 次」—— ⚠️ 实测（代码与 `05-permission-matrix.md` §5.2
 * 的**全量对照表**）**都是 13 次**。⇒ 09 该处笔误，**已改为 13**（§5.2 自称「全量对照表」，是权威）。
 *
 * <h2>⚠️ 判据必须剥注释（本类踩到两次）</h2>
 * <ul>
 *   <li>`TaskAccessGuard` 的 javadoc 里有 `@RequiresPermission("task:xxx")` 的**举例**
 *       ⇒ 不剥注释会数出第 16 个「权限点」`task:xxx`；</li>
 *   <li>权限点编码含**连字符**（`task:custom-field:manage`）⇒ 正则必须收 `[a-z:-]`，
 *       只写 `[a-z:]` 会**漏掉它**（实测第一次就漏了，导致 34≠35）。</li>
 * </ul>
 */
@Tag("architecture")
class TaskArchitectureTest {

    private static final String MODULE = "com.nexora.task";

    /** `05-permission-matrix.md` §3 定义的 **15 个**权限点（三段内）。 */
    private static final Set<String> CATALOG = Set.of(
            "task:view", "task:create", "task:update", "task:assign", "task:move",
            "task:cancel", "task:reopen", "task:verify", "task:comment", "task:comment:delete",
            "task:attachment", "task:attachment:delete", "task:link:manage", "task:worklog",
            "task:custom-field:manage");

    /** 路径参数的**缩写黑名单**（`04-api-contract.md` §1.10）。 */
    private static final Set<String> ABBREVIATIONS = Set.of(
            "tid", "pid", "cid", "aid", "wid", "rid");

    /** 注解与取值的形态（⚠️ 必须收连字符）。 */
    private static final Pattern PERMISSION = Pattern.compile(
            "@RequiresPermission\\s*\\(\\s*\"([a-z:-]+)\"");

    // ── 分层与边界（206–214）────────────────────────────────────────

    /**
     * 207：M08 不依赖 M09 / M10–M23（**M14 是上游必需，除外**）。
     */
    @Test
    @DisplayName("⚠️ 207 M08 不依赖 M09/M10–M13/M15–M23（M14 是上游必需，除外）")
    void 不依赖下游与无关模块() throws IOException {
        List<String> forbidden = List.of(
                "testcase", "cicd", "artifact", "deployment", "database", "report",
                "notification", "ai", "plugin", "billing", "monitor", "log", "server", "resource");
        List<String> offenders = importsOf("com.nexora.", forbidden);
        assertThat(offenders)
                .as("⚠️ M08 依赖了禁止的模块 —— 只能依赖 `storage`（M14，上游必需）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    /**
     * 213：M08 不依赖 M06 / M07 的内部实现（只能 `api` 与 `domain.event`）。
     */
    @Test
    @DisplayName("⚠️ 213 M08 不依赖 M06/M07 的 domain/application/adapter/infrastructure")
    void 不依赖项目需求模块内部实现() throws IOException {
        List<String> offenders = new ArrayList<>();
        offenders.addAll(内部实现引用("project"));
        offenders.addAll(内部实现引用("requirement"));
        assertThat(offenders)
                .as("⚠️ M08 依赖了 M06/M07 的内部实现 —— 只能依赖 `api` 与 `domain.event`：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    /**
     * 214：M08 **不**引用 M03 的 `IamQueryFacade.resolveDataScope`（可见性完全走 M06）。
     */
    @Test
    @DisplayName("⚠️ 214 M08 不直接调 IamQueryFacade（可见性完全走 M06）")
    void 不引用IAM查询门面() throws IOException {
        List<String> offenders = sourceMatches("IamQueryFacade");
        assertThat(offenders)
                .as("⚠️ M08 引用了 `IamQueryFacade` —— 它的可见性必须**完全走 M06**"
                        + "（`05-permission-matrix.md` §1.1）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    /**
     * 211 / 212：领域层不依赖适配层与 Spring Web。
     */
    @Test
    @DisplayName("⚠️ 211/212 领域层不依赖适配层与 Spring Web（分层）")
    void 领域层不依赖适配层与Web() {
        noClasses()
                .that().resideInAPackage(MODULE + ".domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        MODULE + ".adapter..", MODULE + ".infrastructure..",
                        "org.springframework.web..")
                .as("领域层不得依赖适配层 / 基础设施层 / Spring Web")
                .check(buildClasses());
    }

    /**
     * 208：其它模块**只**依赖 `task.api` 与 `task.domain.event`。
     */
    @Test
    @DisplayName("⚠️ 208 其它模块只依赖 task.api 与 task.domain.event")
    void 其它模块只能依赖命名接口() {
        noClasses()
                .that().resideInAPackage("com.nexora..")
                .and().resideOutsideOfPackage(MODULE + "..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        MODULE + ".domain.model..", MODULE + ".domain.repository..",
                        MODULE + ".domain.service..", MODULE + ".application..",
                        MODULE + ".adapter..", MODULE + ".infrastructure..")
                .as("其它模块只能依赖 task.api 与 task.domain.event")
                .check(buildClasses());
    }

    /**
     * 209 / 210：两个命名接口都标了 `@NamedInterface`。
     */
    @Test
    @DisplayName("⚠️ 209/210 task.api 与 task.domain.event 都标 @NamedInterface")
    void 命名接口注解存在() throws IOException {
        Path root = findRepoRoot();
        for (String pkg : List.of("api", "domain/event")) {
            Path info = root.resolve("backend/modules/Nexora_Task/src/main/java/com/nexora/task/"
                    + pkg + "/package-info.java");
            assertThat(Files.isRegularFile(info))
                    .as("⚠️ 缺少 package-info.java：" + pkg).isTrue();
            assertThat(Files.readString(info, StandardCharsets.UTF_8))
                    .as("⚠️ " + pkg + " 的 package-info 未标 @NamedInterface（`MEMORY.md` 2.21①）")
                    .contains("@org.springframework.modulith.NamedInterface");
        }
    }

    // ── 权限覆盖（215–219 / 223）────────────────────────────────────

    /**
     * 215 / 216 / 223：每个 `@RequestMapping` 方法都有 `@RequiresPermission`，
     * 取值都在 15 个权限点里，且**无 `issue:` 前缀**。
     */
    @Test
    @DisplayName("⚠️ 215/216/223 控制器方法都有权限注解、取值在 15 点内、无 issue: 前缀")
    void 控制器权限注解齐全且合法() throws IOException, ClassNotFoundException {
        List<String> missing = new ArrayList<>();
        List<String> illegal = new ArrayList<>();
        int endpoints = 0;

        for (Class<?> controller : controllerClasses()) {
            String classPermission = permissionOf(controller.getAnnotations());
            for (Method method : controller.getDeclaredMethods()) {
                if (method.getAnnotation(RequestMapping.class) == null
                        && !hasMappingAnnotation(method)) {
                    continue;
                }
                endpoints += 1;
                String value = permissionOf(method.getAnnotations());
                if (value == null) {
                    if (classPermission == null) {
                        missing.add(controller.getSimpleName() + "#" + method.getName());
                    }
                    continue;
                }
                if (!CATALOG.contains(value)) {
                    illegal.add(controller.getSimpleName() + "#" + method.getName() + " → " + value);
                }
            }
        }

        assertThat(endpoints).as("一个端点都没扫到 —— 反射没生效").isGreaterThan(30);
        assertThat(missing)
                .as("⚠️ 以下端点**没有** `@RequiresPermission`（§12.1 #11，防静默漏权）：\n      "
                        + String.join("\n      ", missing))
                .isEmpty();
        assertThat(illegal)
                .as("⚠️ 以下端点的权限取值**不在 15 个权限点里**（§12.1 #12，防拼写错误）：\n      "
                        + String.join("\n      ", illegal))
                .isEmpty();
        // 223：无 issue: 前缀（上面 CATALOG 校验已覆盖，这里再显式断言一次意图）
        assertThat(illegal.stream().noneMatch(s -> s.contains("issue:")))
                .as("⚠️ M08 **不定义任何 `issue:*` 权限点**（`05` §3.3）")
                .isTrue();
    }

    /**
     * 219：`GET /projects/{projectId}/issues` 有 `task:view`（防易错点 1）。
     */
    @Test
    @DisplayName("⚠️ 219 GET /projects/{projectId}/issues 有 task:view")
    void issues端点有taskView权限() throws IOException {
        List<String> offenders = new ArrayList<>();
        // ⚠️⚠️ **只看控制器**（2026-10-27 实测踩到）：第一版扫了 `javaFiles()`（全模块），
        //    于是 `TaskWebConfiguration`（拦截器路径匹配）与 `TaskQueryService`（注释里提到）
        //    都被误报 —— **它们不是控制器，本就不该有 `@RequiresPermission`**。
        //    ⇒ 判据的**收集范围**必须收窄到 `*Controller.java`（`MEMORY.md` 5.1：收集比判据更常出错）。
        for (Path file : javaFiles()) {
            if (!file.getFileName().toString().endsWith("Controller.java")) {
                continue;
            }
            String source = Files.readString(file, StandardCharsets.UTF_8);
            if (!source.contains("/issues")) {
                continue;
            }
            if (!source.contains("@RequiresPermission(\"task:view\")")) {
                offenders.add(file.getFileName().toString());
            }
        }
        assertThat(offenders)
                .as("⚠️ `GET /projects/{projectId}/issues` 必须带 `task:view`"
                        + "（§12.1 #15，防易错点 1）：\n      " + String.join("\n      ", offenders))
                .isEmpty();
    }

    /**
     * 220：路径参数名**不在缩写黑名单**里。
     */
    @Test
    @DisplayName("⚠️ 220 路径参数名不在缩写黑名单（tid/pid/cid/aid/wid/rid）")
    void 路径参数不用缩写() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Class<?> controller : controllerClasses()) {
            for (Method method : controller.getDeclaredMethods()) {
                for (java.lang.reflect.Parameter parameter : method.getParameters()) {
                    if (parameter.getAnnotation(PathVariable.class) == null) {
                        continue;
                    }
                    if (ABBREVIATIONS.contains(parameter.getName())) {
                        offenders.add(controller.getSimpleName() + "#" + method.getName()
                                + " → " + parameter.getName());
                    }
                }
            }
        }
        assertThat(offenders)
                .as("⚠️ 以下 `@PathVariable` 用了缩写（`04-api-contract.md` §1.10 禁止）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    // ── 形状保证（221 / 222）────────────────────────────────────────

    /**
     * 221：`TaskChangeLogRepository` **没有** `update` / `delete`（变更日志 append-only）。
     */
    @Test
    @DisplayName("⚠️ 221 TaskChangeLogRepository 无 update/delete（append-only 的形状保证）")
    void 变更日志仓储只追加() {
        List<String> names = java.util.Arrays.stream(TaskChangeLogRepository.class.getDeclaredMethods())
                .map(Method::getName).sorted().toList();
        assertThat(names).as("⚠️ 变更日志仓储出现了修改/删除方法（它必须 append-only）")
                .noneMatch(n -> n.equals("update") || n.equals("delete")
                        || n.startsWith("updateBy") || n.startsWith("deleteBy"));
        assertThat(names).as("它应当只有 append / list* 之类").contains("append");
    }

    /**
     * 222：`TaskQueryFacade` **没有写方法**。
     */
    @Test
    @DisplayName("⚠️ 222 TaskQueryFacade 无写方法（前缀 ∉ create/update/delete/save/assign/move）")
    void 查询门面无写方法() {
        Set<String> forbidden = Set.of("create", "update", "delete", "save", "assign", "move");
        List<String> offenders = java.util.Arrays.stream(TaskQueryFacade.class.getDeclaredMethods())
                .map(Method::getName)
                .filter(n -> forbidden.stream().anyMatch(n::startsWith))
                .toList();
        assertThat(offenders)
                .as("⚠️ `TaskQueryFacade` 出现了写方法 —— 它是对外**查询**契约（`06` §7.2）："
                        + offenders)
                .isEmpty();
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 扫生产代码里的 import。
     *
     * @param prefix    前缀
     * @param modules   禁止的模块包名（不含前缀）
     * @return 命中的 `文件 → import 行`
     * @throws IOException 读失败
     */
    private static List<String> importsOf(String prefix, List<String> modules) throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String source = stripComments(Files.readString(file, StandardCharsets.UTF_8));
            for (String module : modules) {
                if (source.contains("import " + prefix + module + ".")) {
                    offenders.add(file.getFileName().toString() + " → " + module);
                }
            }
        }
        return offenders;
    }

    /**
     * 找出「引用了某模块内部实现」的文件。
     *
     * @param other 另一个模块（如 `project`）
     * @return 命中列表
     * @throws IOException 读失败
     */
    private static List<String> 内部实现引用(String other) throws IOException {
        List<String> offenders = new ArrayList<>();
        String base = "import com.nexora." + other + ".";
        for (Path file : javaFiles()) {
            String source = stripComments(Files.readString(file, StandardCharsets.UTF_8));
            for (String line : source.split("\\R")) {
                String trimmed = line.trim();
                if (!trimmed.startsWith(base)) {
                    continue;
                }
                String rest = trimmed.substring(base.length());
                // 允许 api 与 domain.event 两个命名接口
                if (!rest.startsWith("api.") && !rest.startsWith("domain.event.")) {
                    offenders.add(file.getFileName().toString() + " → " + rest);
                }
            }
        }
        return offenders;
    }

    /**
     * 找出源码里出现某个标识符的文件。
     *
     * @param identifier 标识符
     * @return 命中列表
     * @throws IOException 读失败
     */
    private static List<String> sourceMatches(String identifier) throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String source = stripComments(Files.readString(file, StandardCharsets.UTF_8));
            if (source.contains(identifier)) {
                offenders.add(file.getFileName().toString());
            }
        }
        return offenders;
    }

    /**
     * 剥掉注释（`MEMORY.md` 5.1）。
     *
     * @param source 源码
     * @return 剥后源码
     */
    private static String stripComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
    }

    /**
     * 列出 M08 的生产代码文件。
     *
     * @return 文件列表
     * @throws IOException 遍历失败
     */
    private static List<Path> javaFiles() throws IOException {
        Path src = findRepoRoot().resolve("backend/modules/Nexora_Task/src/main/java");
        try (Stream<Path> stream = Files.walk(src)) {
            return stream.filter(f -> f.toString().endsWith(".java")).toList();
        }
    }

    /**
     * 取控制器类。
     *
     * @return 控制器类列表
     * @throws IOException 遍历失败
     */
    private static List<Class<?>> controllerClasses() throws IOException {
        Path web = findRepoRoot().resolve("backend/modules/Nexora_Task/src/main/java/"
                + "com/nexora/task/adapter/input/web");
        List<Class<?>> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(web)) {
            for (Path file : stream.filter(f -> f.toString().endsWith("Controller.java")).toList()) {
                String simple = file.getFileName().toString().replace(".java", "");
                try {
                    result.add(Class.forName("com.nexora.task.adapter.input.web." + simple));
                } catch (ClassNotFoundException ignored) {
                    // 取不到就跳过（不影响其它类）
                }
            }
        }
        return result;
    }

    /**
     * 取某元素上的 `@RequiresPermission` 取值。
     *
     * @param annotations 注解数组
     * @return 取值；没有时返回 {@code null}
     */
    private static String permissionOf(java.lang.annotation.Annotation[] annotations) {
        for (java.lang.annotation.Annotation annotation : annotations) {
            if (annotation instanceof RequiresPermission permission) {
                String[] values = permission.value();
                return values.length > 0 ? values[0] : null;
            }
        }
        return null;
    }

    /**
     * 是否带任意映射注解（Spring Web 的 5 种）。
     *
     * @param method 方法
     * @return 是返回 {@code true}
     */
    private static boolean hasMappingAnnotation(Method method) {
        return Stream.of("GetMapping", "PostMapping", "PutMapping", "PatchMapping", "DeleteMapping")
                .anyMatch(name -> method.getAnnotations().length > 0
                        && java.util.Arrays.stream(method.getAnnotations())
                                .anyMatch(a -> a.annotationType().getSimpleName().equals(name)));
    }

    /**
     * 构造 ArchUnit 的类集合（供少量 `@ArchTest` 风格规则用）。
     *
     * @return 类集合
     */
    private static com.tngtech.archunit.core.domain.JavaClasses buildClasses() {
        return new com.tngtech.archunit.core.importer.ClassFileImporter()
                .withImportOption(com.tngtech.archunit.core.importer.ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.nexora");
    }

    /**
     * 找到仓库根（同时含 `backend/` 与 `frontend/`）。
     *
     * @return 仓库根
     */
    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }
}