package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementAccessPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * 写路径授权：<strong>M02 不可用时必须是 503，而不是 403「角色不足」</strong>。
 *
 * <p><strong>守的缺陷（真实存在于本轮修复前）</strong>：
 * {@code RequirementAccessGuard#actorOf} 用<strong>读路径</strong>的
 * {@code findEmployeeByUserIdQuietly} 解析「当前用户是哪个员工」。
 * M02 运行期故障时它降级为空 → 项目角色退化为 {@code NONE} →
 * {@code requireAtLeast(NONE, MEMBER)} 抛 {@code REQUIREMENT_PROJECT_ROLE_INSUFFICIENT}（403）。
 *
 * <p>这与契约 {@code 04-api-contract.md} §1.7.2 直接冲突：M02 在<strong>写</strong>路径
 * 不可用时约定返回 {@code REQUIREMENT_ORGANIZATION_UNAVAILABLE}（503）。
 * 更要紧的是<strong>它把用户引向了错误的方向</strong>——403 让用户以为
 * 「我没有权限，去找管理员加角色」，而真相是「组织模块挂了，谁都得等」。
 *
 * <p><strong>D63 的真实边界</strong>：契约说「更新需求基本信息时 M02 不可用放行」，
 * 但那条放行只针对<strong>负责人在职校验</strong>。项目角色解析是另一条依赖：
 * 拿不到「我是谁」就<strong>无法</strong>判定角色，此时既不能放行（会变成越权），
 * 也不该谎报 403。本类钉住的是后者。
 *
 * <p>同时钉住三个<strong>不该被误伤</strong>的分支：
 * ① 治理者（数据范围 {@code ALL}）不需要项目角色 → M02 挂了照常放行；
 * ② 无项目草稿的角色来自 {@code created_by}（账号标识）→ 不需要 M02；
 * ③ 员工<strong>没有档案</strong>（门面返回空 {@code Optional}，不抛异常）→ 仍是 403，
 * 那不是「模块挂了」而是「这个人确实不是项目成员」。
 */
class RequirementAccessGuardDependencyFailureTest {

    private static final long TENANT_ID = 7L;
    private static final long PROJECT_ID = 5L;
    private static final long REQUIREMENT_ID = 100L;
    private static final String OPERATOR = "42";

    /** 守卫从服务端上下文取租户，测试里显式注入并在结束时清理。 */
    @BeforeEach
    void bindTenant() {
        TenantContext.set(String.valueOf(TENANT_ID));
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    /** 造一条属于 {@value #PROJECT_ID} 的已持久化需求。 */
    private static Requirement requirementInProject() {
        return Requirement.createDraft(
                        TENANT_ID,
                        new RequirementCode("REQ1"),
                        new RequirementTitle("登录页文案调整"),
                        null,
                        RequirementType.STORY,
                        null,
                        PROJECT_ID,
                        null,
                        0,
                        null,
                        null,
                        OPERATOR,
                        null)
                .withPersistedIdentity(REQUIREMENT_ID, RequirementPath.root(REQUIREMENT_ID));
    }

    /** 造一条<strong>无项目</strong>的草稿需求（角色只能来自 {@code created_by}）。 */
    private static Requirement draftWithoutProject() {
        return Requirement.createDraft(
                        TENANT_ID,
                        new RequirementCode("REQ2"),
                        new RequirementTitle("还没想好放哪个项目"),
                        null,
                        RequirementType.STORY,
                        null,
                        null,
                        null,
                        0,
                        null,
                        null,
                        OPERATOR,
                        null)
                .withPersistedIdentity(REQUIREMENT_ID, RequirementPath.root(REQUIREMENT_ID));
    }

    /**
     * 组装守卫。
     *
     * @param requirement    仓储要返回的需求
     * @param visible        可见范围（决定是不是治理者）
     * @param organization   M02 门面
     * @return 守卫
     */
    private static RequirementAccessGuard guard(
            Requirement requirement,
            VisibleProjects visible,
            OrganizationQueryFacade organization) {
        ProjectQueryFacade queryFacade = mock(ProjectQueryFacade.class);
        when(queryFacade.isProjectWritable(anyLong(), anyLong())).thenReturn(true);
        when(queryFacade.projectRoleOf(anyLong(), anyLong(), anyLong()))
                .thenReturn(Optional.of("MEMBER"));
        ProjectVisibilityFacade visibilityFacade = mock(ProjectVisibilityFacade.class);
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), any(Integer.class)))
                .thenReturn(visible);

        RequirementRepository repository = mock(RequirementRepository.class);
        when(repository.findByIdVisible(anyLong(), anyLong(), any()))
                .thenReturn(Optional.of(requirement));

        CurrentOperatorResolver operatorResolver = mock(CurrentOperatorResolver.class);
        when(operatorResolver.resolve()).thenReturn(OPERATOR);

        RequirementSettings settings = mock(RequirementSettings.class);
        when(settings.visibleProjectLimit(anyLong())).thenReturn(100);

        return new RequirementAccessGuard(
                repository,
                new ProjectFacadeAdapter(provider(queryFacade), provider(visibilityFacade)),
                new OrganizationFacadeAdapter(provider(organization)),
                new SystemFacadeAdapter(provider(null), provider(null), provider(null)),
                operatorResolver,
                new RequirementAccessPolicy(),
                settings);
    }

    private static VisibleProjects limitedToProject() {
        return new VisibleProjects(false, List.of(PROJECT_ID), false);
    }

    @Test
    void 非治理者在M02运行期失败时得到503而不是403角色不足() {
        OrganizationQueryFacade organization = mock(OrganizationQueryFacade.class);
        when(organization.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        RequirementAccessGuard guard = guard(
                requirementInProject(), limitedToProject(), organization);

        assertThatThrownBy(() -> guard.requireWritableRequirement(
                REQUIREMENT_ID, ProjectRole.MEMBER))
                .as("M02 挂了是「依赖不可用」，不是「你没权限」——403 会让用户去找管理员加角色")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }

    @Test
    void 治理者在M02运行期失败时仍可写因为治理者不需要项目角色() {
        OrganizationQueryFacade organization = mock(OrganizationQueryFacade.class);
        when(organization.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        RequirementAccessGuard guard = guard(
                requirementInProject(), VisibleProjects.all(), organization);

        assertThatCode(() -> guard.requireWritableRequirement(
                REQUIREMENT_ID, ProjectRole.MEMBER))
                .as("数据范围为 ALL 的用户在项目内等同 OWNER，M02 挂了不该把他一起挡在门外")
                .doesNotThrowAnyException();
    }

    @Test
    void 无项目草稿的创建者在M02运行期失败时仍可写因为角色来自createdBy() {
        OrganizationQueryFacade organization = mock(OrganizationQueryFacade.class);
        when(organization.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        RequirementAccessGuard guard = guard(
                draftWithoutProject(), VisibleProjects.none(), organization);

        assertThatCode(() -> guard.requireWritableRequirement(
                REQUIREMENT_ID, ProjectRole.MEMBER))
                .as("无项目草稿的角色由 created_by 决定，不需要 M02 也能判定")
                .doesNotThrowAnyException();
    }

    @Test
    void 员工没有档案时仍是403因为那不是模块故障() {
        OrganizationQueryFacade organization = mock(OrganizationQueryFacade.class);
        when(organization.findEmployeeByUserId(anyLong(), anyString()))
                .thenReturn(Optional.empty());

        RequirementAccessGuard guard = guard(
                requirementInProject(), limitedToProject(), organization);

        assertThatThrownBy(() -> guard.requireWritableRequirement(
                REQUIREMENT_ID, ProjectRole.MEMBER))
                .as("查得到答案（此人无员工档案、不是项目成员）就该报 403，不能升格成 503")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(
                                        RequirementErrorCode.REQUIREMENT_PROJECT_ROLE_INSUFFICIENT));
    }
}
