package com.nexora.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import org.junit.jupiter.api.Tag;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Nexora_Tenant 模块边界架构测试。
 *
 * <p>对应实施文档 §49「Architecture」与 AGENTS.md「模块边界规则」：
 * 模块只通过 Public API / Facade、Domain Event、Infrastructure Adapter 通信。
 *
 * <p>与 {@link ModuleArchitectureTest} 的分工：后者约束全仓库通用的规则，
 * 本类约束 Tenant 模块自身的分层边界。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
class TenantArchitectureTest {

    private static final String TENANT = "com.nexora.tenant..";

    /**
     * 判定：属于 Tenant 模块，且不属于对外暴露的命名接口（即内部实现）。
     *
     * <p>对外暴露的命名接口有两个（见各自 package-info 的 {@code @NamedInterface}）：
     * {@code com.nexora.tenant.api}（查询门面与快照）与
     * {@code com.nexora.tenant.domain.event}（集成事件契约）。
     * 其余包（domain.model / application / adapter / infrastructure）均为内部实现。
     */
    private static final DescribedPredicate<JavaClass> TENANT内部实现 =
            DescribedPredicate.describe(
                    "Tenant 模块的内部实现（命名接口之外）",
                    javaClass -> javaClass.getPackageName().startsWith("com.nexora.tenant")
                            && !javaClass.getPackageName().startsWith("com.nexora.tenant.api")
                            && !javaClass.getPackageName()
                                    .startsWith("com.nexora.tenant.domain.event"));

    /**
     * 其它模块只能依赖 Tenant 的 api 包，不得引用其内部实现。
     *
     * <p>这条规则是「模块对外只暴露 Facade」的可执行化表达。一旦某个模块
     * 直接引用了 Tenant 的 domain 实体或 application 服务，
     * Tenant 的任何内部重构都会波及外部模块。
     */
    @ArchTest
    static final ArchRule 其它模块只能依赖Tenant的api包 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora..")
                    .and()
                    .resideOutsideOfPackage(TENANT)
                    .should()
                    .dependOnClassesThat(TENANT内部实现);

    /**
     * 领域层不得依赖 Spring 容器、Web 组件与 MyBatis。
     *
     * <p>理由：一旦领域层出现 {@code @Service}、{@code @Table} 这类框架注解，
     * 领域模型就无法脱离容器做单元测试，充血模型也会逐步退化为贫血模型。
     *
     * <p>允许依赖 {@code org.springframework.http.HttpStatus}：错误码需要表达
     * HTTP 语义，且它由平台统一的 {@code NexoraError} 契约引入，属于共享词汇。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖框架 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.tenant.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..",
                            "org.springframework.context..",
                            "org.springframework.boot..",
                            "org.springframework.web..",
                            "org.springframework.transaction..",
                            "com.mybatisflex..",
                            "org.apache.ibatis..");

    /**
     * api 包不得依赖领域实体。
     *
     * <p>对外契约只能暴露快照与 DTO。若 Facade 返回领域实体，调用方就会
     * 被迫依赖本模块的内部模型（AGENTS.md：不直接暴露 Entity）。
     */
    @ArchTest
    static final ArchRule 对外契约不得依赖领域实体 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.tenant.api..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.tenant.domain.model..",
                            "com.nexora.tenant.domain.repository..",
                            "com.nexora.tenant.domain.service..");

    /**
     * 仓储接口定义在领域层，其实现不得被领域层反向依赖。
     *
     * <p>即依赖倒置必须成立：{@code adapter} 依赖 {@code domain}，
     * 而非 {@code domain} 依赖 {@code adapter}。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖适配层 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.tenant.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("com.nexora.tenant.adapter..");

    /**
     * Controller 不得直接依赖持久化实体或 Mapper。
     *
     * <p>AGENTS.md「不要写 Controller -&gt; Service -&gt; Mapper 的无设计堆代码」。
     */
    @ArchTest
    static final ArchRule 控制器不得触达持久化层 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.tenant.adapter.input..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.tenant.adapter.output.persistence.entity..",
                            "com.nexora.tenant.adapter.output.persistence.mapper..");
}
