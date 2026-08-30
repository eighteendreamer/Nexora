package com.nexora

import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules
import org.springframework.modulith.docs.Documenter

/**
 * Spring Modulith 模块验证测试
 * 
 * 验证：
 * 1. 模块结构正确性
 * 2. 模块依赖关系
 * 3. 模块边界
 * 4. 生成模块文档
 */
class ModulithTest {

    private val modules = ApplicationModules.of(NexoraApplication::class.java)

    @Test
    fun `验证模块结构`() {
        // 验证所有模块结构正确
        modules.verify()
    }

    @Test
    fun `打印模块信息`() {
        // 打印所有模块及其依赖关系
        println("\n===== Nexora 模块结构 =====")
        modules.forEach { module ->
            println("\n模块: ${module.displayName}")
            println("  包名: ${module.basePackage}")
            println("  依赖模块:")
            module.dependencies.forEach { dependency ->
                println("    -> ${dependency.target.displayName}")
            }
        }
        println("\n============================\n")
    }

    @Test
    fun `生成模块文档`() {
        // 生成模块架构文档
        Documenter(modules)
            .writeDocumentation()
            .writeIndividualModulesAsPlantUml()
    }
}
