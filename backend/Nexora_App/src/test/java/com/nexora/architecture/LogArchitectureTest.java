package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.log.domain.port.LogReadPort;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;

/**
 * M13 Nexora_Log 的模块专属架构规则（{@code 09-test-plan.md} §五）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M13 自己的分层纪律。
 * ⚠️ 与 M12 的 {@code MonitorArchitectureTest} 同源（同一手法，不是重复实现——
 * 每条规则的<strong>对象</strong>是各模块自己的类）。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class LogArchitectureTest {

    private static final String MODULE = "com.nexora.log";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";

    /**
     * 其它业务模块的<strong>非 {@code api}</strong> 包（排除法 —— 新增模块时自动生效）。
     */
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
                            "com.nexora.monitor..")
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
                                            "com.nexora.monitor.api..")));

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
        assertThat(classes.get(LogReadPort.class))
                .as("⚠️ 端口类型必须在分析范围里（否则下面的规则是空匹配）")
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
                    .because("依赖反转后「把存储从 Loki 换掉」就不再是局部改动");

    /**
     * ⚠️⚠️ 领域层<strong>不得知道 HTTP 客户端存在</strong>（{@code 01} D2/D105 的落点）。
     *
     * <p>{@code LogIngestPort} / {@code LogSearchPort} 是端口，实现（{@code java.net.http}）在
     * {@code adapter/output/loki}。一旦领域 import 了 {@code java.net.http}，
     * 「领域层不知道 Loki 长什么样」就只是文档里的一句话。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖HTTP客户端 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("java.net.http..")
                    .because("出站是适配器的职责 —— 领域层只描述「要推/要查什么」");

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
     * ⚠️ 领域层不得依赖 Spring 容器（领域服务全是纯函数 —— {@code 01} §一）。
     *
     * <p>⚠️ 只禁 {@code stereotype} / {@code context}：{@code LogErrorCode} 用
     * {@code HttpStatus} 表达 HTTP 状态，那是纯数据（与 M12 同一取舍）。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖Spring容器 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..", "org.springframework.context..")
                    .because("领域服务是纯函数 —— 被容器托管之后它们会开始被注入依赖");

    /**
     * ⚠️⚠️ <strong>本模块没有 {@code events} 包</strong>（0 事件 —— {@code 06} 契约逐条核过）。
     *
     * <p>「不发没人听的事件」：六个候选逐个核对全部不成立。发一个空转的事件
     * 会固定一个没有需求的方向（M12 的教训）。
     *
     * @param classes 被分析的类
     */
    @ArchTest
    static void 没有events包(JavaClasses classes) {
        assertThat(classes.that(JavaClass.Predicates.resideInAPackage(MODULE + ".events..")).size())
                .as("⚠️ 本模块声明 0 事件 —— events 包不该存在（发了也没人听）")
                .isZero();
    }
}
