package com.nexora.server.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.CreateServerTagRequest;
import com.nexora.server.adapter.input.web.dto.ServerTagResponse;
import com.nexora.server.adapter.input.web.dto.UpdateServerTagRequest;
import com.nexora.server.application.ServerTagCommandService;
import com.nexora.server.application.ServerTagQueryService;
import com.nexora.server.application.command.CreateServerTagCommand;
import com.nexora.server.application.command.DeleteServerTagCommand;
import com.nexora.server.application.command.UpdateServerTagCommand;
import com.nexora.server.domain.model.ServerTag;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器标签接口（{@code 04-api-contract.md} §1.3 端点 23–26）。
 *
 * <h2>⚠️ 标签<u>没有</u> {@code version}</h2>
 * <p>库层没有 {@code version} 列（{@code 03-database-design}）。
 * 标签是<strong>小的配置集</strong>，两个人同时改同一个标签的概率极低，
 * 而加一列乐观锁会让「改颜色」这个轻量操作多一次往返。
 *
 * <p>⚠️ 因此本控制器的 {@code PATCH} / {@code DELETE} <strong>没有</strong>
 * {@code version} 参数 —— 与分组、凭据<strong>刻意不同</strong>。
 * 照抄它们的形状会让前端传一个被忽略的参数，而那是<strong>不报错</strong>的契约漂移。
 *
 * <h2>⚠️ {@code color} 的三种取值语义（{@code PATCH}）</h2>
 * <table border="1">
 *   <caption>color 的 PATCH 语义</caption>
 *   <tr><th>取值</th><th>含义</th></tr>
 *   <tr><td>字段缺失（{@code null}）</td><td><strong>不改</strong></td></tr>
 *   <tr><td>非空字符串</td><td>改成该颜色（须为 {@code #RGB} / {@code #RRGGBB}）</td></tr>
 *   <tr><td>空串 {@code ""}</td><td><strong>清空</strong>颜色</td></tr>
 * </table>
 *
 * <h2>⚠️ 删除标签需要二次确认</h2>
 * <p>它会<strong>影响多台服务器</strong>（契约 §五）——
 * 标签一删，所有挂它的服务器都少一个分类维度。
 */
@Tag(name = "服务器标签", description = "服务器的标签管理")
@RestController
@RequestMapping("/api/v1/server-tags")
public class ServerTagController {

    private final ServerTagCommandService commandService;
    private final ServerTagQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 标签写用例
     * @param queryService   标签读用例
     */
    public ServerTagController(
            ServerTagCommandService commandService, ServerTagQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 标签列表（含每个标签的服务器数）。
     *
     * @return 标签列表
     */
    @Operation(summary = "查询标签列表")
    @RequiresPermission("server:view")
    @GetMapping
    public Result<List<ServerTagResponse>> list() {
        return Result.success(queryService.list().stream()
                .map(ServerTagResponse::from)
                .toList());
    }

    /**
     * 新建标签。
     *
     * @param request 请求体
     * @return 新标签
     */
    @Operation(summary = "新建标签")
    @RequiresPermission("server:tag:create")
    @PostMapping
    public Result<ServerTagResponse> create(@Valid @RequestBody CreateServerTagRequest request) {
        ServerTag created = commandService.create(new CreateServerTagCommand(
                request.name(), request.color(), request.sortOrder()));
        return Result.success(responseOf(created));
    }

    /**
     * 更新标签（{@code PATCH} 语义；<strong>无 {@code version}</strong>）。
     *
     * @param id      标签标识
     * @param request 请求体
     * @return 更新后的标签
     */
    @Operation(summary = "更新标签")
    @RequiresPermission("server:tag:update")
    @PatchMapping("/{id}")
    public Result<ServerTagResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateServerTagRequest request) {
        ServerTag updated = commandService.update(new UpdateServerTagCommand(
                id, request.name(), request.color(), request.sortOrder()));
        return Result.success(responseOf(updated));
    }

    /**
     * 删除标签（<strong>需要二次确认</strong>）。
     *
     * @param id        标签标识
     * @param confirmed 必须为 {@code true}
     * @return 空结果
     */
    @Operation(summary = "删除标签")
    @RequiresPermission("server:tag:delete")
    @DeleteMapping("/{id}")
    public Result<Void> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(new DeleteServerTagCommand(id, confirmed));
        return Result.success();
    }

    /**
     * 取某个标签的读模型（从列表里筛 —— 标签是小的配置集）。
     *
     * @param tag 标签
     * @return 读模型
     */
    private ServerTagResponse responseOf(ServerTag tag) {
        Long id = tag.id();
        return queryService.list().stream()
                .filter(view -> id != null && view.id() == id)
                .findFirst()
                .map(ServerTagResponse::from)
                .orElseThrow(() -> new IllegalStateException(
                        "标签落库后查不到 —— 仓储的 insert 没有回填主键或未提交"));
    }
}
