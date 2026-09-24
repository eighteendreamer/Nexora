package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.AddTaskCommentRequest;
import com.nexora.task.adapter.input.web.dto.TaskCommentListResponse;
import com.nexora.task.adapter.input.web.dto.TaskCommentResponse;
import com.nexora.task.application.TaskCommentCommandService;
import com.nexora.task.application.TaskCommentQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务评论接口（列表 / 添加 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §6，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>评论是协作痕迹，不是任务的字段</strong>：{@code DONE} / {@code CANCELLED}
 * 的任务<strong>仍然可以评论</strong>——「这条取消了，但我们讨论一下为什么」是合理场景。
 * 受终态限制的是任务本身的属性（字段更新、移动、状态流转、自定义字段）。
 *
 * <p><strong>只支持一级回复</strong>（{@code 02-domain-model.md} §4.2）：
 * {@code parentCommentId} 必须指向一个<strong>顶层</strong>评论，否则
 * {@code TASK_COMMENT_REPLY_DEPTH}（400）。无限层级会让「按时间正序展示」与
 * 「折叠」都失去明确的语义。
 *
 * <p><strong>删除是软删除且不需要二次确认</strong>（契约 §6.3）：它可由运维从库里
 * 恢复。权限点 {@code task:comment:delete} <strong>与 {@code task:comment} 分开</strong>
 * ——否则每个能评论的人都能删别人的评论。审计动作 {@code task.comment.delete}
 * 记为高危（「含他人评论」），<strong>含被删评论的标识但不含内容</strong>。
 */
@Tag(name = "任务评论", description = "任务的评论列表、添加与删除")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}/comments")
public class TaskCommentController {

    private final TaskCommentQueryService queryService;
    private final TaskCommentCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   评论读用例
     * @param commandService 评论写用例
     */
    public TaskCommentController(
            TaskCommentQueryService queryService, TaskCommentCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 评论列表（顶层评论内联其一级回复）。
     *
     * <p>{@code deletedAt} 非空的评论内容为 {@code null}，前端显示为「该评论已删除」
     * 占位——软删除的目的是让回复的上下文不断裂，而不是隐藏「这里曾经有过一条评论」
     * 这个事实（{@code total} 也含被删除的评论，契约 §6.1）。
     *
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 100）
     * @return 评论列表
     */
    @Operation(summary = "查询评论列表")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<TaskCommentListResponse> list(
            @PathVariable long taskId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(
                TaskCommentListResponse.from(queryService.list(taskId, pageNumber, pageSize)));
    }

    /**
     * 添加评论。
     *
     * <p>响应 {@code 201} 且是单条评论（{@code replies: []}）——前端把它插入列表
     * 即可，不需要重新拉整个列表。
     *
     * @param taskId  任务标识
     * @param request 添加评论请求
     * @return 新评论
     */
    @Operation(summary = "添加评论")
    @RequiresPermission("task:comment")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TaskCommentResponse> add(
            @PathVariable long taskId, @Valid @RequestBody AddTaskCommentRequest request) {
        return Result.success(
                TaskCommentResponse.from(commandService.add(taskId, request.toCommand())));
    }

    /**
     * 删除评论（<strong>软删除</strong>，{@code 204}）。
     *
     * <p><strong>不要求二次确认</strong>（契约 §6.3）：它是软删除、可追溯。
     * 「这一条能不能删」由应用层判定（作者本人 或 ≥ {@code OWNER} 或治理者），
     * 与权限点 {@code task:comment:delete} 是两件事。
     *
     * @param taskId    任务标识
     * @param commentId 评论标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除评论")
    @RequiresPermission("task:comment:delete")
    @DeleteMapping("/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long taskId, @PathVariable long commentId) {
        commandService.delete(taskId, commentId);
        return Result.success();
    }
}
