package com.nexora.server.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.CreateServerGroupRequest;
import com.nexora.server.adapter.input.web.dto.ServerGroupResponse;
import com.nexora.server.adapter.input.web.dto.UpdateServerGroupRequest;
import com.nexora.server.application.ServerGroupCommandService;
import com.nexora.server.application.ServerGroupQueryService;
import com.nexora.server.application.command.CreateServerGroupCommand;
import com.nexora.server.application.command.DeleteServerGroupCommand;
import com.nexora.server.application.command.UpdateServerGroupCommand;
import com.nexora.server.domain.model.ServerGroup;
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
 * 服务器分组接口（{@code 04-api-contract.md} §1.3 端点 19–22）。
 *
 * <h2>⚠️ 分组<u>不是</u>权限维度</h2>
 * <p>{@code 01-module-design.md} §2.8：可见性只有<strong>两层</strong>（租户 + 权限点）。
 * 原设计稿的第 ③ 层「服务器组范围」<strong>编码阶段删掉了</strong> ——
 * 三份设计文档里两份不支持它（{@code 03-database-design} 没有那张表、
 * {@code 05-permission-matrix} 没有组级权限点）。
 *
 * <p>因此分组<strong>只是组织方式</strong>（筛选、展示），
 * <strong>不参与</strong>「能不能看/能不能改」的判定。
 *
 * <h2>⚠️ 删除分组需要二次确认，且组内有服务器时被拒</h2>
 * <p>它与删除标签一样会<strong>影响多台服务器</strong>（契约 §五）。
 * 「组内非空」的拒绝会<strong>列出服务器名</strong>，不是一个数量 ——
 * 用户需要知道是哪几台才能决定下一步。
 */
@Tag(name = "服务器分组", description = "服务器的分组管理")
@RestController
@RequestMapping("/api/v1/server-groups")
public class ServerGroupController {

    private final ServerGroupCommandService commandService;
    private final ServerGroupQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 分组写用例
     * @param queryService   分组读用例
     */
    public ServerGroupController(
            ServerGroupCommandService commandService, ServerGroupQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 分组列表（含每个组的服务器数）。
     *
     * @return 分组列表
     */
    @Operation(summary = "查询分组列表")
    @RequiresPermission("server:view")
    @GetMapping
    public Result<List<ServerGroupResponse>> list() {
        return Result.success(queryService.list().stream()
                .map(ServerGroupResponse::from)
                .toList());
    }

    /**
     * 新建分组。
     *
     * @param request 请求体
     * @return 新分组
     */
    @Operation(summary = "新建分组")
    @RequiresPermission("server:group:create")
    @PostMapping
    public Result<ServerGroupResponse> create(
            @Valid @RequestBody CreateServerGroupRequest request) {
        ServerGroup created = commandService.create(new CreateServerGroupCommand(
                request.name(), request.description(), request.sortOrder()));
        return Result.success(responseOf(created));
    }

    /**
     * 更新分组（{@code PATCH} 语义）。
     *
     * @param id      分组标识
     * @param request 请求体
     * @return 更新后的分组
     */
    @Operation(summary = "更新分组")
    @RequiresPermission("server:group:update")
    @PatchMapping("/{id}")
    public Result<ServerGroupResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateServerGroupRequest request) {
        ServerGroup updated = commandService.update(new UpdateServerGroupCommand(
                id, request.version(), request.name(), request.description(),
                request.clearDescription(), request.sortOrder()));
        return Result.success(responseOf(updated));
    }

    /**
     * 删除分组（<strong>组内有服务器时被拒</strong>）。
     *
     * @param id        分组标识
     * @param version   乐观锁版本
     * @param confirmed 必须为 {@code true}
     * @return 空结果
     */
    @Operation(summary = "删除分组")
    @RequiresPermission("server:group:delete")
    @DeleteMapping("/{id}")
    public Result<Void> delete(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(new DeleteServerGroupCommand(id, version, confirmed));
        return Result.success();
    }

    /**
     * 取某个分组的读模型（从列表里筛 —— 分组是小的配置集）。
     *
     * @param group 分组
     * @return 读模型
     */
    private ServerGroupResponse responseOf(ServerGroup group) {
        Long id = group.id();
        return queryService.list().stream()
                .filter(view -> id != null && view.id() == id)
                .findFirst()
                .map(ServerGroupResponse::from)
                .orElseThrow(() -> new IllegalStateException(
                        "分组落库后查不到 —— 仓储的 insert 没有回填主键或未提交"));
    }
}
