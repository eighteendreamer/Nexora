package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.ArchiveTestProjectRequest;
import com.nexora.testcase.adapter.input.web.dto.CreateTestProjectRequest;
import com.nexora.testcase.adapter.input.web.dto.TestProjectResponse;
import com.nexora.testcase.adapter.input.web.dto.UpdateTestProjectRequest;
import com.nexora.testcase.application.TestProjectCommandService;
import com.nexora.testcase.application.TestProjectQueryService;
import com.nexora.testcase.application.query.TestProjectView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 测试项目接口（创建 / 列表 / 详情 / 更新 / 归档 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §3，权限点见 {@code 05-permission-matrix.md}。
 *
 * <p><strong>租户不接受客户端传入</strong>（契约 §1.2）：一律取自服务端上下文
 * （{@code TenantContext}，由 {@code TestCaseAccessGuard} 读取）。
 * 做成可传入的参数会让任何持有 {@code testcase:view} 的用户读到别的租户的测试项目，
 * 而这类越权<strong>不会报错</strong>，只会静默串数据。
 *
 * <p><strong>权限点写在方法上而不是类上</strong>：类级注解 + 方法级覆盖依赖
 * 「方法级优先」这一条实现细节，一旦拦截器实现改成「合并」，
 * 写接口会静默降级为只读权限。
 *
 * <p><strong>路径参数用描述性命名</strong>：{@code {testProjectId}} 而不是
 * {@code {id}}——契约是给人读的，{@code {id}} 在 OpenAPI 文档里无法自解释。
 *
 * <p><strong>数据范围与项目角色的判定不在这里</strong>：拦截器拿不到
 * {@code {testProjectId}} 对应的测试项目，因此「可见性 → 容器归档 → 项目角色」
 * 三步全部在应用层（{@code TestCaseAccessGuard}）。
 * 控制器只做「解析入参 → 调用例 → 包装响应」。
 */
@Tag(name = "测试项目", description = "测试项目的查询与维护")
@RestController
@RequestMapping("/api/v1")
public class TestProjectController {

    private final TestProjectCommandService commandService;
    private final TestProjectQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 测试项目写用例
     * @param queryService   测试项目读用例
     */
    public TestProjectController(
            TestProjectCommandService commandService,
            TestProjectQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 某项目下的测试项目列表。
     *
     * @param projectId  项目标识（来自路径）
     * @param status     状态筛选，可为 {@code null}
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 100）
     * @return 分页结果
     */
    @Operation(summary = "查询项目下的测试项目列表")
    @RequiresPermission("testcase:view")
    @GetMapping("/projects/{projectId}/test-projects")
    public Result<PageResult<TestProjectResponse>> list(
            @PathVariable long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TestProjectView> slice = queryService.list(
                projectId, TestCaseWebSupport.testProjectStatusOf(status), pageNumber, pageSize);
        // ⚠️ 带降级记录：createdByName 来自 M02（契约 §1.7 第 1 行）
        return Result.success(PageResult.of(
                slice.items().stream().map(TestProjectResponse::from).toList(),
                slice.pageNumber(),
                slice.pageSize(),
                slice.total()),
                queryService.degradations());
    }

    /**
     * 创建测试项目。
     *
     * @param projectId 项目标识（来自路径）
     * @param request   创建请求
     * @return 新测试项目的标识
     */
    @Operation(summary = "创建测试项目")
    @RequiresPermission("testcase:project:create")
    @PostMapping("/projects/{projectId}/test-projects")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Long> create(
            @PathVariable long projectId,
            @Valid @RequestBody CreateTestProjectRequest request) {
        return Result.success(commandService.create(
                new com.nexora.testcase.application.command.CreateTestProjectCommand(
                        projectId, request.name(), request.description())));
    }

    /**
     * 测试项目详情。
     *
     * @param testProjectId 测试项目标识
     * @return 详情
     */
    @Operation(summary = "查询测试项目详情")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-projects/{testProjectId}")
    public Result<TestProjectResponse> detail(@PathVariable long testProjectId) {
        // ⚠️ 带降级记录：createdByName 来自 M02
        return Result.success(TestProjectResponse.from(queryService.detail(testProjectId)),
                queryService.degradations());
    }

    /**
     * 更新测试项目（{@code PATCH} 语义）。
     *
     * @param testProjectId 测试项目标识
     * @param request       更新请求
     * @return 空结果
     */
    @Operation(summary = "更新测试项目")
    @RequiresPermission("testcase:project:update")
    @PatchMapping("/test-projects/{testProjectId}")
    public Result<Void> update(
            @PathVariable long testProjectId,
            @Valid @RequestBody UpdateTestProjectRequest request) {
        commandService.update(testProjectId, request.toCommand());
        return Result.success();
    }

    /**
     * 归档测试项目（<strong>高危 + 二次确认</strong>）。
     *
     * @param testProjectId 测试项目标识
     * @param request       归档请求
     * @return 空结果
     */
    @Operation(summary = "归档测试项目（高危，需二次确认）")
    @RequiresPermission("testcase:project:archive")
    @PostMapping("/test-projects/{testProjectId}/archive")
    public Result<Void> archive(
            @PathVariable long testProjectId,
            @Valid @RequestBody ArchiveTestProjectRequest request) {
        commandService.archive(testProjectId, request.toCommand());
        return Result.success();
    }

    /**
     * 删除测试项目（<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ {@code confirmed} 用 {@code @RequestParam} 而不是请求体：
     * 部分客户端与代理会<strong>丢弃 DELETE 的 body</strong>，
     * 那会让「我明明确认了」变成 428 且无从解释。
     *
     * @param testProjectId 测试项目标识
     * @param confirmed     是否已二次确认
     * @return 空结果
     */
    @Operation(summary = "删除测试项目（高危，需二次确认）")
    @RequiresPermission("testcase:project:delete")
    @DeleteMapping("/test-projects/{testProjectId}")
    public Result<Void> delete(
            @PathVariable long testProjectId,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(testProjectId,
                new com.nexora.testcase.application.command.DeleteTestProjectCommand(confirmed));
        return Result.success();
    }
}
