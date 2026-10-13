package com.nexora.database.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.adapter.input.web.dto.ConnectionResponse;
import com.nexora.database.adapter.input.web.dto.SaveConnectionRequest;
import com.nexora.database.adapter.input.web.dto.TestConnectionResponse;
import com.nexora.database.adapter.input.web.dto.UpdateConnectionRequest;
import com.nexora.database.application.ConnectionCommandService;
import com.nexora.database.application.ConnectionQueryService;
import com.nexora.database.application.ConnectionTestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 连接端点（{@code 04} §2.1 的端点 1–5：列表 / 新建 / 修改 / 软删 / 测试连接）。
 *
 * <h2>⚠️ 写端点全是 {@code database:connection:manage} 且<strong>高危</strong>（{@code 05} §1.2）</h2>
 * <p>两个理由缺一不可：它决定「平台进程去连哪个 {@code host:port}」（新出站面），
 * 且它是<strong>凭据的托管者</strong>（写它 = 决定平台拿谁的身份连什么库）。
 * {@code confirmed} 的判定在服务层（缺 → 428）。
 *
 * <h2>⚠️ 测试连接要的是 {@code view}（{@code 05} §2.3）</h2>
 * <p>只读诊断（不执行用户 SQL、不进历史、不改状态）；<strong>DISABLED 也允许测</strong>——
 * 「停用」是停「用它执行查询」，不是停「诊断它」。
 */
@Tag(name = "数据库连接", description = "连接的增改查 + 测试连接")
@RestController
@RequestMapping("/api/v1/database/connections")
public class DatabaseConnectionController {

    private final ConnectionQueryService queryService;

    private final ConnectionCommandService commandService;

    private final ConnectionTestService testService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param commandService   写服务
     * @param testService      测试连接服务
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public DatabaseConnectionController(
            ConnectionQueryService queryService,
            ConnectionCommandService commandService,
            ConnectionTestService testService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.testService = testService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 连接列表（端点 1）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("database:connection:view")
    @Operation(summary = "数据库连接列表")
    public Result<PageResult<ConnectionResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        ConnectionQueryService.ConnectionPage slice =
                queryService.page(TenantContext.requireId(), page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(ConnectionResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建连接（端点 2，<strong>高危，需二次确认</strong>；201 Created）。
     *
     * @param request 请求
     * @return 新建的连接（读模型）
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("database:connection:manage")
    @Operation(summary = "新建数据库连接（⚠️ 高危：平台将用它连接目标库）")
    public Result<ConnectionResponse> create(@Valid @RequestBody SaveConnectionRequest request) {
        long tenantId = TenantContext.requireId();
        var saved = commandService.create(
                tenantId, request.toCommand(), operatorResolver.resolve(), Instant.now());
        return Result.success(ConnectionResponse.from(queryService.detail(tenantId, saved.id())));
    }

    /**
     * 修改连接（端点 3，<strong>高危，需二次确认</strong>）。
     *
     * @param id      连接标识
     * @param request 请求（{@code null} = 不改；清空用显式 {@code clearXxx}）
     * @return 更新后的连接（读模型）
     */
    @PatchMapping("/{id}")
    @RequiresPermission("database:connection:manage")
    @Operation(summary = "修改数据库连接（含启停；凭据成对给 = 轮换）")
    public Result<ConnectionResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateConnectionRequest request) {
        long tenantId = TenantContext.requireId();
        var saved = commandService.update(
                tenantId, id, request.toCommand(), operatorResolver.resolve(), Instant.now());
        return Result.success(ConnectionResponse.from(queryService.detail(tenantId, saved.id())));
    }

    /**
     * 软删连接（端点 4，<strong>高危，需二次确认</strong>；连带软删凭据）。
     *
     * @param id        连接标识
     * @param version   期望版本（必填）
     * @param confirmed 二次确认
     * @return 空
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("database:connection:manage")
    @Operation(summary = "删除数据库连接（软删；连带删除凭据）")
    public Result<Void> delete(
            @PathVariable long id,
            @RequestParam long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(
                TenantContext.requireId(), id, version, confirmed, operatorResolver.resolve(),
                Instant.now());
        return Result.success();
    }

    /**
     * 测试连接（端点 5 —— ⚠️ **恒 200 的结论信封**，失败不是错误码）。
     *
     * @param id 连接标识
     * @return 探测结论
     */
    @PostMapping("/{id}/test")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "测试连接（恒 200 结论信封；DISABLED 也允许）")
    public Result<TestConnectionResponse> test(@PathVariable long id) {
        return Result.success(
                TestConnectionResponse.from(testService.test(TenantContext.requireId(), id)));
    }
}
