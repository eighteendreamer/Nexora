package com.nexora.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * M17 Nexora_Database 的模块专属架构规则（{@code 09-test-plan.md} §五 用例 1006–1016）。
 *
 * <p>{@link ModuleArchitectureTest} 覆盖全平台通用规则；本类补 M17 自己的分层纪律。
 * ⚠️ 与 M12/M13 的同名类同源（同一手法，不是重复实现——每条规则的<strong>对象</strong>
 * 是各模块自己的类）。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
@Tag("architecture")
class DatabaseArchitectureTest {

    private static final String MODULE = "com.nexora.database";
    private static final String DOMAIN = MODULE + ".domain..";
    private static final String APPLICATION = MODULE + ".application..";
    private static final String ADAPTER = MODULE + ".adapter..";
    private static final String INFRASTRUCTURE = MODULE + ".infrastructure..";
    private static final String API = MODULE + ".api..";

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
                            "com.nexora.monitor..",
                            "com.nexora.log..")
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
                                            "com.nexora.log.api..")));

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
        assertThat(classes.get(DatabaseAccessPort.class))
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
                    .because("依赖反转后「换一个 JDBC 适配器」就不再是局部改动（01 D102）");

    /** JDBC 连接类（精确类名 + 驱动/扩展包 —— 谓词组合避免多次 orShould 的语法歧义）。 */
    private static final DescribedPredicate<JavaClass> JDBC连接类 =
            JavaClass.Predicates.belongToAnyOf(
                            java.sql.Connection.class, java.sql.Statement.class, java.sql.DriverManager.class)
                    .or(JavaClass.Predicates.resideInAnyPackage("javax.sql..", "org.postgresql..", "org.mariadb.."));

    /**
     * ⚠️⚠️ 领域层<strong>不得依赖 JDBC 连接类</strong>（{@code 01} D101 的落点）。
     *
     * <p>{@code DatabaseAccessPort} 是端口，实现（{@code java.sql.Connection} / 驱动）在
     * {@code adapter/output/jdbc}。一旦领域层 import 了连接类，
     * 「领域层不碰 JDBC」就只是文档里的一句话。
     *
     * <p>⚠️ 只禁<strong>连接类</strong>：{@code java.sql.Types} 是纯数据常量
     * （{@code ColumnKind.ofJdbcType} 用它），与 {@code HttpStatus} 同一取舍。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖JDBC连接类 =
            noClasses()
                    .that()
                    .resideInAPackage(DOMAIN)
                    .should()
                    .dependOnClassesThat(JDBC连接类)
                    .because("连目标库是适配器的职责 —— 领域层只描述「要执行什么」");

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
     * <p>⚠️ 只禁 {@code stereotype} / {@code context}：{@code DatabaseErrorCode} 用
     * {@code HttpStatus} 表达 HTTP 状态，那是纯数据（与 M12/M13 同一取舍）。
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
                    .because("领域服务是纯函数（检查器尤其 —— 无状态、可直测）");

    /**
     * ⚠️⚠️ {@code api} 包必须<strong>自包含</strong>（调用方不碰 domain/application/…）。
     *
     * <p>api 是跨模块契约：{@code QueryResultSnapshot} 只引用 JDK 类型、
     * {@code DatabaseQueryFacade} 只引用自己的快照 —— 一旦它 import 了本模块的
     * domain 类型，调用方就被拖进了领域的版本漂移（快照的「自包含」理由）。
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
     * ⚠️⚠️ <strong>本模块没有 {@code events} 包</strong>（0 事件 —— {@code 06} 契约逐条核过）。
     *
     * <p>「不发没人听的事件」：六个候选逐个核对全部不成立（审计走端口、M18 走 api、
     * §43 的 AI 输入清单逐字没有数据库）。发一个空转的事件会固定一个没有需求的方向。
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
     * ⚠️ 查询历史仓储 <strong>append-only</strong>：接口上不存在 update / delete-by-id
     * （{@code 02} §5.3 —— 「历史不可改」不能只靠服务层自觉）。
     */
    @Test
    @DisplayName("⚠️ 1016：QueryHistoryRepository 无 update / delete-by-id（append-only 的形状保证）")
    void 历史仓储没有修改路径() {
        Method[] methods = QueryHistoryRepository.class.getDeclaredMethods();
        assertThat(Arrays.stream(methods).map(Method::getName).toList())
                .as("历史是 append-only：只有 append / findPage / count / deleteBefore / findDistinctTenantIds")
                .doesNotContain("update", "updateWithVersion", "delete", "deleteById", "save", "remove");
        // 非空守卫：方法至少要数出来（接口被搬走时防止空匹配）
        assertThat(methods.length).isGreaterThanOrEqualTo(5);
    }
}
