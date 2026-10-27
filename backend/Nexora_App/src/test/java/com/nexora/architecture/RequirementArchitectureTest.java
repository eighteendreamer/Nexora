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
 * Requirement 模块边界架构测试（requirement 用例 **186–196**）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>`Nexora_Requirement/09-test-plan.md` §4.1 **逐字承诺**「新建 `RequirementArchitectureTest`，
 * 规则与 `OrganizationArchitectureTest` 同构」并列出 **11 条**规则，
 * ⚠️ 而实测（2026-10-27）：**该测试类长期不存在** ——
 * `ModuleArchitectureTest` 只有 **5 条全平台通用规则**（循环依赖 / 核心不依赖业务 /
 * Controller 三禁令），**不含**本模块的**分层纪律**与**跨模块依赖禁令**。
 * ⇒ **本模块的架构边界此前无人守**。
 *
 * <p>⚠️ 与既有的 `Requirement架构守卫缺失` 一起，属于同一族：**「文档承诺的守卫从不存在」**
 * （与 `TestProvider` 的 09 用例 212/213 同型）。
 *
 * <h2>规则来源</h2>
 * <p>`Requirement/09-test-plan.md` §4.1 的清单，与 `AGENTS.md`「模块边界规则」、
 * 本模块 `01-module-design.md` 的依赖方向约定。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class RequirementArchitectureTest {

    private static final String MODULE = "com.nexora.requirement";

    /**
     * 判定：属于本模块，且**不属于**对外暴露的命名接口（即内部实现）。
     *
     * <p>对外暴露的命名接口有两个：{@code com.nexora.requirement.api}（查询门面与快照）
     * 与 {@code com.nexora.requirement.domain.event}（集成事件契约）。
     * 其余包（domain.model / application / adapter / infrastructure）均为内部实现。
     */
    private static final DescribedPredicate<JavaClass> 内部实现 =
            DescribedPredicate.describe(
                    "Requirement 模块的内部实现（命名接口之外）",
                    javaClass -> javaClass.getPackageName().startsWith(MODULE)
                            && !javaClass.getPackageName().startsWith(MODULE + ".api")
                            && !javaClass.getPackageName().startsWith(MODULE + ".domain.event"));

    @ArchTest
    static final ArchRule 其它模块只能依赖api包 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora..")
                    .and()
                    .resideOutsideOfPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(内部实现);

    @ArchTest
    static final ArchRule 领域层不得依赖框架 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".domain..")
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

    @ArchTest
    static final ArchRule 对外契约不得依赖领域实体 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".api..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".domain.model..",
                            MODULE + ".domain.repository..",
                            MODULE + ".domain.service..");

    @ArchTest
    static final ArchRule 领域层不得依赖适配层 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(MODULE + ".adapter..");

    @ArchTest
    static final ArchRule 控制器不得触达持久化层 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".adapter.input..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            MODULE + ".adapter.output.persistence.entity..",
                            MODULE + ".adapter.output.persistence.mapper..");

    @ArchTest
    static final ArchRule 持久化层不得依赖Web层 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + ".adapter.output.persistence..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(MODULE + ".adapter.input..");

    /** M07 不得依赖 M06 的内部实现（只能 `project.api` 与 `.domain.event`）。 */
    @ArchTest
    static final ArchRule 不得依赖项目模块内部实现 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(内部实现Of("project"));

    /** M07 不得依赖 M02 / M03 / M04 的内部实现。 */
    @ArchTest
    static final ArchRule 不得依赖组织IAM系统模块内部实现 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(
                            DescribedPredicate.describe(
                                    "organization / iam / system 的内部实现",
                                    javaClass -> (javaClass.getPackageName()
                                                    .startsWith("com.nexora.organization")
                                            || javaClass.getPackageName()
                                                    .startsWith("com.nexora.iam")
                                            || javaClass.getPackageName()
                                                    .startsWith("com.nexora.system"))
                                            && !javaClass.getPackageName().endsWith(".api")
                                            && !javaClass.getPackageName().contains(".api.")
                                            && !javaClass.getPackageName()
                                                    .contains(".domain.event")));

    /** ⚠️ M07 不得依赖 M08/M09（依赖方向禁止）。 */
    @ArchTest
    static final ArchRule 不得依赖下游模块 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("com.nexora.task..", "com.nexora.testcase..");

    /**
     * 构造「某模块的内部实现」谓词（命名接口之外）。
     *
     * @param other 模块包名（如 {@code project}）
     * @return 谓词
     */
    private static DescribedPredicate<JavaClass> 内部实现Of(String other) {
        return DescribedPredicate.describe(
                other + " 模块的内部实现",
                javaClass -> javaClass.getPackageName().startsWith("com.nexora." + other)
                        && !javaClass.getPackageName().startsWith("com.nexora." + other + ".api")
                        && !javaClass.getPackageName()
                                .startsWith("com.nexora." + other + ".domain.event"));
    }

    /**
     * ⚠️ 分析范围非空：包名写错时规则会**恒真**（空匹配）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 分析范围非空(com.tngtech.archunit.core.domain.JavaClasses classes) {
        org.assertj.core.api.Assertions.assertThat(
                        classes.stream()
                                .filter(c -> c.getPackageName().startsWith(MODULE))
                                .count())
                .as("⚠️ 一个 Requirement 模块的类都没扫到 —— 包名写错了，上面那些规则是空匹配")
                .isGreaterThan(20);
    }
}
