package com.nexora.core.architecture

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.Architectures

/**
 * 模块架构测试
 * 
 * 验证模块边界和依赖规则
 */
@AnalyzeClasses(
    packages = ["com.nexora"],
    importOptions = [ImportOption.DoNotIncludeTests::class]
)
class ModuleArchitectureTest {

    @ArchTest
    val `禁止跨模块直接访问Mapper` = noClasses()
        .that()
        .resideInAPackage("..domain..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("..adapter.output.persistence..")
        .`as`("Domain 层不应直接依赖 Mapper 层")

    @ArchTest
    val `禁止跨模块直接访问Entity` = noClasses()
        .that()
        .resideInAPackage("com.nexora.*..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.nexora.*.domain.model..")
        .andShould()
        .beAnnotatedWith(SuppressWarnings::class.java)
        .`as`("禁止跨模块直接引用 Entity，应通过 Facade 或 Event")

    @ArchTest
    val `分层架构规则` = Architectures.layeredArchitecture()
        .consideringAllDependencies()
        .layer("API").definedBy("..api..")
        .layer("Application").definedBy("..application..")
        .layer("Domain").definedBy("..domain..")
        .layer("Adapter").definedBy("..adapter..")
        .layer("Infrastructure").definedBy("..infrastructure..")
        .whereLayer("API").mayNotBeAccessedByAnyLayer()
        .whereLayer("Application").mayOnlyBeAccessedByLayers("API", "Adapter")
        .whereLayer("Domain").mayOnlyBeAccessedByLayers("Application", "Adapter")
        .whereLayer("Infrastructure").mayNotAccessAnyLayer()
        .`as`("模块应遵循分层架构")
}
