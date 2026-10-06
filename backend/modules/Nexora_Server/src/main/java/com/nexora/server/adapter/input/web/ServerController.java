package com.nexora.server.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.AssignCredentialRequest;
import com.nexora.server.adapter.input.web.dto.AssignGroupRequest;
import com.nexora.server.adapter.input.web.dto.CreateServerRequest;
import com.nexora.server.adapter.input.web.dto.ReplaceTagsRequest;
import com.nexora.server.adapter.input.web.dto.ServerDetailResponse;
import com.nexora.server.adapter.input.web.dto.ServerMetricSampleResponse;
import com.nexora.server.adapter.input.web.dto.ServerPortResponse;
import com.nexora.server.adapter.input.web.dto.ServerSummaryResponse;
import com.nexora.server.adapter.input.web.dto.ServerTagResponse;
import com.nexora.server.adapter.input.web.dto.UpdateServerRequest;
import com.nexora.server.application.ServerCommandService;
import com.nexora.server.application.ServerObservationQueryService;
import com.nexora.server.application.ServerQueryService;
import com.nexora.server.application.ServerTagQueryService;
import com.nexora.server.application.command.CreateServerCommand;
import com.nexora.server.application.command.DeleteServerCommand;
import com.nexora.server.application.command.UpdateServerCommand;
import com.nexora.server.application.query.ServerListView;
import com.nexora.server.application.query.ServerQuery;
import com.nexora.server.domain.model.Server;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器主聚合接口（列表 / 登记 / 详情 / 更新 / 删除 / 绑定 / 标签）。
 *
 * <p>对应 {@code 04-api-contract.md} §1.1 的端点 1–5、7–10。
 *
 * <h2>⚠️ 查询参数用 {@code pageNumber} 而不是 {@code page}</h2>
 * <p>与 M06–M09 的实现一致（契约 §2.1 逐字写明）。
 * 用 {@code page} 会让前端的公共分页组件<strong>在这一处失效且不报错</strong>
 * （参数名不匹配时 Spring 用默认值 1，表现为「翻页没反应」）。
 *
 * <h2>⚠️ {@code environment} / {@code onlineStatus} 是<u>单值</u></h2>
 * <p>多值会被判非法并 400（契约 §2.1）。只有 {@code tagIds} 是逗号分隔的多值。
 *
 * <h2>⚠️ 连接类端点（连接测试 / 命令 / 终端 / 文件）<u>不在</u>本控制器</h2>
 * <p>它们有各自的权限点与请求形状，拆出去可以让每个类都留在
 * Checkstyle 的 300 行门禁内（与 M09 拆控制器的理由相同）。
 */
@Tag(name = "服务器", description = "服务器的登记、查询与维护")
@RestController
@RequestMapping("/api/v1")
public class ServerController {

    private final ServerCommandService commandService;
    private final ServerQueryService queryService;
    private final ServerTagQueryService tagQueryService;
    private final ServerObservationQueryService observationQueryService;

