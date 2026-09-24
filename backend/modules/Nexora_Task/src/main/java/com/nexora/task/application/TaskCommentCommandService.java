package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.AddTaskCommentCommand;
import com.nexora.task.application.query.TaskCommentView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskCommentAddedEvent;
import com.nexora.task.domain.model.CommentContent;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskComment;
import com.nexora.task.domain.repository.TaskCommentRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务评论写用例：添加 / 删除（软删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2 / §6.3。
 *
 * <p><strong>只支持一级回复</strong>（{@code 02-domain-model.md} §4.2）：
 * 回复的父评论必须<strong>本身是顶层评论</strong>，否则
 * {@code TASK_COMMENT_REPLY_DEPTH}。库层无法表达「父的父必须为 NULL」
 * （CHECK 看不到另一行），因此这条校验在应用层。
 *
 * <p><strong>删除是软删除、不要求二次确认</strong>（§6.3）：讨论上下文不能断裂，
 * 且审计里记了 {@code task.comment.delete}，物理删除会让审计指向一个不存在的 id。
 * 但审计动作本身是<strong>高危</strong>的（可能删的是他人的评论）。
 */
@Service
public class TaskCommentCommandService {

    private final TaskAccessGuard guard;
    private final TaskCommentRepository commentRepository;
    private final TaskWriteSupport writeSupport;

    /**
     * 构造服务。
     *
     * @param guard             任务访问守卫
     * @param commentRepository 评论仓储
     * @param writeSupport      写用例公共动作
     */
    public TaskCommentCommandService(
            TaskAccessGuard guard,
            TaskCommentRepository commentRepository,
            TaskWriteSupport writeSupport) {
        this.guard = guard;
        this.commentRepository = commentRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 添加评论（或回复顶层评论）。
     *
     * @param taskId  任务标识
     * @param command 添加命令
     * @return 新评论视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         内容非法（400）／父评论不存在（404）／回复层级超限（409）
     */
    @Transactional
    public TaskCommentView add(long taskId, AddTaskCommentCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();

        Long parentCommentId = command.parentCommentId();
        if (parentCommentId != null) {
            requireTopLevelParent(tenantId, taskId, parentCommentId);
        }

        TaskComment comment = TaskComment.create(
                tenantId,
                taskId,
                new CommentContent(command.content()),
                parentCommentId,
                guard.operator());
        TaskComment saved = commentRepository.insert(comment);
        Long authorEmployeeId = guard.currentEmployeeId().orElse(null);

        writeSupport.publish(List.of(new TaskCommentAddedEvent(
                tenantId,
                task.id(),
                task.projectId(),
                saved.id(),
                authorEmployeeId,
                Instant.now())));
        writeSupport.audit(taskId, "task.comment.add", false,
                "asRole=" + access.auditRole() + "; commentId=" + saved.id());
        return new TaskCommentView(
                saved.id(),
                saved.content().value(),
                saved.parentCommentId(),
                authorEmployeeId,
                saved.createdBy(),
                saved.createdAt(),
                saved.deletedAt(),
                List.of());
    }

    /**
     * 删除评论（<strong>软删除</strong>，不要求二次确认）。
     *
     * @param taskId    任务标识
     * @param commentId 评论标识
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         评论不存在或不属于该任务（404）／评论已删除（409）
     */
    @Transactional
    public void delete(long taskId, long commentId) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);

        TaskComment comment = commentRepository.findById(tenantId, commentId)
                .filter(found -> found.taskId() == taskId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_COMMENT_NOT_FOUND, "评论不存在：" + commentId));
        // 先校验（已删除 → 抛 409）、后副作用：软删除的判定收在聚合里
        comment.softDelete(guard.operator(), Instant.now());
        int affected = commentRepository.softDelete(
                tenantId, commentId, guard.operator(), Instant.now());
        if (affected == 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_COMMENT_NOT_FOUND, "评论不存在或已删除：" + commentId);
        }
        writeSupport.audit(taskId, "task.comment.delete", true,
                "asRole=" + access.auditRole() + "; commentId=" + commentId);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 断言父评论存在、属于同一任务且是顶层评论。
     *
     * @param tenantId        租户标识
     * @param taskId          任务标识
     * @param parentCommentId 父评论标识
     * @throws NexoraException 父评论不存在或不属于该任务（404）／父评论本身是回复（409）
     */
    private void requireTopLevelParent(long tenantId, long taskId, long parentCommentId) {
        TaskComment parent = commentRepository.findById(tenantId, parentCommentId)
                .filter(found -> found.taskId() == taskId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_COMMENT_NOT_FOUND,
                        "父评论不存在或不属于该任务：" + parentCommentId));
        if (!parent.isTopLevel()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_COMMENT_REPLY_DEPTH,
                    "只支持一级回复：不能回复一条回复（父评论 " + parentCommentId + "）");
        }
    }
}
