package com.nexora.project.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.CreateProjectCommand;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectCodePolicy;
import com.nexora.project.domain.service.ProjectLifecyclePolicy;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class ProjectCommandServiceTenantTest {

    @Test
    void rejectsPlatformTenantBeforeSideEffects() {
        ProjectAccessGuard guard = mock(ProjectAccessGuard.class);
        ProjectRepository projects = mock(ProjectRepository.class);
        ProjectMemberRepository members = mock(ProjectMemberRepository.class);
        ProjectCodePolicy codePolicy = mock(ProjectCodePolicy.class);
        ProjectLifecyclePolicy lifecyclePolicy = mock(ProjectLifecyclePolicy.class);
        ProjectCustomFieldService fields = mock(ProjectCustomFieldService.class);
        ProjectOwnershipManager ownership = mock(ProjectOwnershipManager.class);
        OrganizationFacadeAdapter organizations = mock(OrganizationFacadeAdapter.class);
        AuditEventPublisher audit = mock(AuditEventPublisher.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        ProjectCommandService service = new ProjectCommandService(
                guard, projects, members, codePolicy, lifecyclePolicy, fields,
                ownership, organizations, audit, events);
        when(guard.tenantId()).thenReturn(0L, -1L);
        CreateProjectCommand command = new CreateProjectCommand(
                7L, "D3", "项目", null, null, null, null, null);

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> service.create(command))
                    .isInstanceOfSatisfying(NexoraException.class,
                            ex -> org.assertj.core.api.Assertions.assertThat(ex.getErrorCode())
                                    .isEqualTo(ErrorCode.TENANT_REQUIRED));
        }
        verifyNoInteractions(projects, members, codePolicy, lifecyclePolicy, fields,
                ownership, organizations, audit, events);
    }
}
