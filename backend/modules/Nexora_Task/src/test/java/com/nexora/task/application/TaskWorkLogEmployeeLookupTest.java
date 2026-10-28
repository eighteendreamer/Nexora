package com.nexora.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.application.command.AddTaskWorkLogCommand;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.domain.service.TaskWorkLogPolicy;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * 登记工时时「登记人在职校验」的失败方向。
 *
 * <p><strong>为什么必须单独锁住</strong>：这里曾经是
 * {@code findEmployeeQuietly(tenantId, employeeId).map(...).orElse(false)}。
 * 那是<strong>读</strong>路径的失败方向——M02 读不到时返回空，
 * 于是 {@code orElse(false)} 把「组织模块挂了」翻译成
 * <strong>404「工时登记人不存在」</strong>。用户会去改一个本来正确的
 * {@code employeeId}，而真正的故障在另一个模块。
 *
 * <p>这与 M07 的形态不同：M07 的 {@code findEmployeeQuietly} 服务于
 * 「负责人姓名解析」，降级为空是对的；M08 的契约（§3.3）<strong>不返回员工姓名</strong>，
 * 所以本模块根本没有「读员工」的场景，那个方法是被误用在写路径上的。
 *
 * <p>三条分支必须互不吞并：
 *
 * <table border="1">
 *   <caption>三种失败，三种指引</caption>
 *   <tr><th>门面行为</th><th>HTTP</th><th>用户该做什么</th></tr>
 *   <tr><td>抛 {@code DataAccessException}</td><td><strong>503</strong></td><td>等恢复 / 找运维</td></tr>
 *   <tr><td>返回空（没有这个人）</td><td>404</td><td>检查 {@code employeeId}</td></tr>
 *   <tr><td>返回已离职</td><td>404</td><td>换一个在职的人</td></tr>
 * </table>
 */
class TaskWorkLogEmployeeLookupTest {

    private static final long TENANT = 7L;

    private static final long TASK = 300L;

    private static final long EMPLOYEE = 9L;

    private final TaskAccessGuard guard = mock(TaskAccessGuard.class);

    private final TaskWorkLogRepository workLogRepository = mock(TaskWorkLogRepository.class);

    private final TaskWriteSupport writeSupport = mock(TaskWriteSupport.class);

    private final TaskWorkLogPolicy policy = new TaskWorkLogPolicy(new BigDecimal("24"));

    private TaskWorkLogCommandService service(OrganizationQueryFacade facade) {
        @SuppressWarnings("unchecked")
        ObjectProvider<OrganizationQueryFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);

        Task task = mock(Task.class);
        TaskActor actor = new TaskActor("9", null, ProjectRole.MEMBER, false);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        when(guard.requireWritableTask(TASK, ProjectRole.MEMBER))
                .thenReturn(new TaskAccessGuard.TaskAccess(task, actor));

        return new TaskWorkLogCommandService(
                guard,
                workLogRepository,
                writeSupport,
                policy,
                new OrganizationFacadeAdapter(provider));
    }

    private static AddTaskWorkLogCommand command() {
        return new AddTaskWorkLogCommand(
                EMPLOYEE, LocalDate.now().minusDays(1), new BigDecimal("2.5"), "备注");
    }

    @Test
    @DisplayName("组织模块读失败：503 而不是「工时登记人不存在」")
    void 组织模块读失败时按503拒绝() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        assertThatThrownBy(() -> service(facade).add(TASK, command()))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .as("报 404 会把用户引去改一个正确的 employeeId")
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("员工确实不存在：404「工时登记人必须是本租户在职员工」")
    void 员工不存在时是404() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service(facade).add(TASK, command()))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND);
                    assertThat(error).hasMessageContaining("工时登记人");
                });
    }

    @Test
    @DisplayName("员工已离职：404，且不是 503")
    void 员工已离职时是404() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        EmployeeSnapshot resigned = mock(EmployeeSnapshot.class);
        when(resigned.active()).thenReturn(false);
        when(resigned.status()).thenReturn("RESIGNED");
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.of(resigned));

        assertThatThrownBy(() -> service(facade).add(TASK, command()))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND));
    }

    @Test
    @DisplayName("门面整体缺席：503，而不是 404")
    void 门面缺席时按503拒绝() {
        @SuppressWarnings("unchecked")
        ObjectProvider<OrganizationQueryFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        Task task = mock(Task.class);
        TaskActor actor = new TaskActor("9", null, ProjectRole.MEMBER, false);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        when(guard.requireWritableTask(TASK, ProjectRole.MEMBER))
                .thenReturn(new TaskAccessGuard.TaskAccess(task, actor));

        TaskWorkLogCommandService service = new TaskWorkLogCommandService(
                guard,
                workLogRepository,
                writeSupport,
                policy,
                new OrganizationFacadeAdapter(provider));

        assertThatThrownBy(() -> service.add(TASK, command()))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }
}
