package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.AddTaskWorkLogRequest;
import com.nexora.task.adapter.input.web.dto.DeleteTaskWorkLogRequest;
import com.nexora.task.adapter.input.web.dto.TaskWorkLogListResponse;
import com.nexora.task.adapter.input.web.dto.TaskWorkLogResponse;
import com.nexora.task.adapter.input.web.dto.UpdateTaskWorkLogRequest;
import com.nexora.task.application.TaskWorkLogCommandService;
import com.nexora.task.application.TaskWorkLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务工时接口（列表 / 登记 / 修改 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §9，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>四个动作共用 {@code task:worklog} 一个权限点</strong>：工时的写操作是
 * 一个整体能力（能记就能改就能删）。把它拆成四个权限点会让「能记但不能改」
 * 成为一个需要额外配置才有意义的中间态。
 *
 * <p><strong>{@code employeeId} 允许不是当前用户</strong>（契约 §9.1）：组长可以代记
 * 下属工时。这是刻意的——代记是真实需求，而「只能记自己的」会让每个组长都要有一个
 * 下属的账号。
 *
 * <p><strong>删除是高危</strong>（契约 §9.3）：工时是 M13 报表的输入，删掉会让报表的
 * 数字变小<strong>且不可追溯</strong>——报表不会显示「这里少了一条」。
 *
 * <p><strong>{@code totalHours} 是服务端算的求和</strong>（决策 D56）：前端不需要
 * 自己加，也就不会出现「前端用 {@code double} 加、后端用 {@code BigDecimal} 加」
 * 两套口径。它也是详情接口 {@code actualHours} 的来源。
 */
@Tag(name = "任务工时", description = "任务工时的登记、查询、修改与删除")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}/work-logs")
public class TaskWorkLogController {

    private final TaskWorkLogQueryService queryService;
    private final TaskWorkLogCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   工时读用例
     * @param commandService 工时写用例
     */
    public TaskWorkLogController(
            TaskWorkLogQueryService queryService, TaskWorkLogCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 工时列表（含服务端算的合计）。
     *
     * <p>排序固定 {@code work_date DESC, id DESC}（契约 §1.5），不接受客户端排序。
     *
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 100）
     * @return 工时列表（含 {@code totalHours}）
     */
    @Operation(summary = "查询工时列表")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<TaskWorkLogListResponse> list(
            @PathVariable long taskId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(
                TaskWorkLogListResponse.from(queryService.list(taskId, pageNumber, pageSize)));
    }

    /**
     * 登记工时。
     *
     * <p>{@code workDate} 不晚于今天（应用层校验，库层做不到）、{@code hours} 落在
     * {@code (0, 24]}。违反分别返回 {@code TASK_WORK_LOG_DATE_IN_FUTURE} /
     * {@code TASK_WORK_LOG_HOURS_INVALID}。
     *
     * @param taskId  任务标识
     * @param request 登记请求
     * @return 新工时记录
     */
    @Operation(summary = "登记工时")
    @RequiresPermission("task:worklog")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TaskWorkLogResponse> add(
            @PathVariable long taskId, @Valid @RequestBody AddTaskWorkLogRequest request) {
        return Result.success(
                TaskWorkLogResponse.from(commandService.add(taskId, request.toCommand())));
    }

    /**
     * 修改工时（{@code PATCH} 语义，<strong>要求提交完整目标值</strong>）。
     *
     * <p>工时的字段少且相互关联，把它做成「部分更新」会让「我只想改时长」与
     * 「备注被清空」同时成立。这里要求调用方提交完整的目标值。
     *
     * @param taskId    任务标识
     * @param workLogId 工时记录标识
     * @param request   修改请求
     * @return 修改后的工时记录
     */
    @Operation(summary = "修改工时")
    @RequiresPermission("task:worklog")
    @PatchMapping("/{workLogId}")
    public Result<TaskWorkLogResponse> update(
            @PathVariable long taskId,
            @PathVariable long workLogId,
            @Valid @RequestBody UpdateTaskWorkLogRequest request) {
        return Result.success(
                TaskWorkLogResponse.from(
                        commandService.update(taskId, workLogId, request.toCommand())));
    }

    /**
     * 删除工时（<strong>高危</strong>，需二次确认，{@code 204}）。
     *
     * <p>漏传 {@code confirmed} 返回 428 {@code CONFIRMATION_REQUIRED}。
     *
     * @param taskId    任务标识
     * @param workLogId 工时记录标识
     * @param request   删除请求（含二次确认）
     * @return 空响应（204）
     */
    @Operation(summary = "删除工时")
    @RequiresPermission("task:worklog")
    @DeleteMapping("/{workLogId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(
            @PathVariable long taskId,
            @PathVariable long workLogId,
            @Valid @RequestBody DeleteTaskWorkLogRequest request) {
        commandService.delete(taskId, workLogId, request.toCommand());
        return Result.success();
    }
}
