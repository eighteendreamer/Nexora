package com.nexora.task.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.TaskAccessGuard;
import com.nexora.task.application.TaskHierarchyQueryService;
import com.nexora.task.application.TaskQueryService;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRepository.AssigneeOverviewRow;
import com.nexora.task.domain.repository.TaskRepository.TaskOverviewRows;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaskProjectOverviewTest {

    private final TaskAccessGuard guard = mock(TaskAccessGuard.class);
    private final TaskRepository repository = mock(TaskRepository.class);
    private final TaskQueryService service = new TaskQueryService(guard, repository,
            mock(TaskWorkLogRepository.class), mock(TaskLabelRepository.class),
            mock(ProjectFacadeAdapter.class));
    private final TaskProjectController controller = new TaskProjectController(
            service, mock(TaskHierarchyQueryService.class));

    @Test
    void 同项目切换租户后概览独立且完成率使用全量分母() {
        when(guard.tenantId()).thenReturn(21L, 22L);
        when(repository.overviewByProject(21, 7)).thenReturn(new TaskOverviewRows(
                120, 40, 3, List.of(new AssigneeOverviewRow(8L, 100, 40, 2),
                        new AssigneeOverviewRow(null, 20, 0, 1))));
        when(repository.overviewByProject(22, 7)).thenReturn(new TaskOverviewRows(0, 0, 0, List.of()));

        var data = controller.overview(7).data();
        verify(guard).requireProjectReadable(7);
        assertThat(data.total()).isEqualTo(120);
        assertThat(data.completed()).isEqualTo(40);
        assertThat(data.completionRate()).isEqualByComparingTo("0.3333");
        assertThat(data.overdue()).isEqualTo(3);
        assertThat(data.assignees().getFirst().employeeId()).isEqualTo(8L);
        assertThat(data.assignees().getFirst().completed()).isEqualTo(40);
        assertThat(data.assignees().getLast().employeeId()).isNull();
        assertThat(data.assignees().getLast().overdue()).isEqualTo(1);

        var empty = controller.overview(7).data();
        assertThat(empty.completionRate()).isZero();
        assertThat(empty.assignees()).isEmpty();
    }

    @Test
    void 不可见项目不得执行统计() {
        var denied = new NexoraException(TaskErrorCode.TASK_PROJECT_NOT_FOUND, "项目不可见");
        doThrow(denied).when(guard).requireProjectReadable(9);
        assertThatThrownBy(() -> controller.overview(9)).isSameAs(denied);
        verifyNoInteractions(repository);
    }
}
