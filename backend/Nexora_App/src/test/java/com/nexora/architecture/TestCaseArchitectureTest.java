package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * M09 Nexora_TestCase 的模块专属架构规则。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖的是<strong>全平台通用</strong>的 5 条
 * （循环依赖、Core 不得依赖业务、Controller 的三条禁令）。
 * 本类补的是 <strong>M09 自己的分层纪律</strong>——
 * 它们全部来自 {@code AGENTS.md}「模块边界规则」与
 * {@code Nexora_TestCase/01-module-design.md} 的硬约束，但通用规则表达不了。
 *
 * <p><strong>为什么这些规则值得写成测试</strong>：
 * 分层的违反<strong>不会让编译失败、不会让应用起不来、也不会让任何功能不可用</strong>——
 * 它只是让「依赖方向」悄悄反转。等到有人想「把 M09 单独部署」或
 * 「换掉 M07 的实现」时才发现拆不开，而那时改动面已经很大。
 * <strong>能自动守住的架构约束，不要靠文档 + 评审。</strong>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class TestCaseArchitectureTest {

    private static final String MODULE = "com.nexora.testcase";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";

    /**
     * 领域层不得依赖应用层、适配器层、基础设施层。
     *
     * <p>{@code AGENTS.md}：「模块只通过 Public API / Facade、Domain Event、
     * Infrastructure Adapter 通信」。领域层是最内层，它<strong>不知道</strong>
     * 外面有什么——否则「领域模型可被独立测试」这件事就不成立。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖外层 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE);

    /**
     * 应用层不得依赖适配器层。
     *
     * <p>应用层编排用例、适配器层负责「与外界打交道」（HTTP、数据库）。
     * 反过来依赖会让「换一种输入方式」（如 CLI、消息队列）需要改应用层。
     */
    @ArchTest
    static final ArchRule 应用层不得依赖适配器层 =
            noClasses()
                    .that()
                    .resideInAPackage(APPLICATION)
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(ADAPTER);

    /**
     * 领域层不得依赖任何其它业务模块。
     *
     * <p>这是 M09 的<strong>硬约束 ①</strong>（{@code 01-module-design.md} §3.2）：
     * 跨模块调用只允许出现在 {@code infrastructure} 的适配器里——
     * 那里是「防腐层」，把别的模块的形状翻译成本模块的领域语言。
     * 领域层直接 import 别的模块，会让「M06 改一个方法名 → M09 的领域模型跟着编译失败」，
     * 而领域模型本应是最稳定的那一层。
     *
     * <p>⚠️ <strong>注意 {@code com.nexora.testcase.api} 不在禁止之列</strong>——
     * 它是 M09 <strong>对外</strong>发布的契约，领域层用不到它，
     * 但把它列进来会让规则的意图变模糊。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖其它业务模块 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.organization..",
                            "com.nexora.system..",
                            "com.nexora.iam..",
                            "com.nexora.audit..");

    /**
     * 控制器不得直接依赖仓储接口。
     *
     * <p>⚠️ <strong>这一条比 {@link ModuleArchitectureTest#控制器不得直接依赖数据访问层}
     * 更严</strong>：通用规则只禁 {@code *Mapper} / {@code *Entity}，
     * 而本规则连 {@code domain.repository} 的<strong>接口</strong>也禁。
     *
     * <p><strong>为什么</strong>：控制器直接注入仓储会让「可见性校验」变成
     * <strong>可选的</strong>——下一个新增的端点很容易忘记调它，
     * 而忘记的表现是一条<strong>绕过可见性的读取路径</strong>，不报错。
     * 放在查询服务里让「校验 + 查询」成为一个不可分割的动作。
     *
     * <p>本规则是 M09 自查时发现的真实偏差（{@code TestCaseCollaborationController}
     * 曾直接注入三个仓储），修正后补上这条规则防止回退。
     * M07 / M08 的控制器也都不直接依赖仓储。
     */
    @ArchTest
    static final ArchRule 控制器不得直接依赖仓储 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".adapter.input.web..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(MODULE + ".domain.repository..");

    /**
     * 领域事件不得依赖服务、仓储、应用层与适配器层。
     *
     * <p>{@code 06-event-contract.md} §3.1：事件的载荷是<strong>基本类型与
     * 少量值对象</strong>，不是实体，也不是「能查出更多东西的入口」。
     *
     * <p>⚠️ <strong>刻意不禁止 {@code domain.model}</strong>：事件载荷里确实需要
     * 值对象（如 {@code ChangeType}、{@code StepNo}）。
     * 本规则禁的是<strong>服务与仓储</strong>——事件依赖服务意味着
     * 「构造一个事件会触发业务逻辑」，那是一条<strong>隐形的副作用链</strong>：
     * 发布事件本该是纯粹的「把已经发生的事说出来」。
     */
    /**
     * 领域事件不得依赖服务、仓储、应用层与适配器层。
     *
     * <p>{@code 06-event-contract.md} §3.1：事件的载荷是<strong>基本类型与
     * 少量值对象</strong>，不是实体，也不是「能查出更多东西的入口」。
     *
     * <p>⚠️ <strong>刻意不禁止 {@code domain.model}</strong>：事件载荷里确实需要
     * 值对象（如 {@code ChangeType}、{@code StepNo}）。
     * 本规则禁的是<strong>服务与仓储</strong>——事件依赖服务意味着
     * 「构造一个事件会触发业务逻辑」，那是一条<strong>隐形的副作用链</strong>：
     * 发布事件本该是纯粹的「把已经发生的事说出来」。
     */
    @ArchTest
    static final ArchRule 事件不得依赖服务与仓储 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".domain.event..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".domain.service..",
                            MODULE + ".domain.repository..",
                            MODULE + ".application..",
                            MODULE + ".adapter..",
                            MODULE + ".infrastructure..");

    /**
     * 自检：上面那些规则<strong>真的在检查东西</strong>，而不是空转。
     *
     * <p>⚠️ <strong>为什么必须有这一条</strong>（{@code MEMORY.md} §2.3）：
     * ArchUnit 的 {@code noClasses().that().resideInAPackage(X)} 在
     * <strong>X 下一个类都没匹配到</strong>时<strong>恒为真</strong>。
     * 也就是说：包名写错一个字符（把 {@code com.nexora.testcase.domain..}
     * 写成 {@code com.nexora.testCase.domain..}）会让规则<strong>永久静默通过</strong>，
     * 而它看起来和「架构很干净」完全一样。
     *
     * <p><strong>「全是绿的守卫测试要怀疑断言太松」</strong>——
     * 这条自检就是那个怀疑的可执行化。
     *
     * <p>⚠️ <strong>不能用 {@code should().bePublic().orShould().notBePublic()} 之类的
     * 恒真规则来「自检」</strong>——那种规则在任何情况下都通过，
     * 包括包名写错、一个类都没匹配到的时候。必须<strong>数个数</strong>。
     *
     * @param classes ArchUnit 导入的类
     */
    @ArchTest
    static void 架构规则的目标包必须非空(JavaClasses classes) {
        List<String> packages = List.of(
                DOMAIN,
                APPLICATION,
                ADAPTER,
                INFRASTRUCTURE,
                MODULE + ".adapter.input.web..",
                MODULE + ".domain.repository..",
                MODULE + ".domain.event..",
                MODULE + ".domain.service..");
        for (String pkg : packages) {
            assertThat(classes.that(JavaClass.Predicates.resideInAPackage(pkg)))
                    .as("包 %s 下必须至少有一个类——否则针对它的 ArchRule 会**永久静默通过**，"
                            + "而看起来和「架构很干净」完全一样", pkg)
                    .isNotEmpty();
        }
    }

    // ── ⚠️ §3.6 D6 的两条守卫（09 用例 212 / 213）──────────────────────
    //
    // ⚠️⚠️ 这两条是**文档逐字承诺过、但长期没写**的（核实于 2026-10-27）：
    //    · `00-scope.md` §3.6 D6 第 3 步：「**加一条守卫测试**：断言 `TestProvider` **没有**
    //      Spring 实现类……**若将来有人贸然加了一个只做半截的实现，这条测试会红**」；
    //    · `TestProvider` 的 javadoc 也写着「刻意没有实现类：见 `09-test-plan.md` §4 的守卫测试」；
    //    · `09-test-plan.md` 用例 212 / 213 各有明确判据。
    //    ⇒ 而**全仓没有任何测试提到 `TestProvider`** ⇒ 承诺的三处引用**都指向不存在的测试**。
    //    ⚠️ 这正是它要防的形态：**「零实现」没人守 ⇒ 将来加一个半截实现也不会红**。

    /**
     * 用例 212：{@code TestProvider} **没有实现类**（§3.6 D6）。
     *
     * <p>判据照 09 原文：「扫描 {@code com.nexora.testcase..} 下有没有
     * {@code implements TestProvider}` → **必须为 0**」。
     *
     * @throws IOException 读源码失败
     */
    @Test
    @DisplayName("⚠️⚠️ 212 TestProvider 零实现（§3.6 D6：加了半截实现就要红）")
    void TestProvider没有实现类() throws IOException {
        Path root = findRepoRoot();
        List<String> offenders = new ArrayList<>();
        int scanned = 0;
        try (Stream<Path> stream = Files.walk(root.resolve("backend"))) {
            for (Path file : stream.filter(f -> f.toString().endsWith(".java")).toList()) {
                String normalized = file.toString().replace('\\', '/');
                // ⚠️⚠️ **必须排除 `target/` 与 `src/test/`**（2026-10-27 实测踩到）：
                //    本守卫**自己**就含 `TestProvider` 字面量 ⇒ 不排除会**扫到自己**而误报。
                //    判据是「**生产代码**里有没有实现类」，测试里的字符串无关。
                if (normalized.contains("/target/") || normalized.contains("/src/test/")) {
                    continue;
                }
                scanned += 1;
                String source = Files.readString(file, StandardCharsets.UTF_8);
                if (source.contains("implements TestProvider")
                        || source.contains("extends TestProvider")) {
                    offenders.add(root.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        // ⚠️ 防假绿：一个源文件都没扫到说明路径写错了
        assertThat(scanned)
                .as("一个源文件都没扫到 —— 路径写错了，下面那条是空匹配")
                .isGreaterThan(500);
        // ⚠️ 还要证明「接口本身在」——否则接口被删了这条也会绿
        assertThat(Files.isRegularFile(root.resolve(
                "backend/modules/Nexora_TestCase/src/main/java/com/nexora/testcase/api/TestProvider.java")))
                .as("⚠️ TestProvider 接口本身不见了 —— 那要先改 §3.6 D6，不是删守卫")
                .isTrue();

        assertThat(offenders)
                .as("⚠️⚠️ `TestProvider` 出现实现类了 —— 本阶段它**故意零实现**（§3.6 D6）。\n"
                        + "加实现前请先改 `00-scope.md` §3.6 D6 与 `01-module-design.md` §4.8\n"
                        + "（它服务于『外部测试项目接入』，半截实现会让接入方依赖一个不完整的契约）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
    }

    /**
     * 用例 213：{@code TestProvider} **没有调用方**（死代码守卫）。
     *
     * <p>它是对 {@code ROADMAP.md} §5.2.1 第 3 条（「零调用方的方法要么接线、要么删掉」）
     * 的**正确应用**：那条纪律的意图是「不许有**无人察觉**的死代码」，
     * 而 §3.6 D6 把「零实现、零调用方」这个事实**用守卫钉住**，使它**可被察觉**。
     *
     * <p>⚠️ 允许的例外：自身定义、`package-info.java` 的 javadoc 提及（那是**登记**不是调用）。
     *
     * @throws IOException 读源码失败
     */
    @Test
    @DisplayName("⚠️ 213 TestProvider 零调用方（死代码守卫 —— 事实被钉住才可察觉）")
    void TestProvider没有调用方() throws IOException {
        Path root = findRepoRoot();
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root.resolve("backend"))) {
            for (Path file : stream.filter(f -> f.toString().endsWith(".java")).toList()) {
                String path = file.toString().replace('\\', '/');
                // ⚠️ 同样排除 `/src/test/`：本守卫自己含该字面量（否则自指误报）
                if (path.contains("/target/") || path.contains("/src/test/")
                        || path.endsWith("/api/TestProvider.java")
                        || path.endsWith("/api/package-info.java")) {
                    // ⚠️ 自身定义 + package-info 的 javadoc（那是**登记**该接口存在，不是调用）
                    continue;
                }
                String source = Files.readString(file, StandardCharsets.UTF_8);
                if (source.contains("TestProvider")) {
                    offenders.add(root.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        assertThat(offenders)
                .as("⚠️ `TestProvider` 出现调用方了 —— 本阶段它**零调用方**（§3.6 D6 / 09 用例 213）。\n"
                        + "要么接线（那要同时更新 §3.6 D6）、要么把新增引用删掉；\n"
                        + "**不要**因为『零调用方不好看』而删接口（它是对外契约，见 §3.6 D6 的『另一种做法（不做）』）：\n      "
                        + String.join("\n      ", offenders))
                .isEmpty();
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
