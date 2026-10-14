package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.cicd.api.CiRunFacade;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * M14 Nexora_CICD 的模块专属架构规则（{@code 09-test-plan.md} §五 用例 1301–1312）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M14 自己的分层纪律。
 * ⚠️ 与 M12/M13/M17 的同名类同源（同一手法，不是重复实现——每条规则的<strong>对象</strong>
 * 是各模块自己的类）。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class CicdArchitectureTest {

    private static final String MODULE = "com.nexora.cicd";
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
                            "com.nexora.report..",
                            "com.nexora.artifact..",
                            "com.nexora.deployment..",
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
                                            "com.nexora.report.api..",
                                            "com.nexora.artifact.api..",
                                            "com.nexora.deployment.api..",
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
                .isGreaterThan(50);
        assertThat(classes.get(CiRunFacade.class))
                .as("⚠️ 门面类型必须在分析范围里（否则下面的规则是空匹配）")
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
                    .because("依赖反转后「换一个通道适配器」就不再是局部改动（01 D101）");

    /**
     * ⚠️ 领域层不得依赖 Spring 容器（领域服务全是纯函数——{@code 01} §一）。
     *
     * <p>⚠️ 只禁 {@code stereotype} / {@code context} / {@code transaction}：
     * {@code CiErrorCode} 用 {@code HttpStatus} 表达 HTTP 状态（纯数据，与 M12/M13/M17 同一取舍）。
     * <p>⚠️ 这也是「{@code CronExpression} 的 Spring 语法校验放在应用层（{@code CronGrammar}）」
     * 的原因——领域层 import 不了 Spring 的 {@code CronExpression}。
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
                    .because("领域服务是纯函数（解析器 / 组装器 / 脱敏器都可直测）");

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
     * ⚠️⚠️ {@code api} 包必须**自包含**（调用方不碰 domain/application/…）。
     *
     * <p>{@code RunResultSnapshot} 只引用 JDK 类型、{@code CiRunFacade} 只引用自己的快照——
     * 一旦它 import 了本模块的 domain 类型，调用方就被拖进了领域的版本漂移（D112）。
     */
    @ArchTest
    static final ArchRule api包必须自包含 =
            noClasses()
                    .that()
                    .resideInAPackage(API)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(DOMAIN, APPLICATION, ADAPTER, INFRASTRUCTURE)
                    .because("对外契约不得把内部模型拖出去（D112 的形状自包含）");

    /**
     * ⚠️⚠️ **本模块没有 {@code events} 包**（0 事件——{@code 06} 契约逐条核过）。
     *
     * <p>「不发没人听的事件」：候选逐个核对全部不成立（审计走 Core 端口、失败通知走 M20 的
     * {@code sendByEvent}、将来 M15/M16 走 {@code api}）。发一个空转的事件会固定一个没有需求的方向。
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
     * ⚠️ **append-only 仓储**：修订与日志段的接口上不存在 update / delete-by-id
     * （{@code 02} §六——「段只追加」不能只靠服务层自觉）。
     *
     * <p>⚠️ {@code deleteCreatedBefore}（保留期滚动删除）是**设计内**的——它按时间界删，
     * 不是「改某一条」。
     */
    @Test
    @DisplayName("⚠️ 1309：修订 / 日志段仓储无 update / delete-by-id（append-only 的形状保证）")
    void 追加型仓储没有修改路径() {
        for (Class<?> repository : List.of(PipelineRevisionRepository.class, CiRunLogRepository.class)) {
            Method[] methods = repository.getDeclaredMethods();
            assertThat(Arrays.stream(methods).map(Method::getName).toList())
                    .as("%s 是 append-only：不得有 update / delete-by-id（保留期删除走 deleteCreatedBefore）",
                            repository.getSimpleName())
                    .doesNotContain("update", "updateWithVersion", "delete", "deleteById", "save", "remove");
            assertThat(methods.length)
                    .as("非空守卫：接口被搬走时防止空匹配")
                    .isGreaterThanOrEqualTo(3);
        }
    }

    /**
     * ⚠️⚠️ {@code api} 的**声明面恰好** = {@code CiRunFacade} + {@code RunResultSnapshot}
     * （{@code 01} D112：M15/M16 的将来入口只有这一对）。
     *
     * <p>「零调用方的对外契约」无法被边界测试验证（{@code MEMORY.md} 2.18）——因此这里
     * **直接检查声明本身**，多一个类型就红。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void api声明面恰好两个类型(JavaClasses classes) {
        List<String> 声明面 =
                classes.that(JavaClass.Predicates.resideInAPackage(API)).stream()
                        .map(JavaClass::getSimpleName)
                        .filter(name -> !name.equals("package-info"))
                        .sorted()
                        .toList();
        assertThat(声明面)
                .as("⚠️ api 是跨模块契约 —— 多一个类型就是多一份对外承诺（D112）")
                .containsExactly("CiRunFacade", "RunResultSnapshot");
    }
}
