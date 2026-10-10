package com.nexora.notification.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.NamedInterface;

/**
 * 对外契约的导出声明守卫（{@code 09-test-plan.md} 用例 146/147）。
 *
 * <h2>⚠️⚠️ 为什么需要一条<u>专门的</u>守卫</h2>
 * <p>{@code NexoraModulithTest} 检查的是「模块<strong>不得</strong>依赖未导出的类型」——
 * 它<strong>只有在真的有人 import 时才会报错</strong>。
 * 而本模块的调用方（M12/M13/M14）<strong>现在还没接上</strong>，
 * 于是：<strong>即使 {@code @NamedInterface} 被删掉，整个构建也会全绿</strong>。
 *
 * <p>⚠️ <strong>M10 与 M19 都这么踩过</strong>（{@code MEMORY.md} 2.18 / 2.21）：
 * M10 的 {@code api} 包漏注解 → 四个消费方全未交付 → 构建全绿；
 * M19 的 {@code domain/event} 包漏注解 → 直到 M07 第一次订阅才炸。
 *
 * <blockquote>
 * <strong>判据：一个「没有消费者的对外契约」无法被边界测试验证 ——
 * 必须有一条<u>直接检查声明本身</u>的守卫。</strong>
 * </blockquote>
 *
 * <h2>⚠️ 本类比 M19 的同名守卫<u>强一点</u>：先剥掉注释行再断言</h2>
 * <p>M19 的版本直接对<strong>全文</strong>做 {@code contains} ——
 * 而 {@code package-info.java} 的 javadoc 里<strong>很容易提到</strong>
 * {@code @NamedInterface("api")}（本模块的两份 package-info 就都提到了）。
 * 那样一来，<strong>把真注解删掉、注释还在，守卫照样绿</strong>。
 * <p>⚠️ 因此这里<strong>先滤掉注释行</strong>，只在「代码行」里找 ——
 * 这正是 {@code MEMORY.md} 5.1（「找一个子串」时先问它会不会出现在不想要的地方）。
 */
class ApiExportGuardTest {

    /**
     * 读源文件而不是用反射。
     *
     * <p>⚠️ 理由：{@code @NamedInterface} 是<strong>元注解在 package 上</strong>的，
     * 而 {@code Package#getAnnotation} 只对 {@code RUNTIME} 保留的策略生效 ——
     * 用反射会让这条守卫<strong>依赖一个我没核实过的保留策略</strong>。
     * <strong>读源文件是确定的</strong>（与 M19 的 {@code ApiExportGuardTest} 同形）。
     */
    @Test
    @DisplayName("⚠️ 用例 146：api/package-info.java 必须有 @NamedInterface(\"api\")")
    void api包必须声明命名接口() throws Exception {
        Path packageInfo = Path.of("src/main/java/com/nexora/notification/api/package-info.java");
        assertThat(Files.exists(packageInfo))
                .as("找不到 %s —— 守卫的路径写错了，这条断言本身失效", packageInfo)
                .isTrue();

        assertThat(去注释(Files.readString(packageInfo, StandardCharsets.UTF_8)))
                .as("⚠️ 删掉它，本模块的 api 包对其它模块就不可见了 —— "
                        + "而【不会有任何测试变红】，直到某天有人第一次 import")
                .contains("@org.springframework.modulith.NamedInterface(\"api\")");
    }

    @Test
    @DisplayName("⚠️⚠️ 用例 147：domain/event/package-info.java 必须有 @NamedInterface(\"events\")")
    void 事件包必须声明命名接口() throws Exception {
        // ⚠️⚠️ 与 api 包**同一个坑，但更晚才暴露**：M19 交付时事件类都建好了，
        //    却没有这个 package-info，而当时**没有任何模块 import 它们** → 构建全绿。
        //    直到 M07 第一次订阅才炸。
        Path packageInfo =
                Path.of("src/main/java/com/nexora/notification/domain/event/package-info.java");
        assertThat(Files.exists(packageInfo))
                .as("找不到 %s —— 事件包对其它模块不可见，订阅方无法订阅", packageInfo)
                .isTrue();

        assertThat(去注释(Files.readString(packageInfo, StandardCharsets.UTF_8)))
                .as("⚠️ 删掉它，订阅方会得到 "
                        + "`Module 'x' depends on non-exposed type`")
                .contains("@org.springframework.modulith.NamedInterface(\"events\")");
    }

    @Test
    @DisplayName("Spring Modulith 的 @NamedInterface 确实存在（守卫依赖的类型没改名）")
    void 注解类型存在() {
        assertThat(NamedInterface.class).isNotNull();
    }

    /**
     * 滤掉注释行（{@code //} 与 {@code *} 开头）。
     *
     * <p>⚠️ 只留「代码行」—— 否则 javadoc 里提到的注解会让断言<strong>假过</strong>。
     *
     * @param source 源文件全文
     * @return 去掉注释行后的文本
     */
    private static String 去注释(String source) {
        return source.lines()
                .filter(line -> !line.trim().startsWith("*"))
                .filter(line -> !line.trim().startsWith("//"))
                .collect(Collectors.joining("\n"));
    }
}
