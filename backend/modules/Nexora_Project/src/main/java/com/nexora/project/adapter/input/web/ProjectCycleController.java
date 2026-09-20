package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.CycleCloseResponse;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectCycleResponse;
import com.nexora.project.adapter.input.web.dto.SaveProjectCycleRequest;
import com.nexora.project.application.ProjectCycleCommandService;
import com.nexora.project.application.ProjectCycleQueryService;
import com.nexora.project.application.command.SaveProjectCycleCommand;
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
 * 项目迭代接口。
 *
 * <p>对应 {@code 04-api-contract.md} §4，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>读用 {@code project:view}，写用 {@code project:cycle:manage}</strong>：
 * 两者不同，因此本控制器<strong>一律把权限点写在方法上</strong>（§5.3）。
 * 类级注解 + 方法级覆盖依赖「方法级优先」这一实现细节——一旦拦截器实现改成
 * 「合并」，写接口会静默降级为只读权限，而这是安全缺陷且测试很难发现。
 *
 * <p><strong>同一项目同时只能有一个 {@code ACTIVE} 迭代</strong>：
 * 服务层先拦一次以给出可读的错误码，库层的部分唯一索引
 * {@code uk_project_cycle_active} 是最终保证（并发下只有库约束是可靠的）。
 *
 * <p><strong>关闭迭代不搬运未完成任务</strong>（{@code 02-domain-model.md} §4.3）：
 * 响应里的 {@code unfinishedHint} 是纯文本提示——M06 不知道有多少未完成项（那在 M08），
 * 给一个「可能仍有」的提示是为了让用户知道<strong>我们没有搬</strong>，
 * 而不是让他以为「关了就自动搬好了」。
 *
 * <p><strong>只允许删除 {@code PLANNED} 迭代</strong>：删掉已关闭的迭代会丢失
 * 「那段时间做了什么」——那是历史事实，不是配置。
 */
@Tag(name = "项目迭代", description = "迭代的增删改与状态流转")
@RestController
@RequestMapping("/api/v1/projects/{id}/cycles")
public class ProjectCycleController {

    private final ProjectCycleQueryService queryService;
    private final ProjectCycleCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   迭代读用例
     * @param commandService 迭代写用例
     */
    public ProjectCycleController(
            ProjectCycleQueryService queryService, ProjectCycleCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 迭代列表（按开始日期倒序）。
     *
     * @param id     项目标识
     * @param status 状态筛选（{@code PLANNED} / {@code ACTIVE} / {@code COMPLETED}），可为 {@code null}
     * @return 迭代列表
     */
    @Operation(summary = "查询迭代列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectCycleResponse>> list(
            @PathVariable long id, @RequestParam(required = false) String status) {
        return Result.success(
                queryService.list(id, status).stream().map(ProjectCycleResponse::from).toList());
    }

    /**
     * 新建迭代（状态为 {@code PLANNED}）。
     *
     * @param id      项目标识
     * @param request 保存请求
     * @return 新迭代标识（201）
     */
    @Operation(summary = "新建迭代")
    @RequiresPermission("project:cycle:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(
            @PathVariable long id, @Valid @RequestBody SaveProjectCycleRequest request) {
        long cycleId = commandService.create(id, toCommand(request));
        return Result.success(new IdResponse(cycleId));
    }

    /**
     * 修改迭代（名称 / 目标 / 时间盒）。
     *
     * <p>{@code COMPLETED} 迭代不可修改：已关闭的时间盒是历史事实，
     * 改它会让「关闭时的目标是什么」无从追溯。
     *
     * @param id      项目标识
     * @param cycleId 迭代标识
     * @param request 保存请求
     * @return 空响应
     */
    @Operation(summary = "修改迭代")
    @RequiresPermission("project:cycle:manage")
    @PatchMapping("/{cycleId}")
    public Result<Void> update(
            @PathVariable long id,
            @PathVariable long cycleId,
            @Valid @RequestBody SaveProjectCycleRequest request) {
        commandService.update(id, cycleId, toCommand(request));
        return Result.success();
    }

    /**
     * 激活迭代（{@code PLANNED → ACTIVE}）。
     *
     * <p>已有进行中迭代时返回 {@code PROJECT_CYCLE_STATE_INVALID}（409）。
     *
     * @param id      项目标识
     * @param cycleId 迭代标识
     * @return 空响应
     */
    @Operation(summary = "激活迭代")
    @RequiresPermission("project:cycle:manage")
    @PostMapping("/{cycleId}/activate")
    public Result<Void> activate(@PathVariable long id, @PathVariable long cycleId) {
        commandService.activate(id, cycleId);
        return Result.success();
    }

    /**
     * 关闭迭代（{@code ACTIVE → COMPLETED}）。
     *
     * @param id      项目标识
     * @param cycleId 迭代标识
     * @return 关闭结果与未完成项提示
     */
    @Operation(summary = "关闭迭代")
    @RequiresPermission("project:cycle:manage")
    @PostMapping("/{cycleId}/close")
    public Result<CycleCloseResponse> close(@PathVariable long id, @PathVariable long cycleId) {
        String hint = commandService.close(id, cycleId);
        return Result.success(new CycleCloseResponse(cycleId, "COMPLETED", hint));
    }

    /**
     * 删除迭代（<strong>只允许 {@code PLANNED}</strong>）。
     *
     * @param id      项目标识
     * @param cycleId 迭代标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除迭代")
    @RequiresPermission("project:cycle:manage")
    @DeleteMapping("/{cycleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long cycleId) {
        commandService.delete(id, cycleId);
        return Result.success();
    }

    /**
     * 把请求转成应用层命令。
     *
     * @param request 保存请求
     * @return 保存命令
     */
    private static SaveProjectCycleCommand toCommand(SaveProjectCycleRequest request) {
        return new SaveProjectCycleCommand(
                request.name(), request.goal(), request.startDate(), request.endDate());
    }
}
