package com.nexora.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectLifecyclePolicy;
import com.nexora.project.domain.service.ProjectMembershipPolicy;
import com.nexora.project.domain.service.ProjectVisibilityResolver;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 项目访问守卫「员工不可加入项目」文案的回归测试（O-22）。
 *
 * <p><strong>为什么单独测这条消息</strong>：判定用的是 {@code employee.active()} 布尔，
 * 而「非在职」有三种原因（{@code PENDING} / {@code RESIGNED} / {@code DISABLED}）。
 * 若文案只列「离职 / 禁用」，最常见的「待入职」会被误报——排查方向被引偏，
 * 且<strong>不会有任何测试失败</strong>。因此这里逐状态断言消息内容，
 * 防止文案被改回「已离职或已禁用」。
 */
class ProjectAccessGuardTest {

    private static final long TENANT_ID = 1L;
    private static final long EMPLOYEE_ID = 1L;

    private final OrganizationFacadeAdapter organizationAdapter =
            mock(OrganizationFacadeAdapter.class);

    private final ProjectAccessGuard guard = new ProjectAccessGuard(
            mock(ProjectRepository.class),
            mock(ProjectMemberRepository.class),
            providerOf(null),
            mock(CurrentOperatorResolver.class),
            organizationAdapter,
            mock(ProjectVisibilityResolver.class),
            new ProjectMembershipPolicy(),
            new ProjectLifecyclePolicy());

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<IamQueryFacade> providerOf(IamQueryFacade facade) {
        ObjectProvider<IamQueryFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        return provider;
    }

    private static EmployeeSnapshot employee(String status) {
        return new EmployeeSnapshot(
                EMPLOYEE_ID, TENANT_ID, 7L, "9", "E001", "张三",
                null, null, null, status, "ACTIVE".equals(status), null, null, null, null);
    }

    private void stubEmployee(String status) {
        TenantContext.set(String.valueOf(TENANT_ID));
        when(organizationAdapter.requireEmployee(TENANT_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(status)));
    }

    @Test
    @DisplayName("待入职（PENDING）的员工：文案带真实状态，不再说「已离职或已禁用」")
    void 待入职员工的消息带真实状态() {
        stubEmployee("PENDING");

        assertThatThrownBy(() -> guard.requireActiveEmployee(EMPLOYEE_ID))
                .isInstanceOfSatisfying(NexoraException.class, ex -> {
                    assertThat(ex.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE);
                    assertThat(ex).hasMessageContaining("PENDING");
                    assertThat(ex).hasMessageContaining("待入职");
                    assertThat(ex).hasMessageContaining("不可加入项目");
                    assertThat(ex).hasMessageNotContaining("已离职或已禁用");
                });
    }

    @Test
    @DisplayName("已离职（RESIGNED）的员工：文案带真实状态")
    void 已离职员工的消息带真实状态() {
        stubEmployee("RESIGNED");

        assertThatThrownBy(() -> guard.requireActiveEmployee(EMPLOYEE_ID))
                .isInstanceOfSatisfying(NexoraException.class, ex -> {
                    assertThat(ex.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE);
                    assertThat(ex).hasMessageContaining("RESIGNED");
                    assertThat(ex).hasMessageContaining("已离职");
                    assertThat(ex).hasMessageContaining("不可加入项目");
                });
    }

    @Test
    @DisplayName("已禁用（DISABLED）的员工：文案带真实状态")
    void 已禁用员工的消息带真实状态() {
        stubEmployee("DISABLED");

        assertThatThrownBy(() -> guard.requireActiveEmployee(EMPLOYEE_ID))
                .isInstanceOfSatisfying(NexoraException.class, ex -> {
                    assertThat(ex.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE);
                    assertThat(ex).hasMessageContaining("DISABLED");
                    assertThat(ex).hasMessageContaining("已禁用");
                    assertThat(ex).hasMessageContaining("不可加入项目");
                });
    }

    @Test
    @DisplayName("在职（ACTIVE）的员工：通过校验，不抛异常")
    void 在职员工通过校验() {
        stubEmployee("ACTIVE");

        assertThatCode(() -> guard.requireActiveEmployee(EMPLOYEE_ID)).doesNotThrowAnyException();
    }
}
