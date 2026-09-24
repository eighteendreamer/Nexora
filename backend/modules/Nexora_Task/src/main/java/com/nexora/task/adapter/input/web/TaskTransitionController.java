package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.CancelTaskRequest;
import com.nexora.task.adapter.input.web.dto.ReopenTaskRequest;
import com.nexora.task.adapter.input.web.dto.RequestChangesRequest;
import com.nexora.task.adapter.input.web.dto.TaskTransitionResponse;
import com.nexora.task.adapter.input.web.dto.TransitionRequest;
import com.nexora.task.application.TaskTransitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务状态流转接口（开始 / 提交评审 / 完成 / 请求修改 / 取消 / 重开 / 确认修复）。
 *
 * <p>对应 {@code 04-api-contract.md} §4，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>一个动作一个端点，而不是 {@code POST /tasks/{taskId}/status} 带
 * {@code {"targetStatus": "DONE"}}</strong>（契约 §4）：把状态机搬进请求体
 * 会让「后端算出的 {@code allowedActions}」与「客户端提交的目标状态」两套判定并存，
 * 而状态机必须在后端（{@code 00-scope} §四第 5 条）。
 *
 * <p><strong>流转的响应是流转视图而不是空响应</strong>（契约 §4.2）：
 * 状态变化后 {@code allowedActions} 与 {@code version} 都变了，前端下一次操作
 * 依赖它们。回空响应会让前端紧接着再发一次详情请求，而两次之间可能已被他人改动。
 *
 * <p><strong>状态机与前置条件不在控制器里</strong>：控制器只做「解析入参 → 调用例 →
 * 包装响应」。十一条合法边的判定在领域层（{@code TaskStatusPolicy}），
 * 跨聚合的前置条件（项目归档、四眼原则）在应用层、且在聚合方法<strong>之前</strong>
 * 完成。跳步被拒时消息里含当前状态与允许的动作（契约 §4.4）。
 *
 * <p><strong>{@code verify} 不要求二次确认但要求四眼</strong>（决策 D51）：
 * 当前用户就是负责人时返回 {@code TASK_VERIFY_SAME_AS_ASSIGNEE}，
 * 消息点明「你是该任务的负责人」让用户立刻知道该找谁。
 */
