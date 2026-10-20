package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.artifact.application.ArtifactWriteSupport;
import com.nexora.artifact.domain.repository.ArtifactStore;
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
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * M16 Nexora_Artifact 的模块专属架构规则（{@code 09-test-plan.md} §七）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M16 自己的分层纪律。
 * ⚠️ 与 M12/M13/M14/M15/M17 的同名类同源（同一手法，不是重复实现 ——
 * 每条规则的<b>对象</b>是各模块自己的类）。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class ArtifactArchitectureTest {

    private static final String MODULE = "com.nexora.artifact";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";
    private static final String API = MODULE + ".api..";

    /** 其它业务模块的<b>非 {@code api}</b> 包（排除法 —— 新增模块时自动生效）。 */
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
                            "com.nexora.report..",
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
                                            "com.nexora.report.api..",
                                            "com.nexora.ai.api..",
                                            "com.nexora.billing.api..")));

    /**
     * ⚠️⚠️ 非空守卫：分析范围里必须真的有本模块的类（包名写错 = 空匹配 = 全绿但没查）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 分析范围非空(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + "..")).size())
                .as("⚠️ 本模块的类一个都没被扫到 —— 包名写错了，所有规则都在空匹配")
                .isGreaterThan(30);
        assertThat(classes.get(ArtifactWriteSupport.class))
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
                    .because("领域层是纯 Java（值对象 / 双向载荷校验都可直测，01 D201）");

    /**
     * ⚠️ 领域层不得依赖 Spring 容器。
     *
     * <p>⚠️ 只禁 {@code stereotype} / {@code context} / {@code transaction}：
     * {@code ArtifactErrorCode} 用 {@code HttpStatus} 表达 HTTP 状态
     * （纯数据，与 M12–M15 同一取舍）。
     */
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
                    .because("领域层是纯函数（过期派生 / 载荷双向校验都可直测）");

    /**
     * ⚠️ 不得依赖其它模块的非 {@code api} 包。
     *
     * <p>本模块<b>只</b>允许 {@code com.nexora.storage.api}（M19）与
     * {@code com.nexora.cicd.api}（M14）—— 其余一律违规。
     */
    @ArchTest
    static final ArchRule 不得依赖其它模块的非api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包)
                    .because("跨模块只能走 api / 事件 / 适配器（AGENTS.md 模块边界规则）");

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
     * ⚠️⚠️ <b>本模块没有 {@code api} 包</b>（{@code 01} D212 —— v1 无跨模块消费者）。
     *
     * <p>不预先声明一个没有调用方的对外契约（{@code MEMORY.md} 2.18：
     * 零调用方的契约无法被边界测试验证）。M15 只把 {@code artifactRef} 当字符串存。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 没有api包(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(API)).size())
                .as("⚠️ 本模块声明 0 个跨模块契约 —— api 包不该存在（D212）")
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
     * ⚠️⚠️ <b>制品仓储上没有 update</b>（制品不可变的形状保证）。
     *
     * <p>{@code 01} D205：登记后不可改，要改就发新版本。
     * 这不是「服务层记得别调」，而是<b>接口上就没有那个方法</b>
     * （{@code MEMORY.md} 1.8④：形状保证比自觉可靠）。
     */
    @Test
    @DisplayName("⚠️ 制品仓储无 update（不可变的形状保证 —— 只有 markDeleted）")
    void 制品仓储没有修改路径() {
        List<String> names = Arrays.stream(ArtifactStore.class.getDeclaredMethods())
                .map(Method::getName)
                .toList();
        assertThat(names)
                .as("制品不可变（D205）—— 仓储不得出现 update / save / replace")
                .doesNotContain("update", "updateWithVersion", "save", "replace", "delete", "deleteById");
        assertThat(names)
                .as("唯一会变的 status 用条件更新表达")
                .contains("markDeleted");
        assertThat(names.size()).as("非空守卫：接口被搬走时防止空匹配").isGreaterThanOrEqualTo(5);
    }

    /**
     * ⚠️ 审计动作<b>恰好 5 个</b>（{@code 01} D210）。
     *
     * <p>数量守卫的价值：它逼你解释「为什么是 5 而不是 4 / 6」——
     * M15 就是因为这条守卫发现设计稿漏了「删目标」与「取消发布」（8 → 10）。
     */
    @Test
    @DisplayName("⚠️ 审计动作恰好 5 个（D210 —— 改数字必须先改 01）")
    void 审计动作恰好五个() {
        List<String> actions = Arrays.stream(ArtifactWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(ArtifactArchitectureTest::readConstant)
                .filter(value -> value != null && value.startsWith("artifact."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .containsExactly(
                        "artifact.delete",
                        "artifact.download-issued",
                        "artifact.purge",
                        "artifact.register",
                        "artifact.repository.save");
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
