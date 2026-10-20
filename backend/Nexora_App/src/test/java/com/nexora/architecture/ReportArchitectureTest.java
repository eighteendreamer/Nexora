package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.report.application.ReportWriteSupport;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * M18 Nexora_Report 的模块专属架构规则（{@code 09} §三）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M18 自己的分层纪律。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class ReportArchitectureTest {

    private static final String MODULE = "com.nexora.report";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";
    private static final String API = MODULE + ".api..";

    /** 其它业务模块的**非 {@code api}** 包（排除法 —— 新增模块时自动生效）。 */
    private static final DescribedPredicate<JavaClass> 其它模块的非api包 =
            JavaClass.Predicates.resideInAnyPackage(
                            "com.nexora.server..",
                            "com.nexora.resource..",
                            "com.nexora.project..",
                            "com.nexora.requirement..",
                            "com.nexora.task..",
                            "com.nexora.testcase..",
                            "com.nexora.organization..",
                            "com.nexora.system..",
                            "com.nexora.iam..",
                            "com.nexora.audit..",
                            "com.nexora.tenant..",
                            "com.nexora.notification..",
                            "com.nexora.storage..",
                            "com.nexora.monitor..",
                            "com.nexora.log..",
                            "com.nexora.database..",
                            "com.nexora.cicd..",
                            "com.nexora.deployment..",
                            "com.nexora.artifact..",
                            "com.nexora.ai..",
                            "com.nexora.billing..")
                    .and(
                            DescribedPredicate.not(
                                    JavaClass.Predicates.resideInAnyPackage(
                                            "com.nexora.server.api..",
                                            "com.nexora.resource.api..",
                                            "com.nexora.project.api..",
                                            "com.nexora.requirement.api..",
                                            "com.nexora.task.api..",
                                            "com.nexora.testcase.api..",
                                            "com.nexora.organization.api..",
                                            "com.nexora.system.api..",
                                            "com.nexora.iam.api..",
                                            "com.nexora.audit.api..",
                                            "com.nexora.tenant.api..",
                                            "com.nexora.notification.api..",
                                            "com.nexora.storage.api..",
                                            "com.nexora.monitor.api..",
                                            "com.nexora.log.api..",
                                            "com.nexora.database.api..",
                                            "com.nexora.cicd.api..",
                                            "com.nexora.deployment.api..",
                                            "com.nexora.artifact.api..",
                                            "com.nexora.ai.api..",
                                            "com.nexora.billing.api..")));

    /**
     * ⚠️⚠️ 非空守卫：分析范围里必须真的有本模块的类。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 分析范围非空(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + "..")).size())
                .as("⚠️ 本模块的类一个都没被扫到 —— 包名写错了，所有规则都在空匹配")
                .isGreaterThan(25);
        assertThat(classes.get(ReportWriteSupport.class))
                .as("⚠️ 审计常量类必须在分析范围里（否则「审计动作恰好 5 个」是空匹配）")
                .isNotNull();
    }

    /** ⚠️ 领域层不得依赖应用层 / 适配器层 / 基础设施层。 */
    @ArchTest
    static final ArchRule 领域层不得依赖外层 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE)
                    .because("聚合引擎与参数替换都是纯函数（可直测，01 D1802）");

    /** ⚠️ 领域层不得依赖 Spring 容器（{@code HttpStatus} 例外，与 M12–M16 同一取舍）。 */
    @ArchTest
    static final ArchRule 领域层不得依赖Spring容器 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..",
                            "org.springframework.context..",
                            "org.springframework.transaction..")
                    .because("领域层是纯函数（聚合 / 参数替换都可直测）");

    /** ⚠️ 不得依赖其它模块的非 {@code api} 包（只允许 {@code database.api} / {@code system.api}）。 */
    @ArchTest
    static final ArchRule 不得依赖其它模块的非api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包)
                    .because("跨模块只能走 api / 事件 / 适配器（AGENTS.md）");

    /** ⚠️ 控制器必须在 {@code adapter.input.web} 下。 */
    @ArchTest
    static final ArchRule 控制器必须在web包下 =
            classes()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .and()
                    .haveSimpleNameEndingWith("Controller")
                    .should()
                    .resideInAPackage(MODULE + ".adapter.input.web..")
                    .because("输入适配器只有一处");

    /**
     * ⚠️ <b>本模块没有 {@code api} 包</b>（{@code 01} D1801 —— v1 零跨模块消费者）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 没有api包(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(API)).size())
                .as("⚠️ 本模块声明 0 个跨模块契约 —— api 包不该存在")
                .isZero();
    }

    /**
     * ⚠️ <b>本模块没有 {@code events} 包</b>（0 事件 —— {@code 06} 逐条核过）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 没有events包(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + ".events..")).size())
                .as("⚠️ 本模块声明 0 事件 —— events 包不该存在（发了也没人听）")
                .isZero();
    }

    /**
     * ⚠️⚠️ <b>每一条端点都必须带 {@code @RequiresPermission}</b>。
     *
     * <p>这是本模块新增的一条（{@code 09} 用例 1874）：M17 的教训是「权限点没有端点落点 = 死配置」，
     * 而**反向更严重** —— 端点没有权限点 = 裸奔，且**不会报错**。
     *
     * <p>⚠️ 扫的是 {@code adapter.input.web} 下所有 {@code *Controller} 的**所有公有方法**
     * （不只看 {@code @GetMapping} 之类 —— 那样漏一个注解就漏检）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 每条端点都有权限点(JavaClasses classes) {
        List<String> missing = new ArrayList<>();
        for (JavaClass controller : classes.that(
                JavaClass.Predicates.resideInAPackage(MODULE + ".adapter.input.web.."))) {
            if (!controller.getSimpleName().endsWith("Controller")) {
                continue;
            }
            for (Method method : controller.reflect().getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers()) || method.isSynthetic()) {
                    continue;
                }
                boolean annotated = Arrays.stream(method.getAnnotations())
                        .anyMatch(annotation -> annotation.annotationType().getSimpleName()
                                .equals("RequiresPermission"));
                if (!annotated) {
                    missing.add(controller.getSimpleName() + "#" + method.getName());
                }
            }
        }
        assertThat(missing)
                .as("⚠️ 以下端点上没有 @RequiresPermission —— 无权限的人也能调（裸奔）")
                .isEmpty();
    }

    /**
     * ⚠️ 审计动作<b>恰好 5 个</b>（{@code 01} D1811）。
     */
    @Test
    @DisplayName("⚠️ 审计动作恰好 5 个（D1811 —— 改数字必须先改 01）")
    void 审计动作恰好五个() {
        List<String> actions = Arrays.stream(ReportWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(ReportArchitectureTest::readConstant)
                .filter(value -> value != null && value.startsWith("report."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .containsExactly(
                        "report.chart.save",
                        "report.dashboard.save",
                        "report.data.export",
                        "report.dataset.delete",
                        "report.dataset.save");
    }

    /**
     * ⚠️⚠️ <b>图表没有 {@code changeDataset}</b>（换数据集 = 换全部语义 —— {@code 02} §3.4）。
     *
     * <p>形状保证比「服务层记得别调」可靠（{@code MEMORY.md} 1.8④）。
     */
    @Test
    @DisplayName("⚠️ 图表无 changeDataset（形状保证）")
    void 图表不能换数据集() {
        List<String> names = Arrays.stream(com.nexora.report.domain.model.Chart.class
                        .getDeclaredMethods())
                .map(Method::getName)
                .toList();
        assertThat(names)
                .as("换数据集 = 换图表的全部语义（列都变了）—— 要换就新建")
                .doesNotContain("changeDataset", "setDatasetId");
    }

    /** 读一个 {@code static final String} 常量（反射失败返回 null —— 由断言暴露）。 */
    private static String readConstant(Field field) {
        try {
            return (String) field.get(null);
        } catch (IllegalAccessException inaccessible) {
            return null;
        }
    }
}
