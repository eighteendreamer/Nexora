package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectDocLinkResponse;
import com.nexora.project.adapter.input.web.dto.SaveProjectDocLinkRequest;
import com.nexora.project.application.ProjectDocLinkCommandService;
import com.nexora.project.application.ProjectDocLinkQueryService;
import com.nexora.project.application.command.SaveProjectDocLinkCommand;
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
 * 项目文档链接接口。
 *
 * <p>对应 {@code 04-api-contract.md} §8，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>读写都复用 {@code project:update} / {@code project:view}</strong>，
 * 不单独立 {@code project:doc-link:manage}（{@code 05-permission-matrix.md} §3.3）：
 * 文档链接是项目的<strong>附属元数据</strong>（决策 D6），与「改项目描述」同级；
 * 单独立点会让权限点数量与业务价值不成比例。
 *
 * <p><strong>只存链接，不存文档内容</strong>（决策 D6）：M06 不抓取 URL 内容，
 * 因此没有出网请求，也就没有 SSRF 面。协议限 {@code http} / {@code https}
 * 由领域值对象与库层约束 {@code ck_project_doc_link_url_scheme} 双重保证。
 */
@Tag(name = "项目文档链接", description = "项目文档链接的增删改查")
@RestController
@RequestMapping("/api/v1/projects/{id}/doc-links")
public class ProjectDocLinkController {

    private final ProjectDocLinkQueryService queryService;
    private final ProjectDocLinkCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   文档链接读用例
     * @param commandService 文档链接写用例
     */
    public ProjectDocLinkController(
            ProjectDocLinkQueryService queryService,
            ProjectDocLinkCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 文档链接列表（按序号 + 标识）。
     *
     * @param id 项目标识
     * @return 文档链接列表
     */
    @Operation(summary = "查询文档链接列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectDocLinkResponse>> list(@PathVariable long id) {
        return Result.success(
                queryService.list(id).stream().map(ProjectDocLinkResponse::from).toList());
    }

    /**
     * 新建文档链接。
     *
     * @param id      项目标识
     * @param request 保存请求
     * @return 新链接标识（201）
     */
    @Operation(summary = "新建文档链接")
    @RequiresPermission("project:update")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(
            @PathVariable long id, @Valid @RequestBody SaveProjectDocLinkRequest request) {
        long linkId = commandService.create(id, toCommand(request));
        return Result.success(new IdResponse(linkId));
    }

    /**
     * 修改文档链接。
     *
     * @param id      项目标识
     * @param linkId  链接标识
     * @param request 保存请求
     * @return 空响应
     */
    @Operation(summary = "修改文档链接")
    @RequiresPermission("project:update")
    @PatchMapping("/{linkId}")
    public Result<Void> update(
            @PathVariable long id,
            @PathVariable long linkId,
            @Valid @RequestBody SaveProjectDocLinkRequest request) {
        commandService.update(id, linkId, toCommand(request));
        return Result.success();
    }

    /**
     * 删除文档链接。
     *
     * @param id     项目标识
     * @param linkId 链接标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除文档链接")
    @RequiresPermission("project:update")
    @DeleteMapping("/{linkId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long linkId) {
        commandService.delete(id, linkId);
        return Result.success();
    }

    /**
     * 把请求转成应用层命令。
     *
     * @param request 保存请求
     * @return 保存命令
     */
    private static SaveProjectDocLinkCommand toCommand(SaveProjectDocLinkRequest request) {
        return new SaveProjectDocLinkCommand(
                request.title(), request.url(), request.sortOrder());
    }
}
