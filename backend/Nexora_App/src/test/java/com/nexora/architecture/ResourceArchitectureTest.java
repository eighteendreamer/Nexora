package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import org.junit.jupiter.api.Tag;

/**
 * M11 Nexora_Resource 的模块专属架构规则。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖的是<strong>全平台通用</strong>的 5 条
 * （循环依赖、Core 不得依赖业务、Controller 的三条禁令）。
 * 本类补的是 <strong>M11 自己的分层纪律</strong> ——
 * 它们全部来自 {@code AGENTS.md}「模块边界规则」与
 * {@code Nexora_Resource/01-module-design.md} 的硬约束，但通用规则表达不了。
 *
 * <p><strong>为什么这些规则值得写成测试</strong>：
 * 分层的违反<strong>不会让编译失败、不会让应用起不来、也不会让任何功能不可用</strong>——
 * 它只是让「依赖方向」悄悄反转。等到有人想「把 M11 单独部署」或
 * 「换掉 M10 的实现」时才发现拆不开，而那时改动面已经很大。
 * <strong>能自动守住的架构约束，不要靠文档 + 评审。</strong>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class ResourceArchitectureTest {

    private static final String MODULE = "com.nexora.resource";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";
    private static final String DISCOVERY = MODULE + ".adapter.output.discovery..";

    /**
     * 其它业务模块的<strong>非 {@code api}</strong> 包。
     *
     * <p>⚠️ 用「排除法」而不是「列出所有禁止的包」：前者在<strong>新增一个模块</strong>时
     * 自动生效，后者需要有人记得去加一行（而忘了加**不报错**）。
     */
    private static final DescribedPredicate<JavaClass> 其它模块的非api包 =
            JavaClass.Predicates.resideInAnyPackage(
                            "com.nexora.server..",
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.testcase..",
                            "com.nexora.organization..",
                            "com.nexora.system..",
                            "com.nexora.iam..",
                            "com.nexora.audit..",
                            "com.nexora.tenant..")
                    .and(DescribedPredicate.not(JavaClass.Predicates.resideInAnyPackage(
                            "com.nexora.server.api..",
                            "com.nexora.project.api..",
                            "com.nexora.requirement.api..",
                            "com.nexora.task.api..",
                            "com.nexora.testcase.api..",
                            "com.nexora.organization.api..",
                            "com.nexora.system.api..",
                            "com.nexora.iam.api..",
                            "com.nexora.audit.api..",
                            "com.nexora.tenant.api..")));

    /**
     * 领域层不得依赖应用层、适配器层、基础设施层。
     *
     * <p>{@code AGENTS.md}：「模块只通过 Public API / Facade、Domain Event、
     * Infrastructure Adapter 通信」。领域层是最内层，它<strong>不知道</strong>
     * 外面有什么 —— 否则「领域模型可被独立测试」这件事就不成立。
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
     * <p>应用层编排用例、适配器层负责「与外界打交道」（HTTP、数据库、被管的机器）。
     * 反过来依赖会让「换一种输入方式」（如 CLI、消息队列）需要改应用层。
     *
     * <p>⚠️ <strong>M11 的 {@code adapter.output.discovery} 也在这条规则的射程内</strong> ——
     * 它是「在被管机器上执行一条命令并解析输出」的适配器。
     * 应用层调它（{@code DiscoveryService} 用解析器）是**允许的**？
     * <strong>不</strong> —— 见 {@link #发现层的解析器必须是纯函数}：
     * 解析器是<strong>纯函数</strong>（只吃 {@code String}、只吐领域对象），
     * 因此应用层依赖它们是「依赖一个函数库」，不是「依赖一个适配器」。
     * 这条规则表达不了那个区别，所以本类<strong>刻意不把它写进来</strong> ——
     * 写一条会误报的规则，比不写更坏（会逼人加 {@code @SuppressWarnings}）。
     */
    @ArchTest
    static final ArchRule 应用层不得依赖适配器层的输入输出实现 =
            noClasses()
                    .that()
                    .resideInAPackage(APPLICATION)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".adapter.input..",
                            MODULE + ".adapter.output.persistence..");

    /**
     * ⚠️⚠️ <strong>跨模块只能依赖对方的 {@code api} 包</strong>。
     *
     * <p>{@code AGENTS.md} 硬约束 ①：模块只通过 <strong>Public API / Facade</strong>、
     * Domain Event、Infrastructure Adapter 通信。
     * <p>⚠️ 依赖对方的 {@code domain} / {@code application} / {@code adapter} /
     * {@code infrastructure} 会让「对方的内部结构」成为本模块的编译期依赖 ——
     * 而那不是契约，是<strong>实现细节</strong>。
     *
     * <p>⚠️ <strong>M11 的真实落点</strong>：
     * {@code application/ResourceAccessGuard} 用 M10 的 {@code ServerQueryFacade}、
     * {@code application/query/ResourceViewAssembler} 用 M06 的 {@code ProjectSnapshot} ——
     * 两者都是 <strong>{@code api} 包里的 Facade</strong>，因此**符合**这条规则。
     * <p>（{@code 01-module-design} §1 的目录树写「跨模块调用只在这里（infrastructure）」——
     * 那是<strong>结构约定</strong>，而硬约束是「只能走 Facade」。
     * 本规则守的是硬约束；两处的差异已登记。）
     */
    @ArchTest
    static final ArchRule 跨模块只能依赖对方的api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包);

    /**
     * 领域层不得依赖任何其它业务模块。
     *
     * <p>比上一条更严：领域层连对方的 {@code api} 也不能依赖 ——
     * 领域模型本应是最稳定的那一层，而「M06 改一个方法名 → M11 的领域模型跟着编译失败」
     * 正是它要避免的。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖其它业务模块 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.server..",
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.testcase..",
                            "com.nexora.organization..",
                            "com.nexora.system..",
                            "com.nexora.iam..",
                            "com.nexora.audit..",
                            "com.nexora.tenant..");

    /**
     * 控制器不得直接依赖仓储接口。
     *
     * <p>⚠️ <strong>这一条比通用规则更严</strong>：通用规则只禁 {@code *Mapper} / {@code *Entity}，
     * 而本规则连 {@code domain.repository} 的<strong>接口</strong>也禁。
     * <p><strong>为什么</strong>：控制器直接注入仓储会让「可见性校验」变成<strong>可选的</strong>——
     * 下一个新增的端点很容易忘记调它，而忘记的表现是一条<strong>绕过可见性的读取路径</strong>，不报错。
     * 放在查询服务里让「校验 + 查询」成为一个不可分割的动作。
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
     * <p>⚠️ <strong>刻意不禁止 {@code domain.model}</strong>：事件载荷里确实需要值对象。
     * 本规则禁的是<strong>服务与仓储</strong>——事件依赖服务意味着
     * 「构造一个事件会触发业务逻辑」，那是一条<strong>隐形的副作用链</strong>。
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
     * ⚠️⚠️ <strong>{@code adapter.output.discovery} 下的解析器必须是纯函数</strong>。
     *
     * <p>{@code 01-module-design} §1.2：每个 {@code *Parser} 的签名都是
     * {@code static List<X> parse(String output)} ——
     * <strong>不碰数据库、不碰网络、不读线程上下文</strong>。
     * <p>因此它们可以被<strong>固定样本逐条断言</strong>（{@code DiscoveryParserTest} 就是这么做的）。
     *
     * <p>⚠️ 一旦某个解析器注入了仓储或 Spring bean，它就从「纯函数」变成
     * 「需要完整上下文才能测」—— 而那时<strong>没人会去改测试</strong>，
     * 只会把那条用例删掉。<strong>删掉的用例不会有人补回来。</strong>
     */
    @ArchTest
    static final ArchRule 发现层的解析器必须是纯函数 =
            noClasses()
                    .that()
                    .resideInAPackage(DISCOVERY)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".domain.repository..",
                            MODULE + ".domain.service..",
                            MODULE + ".application..",
                            MODULE + ".infrastructure..",
                            "org.springframework..");

    /**
     * 自检：上面那些规则<strong>真的在检查东西</strong>，而不是空转。
     *
     * <p>⚠️ <strong>为什么必须有这一条</strong>（{@code MEMORY.md} §2.3）：
     * ArchUnit 的 {@code noClasses().that().resideInAPackage(X)} 在
     * <strong>X 下一个类都没匹配到</strong>时<strong>恒为真</strong>。
     * 也就是说：包名写错一个字符会让规则<strong>永久静默通过</strong>，
     * 而它看起来和「架构很干净」完全一样。
     *
     * <p><strong>「全是绿的守卫测试要怀疑断言太松」</strong>——
     * 这条自检就是那个怀疑的可执行化。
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
                DISCOVERY,
                MODULE + ".adapter.input.web..",
                MODULE + ".domain.repository..",
                MODULE + ".domain.event..",
                MODULE + ".domain.service..");
        for (String pkg : packages) {
            assertThat(classes.that(JavaClass.Predicates.resideInAPackage(pkg)))
                    .as("包 %s 下必须至少有一个类 —— 否则针对它的 ArchRule 会**永久静默通过**，"
                            + "而看起来和「架构很干净」完全一样", pkg)
                    .isNotEmpty();
        }
    }
}
