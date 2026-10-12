package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.monitor.domain.port.MetricQueryPort;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;

/**
 * M12 Nexora_Monitor 的模块专属架构规则（{@code 09-test-plan.md} §五）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖的是<strong>全平台通用</strong>的规则，
 * 本类补的是 <strong>M12 自己的分层纪律</strong>。
 *
 * <p><strong>为什么这些规则值得写成测试</strong>：分层的违反
 * <strong>不会让编译失败、不会让应用起不来、也不会让任何功能不可用</strong> ——
 * 它只是让「依赖方向」悄悄反转。等到有人想「把指标来源从 M10 换成 Prometheus」时才发现拆不开，
 * 而那时改动面已经很大（{@code 01-module-design} D101 就是为这件事准备的）。
 * <strong>能自动守住的架构约束，不要靠文档 + 评审。</strong>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class MonitorArchitectureTest {

    private static final String MODULE = "com.nexora.monitor";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";

    /**
     * 其它业务模块的<strong>非 {@code api}</strong> 包。
     *
     * <p>⚠️ 用「排除法」而不是「列出所有禁止的包」：前者在<strong>新增一个模块</strong>时
     * 自动生效，后者需要有人记得去加一行（而忘了加<strong>不报错</strong>）。
     */
    private static final DescribedPredicate<JavaClass> 其它模块的非api包 =
            JavaClass.Predicates.resideInAnyPackage(
                            "com.nexora.server..",
                            "com.nexora.resource..",
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.testcase..",
                            "com.nexora.organization..",
                            "com.nexora.system..",
                            "com.nexora.iam..",
                            "com.nexora.audit..",
                            "com.nexora.tenant..",
                            "com.nexora.notification..",
                            "com.nexora.storage..")
                    .and(
                            DescribedPredicate.not(
                                    JavaClass.Predicates.resideInAnyPackage(
                                            "com.nexora.server.api..",
                                            "com.nexora.resource.api..",
                                            "com.nexora.project.api..",
                                            "com.nexora.requirement.api..",
                                            "com.nexora.task.api..",
                                            "com.nexora.testcase.api..",
                                            "com.nexora.organization.api..",
                                            "com.nexora.system.api..",
                                            "com.nexora.iam.api..",
                                            "com.nexora.audit.api..",
                                            "com.nexora.tenant.api..",
                                            "com.nexora.notification.api..",
                                            "com.nexora.storage.api..")));

    /**
     * ⚠️⚠️ <strong>非空守卫</strong>：分析范围里必须真的有本模块的类。
     *
     * <h2>为什么必须有它</h2>
     * <p>ArchUnit 的包名写错时是<strong>空匹配</strong>，而
     * <strong>「空匹配」与「规则成立」的输出完全一样</strong> ——
     * 全绿，但什么都没检查（{@code MEMORY.md} 2.1）。
     * ⚠️ 下面那些 {@code noClasses().that(...)} 在<strong>匹配 0 个类</strong>时
     * 同样是通过 —— 所以「规则全绿」这件事本身<strong>证明不了</strong>它在工作。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 分析范围非空(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + "..")).size())
                .as("⚠️ 本模块的类一个都没被扫到 —— 包名写错了，所有规则都在空匹配")
                .isGreaterThan(50);
        assertThat(classes.get(MetricQueryPort.class))
                .as("⚠️ 端口类型必须在分析范围里（否则「实现必须在适配器层」是空匹配）")
                .isNotNull();
    }

    /** ⚠️ 领域层不得依赖应用层 / 适配器层 / 基础设施层。 */
    @ArchTest
    static final ArchRule 领域层不得依赖外层 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE)
                    .because("依赖反转后「把指标来源从 M10 换成 Prometheus」就不再是局部改动");

    /**
     * ⚠️⚠️ 领域层<strong>不得知道 HTTP 客户端存在</strong>。
     *
     * <p>这是 {@code 01-module-design} D105 的落点：{@code ProbeTransport} 是<strong>端口</strong>，
     * 而它的实现（{@code java.net.http.HttpClient} / {@code java.net.Socket}）在
     * {@code adapter/output/probe}。
     *
     * <p>⚠️ 一旦领域层 import 了 {@code java.net.http}，「领域层不知道出站长什么样」
     * 就<strong>只是文档里的一句话</strong>了 ——
     * 而 {@code domain} 也<strong>再也无法脱离网络被单测</strong>
     * （M12 的探测用例正是靠「直接打适配器的机制方法」才不需要真网络）。
     *
     * <p>⚠️ 只禁 {@code java.net.http..}，<strong>不禁</strong> {@code java.net..} ——
     * {@code HttpProbeTarget} 用 {@code java.net.URI} 做<strong>形状校验</strong>，
     * 那是纯解析，不是出站。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖HTTP客户端 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("java.net.http..")
                    .because("出站是适配器的职责 —— 领域层只描述「要探测什么」");

    /**
     * ⚠️ 不得依赖其它模块的<strong>非 {@code api}</strong> 包。
     *
     * <p>{@code AGENTS.md}：模块只通过 {@code Public API / Facade}、领域事件、
     * 基础设施适配器通信。
     */
    @ArchTest
    static final ArchRule 不得依赖其它模块的非api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包)
                    .because("跨模块只能走 api / 事件 / 适配器");

    /**
     * ⚠️ 控制器必须在 {@code adapter.input.web} 下。
     *
     * <p>⚠️ 写成本模块的谓词再断言 —— 而不是「全平台的 Controller 都在 web 包下」，
     * 那会与其它模块的同类规则重复（同一条规则只能有一个可信实现）。
     */
    @ArchTest
    static final ArchRule 控制器必须在web包下 =
            classes()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .and()
                    .haveSimpleNameEndingWith("Controller")
                    .should()
                    .resideInAPackage(MODULE + ".adapter.input.web..")
                    .because("输入适配器只有一处，别让控制器散落");

    /**
     * ⚠️ 领域层不得依赖 <strong>Spring 容器</strong>。
     *
     * <p>{@code 02-domain-model} §七 逐字：领域服务「<strong>全部是纯函数</strong>」。
     * ⚠️ 一旦有人给它们加上 {@code @Component} / {@code @Service}，
     * 它们就会开始<strong>被注入依赖</strong>（先是一个仓储，然后是一个时钟），
     * 而「同一个输入得到同一个输出」这条保证会<strong>静默失效</strong>。
     *
     * <p>⚠️ 只禁容器相关的包（{@code stereotype} / {@code context}），
     * <strong>不禁</strong> {@code org.springframework.http.HttpStatus} ——
     * {@code MonitorErrorCode} 用它表达 HTTP 状态，那是<strong>纯数据</strong>，不是容器。
     * （这一条与 M20 的同类规则同一取舍。）
     */
    @ArchTest
    static final ArchRule 领域层不得依赖Spring容器 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..", "org.springframework.context..")
                    .because("领域服务是纯函数 —— 被容器托管之后它们会开始被注入依赖");
}
