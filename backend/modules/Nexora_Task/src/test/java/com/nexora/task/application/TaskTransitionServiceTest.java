package com.nexora.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.TransitionCommand;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.service.TaskStatusPolicy;
import com.nexora.task.domain.service.TaskVerificationPolicy;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 状态流转用例「确认修复」的前置校验文案测试（O-32）。
 *
 * <p><strong>为什么单独测这条消息</strong>：确认人取自当前登录用户绑定的员工，
 * 而请求体（{@code TransitionRequest}）里<strong>没有</strong>这个字段。账号未绑定员工时
 * 若仍提示「必须指定确认人」，用户会去翻文档找一个不存在的字段。
 * 这条消息不参与任何业务判定，改错了也不会有别的测试失败——因此在这里锁住。
 */
class TaskTransitionServiceTest {

    private final TaskAccessGuard guard = mock(TaskAccessGuard.class);
    private final TaskWriteSupport writeSupport = mock(TaskWriteSupport.class);
    private final TaskTransitionService service = new TaskTransitionService(
            guard, writeSupport, new TaskStatusPolicy(), new TaskVerificationPolicy());

    @Test
    @DisplayName("账号未绑定员工档案：提示说明「未绑定」而不是「必须指定确认人」")
    void 账号未绑定员工时的确认修复提示() {
        Task task = mock(Task.class);
        TaskActor actor = new TaskActor("9", null, ProjectRole.MEMBER, false);
        when(guard.requireWritableTask(1L, ProjectRole.MEMBER))
                .thenReturn(new TaskAccessGuard.TaskAccess(task, actor));
        when(guard.currentEmployeeId()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verify(1L, new TransitionCommand(1L)))
                .isInstanceOfSatisfying(NexoraException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST);
                    assertThat(ex).hasMessageContaining("当前账号未绑定员工档案");
                    assertThat(ex).hasMessageContaining("无法作为确认人");
                    // 用户无从「指定确认人」——这句提示必须消失，否则会把用户引去翻不存在的字段
                    assertThat(ex).hasMessageNotContaining("必须指定确认人");
                });
    }
}