    /**
     * 构造控制器。
     *
     * @param commandService           服务器写用例
     * @param queryService             服务器读用例
     * @param tagQueryService          标签读用例（供 {@code GET /servers/{id}/tags}）
     * @param observationQueryService  观测读用例（供详情的端口与指标）
     */
    public ServerController(
            ServerCommandService commandService,
            ServerQueryService queryService,
            ServerTagQueryService tagQueryService,
            ServerObservationQueryService observationQueryService) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.tagQueryService = tagQueryService;
        this.observationQueryService = observationQueryService;
    }

    /**
     * 服务器列表。
     *
     * @param keyword      名称关键字，可为 {@code null}
     * @param groupId      分组筛选，可为 {@code null}
     * @param environment  环境（单值），可为 {@code null}
     * @param onlineStatus 在线状态（单值），可为 {@code null}
     * @param tagIds       标签（逗号分隔），可为 {@code null}
     * @param pageNumber   页码，从 1 开始
     * @param pageSize     每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询服务器列表")
    @RequiresPermission("server:view")
    @GetMapping("/servers")
    public Result<PageResult<ServerSummaryResponse>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long groupId,
            @RequestParam(required = false) String environment,
            @RequestParam(required = false) String onlineStatus,
            @RequestParam(required = false) String tagIds,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        ServerQuery query = new ServerQuery(
                0L, pageNumber, pageSize, keyword, groupId,
                ServerWebSupport.serverEnvironmentOf(environment),
                ServerWebSupport.onlineStatusOf(onlineStatus),
                ServerWebSupport.tagIdsOf(tagIds));
        PageSlice<ServerListView> slice = queryService.list(query);
        return Result.success(PageResult.of(
                slice.items().stream().map(ServerSummaryResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()));
    }

    /**
     * 登记服务器。
     *
     * @param request 请求体
     * @return 新服务器的列表项读模型
     */
    @Operation(summary = "登记服务器")
    @RequiresPermission("server:create")
    @PostMapping("/servers")
    public Result<ServerSummaryResponse> create(@Valid @RequestBody CreateServerRequest request) {
        Server created = commandService.create(new CreateServerCommand(
                request.name(), request.host(), request.port(), request.sshUser(),
                request.credentialId(), request.groupId(),
                ServerWebSupport.serverEnvironmentOf(request.environment()),
                request.description(), ServerWebSupport.tagIdsOf(request.tagIds())));
        return Result.success(ServerSummaryResponse.from(queryService.detail(idOf(created)).summary()));
    }

    /**
     * 服务器详情（<strong>含端口与最近指标</strong>）。
     *
     * <p>⚠️ 端口与指标来自 {@code ServerObservationQueryService} ——
     * 「详情」与「观测」是两个不同的读取面，但契约 §2.3 把它们
     * 放在<strong>同一个响应</strong>里，因此在<strong>本层组装</strong>。
     *
     * <p>⚠️ {@code latestMetrics} 在<strong>采集失败时是 {@code null}，不是 0</strong> ——
     * 前端必须渲染成「—」，不能渲染成 {@code 0%}。
     *
     * @param serverId 服务器标识
     * @return 详情
     */
    @Operation(summary = "查询服务器详情")
    @RequiresPermission("server:view")
    @GetMapping("/servers/{serverId}")
    public Result<ServerDetailResponse> detail(@PathVariable long serverId) {
        return Result.success(ServerDetailResponse.from(
                queryService.detail(serverId),
                observationQueryService.ports(serverId).stream()
                        .map(ServerPortResponse::from)
                        .toList(),
                observationQueryService.latestMetrics(serverId)
                        .map(ServerMetricSampleResponse::from)
                        .orElse(null)));
    }

    /**
     * 更新服务器（{@code PATCH} 语义）。
     *
     * @param serverId 服务器标识
     * @param request  请求体
     * @return 更新后的列表项读模型
     */
    @Operation(summary = "更新服务器")
    @RequiresPermission("server:update")
    @PatchMapping("/servers/{serverId}")
    public Result<ServerSummaryResponse> update(
            @PathVariable long serverId, @Valid @RequestBody UpdateServerRequest request) {
        commandService.update(new UpdateServerCommand(
                serverId, request.version(), request.name(), request.host(), request.port(),
                request.sshUser(), request.credentialId(), request.clearCredential(),
                request.groupId(), request.clearGroup(),
                ServerWebSupport.serverEnvironmentOf(request.environment()),
                request.description(), request.clearDescription()));
        return Result.success(ServerSummaryResponse.from(queryService.detail(serverId).summary()));
    }

    /**
     * 删除服务器（软删除；{@code PROD} 环境需二次确认）。
     *
     * <p>⚠️ {@code version} 走 <strong>query 参数</strong>：
     * 部分客户端与代理<strong>会丢弃 {@code DELETE} 的 body</strong>
     * （与 M09 同一取舍）。
     *
     * @param serverId  服务器标识
     * @param version   乐观锁版本
     * @param confirmed 二次确认标记（{@code PROD} 必需）
     * @return 空结果
     */
    @Operation(summary = "删除服务器")
    @RequiresPermission("server:delete")
    @DeleteMapping("/servers/{serverId}")
    public Result<Void> delete(
            @PathVariable long serverId,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(new DeleteServerCommand(serverId, version, confirmed));
        return Result.success();
    }

    /**
     * 绑定 / 解绑凭据。
     *
     * @param serverId 服务器标识
     * @param request  请求体（{@code credentialId} 为 {@code null} 表示解绑）
     * @return 更新后的列表项读模型
     */
    @Operation(summary = "绑定凭据到服务器")
    @RequiresPermission("server:credential:assign")
    @PutMapping("/servers/{serverId}/credential")
    public Result<ServerSummaryResponse> assignCredential(
            @PathVariable long serverId, @Valid @RequestBody AssignCredentialRequest request) {
        commandService.assignCredential(serverId, request.credentialId(), request.version());
        return Result.success(ServerSummaryResponse.from(queryService.detail(serverId).summary()));
    }

    /**
     * 改分组。
     *
     * @param serverId 服务器标识
     * @param request  请求体（{@code groupId} 为 {@code null} 表示未分组）
     * @return 更新后的列表项读模型
     */
    @Operation(summary = "设置服务器分组")
    @RequiresPermission("server:update")
    @PutMapping("/servers/{serverId}/group")
    public Result<ServerSummaryResponse> assignGroup(
            @PathVariable long serverId, @Valid @RequestBody AssignGroupRequest request) {
        commandService.assignGroup(serverId, request.groupId(), request.version());
        return Result.success(ServerSummaryResponse.from(queryService.detail(serverId).summary()));
    }

    /**
     * 取某服务器的标签（**完整的标签对象**，不是 id）。
     *
     * @param serverId 服务器标识
     * @return 标签列表
     */
    @Operation(summary = "查询服务器的标签")
    @RequiresPermission("server:view")
    @GetMapping("/servers/{serverId}/tags")
    public Result<List<ServerTagResponse>> tags(@PathVariable long serverId) {
        List<Long> tagIds = queryService.detail(serverId).summary().tagIds();
        return Result.success(tagQueryService.list().stream()
                .filter(tag -> tagIds.contains(tag.id()))
                .map(ServerTagResponse::from)
                .toList());
    }

    /**
     * 整体替换某服务器的标签（**空列表 = 清空**）。
     *
     * @param serverId 服务器标识
     * @param request  请求体
     * @return 更新后的标签列表
     */
    @Operation(summary = "整体替换服务器标签")
    @RequiresPermission("server:tag:replace")
    @PutMapping("/servers/{serverId}/tags")
    public Result<List<ServerTagResponse>> replaceTags(
            @PathVariable long serverId, @Valid @RequestBody ReplaceTagsRequest request) {
        commandService.replaceTags(serverId, ServerWebSupport.tagIdsOf(request.tagIds()));
        return tags(serverId);
    }

    /**
     * 取聚合的标识（**落库后必非空**）。
     *
     * @param server 服务器
     * @return 标识
     * @throws IllegalStateException 标识为空（说明仓储的 {@code insert} 没回填主键）
     */
    private static long idOf(Server server) {
        Long id = server.id();
        if (id == null) {
            throw new IllegalStateException("服务器落库后标识为空 —— 仓储的 insert 没有回填主键");
        }
        return id;
    }
}
