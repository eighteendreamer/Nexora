package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.billing.application.BillingWriteSupport;
import com.nexora.billing.domain.port.PaymentProvider;
import com.nexora.core.security.RequiresPermission;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * M21 Nexora_Billing 的模块专属守卫（{@code 09} §三）。
 *
 * <h2>⚠️⚠️ 2158 是本模块特有的一条，而且是<b>故意会红</b>的</h2>
 * <p>它断言「{@code PaymentProvider} 的实现只有一个（{@code MANUAL}）」——
 * 把「v1 不接真实渠道」这个决定<b>钉在代码里</b>。将来有人加 Stripe 实现，测试会红，
 * 逼他回来改 {@code 00} §三 与 {@code ROADMAP}（而不是悄悄多一个能用的渠道）。
 */
@Tag("architecture")
class BillingArchitectureTest {

    private static final String MODULE = "com.nexora.billing";

    private static JavaClasses importModule() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(MODULE);
    }

    @Test
    @DisplayName("分析范围非空（包名写错 = 空匹配 = 全绿但没查）")
    void 分析范围非空() {
        JavaClasses classes = importModule();
        assertThat(classes.size()).as("⚠️ 一个类都没扫到 —— 包名写错了").isGreaterThan(25);
        assertThat(classes.stream()
                        .anyMatch(item -> item.getName().equals(BillingWriteSupport.class.getName())))
                .as("⚠️ 审计常量类必须在范围内（否则「审计动作恰好 6 个」是空匹配）")
                .isTrue();
    }

    @Test
    @DisplayName("⚠️⚠️ 2158 PaymentProvider 的实现恰好 1 个（MANUAL）—— 接真渠道必须先改文档")
    void 渠道实现恰好一个() {
        JavaClasses classes = importModule();
        List<String> implementations = classes.stream()
                .filter(item -> item.isAssignableTo(PaymentProvider.class))
                // ⚠️ 排除接口本身：`isAssignableTo` 对「自己」也返回 true ——
                //    只留实现类（否则会把 PaymentProvider 自己算成「一个实现」而假绿）
                .filter(item -> !item.isInterface())
                .map(JavaClass::getName)
                .toList();
        assertThat(implementations)
                .as("⚠️ v1 只有 MANUAL。要接真渠道：① 加实现 ② 改 00 §三 ③ 改 ROADMAP ④ 再改这条")
                .hasSize(1);
        assertThat(implementations.get(0)).contains("ManualPaymentProvider");
    }

    @Test
    @DisplayName("⚠️ 没有 api 包 / 没有 events 包（v1 零跨模块消费者、0 事件）")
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
                .as("本模块声明 0 事件（逾期通知走 M20 直调）")
                .isZero();
    }

    @Test
    @DisplayName("⚠️ 审计动作恰好 6 个（01 D2112）")
    void 审计动作恰好六个() {
        List<String> actions = Arrays.stream(BillingWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(BillingArchitectureTest::readConstant)
                .filter(value -> value != null && value.startsWith("billing."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .hasSize(6);
        assertThat(actions).contains("billing.payment.confirm", "billing.refund.create");
    }

    @Test
    @DisplayName("⚠️ 2157 23 条端点每条都有 @RequiresPermission，且权限点都在 4 个之内")
    void 端点权限点全覆盖() {
        List<JavaMethod> endpoints = endpoints(importModule());
        assertThat(endpoints)
                .as("⚠️ 条数不对也要红：只断言「每条都有注解」时，"
                        + "整个控制器没写（0 条）也是绿的 —— 这正是要防的那种漏")
                .hasSize(23);
        List<String> missing = endpoints.stream()
                .filter(method -> !method.isAnnotatedWith(RequiresPermission.class))
                .map(BillingArchitectureTest::describe)
                .toList();
        assertThat(missing)
                .as("这些端点没有权限点 —— 等于任何登录用户都能调")
                .isEmpty();
        // ⚠️ 拼错的权限点（billing:veiw）在运行时表现为「恒 403」，很难从现象反推。
        //    这里直接比对 05 §一 声明的 4 个。
        List<String> unknown = endpoints.stream()
                .flatMap(method -> method.getAnnotationOfType(RequiresPermission.class)
                        .value().length == 0
                        ? Stream.of("<空>")
                        : Arrays.stream(method.getAnnotationOfType(RequiresPermission.class).value()))
                .filter(code -> !KNOWN_PERMISSIONS.contains(code))
                .distinct()
                .toList();
        assertThat(unknown)
                .as("⚠️ 05 §一 只声明了 4 个点；出现别的说明拼错了或偷偷加了权限点")
                .isEmpty();
    }

    /**
     * 本模块声明的全部权限点（{@code 05} §一）。
     *
     * <p>⚠️ 与 {@code IamPermissionCatalog} 里的注册**是两处**：那边是「平台注册了什么」，
     * 这边是「本模块的端点允许用什么」。两者不一致时的现象是恒 403（或权限点永不被用）。
     */
    private static final List<String> KNOWN_PERMISSIONS = List.of(
            "billing:view", "billing:manage", "billing:invoice", "billing:payment");

    /** 端点上可能出现的映射注解（{@code DELETE} 本模块没用到，留着防止将来加了不被扫到）。 */
    private static final List<Class<? extends Annotation>> MAPPING_ANNOTATIONS = List.of(
            GetMapping.class, PostMapping.class, PatchMapping.class,
            PutMapping.class, DeleteMapping.class);

    private static List<JavaMethod> endpoints(JavaClasses classes) {
        return classes.stream()
                .filter(item -> item.getPackageName().equals(MODULE + ".adapter.input.web"))
                .flatMap(item -> item.getMethods().stream())
                .filter(method -> MAPPING_ANNOTATIONS.stream()
                        .anyMatch(method::isAnnotatedWith))
                .toList();
    }

    private static String describe(JavaMethod method) {
        return method.getOwner().getSimpleName() + "#" + method.getName();
    }

    @Test
    @DisplayName("⚠️ 2157b 动钱的 6 条端点各自绑定<b>正确的</b>权限点（岗位分离）")
    void 动钱端点绑定正确权限点() {
        JavaClasses classes = importModule();
        // ⚠️ 为什么需要这条：「每条都有注解」证明不了「注解对了」。
        //    把 confirm 的 billing:payment 误写成 billing:invoice，全部断言仍然绿 ——
        //    而后果是「出纳岗可以确认收款」（05 §1.1 的四眼原则直接失效）。
        Map<String, String> expected = Map.of(
                "BillingSubscriptionController#issue", "billing:invoice",
                "BillingInvoiceController#updateStatus", "billing:invoice",
                "BillingInvoiceController#applyCoupon", "billing:invoice",
                "BillingPaymentController#createPayment", "billing:payment",
                "BillingPaymentController#updatePayment", "billing:payment",
                "BillingPaymentController#createRefund", "billing:payment");
        Map<String, String> actual = endpoints(classes).stream()
                .filter(method -> expected.containsKey(describe(method)))
                .collect(Collectors.toMap(
                        BillingArchitectureTest::describe,
                        method -> String.join(",",
                                method.getAnnotationOfType(RequiresPermission.class).value())));
        assertThat(actual)
                .as("⚠️ 这 6 条是「动钱」的端点 —— 缺一条说明方法改名了，映射要跟着改")
                .isEqualTo(expected);
    }

    private static String readConstant(Field field) {
        try {
            return (String) field.get(null);
        } catch (IllegalAccessException inaccessible) {
            return null;
        }
    }
}
