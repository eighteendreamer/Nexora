package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectMilestoneResponse;
import com.nexora.project.adapter.input.web.dto.SaveProjectMilestoneRequest;
import com.nexora.project.application.ProjectMilestoneCommandService;
import com.nexora.project.application.ProjectMilestoneQueryService;
import com.nexora.project.application.command.SaveProjectMilestoneCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
 * 项目里程碑接口。
 *
 * <p>对应 {@code 04-api-contract.md} §5，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>读用 {@code project:view}，写用 {@code project:milestone:manage}</strong>，
 * 因此权限点一律写在方法上（§5.3）。
 *
 * <p><strong>里程碑没有 {@code progress} 字段</strong>（{@code 02-domain-model.md} §5）：
 * 进度在 M08 由任务推导，M06 不存也不猜。请求里带 {@code progress} 会被 Jackson
 * 静默忽略——契约里明确写「不支持」，避免使用者以为它生效了。
 *
 * <p><strong>{@code complete} 与 {@code reopen} 允许来回切换</strong>
 * （{@code 02-domain-model.md} §5 不变式 2）：里程碑不是终态机。
 * 「误标完成」是常见操作，禁止回退会把它变成「必须找 DBA」。
 *
 * <p><strong>删除里程碑是允许的</strong>：它不承载业务数据（任务不挂在里程碑上，
 * 只引用它）。审计动作 {@code project.milestone.delete} 记录了删除本身。
 */
@Tag(name = "项目里程碑", description = "里程碑的增删改与完成/重开")
@RestController
@RequestMapping("/api/v1/projects/{id}/milestones")
public class ProjectMilestoneController {

    private final ProjectMilestoneQueryService queryService;
    private final ProjectMilestoneCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   里程碑读用例
     * @param commandService 里程碑写用例
     */
    public ProjectMilestoneController(
            ProjectMilestoneQueryService queryService,
            ProjectMilestoneCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 里程碑列表（按序号 + 目标日期）。
     *
     * @param id     项目标识
     * @param status 状态筛选（{@code OPEN} / {@code COMPLETED}），可为 {@code null}
     * @return 里程碑列表
     */
    @Operation(summary = "查询里程碑列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectMilestoneResponse>> list(
            @PathVariable long id, @RequestParam(required = false) String status) {
        return Result.success(queryService.list(id, status).stream()
                .map(ProjectMilestoneResponse::from)
                .toList());
    }

    /**
     * 新建里程碑。
     *
     * @param id      项目标识
     * @param request 保存请求
     * @return 新里程碑标识（201）
     */
    @Operation(summary = "新建里程碑")
    @RequiresPermission("project:milestone:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(
            @PathVariable long id, @Valid @RequestBody SaveProjectMilestoneRequest request) {
        long milestoneId = commandService.create(id, toCommand(request));
        return Result.success(new IdResponse(milestoneId));
    }

    /**
     * 修改里程碑（名称 / 描述 / 目标日期 / 排序）。
     *
     * @param id          项目标识
     * @param milestoneId 里程碑标识
     * @param request     保存请求
     * @return 空响应
     */
    @Operation(summary = "修改里程碑")
    @RequiresPermission("project:milestone:manage")
    @PatchMapping("/{milestoneId}")
    public Result<Void> update(
            @PathVariable long id,
            @PathVariable long milestoneId,
            @Valid @RequestBody SaveProjectMilestoneRequest request) {
        commandService.update(id, milestoneId, toCommand(request));
        return Result.success();
    }

    /**
     * 完成里程碑（{@code OPEN → COMPLETED}）。
     *
     * @param id          项目标识
     * @param milestoneId 里程碑标识
     * @return 空响应
     */
    @Operation(summary = "完成里程碑")
    @RequiresPermission("project:milestone:manage")
    @PostMapping("/{milestoneId}/complete")
    public Result<Void> complete(@PathVariable long id, @PathVariable long milestoneId) {
        commandService.complete(id, milestoneId);
        return Result.success();
    }

    /**
     * 重开里程碑（{@code COMPLETED → OPEN}，允许回退）。
     *
     * @param id          项目标识
     * @param milestoneId 里程碑标识
     * @return 空响应
     */
    @Operation(summary = "重开里程碑")
    @RequiresPermission("project:milestone:manage")
    @PostMapping("/{milestoneId}/reopen")
    public Result<Void> reopen(@PathVariable long id, @PathVariable long milestoneId) {
        commandService.reopen(id, milestoneId);
        return Result.success();
    }

    /**
     * 删除里程碑。
     *
     * @param id          项目标识
     * @param milestoneId 里程碑标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除里程碑")
    @RequiresPermission("project:milestone:manage")
    @DeleteMapping("/{milestoneId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long milestoneId) {
        commandService.delete(id, milestoneId);
        return Result.success();
    }

    /**
     * 把请求转成应用层命令。
     *
     * @param request 保存请求
     * @return 保存命令
     */
    private static SaveProjectMilestoneCommand toCommand(SaveProjectMilestoneRequest request) {
        return new SaveProjectMilestoneCommand(
                request.name(),
                request.description(),
                request.targetDate(),
                request.sortOrder());
    }
}
