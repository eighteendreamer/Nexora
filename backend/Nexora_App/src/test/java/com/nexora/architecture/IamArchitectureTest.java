package com.nexora.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

/**
 * Nexora_IAM 模块边界与安全架构测试。
 *
 * <p>对应实施文档 §49「Architecture」、§57「安全」与 AGENTS.md「模块边界规则」。
 *
 * <p>除常规分层约束外，本类额外把三条<strong>安全约定</strong>变成可执行规则
 * （{@code 09-test-plan.md} §4）：
 * <ol>
 *   <li>{@code api} 包的只读快照不得含密码字段；</li>
 *   <li>所有 {@code *Response} 响应类不得含密码字段；</li>
 *   <li>领域事件不得含密码字段（凭据禁止进事件）。</li>
 * </ol>
 * 「密码不进响应、不进事件」如果只靠评审约定，一旦漏掉就是凭据泄露；
 * 落成静态规则才能在每次提交时自动拦住。
 */
@AnalyzeClasses(packages = "com.nexora", importOptions = ImportOption.DoNotIncludeTests.class)
class IamArchitectureTest {

    private static final String IAM = "com.nexora.iam..";

    /**
     * 其它模块只能依赖 IAM 对外暴露的命名接口。
     *
     * <p>允许：{@code com.nexora.iam.api}（查询门面与快照）。
     * 其余（domain / application / adapter / infrastructure）一律不得引用。
     */
    @ArchTest
    static final ArchRule 其它模块只能依赖IAM的api包 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora..")
                    .and()
                    .resideOutsideOfPackage(IAM)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.iam.domain..",
                            "com.nexora.iam.application..",
                            "com.nexora.iam.adapter..",
                            "com.nexora.iam.infrastructure..");

    /**
     * 领域层不得依赖 Spring / MyBatis。
     *
     * <p>允许 {@code org.springframework.http.HttpStatus}：错误码需要表达 HTTP 语义，
     * 由平台统一的 {@code NexoraError} 契约引入，属共享词汇。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖框架 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.iam.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.stereotype..",
                            "org.springframework.context..",
                            "org.springframework.boot..",
                            "org.springframework.web..",
                            "org.springframework.transaction..",
                            "com.mybatisflex..",
                            "org.apache.ibatis..");

    /**
     * api 包不得依赖领域实体。
     *
     * <p>对外契约只能暴露快照（AGENTS.md：不直接暴露 Entity）。
     */
    @ArchTest
    static final ArchRule 对外契约不得依赖领域实体 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.iam.api..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.iam.domain.model..",
                            "com.nexora.iam.domain.repository..",
                            "com.nexora.iam.domain.service..");

    /**
     * 依赖倒置：{@code adapter} 依赖 {@code domain}，反向不成立。
     */
    @ArchTest
    static final ArchRule 领域层不得依赖适配层 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.iam.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("com.nexora.iam.adapter..");

    /**
     * Controller 不得直接依赖持久化实体或 Mapper。
     */
    @ArchTest
    static final ArchRule 控制器不得触达持久化层 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.iam.adapter.input..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.iam.adapter.output.persistence.entity..",
                            "com.nexora.iam.adapter.output.persistence.mapper..");

    /**
     * 持久化层不得依赖 Web 层。
     */
    @ArchTest
    static final ArchRule 持久化层不得依赖Web层 =
            noClasses()
                    .that()
                    .resideInAPackage("com.nexora.iam.adapter.output..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("com.nexora.iam.adapter.input..");

    /**
     * IAM 不得依赖其它业务模块的内部实现。
     *
     * <p>允许的命名接口：{@code tenant::api}、{@code tenant::events}、
     * {@code organization::api}（见 {@code 01-module-design.md} §4.1），
     * 以及 {@code system::api}（菜单目录迁至 M04 后，本模块经
     * {@code MenuCatalogFacade} 读取菜单，见 {@code Nexora_System/01-module-design.md} §2.1）。
     * 其余包（含各模块的 domain.event，除已导出的命名接口外）一律不得触碰。
     */
    @ArchTest
    static final ArchRule 不得依赖其它模块内部实现 =
            noClasses()
                    .that()
                    .resideInAPackage(IAM)
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.nexora.tenant.domain.model..",
                            "com.nexora.tenant.domain.repository..",
                            "com.nexora.tenant.domain.service..",
                            "com.nexora.tenant.application..",
                            "com.nexora.tenant.adapter..",
                            "com.nexora.tenant.infrastructure..",
                            "com.nexora.organization.domain.model..",
                            "com.nexora.organization.domain.repository..",
                            "com.nexora.organization.domain.service..",
                            "com.nexora.organization.application..",
                            "com.nexora.organization.adapter..",
                            "com.nexora.organization.infrastructure..",
                            "com.nexora.system.domain.model..",
                            "com.nexora.system.domain.repository..",
                            "com.nexora.system.domain.service..",
                            "com.nexora.system.application..",
                            "com.nexora.system.adapter..",
                            "com.nexora.system.infrastructure..");

    /**
     * 安全规则：api 包的只读快照不得含密码字段。
     *
     * <p>快照会被其它模块持有与传递，一旦带上密码散列，泄露面会扩散到整个进程。
     */
    @ArchTest
    static final ArchRule api快照不得含密码字段 =
            noFields()
                    .that()
                    .areDeclaredInClassesThat()
                    .resideInAPackage("com.nexora.iam.api..")
                    .should()
                    .haveNameMatching("(?i).*password.*");

    /**
     * 安全规则：所有响应类不得含密码字段。
     *
     * <p>请求类可以有 {@code password} / {@code newPassword}（用户输入必须接收），
     * 但<strong>响应</strong>绝不能回显任何密码材料。
     */
    @ArchTest
    static final ArchRule 响应类不得含密码字段 =
            noFields()
                    .that()
                    .areDeclaredInClassesThat()
                    .resideInAPackage(IAM)
                    .and()
                    .areDeclaredInClassesThat()
                    .haveSimpleNameEndingWith("Response")
                    .should()
                    .haveNameMatching("(?i).*password.*");

    /**
     * 安全规则：领域事件不得含密码字段。
     *
     * <p>实施文档 §57：事件会被日志与审计记录，写入即泄露。
     */
    @ArchTest
    static final ArchRule 领域事件不得含密码字段 =
            noFields()
                    .that()
                    .areDeclaredInClassesThat()
                    .resideInAPackage("com.nexora.iam.domain.event..")
                    .should()
                    .haveNameMatching("(?i).*password.*");
}
