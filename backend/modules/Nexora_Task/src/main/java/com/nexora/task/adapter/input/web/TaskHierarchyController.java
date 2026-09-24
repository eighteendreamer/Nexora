package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.MoveTaskRequest;
import com.nexora.task.adapter.input.web.dto.TaskMoveResponse;
import com.nexora.task.application.TaskHierarchyCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务层级接口（移动，改父）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>为什么树视图不在这个类</strong>：树的路径是
 * {@code /api/v1/projects/{projectId}/tasks/tree}，它挂在项目下而不是任务下，
 * 与项目内列表同属一组（见 {@link TaskProjectController}）。
 * 把两个不同的 URL 前缀放进同一个控制器会让「这个类的权限前缀是什么」
 * 无法从注解上一眼看出来。
 *
 * <p><strong>移动是唯一能改变 {@code path} 与 {@code depth} 的动作</strong>：
 * 它同时改自身的物化路径与整棵子树的路径前缀，因此是<strong>高危</strong>操作
 * （会批量改后代的物化路径），需要二次确认。六项校验（父存在 / 父可见 / 同项目 /
 * 非自身 / 不产生环 / 深度不超限）在领域层，控制器不参与。
 *
 * <p><strong>响应里的 {@code affectedCount} 让批量副作用可见</strong>：
 * 前端据此提示「本次移动影响 3 个任务」——不回传它，用户只会看到「移动成功」
 * 而库里已有若干行的 {@code path} 被改了（契约 §3.7）。
 */
@Tag(name = "任务层级", description = "任务树的移动")
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskHierarchyController {

    private final TaskHierarchyCommandService hierarchyCommandService;

    /**
     * 构造控制器。
     *
     * @param hierarchyCommandService 层级写用例
     */
    public TaskHierarchyController(TaskHierarchyCommandService hierarchyCommandService) {
        this.hierarchyCommandService = hierarchyCommandService;
    }

    /**
     * 移动任务（改父，<strong>高危</strong>，需二次确认）。
     *
     * <p><strong>{@code parentId} 为 {@code null} = 移到根</strong>（合法）：
     * 与分配负责人同因用 {@code PUT} 表达槽位语义——{@code PATCH} 无法区分
     * 「不改父」与「移到根」。
     *
     * <p>漏传 {@code confirmed} 返回 428 {@code CONFIRMATION_REQUIRED}。
     *
     * @param taskId  任务标识
     * @param request 移动请求
     * @return 移动结果（含受影响的子树节点数）
     */
    @Operation(summary = "移动任务")
    @RequiresPermission("task:move")
    @PutMapping("/{taskId}/parent")
    public Result<TaskMoveResponse> move(
            @PathVariable long taskId, @Valid @RequestBody MoveTaskRequest request) {
        return Result.success(
                TaskMoveResponse.from(
                        hierarchyCommandService.move(taskId, request.toCommand())));
    }
}
