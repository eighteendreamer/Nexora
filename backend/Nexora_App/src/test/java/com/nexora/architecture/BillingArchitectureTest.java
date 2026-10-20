package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.billing.application.BillingWriteSupport;
import com.nexora.billing.domain.port.PaymentProvider;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
                        .filter(item -> item.getPackageName().startsWith(MODULE + ".events"))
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

    private static String readConstant(Field field) {
        try {
            return (String) field.get(null);
        } catch (IllegalAccessException inaccessible) {
            return null;
        }
    }
}
