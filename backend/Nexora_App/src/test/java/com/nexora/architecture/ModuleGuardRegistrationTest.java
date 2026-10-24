package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * O-53 守卫：<b>每个有控制器的模块都必须注册模块启停守卫</b>（2026-10-20 回填）。
 *
 * <h2>⚠️ 它守的是什么</h2>
 * <p>{@code ModuleGuardInterceptor} 是 Core 的「平台统一实现」——
 * 模块停用（{@code nexora.modules.<x>.enabled=false}）后<b>读放行、写拒绝</b>。
 * 但它<b>需要各模块在自己的 Web 配置里注册</b>（路径限定本模块前缀）。
 *
 * <p>⚠️ 漏注册的后果：**「停用模块」名不副实**（写接口照常可用），
 * 而这<b>不报错、也没有任何现象</b> —— 只能靠守卫发现
 * （M10/M11/M12/M13/M17 就是这么漏掉的，见 {@code OPEN-DECISIONS} O-53）。
 *
 * <h2>⚠️ 为什么扫源码而不是扫 Spring 上下文</h2>
 * <p>Spring 上下文里看不到「某模块有没有注册」——{@code WebMvcConfigurer} 是**累加**的，
 * 少了谁不会有任何痕迹。扫源码能精确回答「这个模块有没有那一行」。
 *
 * <p>⚠️ 这与前端 O-33 文案守卫同一手法（{@code findRepoRoot} + 文件扫描）。
 */
@Tag("architecture")
class ModuleGuardRegistrationTest {

    /** 至少要覆盖的模块（13 个有控制器的业务模块 —— 新增模块时**必须**加进这里）。 */
    private static final List<String> MODULES_WITH_CONTROLLERS = List.of(
            "Nexora_Tenant",
            "Nexora_Organization",
            "Nexora_IAM",
            "Nexora_System",
            "Nexora_Project",
            "Nexora_Requirement",
            "Nexora_Task",
            "Nexora_TestCase",
            "Nexora_Server",
            "Nexora_Resource",
            "Nexora_Monitor",
            "Nexora_Log",
            "Nexora_CICD",
            "Nexora_Deployment",
            "Nexora_Artifact",
            "Nexora_Database",
            "Nexora_Report");

    @Test
    @DisplayName("⚠️ 每个有控制器的模块都注册了 ModuleGuardInterceptor（O-53）")
    void 每个模块都注册了启停守卫() throws IOException {
        Path modulesRoot = findRepoRoot().resolve("backend/modules");
        assertThat(Files.isDirectory(modulesRoot)).as("找不到 backend/modules").isTrue();

        List<String> missing = new ArrayList<>();
        for (String module : MODULES_WITH_CONTROLLERS) {
            Path moduleRoot = modulesRoot.resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(moduleRoot)) {
                missing.add(module + "（目录不存在）");
                continue;
            }
            if (!registersGuard(moduleRoot)) {
                missing.add(module);
            }
        }
        assertThat(missing)
                .as("⚠️ 以下模块没有注册模块启停守卫 —— 停用它们后写接口仍然可用（且没有任何现象）")
                .isEmpty();
    }

    @Test
    @DisplayName("守卫扫描有效（防止「路径写错 → 空匹配 → 全绿」）")
    void 扫描有效() throws IOException {
        Path modulesRoot = findRepoRoot().resolve("backend/modules");
        long total = 0;
        for (String module : MODULES_WITH_CONTROLLERS) {
            total += countJavaFiles(modulesRoot.resolve(module).resolve("src/main/java"));
        }
        assertThat(total).as("⚠️ 一个 java 文件都没扫到 —— 路径写错了，上面那条是空匹配").isGreaterThan(200);
    }

    /**
     * 该模块里是否有**一行真正在注册守卫**。
     *
     * <p>⚠️⚠️ <strong>为什么要求「同一行」且「先剥注释」（2026-10-24 红验证发现）</strong>：
     *
     * <p>原实现是「文件里同时出现 {@code ModuleGuardInterceptor} 与 {@code addInterceptor} 两个子串」
     * —— 实测：**只删掉 {@code registry.addInterceptor(...)} 那一行调用、
     * 保留 {@code import} 与 Javadoc 里的 {@code {@link ModuleGuardInterceptor}}**，
     * 这道守卫**仍然全绿**，而那种状态下「停用模块」**实际已经不生效**。
     *
     * <p>⇒ 两个子串分处不同行（import + 方法名）就能命中，**注释里的提及也算**。
     * 现在改为：**剥掉注释与 import 行后，找「同一行里既有 {@code ModuleGuardInterceptor}
     * 又有 {@code addInterceptor}」** —— 那才是真正的 `registry.addInterceptor(new ModuleGuardInterceptor(...))`。
     *
     * <p>（{@code MEMORY.md} 5.1：守卫断言源码**先滤注释行**。）
     */
    private static boolean registersGuard(Path moduleRoot) throws IOException {
        try (Stream<Path> files = Files.walk(moduleRoot)) {
            return files.filter(path -> path.toString().endsWith(".java"))
                    .anyMatch(path -> read(path).lines()
                            .map(String::trim)
                            // 剥注释行与 import 行 —— 它们不是「注册动作」
                            .filter(line -> !line.startsWith("*") && !line.startsWith("//")
                                    && !line.startsWith("/*") && !line.startsWith("import "))
                            .anyMatch(line -> line.contains("ModuleGuardInterceptor")
                                    && line.contains("addInterceptor")));
        }
    }

    private static long countJavaFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return 0;
        }
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".java")).count();
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return "";
        }
    }

    /** 从测试文件位置向上找到同时含 `backend/` 与 `frontend/` 的目录（仓库根）。 */
    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }
}
