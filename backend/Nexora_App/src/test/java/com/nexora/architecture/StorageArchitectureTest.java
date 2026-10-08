package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;

/**
 * M19 Nexora_Storage 的模块专属架构规则。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖的是<strong>全平台通用</strong>的规则。
 * 本类补的是 <strong>M19 自己的分层纪律</strong>。
 *
 * <p><strong>为什么这些规则值得写成测试</strong>：
 * 分层的违反<strong>不会让编译失败、不会让应用起不来、也不会让任何功能不可用</strong>——
 * 它只是让「依赖方向」悄悄反转。等到有人想「把 M19 单独部署」或
 * 「换掉对象存储的实现」时才发现拆不开，而那时改动面已经很大。
 * <strong>能自动守住的架构约束，不要靠文档 + 评审。</strong>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class StorageArchitectureTest {

    private static final String MODULE = "com.nexora.storage";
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
                                            "com.nexora.tenant.api..")));

    /** 领域层不得依赖应用层 / 适配器层 / 基础设施层。 */
    @ArchTest
    static final ArchRule 领域层不得依赖外层 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE)
                    .because("依赖反转后「换掉对象存储实现」就不再是局部改动");

    /**
     * ⚠️ 领域层<strong>不得知道 S3 存在</strong>。
     *
     * <p>这是 {@code 01-module-design} §1.2 的落点：{@code StorageProvider} 是<strong>端口</strong>，
     * 而它的实现（唯一那个 S3 兼容适配器）在 {@code adapter/output/storage}。
     * <p>⚠️ 一旦领域层 import 了 {@code software.amazon.awssdk}，
     * 「领域层不知道 S3 存在」这句话就<strong>只是文档里的一句话</strong>了。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖S3SDK =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("software.amazon.awssdk..", "io.minio..")
                    .because("端口的意义就是「领域层不知道外部系统长什么样」");

    /**
     * ⚠️ 领域层不得依赖 Spring 的<strong>框架</strong>部分。
     *
     * <p>⚠️ <strong>但 {@code org.springframework.http.HttpStatus} 是允许的</strong> ——
     * {@code StorageErrorCode} 用它声明每个错误码的 HTTP 状态，
     * 而 M01–M11 的 {@code *ErrorCode} 都这么做（同一个既有约定）。
     * <p>因此本规则只禁 {@code stereotype} / {@code web} / {@code context} / {@code transaction}
     * —— 它们会让领域层<strong>只能在 Spring 容器里运行</strong>。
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
                            "org.springframework.beans..")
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
     * ⚠️ 本模块不得依赖其它模块的<strong>非 {@code api}</strong> 包。
     *
     * <p>AGENTS.md：模块只通过 {@code Public API / Facade}、{@code Domain Event}、
     * {@code Infrastructure Adapter} 通信。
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
     * ⚠️ {@code api} 包<strong>不得依赖领域层的内部实现</strong>。
     *
     * <p>⚠️ 它<strong>可以</strong>依赖 {@code domain.port}（端口的类型就在那里，
     * 见 {@code 01-module-design} §1.2）与 {@code domain.model}（快照的构造），
     * 但<strong>不该</strong>依赖 {@code domain.service} / {@code domain.repository}
     * —— 那些是「怎么做」，不是「能做什么」。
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
     * ⚠️ 端口包不得依赖仓储包。
     *
     * <p>{@code 01-module-design} §1.2：{@code domain/port} 是 hexagonal 的 port
     * （管<strong>字节的存取</strong>），{@code domain/repository} 管<strong>聚合的持久化</strong> ——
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
}
