package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.ActionResponses;
import com.nexora.testcase.adapter.input.web.dto.CreateTestSuiteRequest;
import com.nexora.testcase.adapter.input.web.dto.DeletionImpactResponse;
import com.nexora.testcase.adapter.input.web.dto.MoveTestSuiteRequest;
import com.nexora.testcase.adapter.input.web.dto.TestSuiteTreeResponse;
import com.nexora.testcase.adapter.input.web.dto.UpdateTestSuiteRequest;
import com.nexora.testcase.application.TestSuiteCommandService;
import com.nexora.testcase.application.TestSuiteQueryService;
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
 * 测试套件接口（创建 / 树 / 更新 / 移动 / 影响预览 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4 / §3.5 / §3.6。
 *
 * <p><strong>移动与删除都是高危</strong>：移动会改整棵子树的路径，
 * 删除会把其下用例退回「未分组」——两者都<strong>不可逆或影响面大</strong>，
 * 因此都要二次确认。
 *
 * <p>⚠️ <strong>删除前必须调 {@code deletion-impact}</strong>（契约 §3.6）：
 * 若该接口失败，前端必须<strong>禁用确认按钮</strong>，不降级为「直接确认」——
 * 降级的底线是「不可逆操作不能在没有完整信息时执行」。
 */
@Tag(name = "测试套件", description = "测试套件树的查询与维护")
@RestController
@RequestMapping("/api/v1")
public class TestSuiteController {

    private final TestSuiteCommandService commandService;
    private final TestSuiteQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 套件写用例
     * @param queryService   套件读用例
     */
    public TestSuiteController(
            TestSuiteCommandService commandService, TestSuiteQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 创建测试套件。
     *
     * @param testProjectId 测试项目标识（来自路径）
     * @param request       创建请求
     * @return 新套件的标识
     */
    @Operation(summary = "创建测试套件")
    @RequiresPermission("testcase:suite:create")
    @PostMapping("/test-projects/{testProjectId}/test-suites")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Long> create(
            @PathVariable long testProjectId,
            @Valid @RequestBody CreateTestSuiteRequest request) {
        return Result.success(commandService.create(request.toCommand(testProjectId)));
    }

    /**
     * 套件树。
     *
     * @param testProjectId 测试项目标识
     * @return 套件树
     */
    @Operation(summary = "查询套件树")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-projects/{testProjectId}/test-suites/tree")
    public Result<TestSuiteTreeResponse> tree(@PathVariable long testProjectId) {
        return Result.success(TestSuiteTreeResponse.from(queryService.tree(testProjectId)));
    }

    /**
     * 更新测试套件（重命名 / 调整排序）。
     *
     * @param testSuiteId 套件标识
     * @param request     更新请求
     * @return 空结果
     */
    @Operation(summary = "更新测试套件")
    @RequiresPermission("testcase:suite:update")
    @PatchMapping("/test-suites/{testSuiteId}")
    public Result<Void> update(
            @PathVariable long testSuiteId,
            @Valid @RequestBody UpdateTestSuiteRequest request) {
        commandService.update(testSuiteId, request.toCommand());
        return Result.success();
    }

    /**
     * 移动测试套件（<strong>高危 + 二次确认，含整棵子树</strong>）。
     *
     * @param testSuiteId 套件标识
     * @param request     移动请求
     * @return 移动结果（含受影响的后代行数）
     */
    @Operation(summary = "移动测试套件（高危，需二次确认）")
    @RequiresPermission("testcase:suite:update")
    @PostMapping("/test-suites/{testSuiteId}/move")
    public Result<ActionResponses.MoveSuiteResponse> move(
            @PathVariable long testSuiteId,
            @Valid @RequestBody MoveTestSuiteRequest request) {
        return Result.success(ActionResponses.MoveSuiteResponse.from(
                commandService.move(testSuiteId, request.toCommand())));
    }

    /**
     * 删除前的影响预览（<strong>本模块新增的接口</strong>）。
     *
     * @param testSuiteId 套件标识
     * @return 影响预览
     */
    @Operation(summary = "查询删除套件的影响预览")
    @RequiresPermission("testcase:suite:delete")
    @GetMapping("/test-suites/{testSuiteId}/deletion-impact")
    public Result<DeletionImpactResponse> deletionImpact(@PathVariable long testSuiteId) {
        return Result.success(
                DeletionImpactResponse.from(commandService.deletionImpact(testSuiteId)));
    }

    /**
     * 删除测试套件（<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ 其下用例退回「未分组」，<strong>不是</strong>被删除。
     *
     * <p>⚠️ {@code confirmed} 与 {@code version} 都用 {@code @RequestParam}：
     * 部分客户端与代理会<strong>丢弃 DELETE 的 body</strong>，
     * 那会让「我明明确认了」变成 428 且无从解释。
     *
     * @param testSuiteId 套件标识
     * @param version     乐观锁版本（必填）
     * @param confirmed   是否已二次确认
     * @return 空结果
     */
    @Operation(summary = "删除测试套件（高危，需二次确认）")
    @RequiresPermission("testcase:suite:delete")
    @DeleteMapping("/test-suites/{testSuiteId}")
    public Result<Void> delete(
            @PathVariable long testSuiteId,
            @RequestParam(required = false) Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(testSuiteId,
                new com.nexora.testcase.application.command.DeleteTestSuiteCommand(
                        version, confirmed));
        return Result.success();
    }
}
