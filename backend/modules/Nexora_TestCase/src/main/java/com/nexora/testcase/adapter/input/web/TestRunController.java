package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.CreateTestRunRequest;
import com.nexora.testcase.adapter.input.web.dto.RecordTestRunItemRequest;
import com.nexora.testcase.adapter.input.web.dto.TestRunDetailResponse;
import com.nexora.testcase.adapter.input.web.dto.TestRunItemResponse;
import com.nexora.testcase.adapter.input.web.dto.TestRunSummaryResponse;
import com.nexora.testcase.adapter.input.web.dto.TestRunWebhookRequest;
import com.nexora.testcase.adapter.input.web.dto.TestProjectReportResponse;
import com.nexora.testcase.application.TestRunService;
import com.nexora.testcase.application.TestProjectReportQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 测试执行轮次接口（发起执行轮次 / 查询列表与详情 / 记录用例执行结果与关联缺陷 / 完结轮次）。
 */
@Tag(name = "测试执行", description = "测试执行轮次管理与用例结果记录")
@RestController
@RequestMapping("/api/v1")
public class TestRunController {

    private final TestRunService testRunService;
    private final TestProjectReportQueryService reportQueryService;

    /**
     * 构造控制器。
     *
     * @param testRunService     测试执行应用服务
     * @param reportQueryService 测试项目报告查询服务
     */
    public TestRunController(TestRunService testRunService, TestProjectReportQueryService reportQueryService) {
        this.testRunService = testRunService;
        this.reportQueryService = reportQueryService;
    }

    /**
     * 在测试项目下发起一次执行轮次。
     *
     * @param testProjectId 测试项目标识
     * @param request       创建请求
     * @return 新轮次详情
     */
    @Operation(summary = "创建测试执行轮次")
    @RequiresPermission("testcase:create")
    @PostMapping("/test-projects/{testProjectId}/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TestRunDetailResponse> create(
            @PathVariable long testProjectId,
            @Valid @RequestBody CreateTestRunRequest request) {
        return Result.success(TestRunDetailResponse.from(testRunService.createRun(
                testProjectId, request.name(), request.environment(), request.testCaseIds())));
    }

    /**
     * 查询某测试项目下的执行轮次列表。
     *
     * @param testProjectId 测试项目标识
     * @return 轮次摘要列表
     */
    @Operation(summary = "查询测试项目下的执行轮次列表")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-projects/{testProjectId}/runs")
    public Result<List<TestRunSummaryResponse>> list(@PathVariable long testProjectId) {
        return Result.success(testRunService.listRuns(testProjectId).stream()
                .map(TestRunSummaryResponse::from)
                .toList());
    }

    /**
     * 查询测试项目的执行报告。
     *
     * @param testProjectId 测试项目标识
     * @return 执行报告
     */
    @Operation(summary = "查询测试项目执行报告")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-projects/{testProjectId}/report")
    public Result<TestProjectReportResponse> report(@PathVariable long testProjectId) {
        return Result.success(TestProjectReportResponse.from(reportQueryService.getReport(testProjectId)));
    }

    /**
     * 查询单个执行轮次详情（含全部用例明细）。
     *
     * @param runId 轮次标识
     * @return 轮次详情
     */
    @Operation(summary = "查询测试执行轮次详情")
    @RequiresPermission("testcase:view")
    @GetMapping("/test-runs/{runId}")
    public Result<TestRunDetailResponse> detail(@PathVariable long runId) {
        return Result.success(TestRunDetailResponse.from(testRunService.getRun(runId)));
    }

    /**
     * 记录单条用例的执行结果、实际输出或关联缺陷任务。
     *
     * @param runId   轮次标识
     * @param itemId  明细标识
     * @param request 记录请求
     * @return 更新后的明细
     */
    @Operation(summary = "记录用例执行结果与关联缺陷")
    @RequiresPermission("testcase:status:change")
    @PatchMapping("/test-runs/{runId}/items/{itemId}")
    public Result<TestRunItemResponse> recordItem(
            @PathVariable long runId,
            @PathVariable long itemId,
            @Valid @RequestBody RecordTestRunItemRequest request) {
        return Result.success(TestRunItemResponse.from(testRunService.recordItemResult(
                runId,
                itemId,
                request.parsedResult(),
                request.actualResult(),
                Boolean.TRUE.equals(request.clearActualResult()),
                request.defectTaskId())));
    }

    /**
     * 完结执行轮次。
     *
     * @param runId 轮次标识
     * @return 完结后的轮次详情
     */
    @Operation(summary = "发起测试执行")
    @RequiresPermission("testcase:run:execute")
    @PostMapping("/test-runs/{runId}/execute")
    public Result<TestRunDetailResponse> execute(@PathVariable long runId) {
        return Result.success(TestRunDetailResponse.from(testRunService.executeRun(runId)));
    }

    @Operation(summary = "取消测试执行")
    @RequiresPermission("testcase:run:execute")
    @PostMapping("/test-runs/{runId}/cancel")
    public Result<TestRunDetailResponse> cancel(@PathVariable long runId) {
        return Result.success(TestRunDetailResponse.from(testRunService.cancelRun(runId)));
    }

    @Operation(summary = "接收外部测试执行回调")
    @PostMapping("/test-runs/webhooks/{providerCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void webhook(@PathVariable String providerCode,
            @RequestHeader("X-Nexora-Signature") String signature,
            @RequestHeader("X-Nexora-Timestamp") String timestamp,
            @Valid @RequestBody TestRunWebhookRequest request) {
        testRunService.handleWebhook(providerCode, signature, timestamp,
                new com.nexora.testcase.application.TestRunWebhookRequest(request.eventId(), request.tenantId(),
                        request.externalRunId(), request.status(), request.startedAt(), request.finishedAt(),
                        request.failureReason(), request.items().stream().map(item ->
                                new com.nexora.testcase.application.TestRunWebhookRequest.Item(
                                        item.externalItemId(), item.testCaseId(), item.result(), item.actualResult(),
                                        item.defectTaskId())).toList()));
    }

    @Operation(summary = "完结测试执行轮次")
    @RequiresPermission("testcase:status:change")
    @PostMapping("/test-runs/{runId}/complete")
    public Result<TestRunDetailResponse> complete(@PathVariable long runId) {
        return Result.success(TestRunDetailResponse.from(testRunService.completeRun(runId)));
    }
}
