package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.application.query.RequirementSummaryView;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementReviewPolicy;
import com.nexora.requirement.domain.service.RequirementStatusPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * PERF-02 回归守卫：需求列表走批量聚合查询，不退化为 N+1。
 */
class RequirementQueryServiceBatchTest {

    private static final long TENANT_ID = 1L;

    @Test
    @DisplayName("多条需求列表只发起 1 次批量姓名、子需求数与评论数查询，不逐行查库")
    void 需求列表消除N加1() {
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        RequirementRepository requirementRepository = mock(RequirementRepository.class);
        RequirementCommentRepository commentRepository = mock(RequirementCommentRepository.class);
        RequirementStatusPolicy statusPolicy = mock(RequirementStatusPolicy.class);
        RequirementReviewPolicy reviewPolicy = mock(RequirementReviewPolicy.class);
        RequirementCustomFieldService customFieldService = mock(RequirementCustomFieldService.class);
        ProjectFacadeAdapter projectAdapter = mock(ProjectFacadeAdapter.class);
        OrganizationFacadeAdapter orgAdapter = mock(OrganizationFacadeAdapter.class);
        SystemFacadeAdapter systemAdapter = mock(SystemFacadeAdapter.class);

        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.listVisibility())
                .thenReturn(new RequirementVisibility(true, List.of(), false, null, null));
        when(projectAdapter.available()).thenReturn(true);

        Instant now = Instant.now();
        List<Requirement> rows = List.of(
                new Requirement(11L, TENANT_ID, 100L, new RequirementCode("REQ000001"),
                        new RequirementTitle("需求一"), null, RequirementType.STORY,
                        RequirementStatus.DRAFT, null, null, RequirementPath.root(11L), 0,
                        201L, null, 201L, null, null, null, null, null, null,
                        0L, now, "u1", now, "u1"),
                new Requirement(12L, TENANT_ID, 100L, new RequirementCode("REQ000002"),
                        new RequirementTitle("需求二"), null, RequirementType.STORY,
                        RequirementStatus.DRAFT, null, null, RequirementPath.root(12L), 0,
                        null, null, 201L, null, null, null, null, null, null,
                        0L, now, "u1", now, "u1"));

        when(requirementRepository.listVisible(eq(TENANT_ID), any(), any()))
                .thenReturn(new PageSlice<>(rows, 2L, 1, 20));
        when(projectAdapter.projectNames(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(100L, "核心项目"));
        when(orgAdapter.findEmployeeNamesQuietly(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(201L, "张三"));
        when(requirementRepository.countChildrenByParents(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(11L, 3));
        when(commentRepository.countByRequirements(eq(TENANT_ID), anyCollection()))
                .thenReturn(Map.of(11L, 4L, 12L, 1L));

        RequirementQueryService service = new RequirementQueryService(
                guard, requirementRepository, commentRepository, statusPolicy, reviewPolicy,
                customFieldService, projectAdapter, orgAdapter, systemAdapter);

        PageSlice<RequirementSummaryView> result = service.list(
                null, null, null, null, null, null, null, null, false, 1, 20);

        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).projectName()).isEqualTo("核心项目");
        assertThat(result.items().get(0).ownerName()).isEqualTo("张三");
        assertThat(result.items().get(0).childCount()).isEqualTo(3);
        assertThat(result.items().get(0).commentCount()).isEqualTo(4L);
        assertThat(result.items().get(1).ownerName()).isNull();
        assertThat(result.items().get(1).childCount()).isEqualTo(0);
        assertThat(result.items().get(1).commentCount()).isEqualTo(1L);

        verify(orgAdapter, times(1)).findEmployeeNamesQuietly(eq(TENANT_ID), anyCollection());
        verify(orgAdapter, never()).findEmployeeQuietly(anyLong(), any());
        verify(requirementRepository, times(1))
                .countChildrenByParents(eq(TENANT_ID), anyCollection());
        verify(requirementRepository, never()).countChildren(anyLong(), anyLong());
        verify(commentRepository, times(1))
                .countByRequirements(eq(TENANT_ID), anyCollection());
        verify(commentRepository, never())
                .listByRequirement(anyLong(), anyLong(), anyInt(), anyInt());
    }
}
