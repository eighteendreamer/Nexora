package com.nexora.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.application.command.ReplaceTaskLabelsCommand;
import com.nexora.task.application.query.TaskDetailView;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.model.TaskFixtures;
import com.nexora.task.domain.model.TaskPath;
import com.nexora.task.domain.model.TaskPriority;
import com.nexora.task.domain.model.TaskTitle;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.domain.repository.TaskCommentRepository;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.domain.service.TaskLinkPolicy;
import com.nexora.task.domain.service.TaskStatusPolicy;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * M06 读失败时，<strong>调用点</strong>不得凭空断言、也不得把写路径接成读路径。
 *
 * <h2>为什么必须在服务层测</h2>
 * <p>{@code ProjectFacadeAdapter} 的测试只能证明<strong>适配器</strong>降级正确，
 * 证明不了<strong>调用点</strong>把这个降级读成了什么。本类守三个调用点：
 * <ul>
 *   <li><strong>详情 · 标签</strong>：项目标签读不到时，若把空列表当成「项目里没有标签」，
 *       任务的每个标签都会被渲染成<strong>「标签已删除」</strong>——
 *       标签其实还在 M06 里，只是这次没读到。契约 §1.7 第 3 条要求的是
 *       「详情返回<strong>空标签列表</strong> + 降级」。</li>
 *   <li><strong>详情 · 负责人</strong>：项目成员读不到时，若把空列表当成「成员列表为空」，
 *       详情页会显示「负责人已不在项目内」——同样是一句没有证据的断言。</li>
 *   <li><strong>写标签</strong>：{@code TaskLinkCommandService#replaceLabels} 若用读路径取
 *       项目标签，M06 故障时每个<strong>合法</strong>标签都会被判成「标签不属于该项目」
 *       （400）——用户会以为自己的标签坏了，而真相是模块挂了（应为 503）。</li>
 * </ul>
 *
 * <p>判据与「403 而不是 503」同一条：<strong>拿不到证据时，不要陈述事实</strong>。
 */
class TaskProjectDegradationCallSiteTest {

    private static final long TENANT = 7L;
    private static final long PROJECT = 100L;
    private static final long TASK_ID = 300L;
    private static final long ASSIGNEE = 55L;

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    /**
     * 造一个「负责人已分配」的已持久化任务。
     *
     * <p>不能用 {@code TaskFixtures.persisted(...)}：它把负责人留空，而
     * 「负责人是否在职」这个字段在负责人为空时**短路返回 true**，测不到降级。
     *
     * @return 任务
     */
    private static Task task() {
        return Task.create(
                        TENANT, PROJECT, new TaskCode(TaskFixtures.code(TASK_ID)),
                        new TaskTitle("详情降级"),
                        null, TaskType.TASK, new TaskPriority("MEDIUM"), null, 0,
                        ASSIGNEE, null, null, null, null, "fixtures", null)
                .withPersistedIdentity(TASK_ID, TaskPath.root(TASK_ID));
    }

    /**
     * 装配被测服务。
     *
     * @param query M06 查询门面（用于制造读失败）
     * @return 详情服务
     */
    private static TaskDetailQueryService service(ProjectQueryFacade query) {
        Task task = task();
        TaskAccessGuard guard = mock(TaskAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.requireVisibleTask(TASK_ID)).thenReturn(task);
        when(guard.actorOf(any(Task.class)))
                .thenReturn(TaskActor.of("42", null, ProjectRole.MEMBER, false));

        TaskRepository taskRepository = mock(TaskRepository.class);
        when(taskRepository.countChildren(anyLong(), anyLong())).thenReturn(0);

        TaskCommentRepository commentRepository = mock(TaskCommentRepository.class);
        when(commentRepository.listByTask(anyLong(), anyLong(), anyInt(), anyInt()))
                .thenReturn(PageSlice.empty(1, 1));

        TaskAttachmentRepository attachmentRepository = mock(TaskAttachmentRepository.class);
        when(attachmentRepository.countByTask(anyLong(), anyLong())).thenReturn(0);

        TaskWorkLogRepository workLogRepository = mock(TaskWorkLogRepository.class);

        TaskLabelRepository labelRepository = mock(TaskLabelRepository.class);
        when(labelRepository.labelIdsOf(TENANT, TASK_ID)).thenReturn(List.of(11L, 12L));

        TaskRequirementLinkRepository linkRepository = mock(TaskRequirementLinkRepository.class);
        when(linkRepository.requirementIdsOf(anyLong(), anyLong())).thenReturn(List.of());

        TaskStatusPolicy statusPolicy = mock(TaskStatusPolicy.class);
        when(statusPolicy.allowedActions(any(), any())).thenReturn(Set.of());

        ProjectFacadeAdapter projectAdapter = new ProjectFacadeAdapter(
                provider(query), provider(mock(ProjectVisibilityFacade.class)));

        return new TaskDetailQueryService(
                guard, taskRepository, commentRepository, attachmentRepository,
                workLogRepository, labelRepository, linkRepository, statusPolicy,
                projectAdapter, mock(RequirementFacadeAdapter.class));
    }

    @Test
    void 项目标签读不到时详情返回空标签列表而不是全部标记已删除() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        TaskDetailView view = service(query).detail(TASK_ID);

        // 任务自己挂着 11 / 12 两个标签；项目标签读不到 ≠ 这两个标签被删了。
        assertThat(view.labels()).isEmpty();
    }

    @Test
    void 项目成员读不到时详情不断言负责人已不在项目内() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.membersOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        TaskDetailView view = service(query).detail(TASK_ID);

        assertThat(view.assigneeEmployeeId()).isEqualTo(ASSIGNEE);
        assertThat(view.assigneeActive()).isTrue();
    }

    @Test
    void 项目标签读得到时仍把不存在的标签标记已删除() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        // 项目里只剩 11；12 确实被删了
        when(query.labelsOf(TENANT, PROJECT))
                .thenReturn(List.of(new ProjectLabelSnapshot(11L, PROJECT, "BUG", "缺陷", "#f00")));

        TaskDetailView view = service(query).detail(TASK_ID);

        // 反向断言：不能因为「读失败不标记」而把「确实已删除」也一起改掉。
        assertThat(view.labels()).hasSize(2);
        assertThat(view.labels()).extracting("id").containsExactly(11L, 12L);
    }

    @Test
    void 写标签时项目标签读不到报503而不是标签不属于该项目() {
        Task task = TaskFixtures.persisted(TASK_ID, PROJECT, 0);
        TaskAccessGuard guard = mock(TaskAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("42");
        when(guard.requireWritableTask(TASK_ID, ProjectRole.MEMBER))
                .thenReturn(new TaskAccessGuard.TaskAccess(
                        task, TaskActor.of("42", null, ProjectRole.MEMBER, false)));

        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));
        ProjectFacadeAdapter projectAdapter = new ProjectFacadeAdapter(
                provider(query), provider(mock(ProjectVisibilityFacade.class)));

        TaskLinkCommandService service = new TaskLinkCommandService(
                guard, mock(TaskWriteSupport.class), mock(TaskLinkPolicy.class),
                projectAdapter, mock(RequirementFacadeAdapter.class),
                mock(TaskRequirementLinkRepository.class), mock(TaskLabelRepository.class));

        // ⚠️ 若这里改用读路径（findLabelsQuietly → 空列表），标签 11 会被判成
        //    「标签不属于该项目」（400 TASK_LABEL_NOT_IN_PROJECT）。
        assertThatThrownBy(() -> service.replaceLabels(
                TASK_ID, new ReplaceTaskLabelsCommand(1L, List.of(11L))))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }
}
