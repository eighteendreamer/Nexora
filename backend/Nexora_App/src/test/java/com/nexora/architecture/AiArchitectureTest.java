package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.ai.application.AiViews;
import com.nexora.ai.application.AiWriteSupport;
import com.nexora.ai.domain.model.DraftAggregation;
import com.nexora.ai.domain.model.DraftChartType;
import com.nexora.ai.domain.port.ChatCompletionPort;
import com.nexora.report.domain.model.AggregateType;
import com.nexora.report.domain.model.ChartType;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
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
 * M22 Nexora_AI 的模块专属守卫（{@code 09} §二 的 2216–2222 + 两条形状守卫）。
 *
 * <h2>⚠️ 三条最要紧的</h2>
 * <ol>
 *   <li><b>2218</b>：{@code ChatCompletionPort} 的实现恰好 1 个 ——
 *       把「v1 只做 OpenAI 兼容」钉在代码里；</li>
 *   <li><b>2219</b>：端点条数 == 15（只断言「每条都有注解」时，漏写整个控制器仍绿）；</li>
 *   <li><b>2222b</b>：{@code ProviderView} 的分量里**没有** {@code apiKey} ——
 *       这是 `01` D2205 的形状保证（加字段会红）。</li>
 * </ol>
 */
@Tag("architecture")
class AiArchitectureTest {

    private static final String MODULE = "com.nexora.ai";

