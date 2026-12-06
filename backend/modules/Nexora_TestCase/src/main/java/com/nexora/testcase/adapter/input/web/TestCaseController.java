package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.CreateTestCaseRequest;
import com.nexora.testcase.adapter.input.web.dto.ReplaceStepsRequest;
import com.nexora.testcase.adapter.input.web.dto.TestCaseDetailResponse;
import com.nexora.testcase.adapter.input.web.dto.TestCaseSummaryResponse;
import com.nexora.testcase.adapter.input.web.dto.UpdateTestCaseRequest;
import com.nexora.testcase.application.TestCaseCommandService;
import com.nexora.testcase.application.TestCaseDetailQueryService;
import com.nexora.testcase.application.TestCaseQueryService;
import com.nexora.testcase.application.query.TestCaseSummaryView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 测试用例主聚合接口（列表 / 创建 / 详情 / 更新 / 替换步骤）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1–§4.6、§5.2。
 *
 * <p><strong>三个列表入口的区别</strong>（契约 §4.2 / §4.3 / §5.2）：
 *
 * <table border="1">
 *   <caption>三个列表入口</caption>
 *   <tr><th>路径</th><th>范围</th><th>可见性</th></tr>
 *   <tr><td>{@code /projects/{projectId}/testcases}</td>
 *       <td>某 M06 项目内</td><td>项目不可见 → 404（**不返回空列表**）</td></tr>
 *   <tr><td>{@code /testcases}</td>
 *       <td>跨项目的「池视图」</td><td>按可见项目集合过滤</td></tr>
 *   <tr><td>{@code /test-projects/{id}/test-cases}</td>
 *       <td>某测试项目内</td><td>继承所属 M06 项目的可见性</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>项目内列表不可见时返回 404 而不是空列表</strong>：
 * 空列表会让前端把「这个项目不归你」读成「这个项目还没有用例」。
 *
 * <p><strong>状态流转、协作（标签/链接/附件/关联）、历史（版本/变更记录）
 * 都不在这里</strong>：它们有各自的权限点与请求形状，拆到独立控制器
 * 可以让每个类都留在 Checkstyle 的 300 行门禁内。
 */
@Tag(name = "测试用例", description = "测试用例的查询与维护")
@RestController
@RequestMapping("/api/v1")
public class TestCaseController {

    private final TestCaseCommandService commandService;
    private final TestCaseQueryService queryService;
    private final TestCaseDetailQueryService detailQueryService;

