package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 需求关联任务全量汇总查询。 */
@Service
public class TaskRequirementSummaryQueryService {

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskRequirementLinkRepository linkRepository;
    private final RequirementFacadeAdapter requirementAdapter;

    public TaskRequirementSummaryQueryService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskRequirementLinkRepository linkRepository,
            RequirementFacadeAdapter requirementAdapter) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.linkRepository = linkRepository;
        this.requirementAdapter = requirementAdapter;
    }

    @Transactional(readOnly = true)
    public TaskRequirementSummary summary(long requirementId) {
        long tenantId = guard.tenantId();
        if (requirementId <= 0) {
            throw new NexoraException(TaskErrorCode.TASK_NOT_FOUND, "需求标识不合法");
        }
        requirementAdapter.requireReadable(tenantId, requirementId);
        TaskVisibility visibility = guard.visibility();
        List<Task> tasks = linkRepository.taskIdsOfRequirement(tenantId, requirementId).stream()
                .map(id -> taskRepository.findByIdVisible(tenantId, id, visibility).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
        long completed = tasks.stream().filter(task -> task.status() == TaskStatus.DONE
                || task.status() == TaskStatus.VERIFIED).count();
        return new TaskRequirementSummary(tasks.size(), completed);
    }

    public record TaskRequirementSummary(long total, long completed) {}
}
