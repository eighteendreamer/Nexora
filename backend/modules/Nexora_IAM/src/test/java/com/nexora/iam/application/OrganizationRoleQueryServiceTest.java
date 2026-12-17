package com.nexora.iam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.OrganizationMembershipPort;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizationRoleQueryServiceTest {

    private final UserRoleRepository userRoles = mock(UserRoleRepository.class);
    private final OrganizationMembershipPort organizations = mock(OrganizationMembershipPort.class);
    private final OrganizationRoleQueryService service = new OrganizationRoleQueryService(userRoles, organizations);

    @Test
    void returnsAssignmentsForOwnedOrganization() {
        OrganizationRoleAssignment assignment = new OrganizationRoleAssignment(
                1, 2, "alice", 3, "ORG_ADMIN", "企业负责人", "ORGANIZATION", 4,
                "ALL", null, Instant.EPOCH, "system");
        when(userRoles.findByOrganization(5, 4)).thenReturn(List.of(assignment));

        assertThat(service.list(5, 4)).containsExactly(assignment);
        verify(organizations).requireOwned(5, 4);
    }

    @Test
    void rejectsForeignOrganizationBeforeReadingAssignments() {
        RuntimeException denied = new IllegalArgumentException("企业不属于当前租户");
        doThrow(denied).when(organizations).requireOwned(6, 4);

        assertThatThrownBy(() -> service.list(6, 4)).isSameAs(denied);
        verifyNoInteractions(userRoles);
    }
}