    /**
     * 构造控制器。
     *
     * @param commandService     用例写用例
     * @param queryService       用例读用例（列表）
     * @param detailQueryService 用例详情读用例
     */
    public TestCaseController(
            TestCaseCommandService commandService,
            TestCaseQueryService queryService,
            TestCaseDetailQueryService detailQueryService) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.detailQueryService = detailQueryService;
    }

    /**
     * 池视图：跨项目用例列表。
     *
     * @param testProjectId 测试项目筛选，可为 {@code null}
     * @param testSuiteId   套件筛选，可为 {@code null}
     * @param status        状态筛选，可为 {@code null}
     * @param keyword       标题关键字，可为 {@code null}
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询用例池（跨项目）")
    @RequiresPermission("testcase:view")
    @GetMapping("/testcases")
    public Result<PageResult<TestCaseSummaryResponse>> listPool(
            @RequestParam(required = false) Long testProjectId,
            @RequestParam(required = false) Long testSuiteId,
            @RequestParam(required = false) Long requirementId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TestCaseSummaryView> slice = queryService.listPool(
                testProjectId, testSuiteId, requirementId,
                TestCaseWebSupport.testCaseStatusOf(status),
                keyword, pageNumber, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(TestCaseSummaryResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()),
                queryService.degradations());
    }

    /**
     * 项目内用例列表。
     *
     * @param projectId     项目标识（来自路径）
     * @param testProjectId 测试项目筛选，可为 {@code null}
     * @param testSuiteId   套件筛选，可为 {@code null}
     * @param status        状态筛选，可为 {@code null}
     * @param keyword       标题关键字，可为 {@code null}
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询项目内用例列表")
    @RequiresPermission("testcase:view")
    @GetMapping("/projects/{projectId}/testcases")
    public Result<PageResult<TestCaseSummaryResponse>> listByProject(
            @PathVariable long projectId,
            @RequestParam(required = false) Long testProjectId,
            @RequestParam(required = false) Long testSuiteId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TestCaseSummaryView> slice = queryService.listByProject(
                projectId, testProjectId, testSuiteId,
                TestCaseWebSupport.testCaseStatusOf(status),
                keyword, pageNumber, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(TestCaseSummaryResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()),
                queryService.degradations());
    }

    /**
     * 某测试项目下的用例列表（含「未分组」视图）。
     *
     * @param testProjectId 测试项目标识
     * @param ungrouped     只看未分组（与 {@code testSuiteId} **互斥**）
     * @param testSuiteId   套件筛选，可为 {@code null}
     * @param status        状态筛选，可为 {@code null}
     * @param keyword       标题关键字，可为 {@code null}
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询测试项目下的用例列表")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-projects/{testProjectId}/test-cases")
    public Result<PageResult<TestCaseSummaryResponse>> listByTestProject(
            @PathVariable long testProjectId,
            @RequestParam(defaultValue = "false") boolean ungrouped,
            @RequestParam(required = false) Long testSuiteId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TestCaseSummaryView> slice = queryService.listByTestProject(
                testProjectId, ungrouped, testSuiteId,
                TestCaseWebSupport.testCaseStatusOf(status),
                keyword, pageNumber, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(TestCaseSummaryResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()),
                queryService.degradations());
    }

    /**
     * 创建测试用例。
     *
     * @param testProjectId 测试项目标识（来自路径）
     * @param request       创建请求
     * @return 新用例的标识
     */
    @Operation(summary = "创建测试用例")
    @RequiresPermission("testcase:create")
    @PostMapping("/test-projects/{testProjectId}/test-cases")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Long> create(
            @PathVariable long testProjectId,
            @Valid @RequestBody CreateTestCaseRequest request) {
        // ⚠️ projectId 不由客户端提供——服务端从测试项目推导（见命令对象的说明）
        return Result.success(commandService.create(request.toCommand(testProjectId)));
    }

    /**
     * 用例详情。
     *
     * @param testCaseId 用例标识
     * @return 详情（含 {@code allowedActions}）
     */
    @Operation(summary = "查询用例详情")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-cases/{testCaseId}")
    public Result<TestCaseDetailResponse> detail(@PathVariable long testCaseId) {
        // ⚠️ 带降级记录：详情里的 requirementTitle / taskTitle / createdByName
        //    来自 M07 / M08 / M02。三者不可用时都降级为 null——不带这一半，
        //    前端会把「依赖模块挂了」读成「本来就没关联需求 / 这个人没填名字」。
        return Result.success(
                TestCaseDetailResponse.from(detailQueryService.detail(testCaseId)),
                detailQueryService.degradations());
    }

    /**
     * 更新用例基本信息（{@code PATCH} 语义）。
     *
     * @param testCaseId 用例标识
     * @param request    更新请求
     * @return 空结果
     */
    @Operation(summary = "更新用例基本信息")
    @RequiresPermission("testcase:update")
    @PatchMapping("/test-cases/{testCaseId}")
    public Result<Void> update(
            @PathVariable long testCaseId,
            @Valid @RequestBody UpdateTestCaseRequest request) {
        commandService.update(testCaseId, request.toCommand());
        return Result.success();
    }

    /**
     * 整体替换用例步骤。
     *
     * @param testCaseId 用例标识
     * @param request    替换请求
     * @return 空结果
     */
    @Operation(summary = "整体替换用例步骤")
    @RequiresPermission("testcase:update")
    @PutMapping("/test-cases/{testCaseId}/steps")
    public Result<Void> replaceSteps(
            @PathVariable long testCaseId,
            @Valid @RequestBody ReplaceStepsRequest request) {
        commandService.replaceSteps(testCaseId, request.toCommand());
        return Result.success();
    }
}
