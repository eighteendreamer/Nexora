package com.nexora.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import org.junit.jupiter.api.Tag;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 模块边界架构测试。
 *
 * <p>对应实施文档 §49「Architecture」与 AGENTS.md「模块边界规则」：
 * 每次 PR 需检查模块依赖、禁止循环依赖、禁止跨模块 Mapper 与 Entity。
 *
 * <p>这些规则是「无非法模块依赖」这一交付要求的可执行化表达。
 *
 * <p><strong>两点实现注意</strong>：
 * <ol>
 *   <li>按类名匹配的规则必须用 {@code com.nexora..} 限定范围。否则会命中框架自身类型——
 *       例如 Spring 的 {@code @RestController} 注解简单名同样以 "Controller" 结尾，
 *       会让控制器「依赖了 Controller」而误报。</li>
 *   <li>ArchUnit 的 {@code dependOnClassesThat()} 之后无法再链 {@code .and()}，
 *       因此「同属项目 且 类名后缀」这类组合条件改用显式谓词表达。</li>
 * </ol>
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleArchitectureTest {

    private static final String PROJECT = "com.nexora..";

    /** 判定：属于 Nexora 项目自身，且类名以指定后缀结尾。 */
    private static DescribedPredicate<JavaClass> 项目内类名以结尾(String suffix) {
        return DescribedPredicate.describe(
                "项目内类名以 " + suffix + " 结尾",
                javaClass -> javaClass.getPackageName().startsWith("com.nexora")
                        && javaClass.getSimpleName().endsWith(suffix));
    }

    /**
     * 各应用模块之间不得出现循环依赖。
     *
     * <p>对应实施文档 §4.2「Service 链式调用形成依赖地狱」的预防。
     */
    @ArchTest
    static final ArchRule 模块之间不得存在循环依赖 =
            SlicesRuleDefinition.slices()
                    .matching("com.nexora.(*)..")
                    .should()
                    .beFreeOfCycles();

    /**
     * Nexora_Core 是被所有模块共享的平台基础层，不得反向依赖任何业务模块。
     *
     * <p>否则会形成 Core -&gt; 业务 -&gt; Core 的循环，破坏模块可独立关闭与可替换能力。
     */
    @ArchTest
    static final ArchRule 平台核心不得依赖业务模块 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.core..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.tenant..",
                            "com.nexora.organization..",
                            "com.nexora.iam..",
                            "com.nexora.system..",
                            "com.nexora.audit..",
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.issue..",
                            "com.nexora.testcase..",
                            "com.nexora.server..",
                            "com.nexora.resource..",
                            "com.nexora.monitor..",
                            "com.nexora.log..",
                            "com.nexora.cicd..",
                            "com.nexora.deployment..",
                            "com.nexora.artifact..",
                            "com.nexora.database..",
                            "com.nexora.report..",
                            "com.nexora.storage..",
                            "com.nexora.notification..",
                            "com.nexora.billing..",
                            "com.nexora.ai..");

    /**
     * 禁止 Controller 调用 Controller。
     *
     * <p>AGENTS.md「禁止跨模块 Controller 调 Controller」与实施文档 §51。
     */
    @ArchTest
    static final ArchRule 控制器不得互相调用 =
            noClasses()
                    .that()
                    .resideInAPackage(PROJECT)
                    .and()
                    .haveSimpleNameEndingWith("Controller")
                    .should()
                    .dependOnClassesThat(项目内类名以结尾("Controller"));

    /**
     * Controller 不得直接依赖 Mapper。
     *
     * <p>AGENTS.md「不要写 Controller -&gt; Service -&gt; Mapper 的无设计堆代码」。
     */
    @ArchTest
    static final ArchRule 控制器不得直接依赖数据访问层 =
            noClasses()
                    .that()
                    .resideInAPackage(PROJECT)
                    .and()
                    .haveSimpleNameEndingWith("Controller")
                    .should()
                    .dependOnClassesThat(项目内类名以结尾("Mapper"));

    /**
     * Controller 不得直接暴露实体。
     *
     * <p>AGENTS.md「不直接暴露 Entity 给前端」与实施文档 §44「DTO 与 Domain Model 分离」。
     */
    @ArchTest
    static final ArchRule 控制器不得直接暴露实体 =
            noClasses()
                    .that()
                    .resideInAPackage(PROJECT)
                    .and()
                    .haveSimpleNameEndingWith("Controller")
                    .should()
                    .dependOnClassesThat(项目内类名以结尾("Entity"));
}
