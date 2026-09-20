package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.CreateProjectLabelRequest;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectLabelResponse;
import com.nexora.project.adapter.input.web.dto.UpdateProjectLabelRequest;
import com.nexora.project.application.ProjectLabelCommandService;
import com.nexora.project.application.ProjectLabelQueryService;
import com.nexora.project.application.command.SaveProjectLabelCommand;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目标签接口。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>标签是项目内私有的</strong>（{@code 02-domain-model.md} §6）：
 * 项目 A 的 {@code high} 与项目 B 的 {@code high} 是两个不同的标签，
 * 因此所有操作都挂在 {@code /projects/{id}/labels} 下，
 * 不存在「按编码操作标签」的路径。
 *
 * <p><strong>{@code code} 创建后不可修改</strong>：它会被 M08 引用。
 * 修改接口用的是另一个请求类型（不含 {@code code}），
 * 让「PATCH 不需要传 code」这件事在类型上就成立。
 *
 * <p><strong>删除标签不检查 M08 的引用</strong>：依赖方向禁止 M06 读 M08 的数据。
 * M08 应订阅 {@code ProjectLabelChangedEvent} 并自行告警
 * （与 M04 的 {@code MenuCatalogChangedEvent} → M03 的处理同一模式）。
 */
@Tag(name = "项目标签", description = "标签的增删改查")
@RestController
@RequestMapping("/api/v1/projects/{id}/labels")
public class ProjectLabelController {

    private final ProjectLabelQueryService queryService;
    private final ProjectLabelCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   标签读用例
     * @param commandService 标签写用例
     */
    public ProjectLabelController(
            ProjectLabelQueryService queryService, ProjectLabelCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 标签列表（按序号 + 编码）。
     *
     * @param id 项目标识
     * @return 标签列表
     */
    @Operation(summary = "查询标签列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectLabelResponse>> list(@PathVariable long id) {
        return Result.success(
                queryService.list(id).stream().map(ProjectLabelResponse::from).toList());
    }

    /**
     * 新建标签。
     *
     * @param id      项目标识
     * @param request 创建请求
     * @return 新标签标识（201）
     */
    @Operation(summary = "新建标签")
    @RequiresPermission("project:label:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(
            @PathVariable long id, @Valid @RequestBody CreateProjectLabelRequest request) {
        long labelId = commandService.create(id, new SaveProjectLabelCommand(
                request.code(),
                request.name(),
                request.color(),
                request.sortOrder()));
        return Result.success(new IdResponse(labelId));
    }

    /**
     * 修改标签（名称 / 颜色 / 排序，<strong>编码不可改</strong>）。
     *
     * @param id      项目标识
     * @param labelId 标签标识
     * @param request 修改请求
     * @return 空响应
     */
    @Operation(summary = "修改标签")
    @RequiresPermission("project:label:manage")
    @PatchMapping("/{labelId}")
    public Result<Void> update(
            @PathVariable long id,
            @PathVariable long labelId,
            @Valid @RequestBody UpdateProjectLabelRequest request) {
        // code 传 null：应用层在更新路径上不使用它，编码的不可变性由「类型里没有这个字段」保证
        commandService.update(id, labelId, new SaveProjectLabelCommand(
                null, request.name(), request.color(), request.sortOrder()));
        return Result.success();
    }

    /**
     * 删除标签。
     *
     * @param id      项目标识
     * @param labelId 标签标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除标签")
    @RequiresPermission("project:label:manage")
    @DeleteMapping("/{labelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long labelId) {
        commandService.delete(id, labelId);
        return Result.success();
    }
}