@Tag(name = "任务流转", description = "任务状态机的动作接口")
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskTransitionController {

    private final TaskTransitionService transitionService;

    /**
     * 构造控制器。
     *
     * @param transitionService 流转写用例
     */
    public TaskTransitionController(TaskTransitionService transitionService) {
        this.transitionService = transitionService;
    }

    /**
     * 开始任务（{@code TODO} / {@code REOPENED → IN_PROGRESS}）。
     *
     * @param taskId  任务标识
     * @param request 流转请求（只有 {@code version}）
     * @return 流转后的状态视图
     */
    @Operation(summary = "开始任务")
    @RequiresPermission("task:update")
    @PostMapping("/{taskId}/start")
    public Result<TaskTransitionResponse> start(
            @PathVariable long taskId, @Valid @RequestBody TransitionRequest request) {
        return Result.success(
                TaskTransitionResponse.from(transitionService.start(taskId, request.toCommand())));
    }

    /**
     * 提交评审（{@code IN_PROGRESS → REVIEW}）。
     *
     * @param taskId  任务标识
     * @param request 流转请求（只有 {@code version}）
     * @return 流转后的状态视图
     */
    @Operation(summary = "提交任务评审")
    @RequiresPermission("task:update")
    @PostMapping("/{taskId}/submit-review")
    public Result<TaskTransitionResponse> submitReview(
            @PathVariable long taskId, @Valid @RequestBody TransitionRequest request) {
        return Result.success(
                TaskTransitionResponse.from(
                        transitionService.submitReview(taskId, request.toCommand())));
    }

    /**
     * 完成任务（{@code REVIEW → DONE}）。
     *
     * <p>跳步（如从 {@code TODO} 直接完成）返回 409
     * {@code TASK_STATUS_TRANSITION_INVALID}，消息里含当前状态与允许的动作
     * （契约 §4.4），且<strong>数据未被修改</strong>。
     *
     * @param taskId  任务标识
     * @param request 流转请求（只有 {@code version}）
     * @return 流转后的状态视图
     */
    @Operation(summary = "完成任务")
    @RequiresPermission("task:update")
    @PostMapping("/{taskId}/complete")
    public Result<TaskTransitionResponse> complete(
            @PathVariable long taskId, @Valid @RequestBody TransitionRequest request) {
        return Result.success(
                TaskTransitionResponse.from(
                        transitionService.complete(taskId, request.toCommand())));
    }

    /**
     * 请求修改（{@code REVIEW → IN_PROGRESS}，<strong>理由必填</strong>）。
     *
     * <p>驳回而不说原因会让提交者无从修改，因此 {@code reason} 是必填字段
     * （契约 §4.1）。
     *
     * @param taskId  任务标识
     * @param request 请求修改请求
     * @return 流转后的状态视图
     */
    @Operation(summary = "请求修改")
    @RequiresPermission("task:update")
    @PostMapping("/{taskId}/request-changes")
    public Result<TaskTransitionResponse> requestChanges(
            @PathVariable long taskId, @Valid @RequestBody RequestChangesRequest request) {
        return Result.success(
                TaskTransitionResponse.from(
                        transitionService.requestChanges(taskId, request.toCommand())));
    }

    /**
     * 取消任务（<strong>高危</strong>，需二次确认，<strong>理由必填</strong>）。
     *
     * <p><strong>取消是任务的「删除」语义</strong>（契约 §3.8）：M08 没有
     * {@code DELETE /tasks/{taskId}}——任务被用例、工时、变更记录与审计引用，
     * 物理删除会让这些引用悬空。「不要这个任务了」用取消表达。
     *
     * <p>漏传 {@code confirmed} 返回 428 {@code CONFIRMATION_REQUIRED}，
     * 而不是被当成未确认的 400（契约 §1.8）。
     *
     * @param taskId  任务标识
     * @param request 取消请求
     * @return 流转后的状态视图
     */
    @Operation(summary = "取消任务")
    @RequiresPermission("task:cancel")
    @PostMapping("/{taskId}/cancel")
    public Result<TaskTransitionResponse> cancel(
            @PathVariable long taskId, @Valid @RequestBody CancelTaskRequest request) {
        return Result.success(
                TaskTransitionResponse.from(transitionService.cancel(taskId, request.toCommand())));
    }

    /**
     * 重开任务（{@code DONE → REOPENED}，<strong>仅 Bug</strong>，<strong>理由必填</strong>）。
     *
     * <p>非 Bug 的任务返回 409 {@code TASK_REOPEN_ONLY_FOR_BUG}；重开会清空
     * {@code completedAt} 并写 {@code reopenedAt} + {@code reopenReason}。
     * 它不要求二次确认（决策 D51 的反面：重开是可逆的）。
     *
     * @param taskId  任务标识
     * @param request 重开请求
     * @return 流转后的状态视图
     */
    @Operation(summary = "重开任务")
    @RequiresPermission("task:reopen")
    @PostMapping("/{taskId}/reopen")
    public Result<TaskTransitionResponse> reopen(
            @PathVariable long taskId, @Valid @RequestBody ReopenTaskRequest request) {
        return Result.success(
                TaskTransitionResponse.from(transitionService.reopen(taskId, request.toCommand())));
    }

    /**
     * 确认修复（{@code DONE → VERIFIED}，<strong>仅 Bug</strong>，<strong>四眼原则</strong>）。
     *
     * <p><strong>不要求二次确认</strong>（决策 D51）：确认修复是收敛动作，
     * 且四眼原则已提供了足够的把关。当前用户就是负责人时返回
     * {@code TASK_VERIFY_SAME_AS_ASSIGNEE}（409），消息点明原因。
     *
     * @param taskId  任务标识
     * @param request 流转请求（只有 {@code version}）
     * @return 流转后的状态视图
     */
    @Operation(summary = "确认修复")
    @RequiresPermission("task:verify")
    @PostMapping("/{taskId}/verify")
    public Result<TaskTransitionResponse> verify(
            @PathVariable long taskId, @Valid @RequestBody TransitionRequest request) {
        return Result.success(
                TaskTransitionResponse.from(transitionService.verify(taskId, request.toCommand())));
    }
}
