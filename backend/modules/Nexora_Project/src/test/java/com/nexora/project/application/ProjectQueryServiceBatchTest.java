package com.nexora.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.project.application.query.ProjectListView;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import com.nexora.project.infrastructure.ProjectSettings;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * PERF-01 回归守卫：项目列表走批量聚合查询，不退化为 N+1。
 */
class ProjectQueryServiceBatchTest {

    private static final long TENANT_ID = 1L;

    @Test
    @DisplayName("多条项目列表只发起 1 次批量计数与 1 次批量名称解析，不逐行查库")
    void 项目列表消除N加1() {
        ProjectAccessGuard guard = mock(ProjectAccessGuard.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        ProjectMemberRepository memberRepository = mock(ProjectMemberRepository.class);
        ProjectCycleRepository cycleRepository = mock(ProjectCycleRepository.class);
        ProjectMilestoneRepository milestoneRepository = mock(ProjectMilestoneRepository.class);
        ProjectDocLinkRepository docLinkRepository = mock(ProjectDocLinkRepository.class);
        OrganizationFacadeAdapter orgAdapter = mock(OrganizationFacadeAdapter.class);
        ProjectCustomFieldService customFieldService = mock(ProjectCustomFieldService.class);
        ProjectSettings settings = mock(ProjectSettings.class);

        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.visibility()).thenReturn(ProjectVisibility.all());
        when(guard.governor()).thenReturn(true);
        when(guard.actualRoles()).thenReturn(Map.of(101L, ProjectRole.OWNER));
        when(settings.listPageSizeDefault(TENANT_ID)).thenReturn(20);
        when(settings.listPageSizeMax(TENANT_ID)).thenReturn(100);

        Instant now = Instant.now();
        List<Project> rows = List.of(
                new Project(101L, TENANT_ID, 10L, new ProjectCode("PRJ1"), new ProjectName("一"),
                        null, ProjectStatus.ACTIVE, 201L, null, null, null, null,
                        now, "u1", now, "u1", 0L),
                new Project(102L, TENANT_ID, 10L, new ProjectCode("PRJ2"), new ProjectName("二"),
                        null, ProjectStatus.ACTIVE, 202L, null, null, null, null,
                        now, "u1", now, "u1", 0L),
                new Project(103L, TENANT_ID, 11L, new ProjectCode("PRJ3"), new ProjectName("三"),
                        null, ProjectStatus.ACTIVE, null, null, null, null, null,
                        now, "u1", now, "u1", 0L));

        when(projectRepository.query(eq(TENANT_ID), any(), any())).thenReturn(rows);
        when(projectRepository.count(eq(TENANT_ID), any(), any())).thenReturn(3L);
        when(orgAdapter.findOrganizationNamesQuietly(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(10L, "企业A", 11L, "企业B"));
        when(orgAdapter.findEmployeeNamesQuietly(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(201L, "张三", 202L, "李四"));
        when(memberRepository.countByProjects(eq(TENANT_ID), anyCollection(), eq(MemberStatus.ACTIVE)))
                .thenReturn(Map.of(101L, 5L, 102L, 2L));
        when(cycleRepository.countByProjects(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(101L, 3L));
        when(milestoneRepository.countByProjects(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(102L, 4L));

        ProjectQueryService service = new ProjectQueryService(
                guard, projectRepository, memberRepository, cycleRepository,
                milestoneRepository, docLinkRepository, orgAdapter, customFieldService, settings);

        PageSlice<ProjectListView> result = service.list(null, null, null, null, null, 1, 20);

        assertThat(result.items()).hasSize(3);
        assertThat(result.items().get(0).organizationName()).isEqualTo("企业A");
        assertThat(result.items().get(0).leadEmployeeName()).isEqualTo("张三");
        assertThat(result.items().get(0).memberCount()).isEqualTo(5L);
        assertThat(result.items().get(0).cycleCount()).isEqualTo(3L);
        assertThat(result.items().get(0).milestoneCount()).isEqualTo(0L);
        assertThat(result.items().get(0).myRole()).isEqualTo("OWNER");
        assertThat(result.items().get(2).leadEmployeeName()).isNull();

        verify(guard, times(1)).actualRoles();
        verify(guard, never()).actualRoleOf(anyLong());
        verify(orgAdapter, times(1)).findOrganizationNamesQuietly(eq(TENANT_ID), anyCollection());
        verify(orgAdapter, times(1)).findEmployeeNamesQuietly(eq(TENANT_ID), anyCollection());
        verify(orgAdapter, never()).findOrganizationQuietly(anyLong(), anyLong());
        verify(orgAdapter, never()).findEmployeeQuietly(anyLong(), anyLong());
        verify(memberRepository, times(1))
                .countByProjects(eq(TENANT_ID), anyCollection(), eq(MemberStatus.ACTIVE));
        verify(memberRepository, never()).countByProject(anyLong(), anyLong(), any());
        verify(cycleRepository, times(1)).countByProjects(eq(TENANT_ID), anyCollection());
        verify(cycleRepository, never()).findByProject(anyLong(), anyLong());
        verify(milestoneRepository, times(1)).countByProjects(eq(TENANT_ID), anyCollection());
        verify(milestoneRepository, never()).findByProject(anyLong(), anyLong());
    }
}
