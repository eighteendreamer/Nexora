package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.deployment.application.DeployWriteSupport;
import com.nexora.deployment.domain.repository.DeploymentStepRepository;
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
 * M15 Nexora_Deployment 的模块专属架构规则（{@code 09-test-plan.md} §五）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M15 自己的分层纪律。
 * ⚠️ 与 M12/M13/M14/M17 的同名类同源（同一手法，不是重复实现 ——
 * 每条规则的<strong>对象</strong>是各模块自己的类）。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class DeploymentArchitectureTest {

    private static final String MODULE = "com.nexora.deployment";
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
                            "com.nexora.report..",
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
                                            "com.nexora.report.api..",
                                            "com.nexora.artifact.api..",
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
        assertThat(classes.get(DeployWriteSupport.class))
                .as("⚠️ 审计常量类必须在分析范围里（否则「审计动作恰好 10 个」是空匹配）")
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
                    .because("依赖反转后「换一个执行通道」就不再是局部改动（01 D201）");

    /**
     * ⚠️ 领域层不得依赖 Spring 容器（值对象 / 状态机 / 命令组装都是纯 Java）。
     *
     * <p>⚠️ 只禁 {@code stereotype} / {@code context} / {@code transaction}：
     * {@code DeployErrorCode} 用 {@code HttpStatus} 表达 HTTP 状态
     * （纯数据，与 M12/M13/M14/M17 同一取舍）。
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
                    .because("领域层是纯函数（状态机 / 命令组装都可直测）");

    /** ⚠️ 不得依赖其它模块的非 {@code api} 包。 */
    @ArchTest
    static final ArchRule 不得依赖其它模块的非api包 =
            noClasses()
                    .that()
                    .resideInAPackage(MODULE + "..")
                    .should()
                    .dependOnClassesThat(其它模块的非api包)
                    .because("跨模块只能走 api / 事件 / 适配器");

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
     * ⚠️⚠️ **本模块没有 {@code api} 包**（{@code 01} D213 —— v1 无跨模块消费者）。
     *
     * <p>不预先声明一个没有调用方的对外契约（{@code MEMORY.md} 2.18：
     * 零调用方的契约无法被边界测试验证）。将来 M16 若需要，先有调用方再建包。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 没有api包(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(API)).size())
                .as("⚠️ 本模块声明 0 个跨模块契约 —— api 包不该存在（D213）")
                .isZero();
    }

    /**
     * ⚠️ **本模块没有 {@code events} 包**（0 事件 —— {@code 06} 契约逐条核过）。
     *
     * <p>候选（发布成功 / 失败）的订阅方要么不存在、要么走 M20 的 {@code sendByEvent}
     * 与 M05 的审计端口 —— 「模型说这是事实」不等于「要发事件」。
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
     * ⚠️ **append-only 仓储**：部署历史接口上不存在 update / delete-by-id。
     *
     * <p>「部署历史」一旦可改，它就不再是审计材料 —— 这是<strong>形状保证</strong>，
     * 不是服务层的自觉（照 M14 的 {@code PipelineRevisionRepository} 同款）。
     */
    @Test
    @DisplayName("⚠️ 部署历史仓储无 update / delete（append-only 的形状保证）")
    void 追加型仓储没有修改路径() {
        Method[] methods = DeploymentStepRepository.class.getDeclaredMethods();
        assertThat(Arrays.stream(methods).map(Method::getName).toList())
                .as("DeploymentStepRepository 是 append-only：不得有 update / delete / save")
                .doesNotContain("update", "updateWithVersion", "delete", "deleteById", "save", "remove");
        assertThat(methods.length)
                .as("非空守卫：接口被搬走时防止空匹配")
                .isGreaterThanOrEqualTo(2);
    }

    /**
     * ⚠️ 审计动作<strong>恰好 10 个</strong>（{@code 01} D214 —— 实现期从 8 补到 10）。
     *
     * <p>⚠️ 设计稿原本写「恰好 8 个」，漏了「删除目标」与「取消发布」——
     * 两者都是要能查的动作（「谁把这条待发的生产变更撤了」与「谁发起的」同等重要）。
     * 数量守卫的价值就在这里：<strong>它逼你解释「为什么是 10 而不是 8」</strong>。
     */
    @Test
    @DisplayName("⚠️ 审计动作恰好 10 个（D214 —— 改数字必须先改 01）")
    void 审计动作恰好十个() {
        List<String> actions = Arrays.stream(DeployWriteSupport.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(DeploymentArchitectureTest::readConstant)
                .filter(value -> value != null && value.startsWith("deployment."))
                .sorted()
                .toList();
        assertThat(actions)
                .as("⚠️ 审计动作是合规核对的主维度 —— 多一个少一个都要有理由")
                .containsExactly(
                        "deployment.environment.save",
                        "deployment.release.approve",
                        "deployment.release.cancel",
                        "deployment.release.create",
                        "deployment.release.execute",
                        "deployment.release.reject",
                        "deployment.release.rollback",
                        "deployment.step.dangerous-command",
                        "deployment.target.delete",
                        "deployment.target.save");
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
