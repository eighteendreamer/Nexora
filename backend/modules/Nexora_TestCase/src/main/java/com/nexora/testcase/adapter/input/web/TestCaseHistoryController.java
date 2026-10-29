package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.TestCaseChangeLogResponse;
import com.nexora.testcase.adapter.input.web.dto.TestCaseVersionResponse;
import com.nexora.testcase.application.TestCaseChangeLogQueryService;
import com.nexora.testcase.application.TestCaseVersionQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用例历史接口（版本历史 / 变更记录）。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p>⚠️ <strong>两个接口都先走可见性校验</strong>：版本历史是「历史」，
 * 但它包含<strong>与当前内容同等敏感</strong>的正文——
 * 若只校验「用例存在」而不校验可见性，它会成为一条
 * <strong>绕过可见性的正文读取路径</strong>。
 * 这正是「删除用例时版本历史仍可查看」（数据保留）与
 * 「版本历史要校验可见性」（访问控制）两条并存的理由。
 *
 * <p>⚠️ <strong>变更记录不提供 {@code changeType} 筛选</strong>（O-41 的教训）：
 * 第一版就不提供该参数，从而<strong>不可能出现「契约说可选、实现拒绝」的错位</strong>。
 */
@Tag(name = "用例历史", description = "版本历史与变更记录")
@RestController
@RequestMapping("/api/v1/test-cases/{testCaseId}")
public class TestCaseHistoryController {

    private final TestCaseVersionQueryService versionQueryService;
    private final TestCaseChangeLogQueryService changeLogQueryService;

    /**
     * 构造控制器。
     *
     * @param versionQueryService   版本读用例
     * @param changeLogQueryService 变更记录读用例
     */
    public TestCaseHistoryController(
            TestCaseVersionQueryService versionQueryService,
            TestCaseChangeLogQueryService changeLogQueryService) {
        this.versionQueryService = versionQueryService;
        this.changeLogQueryService = changeLogQueryService;
    }

    /**
     * 版本列表（{@code version_no DESC}，最新的在前）。
     *
     * @param testCaseId 用例标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 版本分页（**不含 snapshot**）
     */
    @Operation(summary = "查询用例版本列表")
    @RequiresPermission("testcase:view")
    @GetMapping("/versions")
    public Result<PageResult<TestCaseVersionResponse>> versions(
            @PathVariable long testCaseId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<com.nexora.testcase.application.query.TestCaseVersionView> slice =
                versionQueryService.list(testCaseId, pageNumber, pageSize);
        // ⚠️ 带降级记录：createdByName 来自 M02（契约 §1.7 第 1 行）
        return Result.success(PageResult.of(
                slice.items().stream().map(TestCaseVersionResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()),
                versionQueryService.degradations());
    }

    /**
     * 单个版本（<strong>含快照</strong>）。
     *
     * @param testCaseId 用例标识
     * @param versionNo  业务版本号
     * @return 版本详情
     */
    @Operation(summary = "查询单个用例版本（含快照）")
    @RequiresPermission("testcase:view")
    @GetMapping("/versions/{versionNo}")
    public Result<TestCaseVersionResponse.Detail> versionDetail(
            @PathVariable long testCaseId,
            @PathVariable int versionNo) {
        // ⚠️ 带降级记录：createdByName 来自 M02
        return Result.success(TestCaseVersionResponse.Detail.from(
                versionQueryService.detail(testCaseId, versionNo)),
                versionQueryService.degradations());
    }

    /**
     * 变更记录列表（{@code created_at DESC}）。
     *
     * @param testCaseId 用例标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 变更记录分页
     */
    @Operation(summary = "查询用例变更记录")
    @RequiresPermission("testcase:view")
    @GetMapping("/change-logs")
    public Result<PageResult<TestCaseChangeLogResponse>> changeLogs(
            @PathVariable long testCaseId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<com.nexora.testcase.application.query.TestCaseChangeLogView> slice =
                changeLogQueryService.list(testCaseId, pageNumber, pageSize);
        // ⚠️ 带降级记录：operatorName 来自 M02
        return Result.success(PageResult.of(
                slice.items().stream().map(TestCaseChangeLogResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()),
                changeLogQueryService.degradations());
    }
}