    private static JavaClasses importModule() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(MODULE);
    }

    @Test
    @DisplayName("2216 分析范围非空（包名写错 = 空匹配 = 全绿但没查）")
    void 分析范围非空() {
        JavaClasses classes = importModule();
        assertThat(classes.size()).as("⚠️ 一个类都没扫到 —— 包名写错了").isGreaterThan(30);
        assertThat(classes.stream()
                        .anyMatch(item -> item.getName().equals(AiWriteSupport.class.getName())))
                .as("⚠️ 审计常量类必须在范围内（否则「审计动作恰好 6 个」是空匹配）")
                .isTrue();
    }

    @Test
    @DisplayName("2217 领域层不依赖 application / adapter / infrastructure，也不用 Spring 容器注解")
    void 领域层独立() {
        // ⚠️ 规则**不**禁 `org.springframework.http.HttpStatus`：它是 Core 的
        //    `NexoraError` 接口强制要求的（M21 的 BillingErrorCode 同款）。
        //    要禁的是「领域层变成 Spring 组件」——那才是「依赖容器」。
        ArchRule noOuterLayers = ArchRuleDefinition.noClasses()
                .that().resideInAPackage("com.nexora.ai.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.nexora.ai.application..",
                        "com.nexora.ai.adapter..",
                        "com.nexora.ai.infrastructure..");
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
        assertThat(springBeans)
                .as("领域层不该是 Spring 组件（装配留在 application/adapter）")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 2218 ChatCompletionPort 的实现恰好 1 个（OpenAI 兼容）—— 加协议必须先改文档")
    void 模型端口实现恰好一个() {
        List<String> implementations = importModule().stream()
                .filter(item -> item.isAssignableTo(ChatCompletionPort.class))
                // ⚠️ 排除接口本身：`isAssignableTo` 对「自己」也返回 true（M21 踩过）
                .filter(item -> !item.isInterface())
                .map(item -> item.getName())
                .toList();
        assertThat(implementations)
                .as("⚠️ v1 只有 OpenAI 兼容。要接 Anthropic/Gemini：① 加实现 ② 改 00 §3.1 "
                        + "③ 改 08 ④ 再改这条")
                .hasSize(1);
        assertThat(implementations.get(0)).contains("OpenAiCompatibleClient");
    }

    @Test
    @DisplayName("⚠️ 2219 15 条端点每条都有 @RequiresPermission，且条数 == 15")
    void 端点权限点全覆盖() {
        List<JavaMethod> endpoints = endpoints(importModule());
        assertThat(endpoints)
                .as("⚠️ 条数不对也要红：只断言「每条都有注解」时，整个控制器没写（0 条）也是绿的")
                .hasSize(15);
        List<String> missing = endpoints.stream()
                .filter(method -> !method.isAnnotatedWith(
                        com.nexora.core.security.RequiresPermission.class))
                .map(AiArchitectureTest::describe)
                .toList();
        assertThat(missing).as("这些端点没有权限点 —— 等于任何登录用户都能调").isEmpty();
    }

    @Test
    @DisplayName("⚠️ 2220 动数据/花钱的 6 条端点绑定<b>正确的</b>权限点（岗位分离）")
    void 关键端点绑定正确权限点() {
        Map<String, String> expected = Map.of(
                "AiProviderController#create", "ai:platform:manage",
                "AiProviderController#update", "ai:platform:manage",
                "AiOpsController#analyze", "ai:invoke",
                "AiSqlController#propose", "ai:invoke",
                "AiSqlController#execute", "ai:sql:execute",
                "AiSqlController#reject", "ai:sql:execute");
        Map<String, String> actual = endpoints(importModule()).stream()
                .filter(method -> expected.containsKey(describe(method)))
                .collect(Collectors.toMap(
                        AiArchitectureTest::describe,
                        method -> String.join(",", method.getAnnotationOfType(
                                com.nexora.core.security.RequiresPermission.class).value())));
        assertThat(actual)
                .as("⚠️ 把 execute 的 ai:sql:execute 误写成 ai:invoke，全部断言仍然绿 —— "
                        + "而后果是「会写 prompt 的人就能自己执行读库 SQL」")
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("⚠️ 2221 审计动作恰好 6 个（06 §三）")
    void 审计动作恰好六个() {
        List<String> actions = Arrays.stream(AiWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(AiWriteSupportTestSupport::read)
                .filter(value -> value != null && value.startsWith("ai."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .hasSize(6);
        assertThat(actions).contains("ai.sql.execute", "ai.invoke.ops");
    }

    @Test
    @DisplayName("⚠️ 2222 没有 api 包 / 没有 events 包（v1 零跨模块契约、0 事件）")
    void 没有api与events包() {
        JavaClasses classes = importModule();
        assertThat(classes.stream()
                        .filter(item -> item.getPackageName().startsWith(MODULE + ".api"))
                        .count())
                .as("本模块声明 0 个跨模块契约")
                .isZero();
        assertThat(classes.stream()
                        .filter(item -> item.getPackageName().startsWith(MODULE + ".domain.event")
                                || item.getPackageName().startsWith(MODULE + ".events"))
                        .count())
                .as("本模块声明 0 事件（分析是同步的，结果在响应里）")
                .isZero();
    }

    @Test
    @DisplayName("⚠️⚠️ 2222b ProviderView 的分量里没有 apiKey（D2205 的形状保证）")
    void 密钥不进视图() {
        List<String> components = Arrays.stream(AiViews.ProviderView.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertThat(components)
                .as("⚠️ 不是「有但不填」而是「形状上不存在」—— 掩码会泄露长度与前缀，"
                        + "并诱导「回显式编辑」把真密钥覆盖成 sk-****")
                .doesNotContain("apiKey", "encryptedApiKey", "key");
        assertThat(components).contains("hasApiKey");
    }

    @Test
    @DisplayName("⚠️ 2222c 草稿的图表类型/聚合与 M18 的名字集合相等（M18 加第 9 种时会红）")
    void 草稿枚举与M18对齐() {
        assertThat(Arrays.stream(DraftChartType.values()).map(Enum::name).toList())
                .as("⚠️ M18 加了新图表类型而本模块没同步 → AI 永远生成不出那种图，且**没有报错**")
                .containsExactlyInAnyOrderElementsOf(
                        Arrays.stream(ChartType.values()).map(Enum::name).toList());
        assertThat(Arrays.stream(DraftAggregation.values()).map(Enum::name).toList())
                .as("⚠️ 聚合方式同理")
                .containsExactlyInAnyOrderElementsOf(
                        Arrays.stream(AggregateType.values()).map(Enum::name).toList());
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

    /** 读常量的小工具（避免在断言里写 try/catch）。 */
    private static final class AiWriteSupportTestSupport {

        private AiWriteSupportTestSupport() {
        }

        static String read(Field field) {
            try {
                return (String) field.get(null);
            } catch (IllegalAccessException inaccessible) {
                return null;
            }
        }
    }
}
