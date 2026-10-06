package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.ActionResponses;
import com.nexora.testcase.adapter.input.web.dto.TransitionRequest;
import com.nexora.testcase.application.TestCaseTransitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用例状态流转接口（<strong>一动作一端点</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>为什么拆成独立控制器</strong>：
 * <ul>
 *   <li>{@code archive} 的权限点（{@code testcase:archive}）与另外两个不同
 *       （{@code testcase:status:change}）——它<strong>不可逆</strong>，
 *       因此单独一个权限点，让「谁能归档」可以独立授权</li>
 *   <li>{@code archive} 需要二次确认，另外两个不需要</li>
 * </ul>
 *
 * <p><strong>为什么不让客户端传目标状态</strong>：目标状态来自请求体时，
 * 「哪些流转合法」就变成客户端要理解的事；而服务端已经有一个状态机。
 * 一动作一端点让<strong>端点名即意图</strong>。
 */
@Tag(name = "用例状态", description = "用例的状态流转（提交生效 / 标记过时 / 归档）")
@RestController
@RequestMapping("/api/v1/test-cases/{testCaseId}")
public class TestCaseTransitionController {

    private final TestCaseTransitionService transitionService;

    /**
     * 构造控制器。
     *
     * @param transitionService 状态流转服务
     */
    public TestCaseTransitionController(TestCaseTransitionService transitionService) {
        this.transitionService = transitionService;
    }

    /**
     * 提交生效（{@code DRAFT → ACTIVE} / {@code DEPRECATED → ACTIVE}）。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 流转结果
     */
    @Operation(summary = "提交用例生效")
    @RequiresPermission("testcase:status:change")
    @PostMapping("/activate")
    public Result<ActionResponses.TransitionResponse> activate(
            @PathVariable long testCaseId,
            @Valid @RequestBody TransitionRequest request) {
        return Result.success(ActionResponses.TransitionResponse.from(
                transitionService.activate(testCaseId, request.toCommand())));
    }

    /**
     * 标记过时（{@code ACTIVE → DEPRECATED}）。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 流转结果
     */
    @Operation(summary = "标记用例过时")
    @RequiresPermission("testcase:status:change")
    @PostMapping("/deprecate")
    public Result<ActionResponses.TransitionResponse> deprecate(
            @PathVariable long testCaseId,
            @Valid @RequestBody TransitionRequest request) {
        return Result.success(ActionResponses.TransitionResponse.from(
                transitionService.deprecate(testCaseId, request.toCommand())));
    }

    /**
     * 归档（任意状态 → {@code ARCHIVED}，<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ <strong>这是唯一不可逆的状态流转</strong>（终态）。
     * 因此它单独一个权限点，且必须二次确认。
     *
     * @param testCaseId 用例标识
     * @param request    请求（{@code confirmed} 必须为 {@code true}）
     * @return 流转结果
     */
    @Operation(summary = "归档用例（高危，需二次确认）")
    @RequiresPermission("testcase:archive")
    @PostMapping("/archive")
    public Result<ActionResponses.TransitionResponse> archive(
            @PathVariable long testCaseId,
            @Valid @RequestBody TransitionRequest request) {
        return Result.success(ActionResponses.TransitionResponse.from(
                transitionService.archive(testCaseId, request.toCommand())));
    }
}
