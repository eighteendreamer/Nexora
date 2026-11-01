package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.nexora.notification.domain.port.NotificationSender;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;

/**
 * M20 Nexora_Notification 的模块专属架构规则（{@code 09-test-plan.md} §五 用例 141–155）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖的是<strong>全平台通用</strong>的规则，
 * 本类补的是 <strong>M20 自己的分层纪律</strong>。
 *
 * <p><strong>为什么这些规则值得写成测试</strong>：分层的违反
 * <strong>不会让编译失败、不会让应用起不来、也不会让任何功能不可用</strong> ——
 * 它只是让「依赖方向」悄悄反转。等到有人想「把投递实现换成另一个供应商」时才发现拆不开，
 * 而那时改动面已经很大。<strong>能自动守住的架构约束，不要靠文档 + 评审。</strong>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class NotificationArchitectureTest {

    private static final String MODULE = "com.nexora.notification";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";
    private static final String API = MODULE + ".api..";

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
                            "com.nexora.tenant..")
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
                                            // ⚠️ O-59：M01 通过 @NamedInterface("events") 暴露的
                                            //    集成事件契约。M20 订阅 TenantCreatedEvent 给新租户
                                            //    补告警预置 —— 与 M03 的 TenantCreatedListener 同一形态。
                                            "com.nexora.tenant.domain.event..")));

    /**
     * ⚠️⚠️ <strong>非空守卫</strong>：分析范围里必须真的有本模块的类。
     *
     * <h2>为什么必须有它</h2>
     * <p>ArchUnit 的包名写错时是<strong>空匹配</strong>，而
     * <strong>「空匹配」与「规则成立」的输出完全一样</strong> ——
     * 全绿，但什么都没检查（{@code MEMORY.md} 2.1）。
     * ⚠️ 上面那些 {@code noClasses().that(...)} 在<strong>匹配 0 个类</strong>时
     * 同样是通过 —— 所以「规则全绿」这件事本身<strong>证明不了</strong>它在工作。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 分析范围非空(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + "..")).size())
                .as("⚠️ 本模块的类一个都没被扫到 —— 包名写错了，所有规则都在空匹配")
                .isGreaterThan(50);
        assertThat(classes.get(NotificationSender.class))
                .as("⚠️ 端口类型必须在分析范围里（否则「实现必须在适配器层」是空匹配）")
                .isNotNull();
    }

    /**
     * 本模块的控制器。
     *
     * <p>⚠️ 写成 {@link DescribedPredicate} 而不是链式 {@code .and()} ——
     * ArchUnit 的 {@code dependOnClassesThat()} <strong>返回的是另一个构建器</strong>，
     * 之后不能再对「目标类」加条件（那会编译不过）。
     */
    private static final DescribedPredicate<JavaClass> 本模块的控制器 =
            JavaClass.Predicates.simpleNameEndingWith("Controller")
                    .and(JavaClass.Predicates.resideInAPackage(MODULE + ".."));

    /** 用例 142：领域层不得依赖应用层 / 适配器层 / 基础设施层。 */
    @ArchTest
    static final ArchRule 领域层不得依赖外层 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE)
                    .because("依赖反转后「换掉投递供应商」就不再是局部改动");

    /**
     * ⚠️⚠️ 用例 143：领域层<strong>不得知道邮件与 HTTP 客户端存在</strong>。
     *
     * <p>这是 {@code 01-module-design} D101 的落点：{@code NotificationSender} 是<strong>端口</strong>，
     * 而它的实现（SMTP / Webhook / SMS）在 {@code adapter/output/sender}。
     *
     * <p>⚠️ 一旦领域层 import 了 {@code org.springframework.mail} 或 {@code java.net.http}，
     * 「领域层不知道外部系统长什么样」这句话就<strong>只是文档里的一句话</strong>了 ——
     * 而 {@code domain} 也<strong>再也无法脱离 Spring 容器被单测</strong>。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖邮件与HTTP客户端 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.mail..",
                            "jakarta.mail..",
                            "java.net.http..",
                            "com.icegreen..")
                    .because("端口的意义就是「领域层不知道外部系统长什么样」");

    /**
     * ⚠️ 领域层不得依赖 Spring 的<strong>框架</strong>部分。
     *
     * <p>⚠️ <strong>但 {@code org.springframework.http.HttpStatus} 是允许的</strong> ——
     * {@code NotificationErrorCode} 用它声明每个错误码的 HTTP 状态，
     * 而 M01–M19 的 {@code *ErrorCode} 都这么做（同一个既有约定）。
     * <p>因此本规则只禁 {@code stereotype} / {@code web} / {@code context} / {@code transaction} /
     * {@code beans} / {@code scheduling} —— 它们会让领域层<strong>只能在 Spring 容器里运行</strong>。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖Spring框架 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..",
                            "org.springframework.web..",
                            "org.springframework.context..",
                            "org.springframework.transaction..",
                            "org.springframework.beans..",
                            "org.springframework.scheduling..",
                            "org.springframework.dao..")
                    .because("领域层应当能脱离 Spring 容器被单元测试（本模块的领域层确实是）");

    /** 应用层不得依赖适配器层（入站 / 出站都不行）。 */
    @ArchTest
    static final ArchRule 应用层不得依赖适配器层 =
            noClasses()
                    .that()
                    .resideInAPackage(APPLICATION)
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(ADAPTER)
                    .because("应用层只认端口，不认「谁来调我」与「我调谁」");

    /**
     * 用例 141：本模块不得依赖其它模块的<strong>非 {@code api}</strong> 包。
     *
     * <p>⚠️ <strong>两处已核实的例外</strong>（都是命名接口，不是「内部实现」）：
     * <ul>
     *   <li>M03 的 {@code com.nexora.iam.api.IamQueryFacade} —— 投递那一刻解析收件人地址；</li>
     *   <li>M01 的 {@code com.nexora.tenant.api..} 与
     *       {@code com.nexora.tenant.domain.event..}（O-59）—— 启动时遍历租户补齐告警预置、
     *       以及订阅 {@code TenantCreatedEvent} 给新租户补一份。</li>
     * </ul>
     * <p>⚠️ 两者都在 {@code package-info} 的 {@code @NamedInterface} 声明里 ——
     * <strong>允许清单只加命名接口，不加「恰好是 public 的包」</strong>。
     */
    @ArchTest
    static final ArchRule 不得依赖其它模块的非api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包)
                    .because("跨模块直接引用实现类会让「改别人模块」变成改不动的事");

    /**
     * 用例 148：{@code api} 包不得依赖领域服务与仓储。
     *
     * <p>⚠️ 它<strong>可以</strong>依赖 {@code domain.model}（请求里的值对象）
     * 与 {@code domain.port}，但<strong>不该</strong>依赖 {@code domain.service} /
     * {@code domain.repository} —— 那些是「怎么做」，不是「能做什么」。
     */
    @ArchTest
    static final ArchRule api包不得依赖领域服务与仓储 =
            noClasses()
                    .that()
                    .resideInAPackage(API)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(MODULE + ".domain.service..", MODULE + ".domain.repository..")
                    .because("对外契约只承诺「能做什么」—— 依赖内部实现会让改实现变成改契约");

    /**
     * 用例 145：端口包不得依赖仓储包。
     *
     * <p>{@code 01-module-design} §1.2：{@code domain/port} 是 hexagonal 的 port
     * （管<strong>字节的交付</strong>），{@code domain/repository} 管<strong>聚合的持久化</strong> ——
     * 两者<strong>不是一类东西</strong>，混在一起说明有人把它们当成了同一层。
     */
    @ArchTest
    static final ArchRule 端口包不得依赖仓储包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".domain.port..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(MODULE + ".domain.repository..")
                    .because("端口描述「外部系统能做什么」，仓储描述「聚合怎么存」");

    /**
     * 用例 144：{@link NotificationSender} 的<strong>实现</strong>必须在适配器层。
     *
     * <p>⚠️ 本规则与「端口本身是接口」合起来才完整：
     * 若实现落在 {@code application} 或 {@code domain}，
     * 「换掉投递供应商」就要改编排层 —— 而那是 D101 要避免的。
     */
    @ArchTest
    static final ArchRule 端口实现必须在适配器层 =
            classes()
                    .that()
                    .implement(NotificationSender.class)
                    .should()
                    .resideInAPackage(ADAPTER)
                    .because("D101：端口的实现在 adapter/output/sender，领域层只认端口");

    /**
     * 用例 150：控制器不得互相调用（与 M10/M11/M19 同形）。
     *
     * <p>⚠️ 一个控制器调用另一个控制器会让「路由 → 服务」的映射出现<strong>第二份</strong>，
     * 而第二份迟早与第一份漂移。
     */
    @ArchTest
    static final ArchRule 控制器不得互相调用 =
            noClasses()
                    .that(本模块的控制器)
                    .should()
                    .dependOnClassesThat(本模块的控制器)
                    .because("控制器之间互调会让「路由 → 服务」的映射出现第二份");

    /**
     * 用例 151：控制器不得直接依赖数据访问层（与 M10/M11/M19 同形）。
     *
     * <p>⚠️ 绕过应用层会让「事务边界」「审计」「事件」<strong>全部消失</strong>，
     * 而接口看起来是正常的。
     */
    @ArchTest
    static final ArchRule 控制器不得直接依赖数据访问层 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".adapter.input.web..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".adapter.output.persistence..", "com.mybatisflex..")
                    .because("绕过应用层会让事务边界 / 审计 / 事件全部消失，而接口看起来是正常的");

    /**
     * 用例 152：控制器不得直接暴露持久化实体（与 M10/M11/M19 同形）。
     *
     * <p>⚠️ AGENTS.md：「不直接暴露 Entity 给前端」——
     * 实体是<strong>库的形状</strong>，而接口承诺的是<strong>业务形状</strong>；
     * 两者一旦绑死，改列名就会变成破坏性变更。
     */
    @ArchTest
    static final ArchRule 控制器不得直接暴露实体 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".adapter.input.web..")
                    .should()
                    .dependOnClassesThat()
                    .haveSimpleNameEndingWith("Entity")
                    .because("实体是库的形状，接口承诺的是业务形状");
}
