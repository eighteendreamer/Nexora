package com.nexora;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * 模块结构校验。
 *
 * <p>对应实施文档 §10 M00 验收标准「Spring Modulith verify 通过」与 §49 架构测试。
 * 该校验为静态分析，不需要启动 Spring 容器。归入 {@code architecture} 分组，
 * 与模块边界架构测试一并由 CI 的 architecture-test 环节执行。
 */
@Tag("architecture")
class NexoraModulithTest {

    @Test
    void 模块结构应符合Modulith约束() {
        ApplicationModules modules = ApplicationModules.of(NexoraApplication.class);
        modules.verify();
    }
}
