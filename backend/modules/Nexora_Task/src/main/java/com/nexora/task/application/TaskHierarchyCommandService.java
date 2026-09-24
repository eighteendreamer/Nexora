package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.MoveTaskCommand;
import com.nexora.task.application.query.TaskMoveView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskMovedEvent;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.model.TaskPath;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.service.TaskHierarchyCheckResult;
import com.nexora.task.domain.service.TaskHierarchyPolicy;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 移动任务（改父）的写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7。<strong>高危动作</strong>
 * （会批量改后代的物化路径），要求二次确认。
 *
 * <p><strong>六项校验</strong>（{@code 02-domain-model.md} §8.1）全部由
 * {@link TaskHierarchyPolicy#checkMove} 承担，本类只负责「把父任务与子树高度查出来」
 * 并「把校验失败翻译成异常」：
 *
 * <ol>
 *   <li>父存在（{@code TASK_PARENT_NOT_FOUND}）</li>
 *   <li>父可见（同 1，可见性走仓储的 {@code findByIdVisible}）</li>
 *   <li><strong>同项目</strong>（{@code TASK_PARENT_CROSS_PROJECT}）</li>
 *   <li>非自身（{@code TASK_PARENT_SELF}）</li>
 *   <li><strong>不产生环</strong>（{@code TASK_PARENT_CYCLE}）</li>
 *   <li>深度不超限（{@code TASK_DEPTH_EXCEEDED}）</li>
 * </ol>
 *
 * <p><strong>子树高度必须查</strong>：只检查被移动节点本身的深度<strong>不够</strong>——
 * 它的后代会被一并下移，可能出现「自己没超但最深的后代超了」，
 * 而手工测试通常只建一层，看不出来。
 *
 * <p><strong>后代的 {@code path} 前缀替换由仓储的批量 SQL 完成</strong>
 * （同一事务）：{@code moveSubtree} 带尾斜杠，避免误伤 {@code /12/450/}
 * 这类「前缀相同但不是子孙」的子树。
 */
@Service
public class TaskHierarchyCommandService {

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskWriteSupport writeSupport;
    private final TaskHierarchyPolicy hierarchyPolicy;

    /**
     * 构造服务。
     *
     * @param guard           任务访问守卫
     * @param taskRepository  任务仓储
     * @param writeSupport    写用例公共动作
     * @param hierarchyPolicy 层级策略（六项校验的唯一实现）
     */
    public TaskHierarchyCommandService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskWriteSupport writeSupport,
            TaskHierarchyPolicy hierarchyPolicy) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.writeSupport = writeSupport;
        this.hierarchyPolicy = hierarchyPolicy;
    }

    /**
     * 移动任务（改父）。
     *
     * @param taskId  任务标识
     * @param command 移动命令
     * @return 移动结果（含受影响节点数）
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未二次确认（428）／层级校验失败（400/404/409）／版本冲突（409）
     */
    @Transactional
    public TaskMoveView move(long taskId, MoveTaskCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "移动任务");
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());

        Long newParentId = command.parentId();
        TaskPath newPath;
        if (newParentId == null) {
            newPath = TaskPath.root(task.id());
        } else {
            Task newParent = taskRepository
                    .findByIdVisible(tenantId, newParentId, guard.visibility())
                    .orElseThrow(() -> new NexoraException(
                            TaskErrorCode.TASK_PARENT_NOT_FOUND,
                            "父任务不存在或无权访问：" + newParentId));
            int movingSubtreeHeight = taskRepository.subtreeHeight(tenantId, task.path());
            TaskHierarchyCheckResult result =
                    hierarchyPolicy.checkMove(task, newParentId, newParent, movingSubtreeHeight);
            if (!result.ok()) {
                throw new NexoraException(result.errorCode(), result.message());
            }
            newPath = TaskPath.childOf(newParent.path(), task.id());
        }

        int newDepth = newPath.depth();
        TaskMutation mutation = task.move(newParentId, newPath, newDepth, guard.operator(), Instant.now());
        Task saved = mutation.task();

        // 后代的物化路径前缀替换（同一事务；被移动节点自身由 update 单独更新）
        int movedDescendants = taskRepository.moveSubtree(
                tenantId,
                new TaskPath(task.subtreePrefix()),
                new TaskPath(newPath.subtreePrefix()),
                newDepth - task.depth(),
                task.id());
        int affectedCount = movedDescendants + 1;

        writeSupport.persist(access, mutation, command.version(), List.of(new TaskMovedEvent(
                tenantId,
                saved.id(),
                saved.projectId(),
                task.parentId(),
                newParentId,
                affectedCount,
                Instant.now())));
        writeSupport.audit(taskId, "task.move", true,
                "asRole=" + access.auditRole()
                        + "; parentId=" + newParentId
                        + "; affectedCount=" + affectedCount);
        return new TaskMoveView(
                saved.id(), saved.parentId(), saved.path().value(), saved.depth(), affectedCount);
    }
}
