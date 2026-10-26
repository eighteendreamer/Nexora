package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.plugin.application.PluginWriteSupport;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * M23 Nexora_Plugin_API 的模块专属守卫（{@code 09} §二 的 2308–2315）。
 *
 * <h2>⚠️ 2314 是本模块<b>最有价值</b>的一条</h2>
 * <p>它断言 {@code pom.xml} 里**没有 pf4j** —— 把「v1 不做运行时装载」钉在**构建**里。
 * 将来有人加依赖（想装插件了），测试会红，逼他回来改 {@code 01} D2301 与 `00` §二。
 *
 * <h2>⚠️ 2313 的形状</h2>
 * <p>本模块的 artifact 叫 {@code Nexora_Plugin_API}，但 v1 **声明 0 个跨模块契约** ——
 * {@code api} 包只有 {@code package-info}。断言「api 包里 0 个类型」比断言「没有 api 包」更准确：
 * 前者允许保留 API 模块的位置，同时确保没有「零调用方的对外契约」（{@code MEMORY.md} 2.18）。
 */
@Tag("architecture")
class PluginArchitectureTest {

    private static final String MODULE = "com.nexora.plugin";

    private static JavaClasses importModule() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(MODULE);
    }

    @Test
    @DisplayName("2308 分析范围非空（包名写错 = 空匹配 = 全绿但没查）")
    void 分析范围非空() {
        JavaClasses classes = importModule();
        assertThat(classes.size()).as("⚠️ 一个类都没扫到 —— 包名写错了").isGreaterThan(15);
        assertThat(classes.stream()
                        .anyMatch(item -> item.getName().equals(PluginWriteSupport.class.getName())))
                .as("⚠️ 审计常量类必须在范围内（否则「审计动作恰好 5 个」是空匹配）")
                .isTrue();
    }

    @Test
    @DisplayName("2309 领域层不依赖 application / adapter，也不用 Spring 容器注解")
    void 领域层独立() {
        ArchRule noOuterLayers = ArchRuleDefinition.noClasses()
                .that().resideInAPackage(MODULE + ".domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        MODULE + ".application..",
                        MODULE + ".adapter..");
        noOuterLayers.check(importModule());

        List<String> springBeans = importModule().stream()
                .filter(item -> item.getPackageName().startsWith(MODULE + ".domain"))
                .filter(item -> item.isAnnotatedWith(org.springframework.stereotype.Component.class)
                        || item.isAnnotatedWith(org.springframework.stereotype.Service.class)
                        || item.isAnnotatedWith(org.springframework.stereotype.Repository.class)
                        || item.isAnnotatedWith(
                                org.springframework.context.annotation.Configuration.class)
                        || item.isAnnotatedWith(
                                org.springframework.transaction.annotation.Transactional.class))
                .map(item -> item.getName())
                .toList();
        assertThat(springBeans).as("领域层不该是 Spring 组件").isEmpty();
    }

    @Test
    @DisplayName("⚠️ 2310 9 条端点每条都有 @RequiresPermission，且条数 == 9")
    void 端点权限点全覆盖() {
        List<JavaMethod> endpoints = endpoints(importModule());
        assertThat(endpoints)
                .as("⚠️ 条数不对也要红：只断言「每条都有注解」时，整个控制器没写（0 条）也是绿的")
                .hasSize(9);
        List<String> missing = endpoints.stream()
                .filter(method -> !method.isAnnotatedWith(
                        com.nexora.core.security.RequiresPermission.class))
                .map(PluginArchitectureTest::describe)
                .toList();
        assertThat(missing).as("这些端点没有权限点").isEmpty();
    }

    @Test
    @DisplayName("⚠️ 2311 写端点绑定 plugin:manage、读端点绑定 plugin:view")
    void 端点绑定正确权限点() {
        Map<String, String> actual = endpoints(importModule()).stream()
                .collect(Collectors.toMap(
                        PluginArchitectureTest::describe,
                        method -> String.join(",", method.getAnnotationOfType(
                                com.nexora.core.security.RequiresPermission.class).value())));
        // 3 条读
        assertThat(actual)
                .containsEntry("PluginExtensionPointController#list", "plugin:view")
                .containsEntry("PluginRegistrationController#list", "plugin:view")
                .containsEntry("PluginRegistrationController#detail", "plugin:view");
        // 6 条写
        assertThat(actual)
                .containsEntry("PluginRegistrationController#create", "plugin:manage")
                .containsEntry("PluginRegistrationController#update", "plugin:manage")
                .containsEntry("PluginRegistrationController#validate", "plugin:manage")
                .containsEntry("PluginRegistrationController#enable", "plugin:manage")
                .containsEntry("PluginRegistrationController#disable", "plugin:manage")
                .containsEntry("PluginRegistrationController#delete", "plugin:manage");
        assertThat(actual).hasSize(9);
    }

    @Test
    @DisplayName("⚠️ 2312 审计动作恰好 5 个（06 §三）")
    void 审计动作恰好五个() {
        List<String> actions = Arrays.stream(PluginWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(PluginArchitectureTest::readConstant)
                .filter(value -> value != null && value.startsWith("plugin."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .hasSize(5);
        assertThat(actions).contains(
                "plugin.registration.validate", "plugin.registration.enable");
    }

    @Test
    @DisplayName("⚠️ 2313 没有 events 包；api 包里 0 个类型（v1 声明 0 个跨模块契约）")
    void 没有事件与对外契约() {
        JavaClasses classes = importModule();
        assertThat(classes.stream()
                        .filter(item -> item.getPackageName().startsWith(MODULE + ".domain.event")
                                || item.getPackageName().startsWith(MODULE + ".events"))
                        .count())
                .as("本模块声明 0 事件（启用不影响运行时 —— 06 §一）")
                .isZero();
        assertThat(classes.stream()
                        .filter(item -> item.getPackageName().equals(MODULE + ".api"))
                        // ⚠️ package-info 会编译成 class（算一个类型）—— 它不是契约
                        .filter(item -> !item.getSimpleName().equals("package-info"))
                        .count())
                .as("⚠️ api 包只允许有 package-info：零调用方的对外契约无法被边界测试验证")
                .isZero();
    }

    @Test
    @DisplayName("⚠️⚠️ 2314 pom.xml 不含 pf4j（把「v1 不装载」钉在构建里）")
    void 不引入Pf4j() {
        String pom = readRepoFile(
                "backend/plugins/Nexora_Plugin_API/pom.xml");
        // ⚠️ 断言的是**依赖坐标**，不是「文本里出现 pf4j」——
        //    本 pom 的注释里就写着「没有 pf4j」，按词判会**永远红**（第一次写就踩了）。
        assertThat(pom)
                .as("⚠️ 加了 pf4j 说明有人想做运行时装载 —— 先去改 01 D2301 与 00 §二 #1")
                .doesNotContain("<groupId>org.pf4j</groupId>")
                .doesNotContain("<artifactId>pf4j</artifactId>")
                .doesNotContain("<artifactId>pf4j-spring</artifactId>");
    }

    @Test
    @DisplayName("⚠️ 2315 扩展点种子恰好 7 个（与 00 §3.2 对齐）")
    void 扩展点种子七个() {
        String sql = readRepoFile(
                "backend/plugins/Nexora_Plugin_API/src/main/resources/db/migration/plugin/"
                        + "V2300__plugin_core.sql");
        // 数 INSERT ... VALUES 里以 (' 开头的行（每个扩展点一行）
        long seedRows = Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(line -> line.startsWith("('"))
                .count();
        assertThat(seedRows)
                .as("⚠️ 00 §3.2 说 7 个（§33 的 9 类里 SMS/Email 并入 notification.provider）")
                .isEqualTo(7);
    }

    private static final List<Class<? extends Annotation>> MAPPING_ANNOTATIONS = List.of(
            GetMapping.class, PostMapping.class, PatchMapping.class,
            PutMapping.class, DeleteMapping.class);

    private static List<JavaMethod> endpoints(JavaClasses classes) {
        return classes.stream()
                .filter(item -> item.getPackageName().equals(MODULE + ".adapter.input.web"))
                .flatMap(item -> item.getMethods().stream())
                .filter(method -> MAPPING_ANNOTATIONS.stream().anyMatch(method::isAnnotatedWith))
                .toList();
    }

    private static String describe(JavaMethod method) {
        return method.getOwner().getSimpleName() + "#" + method.getName();
    }

    private static String readConstant(Field field) {
        try {
            return (String) field.get(null);
        } catch (IllegalAccessException inaccessible) {
            return null;
        }
    }

    /**
     * 读仓库文件（从测试工作目录向上找仓库根）。
     *
     * @param relative 相对路径
     * @return 内容
     */
    private static String readRepoFile(String relative) {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null) {
            Path candidate = dir.resolve(relative);
            if (Files.exists(candidate)) {
                try {
                    return Files.readString(candidate, StandardCharsets.UTF_8);
                } catch (IOException broken) {
                    throw new UncheckedIOException(broken);
                }
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("未找到文件：" + relative);
    }
}
