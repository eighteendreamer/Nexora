package com.nexora.plugin.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.plugin.application.PluginQueryService;
import com.nexora.plugin.application.PluginRegistrationCommandService;
import com.nexora.plugin.application.PluginRequests;
import com.nexora.plugin.application.PluginViews;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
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
 * 插件登记端点（{@code 04} §2.2 的 8 条）。
 *
 * <h2>⚠️⚠️ 「登记为可用」不等于「插件跑起来了」</h2>
 * <p>本平台当前版本**不装载**插件代码（{@code 01} D2301 —— JDK 21 无沙箱）。
 * 这个端点只改变「平台是否认这条登记」。→ 接口摘要与前端文案都必须写清这一点，
 * 否则会得到一个「我启用了但什么都没发生」的困惑。
 *
 * <h2>⚠️ 没有「上传插件包」端点</h2>
 * <p>同理（D2301）。⚠️ 这是**刻意不做**，不是漏了 —— {@code 09} §八 #1 有登记。
 */
@Tag(name = "插件登记", description = "扩展点插件的元数据登记 / 校验 / 启停（⚠️ 不装载代码）")
@RestController
@RequestMapping("/api/v1/plugins")
public class PluginRegistrationController {

    private final PluginQueryService queryService;

    private final PluginRegistrationCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public PluginRegistrationController(
            PluginQueryService queryService, PluginRegistrationCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 列表（端点 2）。
     *
     * @param extensionPoint 扩展点筛选
     * @param enabled        启用筛选
     * @param page           页码
     * @param pageSize       每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("plugin:view")
    @Operation(summary = "插件登记列表")
    public Result<PageResult<PluginViews.RegistrationView>> list(
            @RequestParam(required = false) String extensionPoint,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.page(extensionPoint, enabled, page, pageSize));
    }

    /**
     * 详情（端点 3）。
     *
     * @param id 标识
     * @return 视图
     */
    @GetMapping("/{id}")
    @RequiresPermission("plugin:view")
    @Operation(summary = "插件登记详情（含校验结果）")
    public Result<PluginViews.RegistrationView> detail(@PathVariable long id) {
        return Result.success(queryService.detail(id));
    }

    /**
     * 登记（端点 4 —— 201）。
     *
     * @param request 请求
     * @return 视图
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("plugin:manage")
    @Operation(summary = "登记插件（⚠️ 登记后未校验、不可用；需再调一次校验）")
    public Result<PluginViews.RegistrationView> create(
            @RequestBody PluginRequests.SavePlugin request) {
        return Result.success(commandService.create(request, Instant.now()));
    }

    /**
     * 改登记（端点 5 —— ⚠️ 会作废校验并自动停用）。
     *
     * @param id      标识
     * @param request 请求
     * @return 视图
     */
    @PatchMapping("/{id}")
    @RequiresPermission("plugin:manage")
    @Operation(summary = "改登记（⚠️ 校验结果会作废并自动停用，需重新校验）")
    public Result<PluginViews.RegistrationView> update(
            @PathVariable long id, @RequestBody PluginRequests.UpdatePlugin request) {
        return Result.success(commandService.update(id, request, Instant.now()));
    }

    /**
     * 校验（端点 6 —— ⚠️ 不通过也返回 200）。
     *
     * @param id 标识
     * @return 结果
     */
    @PostMapping("/{id}/validate")
    @RequiresPermission("plugin:manage")
    @Operation(summary = "校验（⚠️ 不通过返回 200 + passed=false —— 校验是动作，不是错误）")
    public Result<PluginViews.ValidationView> validate(@PathVariable long id) {
        return Result.success(commandService.validate(id, Instant.now()));
    }

    /**
     * 登记为可用（端点 7 —— ⚠️ 未校验 → 428）。
     *
     * @param id      标识
     * @param request 请求
     * @return 视图
     */
    @PostMapping("/{id}/enable")
    @RequiresPermission("plugin:manage")
    @Operation(summary = "登记为可用（⚠️ 未校验 → 428；⚠️ 不装载代码，只改治理标记）")
    public Result<PluginViews.RegistrationView> enable(
            @PathVariable long id, @RequestBody PluginRequests.StateChange request) {
        return Result.success(commandService.enable(id, request, Instant.now()));
    }

    /**
     * 停用（端点 8 —— ⚠️ 被启用的插件依赖 → 409）。
     *
     * @param id      标识
     * @param request 请求
     * @return 视图
     */
    @PostMapping("/{id}/disable")
    @RequiresPermission("plugin:manage")
    @Operation(summary = "停用（⚠️ 有启用的插件依赖它 → 409）")
    public Result<PluginViews.RegistrationView> disable(
            @PathVariable long id, @RequestBody PluginRequests.StateChange request) {
        return Result.success(commandService.disable(id, request, Instant.now()));
    }

    /**
     * 删除（端点 9 —— ⚠️ 被启用的插件依赖 → 409）。
     *
     * @param id      标识
     * @param request 请求
     * @return 空
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("plugin:manage")
    @Operation(summary = "删除登记（⚠️ 有启用的插件依赖它 → 409）")
    public Result<Void> delete(
            @PathVariable long id, @RequestBody PluginRequests.StateChange request) {
        commandService.delete(id, request);
        return Result.success(null);
    }
}
