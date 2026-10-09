package com.nexora.storage.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.NamedInterface;

/**
 * 对外契约的导出声明守卫（{@code 09-test-plan.md} 用例 116）。
 *
 * <h2>⚠️⚠️ 为什么需要一条**专门的**守卫</h2>
 * <p>{@code NexoraModulithTest} 检查的是「模块**不得**依赖未导出的类型」——
 * 它<strong>只有在真的有人 import 时才会报错</strong>。
 *
 * <p>而 M19 的调用方（M07/M08/M09）<strong>现在还没接上</strong>，
 * 于是：<strong>即使本包的 {@code @NamedInterface("api")} 被删掉，整个构建也会全绿</strong> ——
 * 直到某天有模块第一次 import 它，才会炸出一个
 * {@code Module 'x' depends on non-exposed type}。
 *
 * <p>⚠️ <strong>M10 就是这么踩的</strong>：它的 {@code api} 包漏了那个注解，
 * 而当时四个消费方全未交付 → <strong>构建全绿</strong>；
 * M11 交付时第一次 import，{@code NexoraModulithTest} 立刻红。
 *
 * <blockquote>
 * <strong>判据：一个「没有消费者的对外契约」无法被边界测试验证 ——
 * 必须有一条<u>直接检查声明本身</u>的守卫。</strong>
 * </blockquote>
 */
class ApiExportGuardTest {

    /**
     * 读源文件而不是用反射。
     *
     * <p>⚠️ 理由：{@code @NamedInterface} 是<strong>元注解在 package 上</strong>的，
     * 而 {@code Package#getAnnotation} 只对 {@code RUNTIME} 保留的策略生效 ——
     * 用反射会让这条守卫**依赖一个我没核实过的保留策略**。
     * <strong>读源文件是确定的</strong>，且与 M11 的 {@code ResourceEventContractTest} 同形。
     */
    @Test
    @DisplayName("⚠️ api/package-info.java 必须有 @NamedInterface(\"api\")")
    void api包必须声明命名接口() throws Exception {
        Path packageInfo =
                Path.of("src/main/java/com/nexora/storage/api/package-info.java");
        assertThat(Files.exists(packageInfo))
                .as("找不到 %s —— 守卫的路径写错了，这条断言本身失效", packageInfo)
                .isTrue();

        String source = Files.readString(packageInfo, StandardCharsets.UTF_8);

        assertThat(source)
                .as("⚠️ 删掉它，本模块的 api 包对其它模块就不可见了 —— "
                        + "而【不会有任何测试变红】，直到某天有人第一次 import")
                .contains("@org.springframework.modulith.NamedInterface(\"api\")");
    }

    @Test
    @DisplayName("Spring Modulith 的 @NamedInterface 确实存在（守卫依赖的类型没改名）")
    void 注解类型存在() {
        assertThat(NamedInterface.class).isNotNull();
    }

    @Test
    @DisplayName("⚠️ domain/event/package-info.java 必须有 @NamedInterface(\"events\")")
    void 事件包必须声明命名接口() throws Exception {
        // ⚠️⚠️ 与 api 包**同一个坑，但更晚才暴露**：
        //    M19 交付时 3 个事件类都建好了，却**没有这个 package-info**，
        //    而当时**没有任何模块 import 它们** → NexoraModulithTest 从不报错 → 构建全绿。
        //    直到 M07 第一次订阅 StorageObjectVerifiedEvent 才炸。
        //
        // ⚠️ 这与 M10 漏 @NamedInterface("api") 是**同一个失效模式**：
        //    「没有消费者的对外契约」无法被边界测试验证（MEMORY.md 2.21）。
        Path packageInfo =
                Path.of("src/main/java/com/nexora/storage/domain/event/package-info.java");
        assertThat(Files.exists(packageInfo))
                .as("找不到 %s —— 事件包对其它模块不可见，M07/M08/M09 无法订阅", packageInfo)
                .isTrue();

        String source = Files.readString(packageInfo, StandardCharsets.UTF_8);

        assertThat(source)
                .as("⚠️ 删掉它，M07/M08/M09 订阅事件时会得到 "
                        + "`Module 'nexora.requirement' depends on non-exposed type`")
                .contains("@org.springframework.modulith.NamedInterface(\"events\")");
    }
}
