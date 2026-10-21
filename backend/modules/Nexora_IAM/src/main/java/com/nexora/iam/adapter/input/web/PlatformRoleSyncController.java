package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.ConsolidateRoleCopiesRequest;
import com.nexora.iam.adapter.input.web.dto.ConsolidateRoleCopiesResponse;
import com.nexora.iam.adapter.input.web.dto.SyncBuiltInRolesRequest;
import com.nexora.iam.adapter.input.web.dto.SyncBuiltInRolesResponse;
import com.nexora.iam.application.BuiltInRoleSyncService;
import com.nexora.iam.application.RoleConsolidationService;
import com.nexora.iam.application.command.ConsolidateRoleCopiesCommand;
import com.nexora.iam.application.command.SyncBuiltInRolesCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内置角色权限同步（{@code O-55} 方案 ② —— 平台级）。
 *
 * <h2>⚠️⚠️ 它解决的问题（一句话）</h2>
 * <p>「每个新模块的权限点对<b>已存在的租户</b>永远不生效」——
 * 因为 {@code ensureForTenant} 跳过已存在角色，而启动刷新**只刷 {@code tenant_id = 0}**（O-13 的边界）。
 * 表现：租户所有者进不去新模块、所有接口 403，**且不报错**。
 *
 * <h2>⚠️ 为什么是独立路径 + {@code iam:platform:manage}</h2>
 * <p>照 {@link PlatformUserController} 的先例：跨租户操作必须走平台路径，
 * 权限点只在平台租户内被 {@code PLATFORM_ADMIN} 持有 ——
 * 这样它<b>天然无法被任何租户内的角色调用</b>（不用在每个调用点判「这个 tenantId 是不是他自己的」）。
 *
 * <h2>⚠️ 为什么默认 dry-run</h2>
 * <p>这个动作会<b>加回租户刻意删掉的权限点</b>（库里无法区分「没给过」与「被删了」）。
 * → 不传 {@code dryRun} 时只算不写（缺省选安全的一侧，{@code MEMORY.md} 4.16）；
 * 真执行要 {@code dryRun:false} + {@code confirmed:true}，并写审计。
 */
@Tag(name = "IAM 平台级", description = "内置角色权限同步（仅平台管理员；默认 dry-run）")
@RestController
@RequestMapping("/api/v1/iam")
public class PlatformRoleSyncController {

    private final BuiltInRoleSyncService syncService;

    private final RoleConsolidationService consolidationService;

    /**
     * 构造。
     *
     * @param syncService           同步服务
     * @param consolidationService  角色副本合并服务
     */
    public PlatformRoleSyncController(
            BuiltInRoleSyncService syncService,
            RoleConsolidationService consolidationService) {
        this.syncService = syncService;
        this.consolidationService = consolidationService;
    }

    /**
     * 同步指定租户的内置角色权限。
     *
     * @param tenantId 目标租户
     * @param request  请求（⚠️ 不传 {@code dryRun} = 只算不写）
     * @return 每个角色的差异
     */
    @PostMapping("/platform/tenants/{tenantId}/roles/sync-builtin")
    @RequiresPermission("iam:platform:manage")
    @Operation(summary = "同步内置角色权限（⚠️ 默认 dry-run；执行会加回被删掉的点，并写审计）")
    public Result<SyncBuiltInRolesResponse> sync(
            @PathVariable long tenantId, @RequestBody SyncBuiltInRolesRequest request) {
        return Result.success(SyncBuiltInRolesResponse.of(syncService.sync(
                new SyncBuiltInRolesCommand(
                        tenantId,
                        request.roleCodes(),
                        request.isDryRun(),
                        request.confirmed(),
                        WebSupport.currentUserId()))));
    }

    /**
     * 把租户的**内置角色副本**合并回「平台模板 + 租户覆盖行」（{@code O-55} 收尾）。
     *
     * <h2>⚠️ 为什么默认 dry-run</h2>
     * <p>它会<b>改用户的角色分配</b>（改挂到模板、删副本），不可逆且影响登录后的权限。
     * → 不传 {@code dryRun} 时只算不写；执行要 {@code dryRun:false} + {@code confirmed:true}，并写审计。
     *
     * <h2>⚠️ 裁剪不会丢</h2>
     * <p>副本的权限集与模板不同时，会先把副本的权限集写成「挂在模板 id 上的租户覆盖行」，
     * 再改挂用户、最后删副本 —— 所以「租户裁剪过的内置角色」迁移后仍是裁剪后的集合。
     *
     * @param tenantId 目标租户
     * @param request  请求（⚠️ 不传 {@code dryRun} = 只算不写）
     * @return 每个角色的处理结果
     */
    @PostMapping("/platform/tenants/{tenantId}/roles/consolidate-copies")
    @RequiresPermission("iam:platform:manage")
    @Operation(summary = "合并内置角色副本到「模板 + 覆盖行」（⚠️ 默认 dry-run；执行会改用户的角色分配）")
    public Result<ConsolidateRoleCopiesResponse> consolidateCopies(
            @PathVariable long tenantId, @RequestBody ConsolidateRoleCopiesRequest request) {
        return Result.success(ConsolidateRoleCopiesResponse.of(consolidationService.consolidate(
                new ConsolidateRoleCopiesCommand(
                        tenantId,
                        request.roleCodes(),
                        request.isDryRun(),
                        request.confirmed(),
                        WebSupport.currentUserId()))));
    }
}
