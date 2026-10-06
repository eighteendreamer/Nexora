package com.nexora.resource.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.resource.application.ResourceOperationService;
import com.nexora.resource.application.ResourceQueryService;
import com.nexora.resource.application.query.ResourceViews.ApplicationView;
import com.nexora.resource.application.query.ResourceViews.ProcessListView;
import com.nexora.resource.application.query.ResourceViews.ServerResourceView;
import com.nexora.resource.domain.model.ResourceContainerRef;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 资源读端点（{@code 04-api-contract} §2.2 的 3 个 + §2.5 的进程）。
 *
 * <h2>⚠️⚠️ {@code GET /servers/{id}/resources} <u>一次给全部 6 类</u></h2>
 * <p>拆成 6 次请求会让页面<strong>逐块闪烁</strong>，
 * 且<strong>6 次请求之间数据可能不一致</strong>（第 3 次请求时刚好又跑了一轮发现）。
 * <p><strong>判据：同一个页面同时展示的数据，应当来自同一次请求。</strong>
 *
 * <h2>⚠️ 参数名是 {@code pageNumber} 而不是 {@code page}</h2>
 * <p>与 M06–M10 一致 —— 用 {@code page} 会让前端的公共分页组件
 * <strong>在这一处失效且不报错</strong>。
 *
 * <h2>⚠️ {@code state} 是<u>单值</u></h2>
 * <p>与 M06–M10 同一处理（多值会被判非法并 400）。
 */
@Tag(name = "资源", description = "资源清单、容器与应用")
@RestController
@RequestMapping("/api/v1")
public class ResourceController {

    private final ResourceQueryService queryService;
    private final ResourceOperationService operationService;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param operationService 操作服务（**只用于「列进程」这个只读命令**）
     */
    public ResourceController(
            ResourceQueryService queryService, ResourceOperationService operationService) {
        this.queryService = queryService;
        this.operationService = operationService;
    }

    /**
     * 一台服务器的完整资源（6 类一次给）。
     *
     * @param serverId 服务器标识
     * @return 资源视图
     */
    @GetMapping("/servers/{serverId}/resources")
    @RequiresPermission("resource:view")
    @Operation(summary = "服务器的全部资源（6 类一次给）")
    public Result<ServerResourceView> serverResources(@PathVariable long serverId) {
        return Result.success(queryService.serverResources(serverId));
    }

    /**
     * 跨服务器列容器。
     *
     * @param serverId   服务器标识（可选）
     * @param state      状态（可选，**单值**）
     * @param keyword    名称关键字（可选）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping("/resources/containers")
    @RequiresPermission("resource:view")
    @Operation(summary = "跨服务器的容器清单")
    public Result<PageResult<ResourceContainerRef>> containers(
            @RequestParam(required = false) Long serverId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(
                queryService.listContainers(serverId, state, keyword, pageNumber, pageSize));
    }

    /**
     * 跨服务器列应用（**「应用」页用**，含**读时现算**的建议）。
     *
     * <h2>⚠️⚠️ 路径是 {@code /resources/applications} 而不是 {@code /servers/{id}/applications}</h2>
     * <p>{@code 07-ui-pages} §2.5 的列里有<strong>「来源（所属服务器）」</strong> ——
     * 这说明「应用」页<strong>是跨服务器的</strong>，与 {@code /resources/containers} 同形。
     * <p>⚠️ 而「某台服务器上的应用」由 {@code GET /servers/{id}/resources} 一并返回
     * （{@code ServerResourceView.applications}）—— 不需要第二条路径。
     *
     * <p>⚠️ 传 {@code serverId} 即可退化成「某台服务器的应用」，因此一个端点覆盖两种用法。
     *
     * @param serverId   服务器标识（可选）
     * @param projectId  项目标识（可选）—— 非空时是「某个项目下的应用」
     * @param keyword    应用名 / 身份关键字（可选）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping("/resources/applications")
    @RequiresPermission("resource:view")
    @Operation(summary = "跨服务器的应用清单（含「应用 → 项目」建议）")
    public Result<PageResult<ApplicationView>> applications(
            @RequestParam(required = false) Long serverId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(
                queryService.listApplications(serverId, projectId, keyword, pageNumber, pageSize));
    }

    /**
     * 列进程（**按需拉取，不落库**）。
     *
     * <p>⚠️ 返回的是<strong>结构化的快照</strong>（{@code 04-api-contract} §3.7），
     * 不是 {@code ps} 的原始文本 —— 界面要显示 CPU% 与内存%，
     * 而它们必须由解析器从 {@code ps} 的输出里取出来。
     * <p>⚠️ 它不是分页结果：进程不落库，每拉一次都是一份新的即时快照，页码没有意义。
     *
     * @param serverId 服务器标识
     * @param limit    最多多少条（默认 100，上限 500）
     * @return 进程快照（含 {@code truncated}）
     */
    @GetMapping("/servers/{serverId}/processes")
    @RequiresPermission("resource:view")
    @Operation(summary = "进程列表（实时拉取，不保存历史）")
    public Result<ProcessListView> processes(
            @PathVariable long serverId, @RequestParam(required = false) Integer limit) {
        return Result.success(operationService.processes(serverId, limit));
    }
}
