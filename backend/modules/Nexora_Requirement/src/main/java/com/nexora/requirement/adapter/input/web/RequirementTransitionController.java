package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.CancelRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.ReopenRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementCancelResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementDetailResponse;
import com.nexora.requirement.adapter.input.web.dto.TransitionRequest;
import com.nexora.requirement.application.RequirementQueryService;
import com.nexora.requirement.application.RequirementTransitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求状态流转接口（提交 / 评审 / 开始 / 完成 / 重开 / 取消）。
 *
 * <p>对应 {@code 04-api-contract.md} §4，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>一个动作一个端点，而不是 {@code PATCH /requirements/{id}} 带
 * {@code {"status": "APPROVED"}}</strong>（契约 §4.1）。三条理由：
 * ① 批准与驳回需要不同的权限点，而 {@code PATCH} 只能挂一个；
 * ② 请求体形状不同（{@code reject} 要理由、{@code submit} 什么都不要）；
 * ③ 审计的动作名无法确定（要记 {@code requirement.approve} 而不是
 * {@code requirement.update}）。
 *
 * <p><strong>流转的响应是详情而不是空响应</strong>（契约 §4.2）：状态变化后
 * {@code allowedActions} 与 {@code version} 都变了，前端下一次操作依赖它们。
 * 回空响应会让前端紧接着再发一次详情请求，而两次之间可能已被他人改动。
 *
 * <p><strong>状态机与前置条件不在控制器里</strong>：控制器只做「解析入参 → 调用例 →
 * 包装响应」。八态十八边的判定在领域层（{@code RequirementStatusPolicy}），
 * 跨聚合的前置条件（项目存在、项目未归档、四眼原则）在应用层、
 * 且在聚合方法<strong>之前</strong>完成（{@code 01-module-design.md} §4.3.2）。
 *
 * <p><strong>批准与驳回不在这个类</strong>：它们各自带四眼原则与治理者代批通道，
 * 拆到 {@link RequirementReviewController} 可以让「谁能批」的规则集中在一处。
 */
@Tag(name = "需求流转", description = "需求状态机的动作接口")
@RestController
@RequestMapping("/api/v1/requirements")
public class RequirementTransitionController {

    private final RequirementTransitionService transitionService;
    private final RequirementQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param transitionService 流转写用例
     * @param queryService      需求读用例（用于回读详情）
     */
    public RequirementTransitionController(
            RequirementTransitionService transitionService, RequirementQueryService queryService) {
        this.transitionService = transitionService;
        this.queryService = queryService;
    }

    /**
     * 提交需求（{@code DRAFT → SUBMITTED}）。
     *
     * <p>{@code projectId} 为空时返回 409 {@code REQUIREMENT_PROJECT_REQUIRED}——
     * 无项目的草稿提交出去没有人能看见它。
     *
     * @param id      需求标识
     * @param request 流转请求（只有 {@code version}）
     * @return 变更后的详情
     */
    @Operation(summary = "提交需求")
    @RequiresPermission("requirement:submit")
    @PostMapping("/{id}/submit")
    public Result<RequirementDetailResponse> submit(
            @PathVariable long id, @Valid @RequestBody TransitionRequest request) {
        transitionService.submit(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 开始评审（{@code SUBMITTED → REVIEWING}）。
     *
     * <p>它是<strong>可选</strong>的「接单」语义：一个团队有多个评审人时，
     * 它避免两人同时评审；直接批准也合法（{@code 01-module-design.md} §4.3.3）。
     * 「谁认领了」通过变更记录的操作人字段留痕，本模块<strong>不</strong>新增
     * {@code reviewer_employee_id} 列——{@code REVIEWING} 是瞬态，
     * 为它加持久列会让状态变化后留下过期数据（决策 D65）。
     *
     * @param id      需求标识
     * @param request 流转请求（只有 {@code version}）
     * @return 变更后的详情
     */
    @Operation(summary = "开始评审需求")
    @RequiresPermission("requirement:review")
    @PostMapping("/{id}/start-review")
    public Result<RequirementDetailResponse> startReview(
            @PathVariable long id, @Valid @RequestBody TransitionRequest request) {
        transitionService.startReview(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 重新提交（{@code REJECTED → SUBMITTED}）。
     *
     * <p>权限点复用 {@code requirement:submit}（契约 §12 第 7 行）：
     * 「改完再提」是同一个动作的第二轮，给它一个独立权限点会让
     * 「能提交但不能重新提交」成为一个需要额外配置才有意义的中间态。
     *
     * <p><strong>它不刷新 {@code submittedAt}</strong>：{@code 02-domain-model.md} 的
     * D46 把该字段定义为「首次提交时间」，领域实现与之一致。
     * 以领域层为准，而不是 {@code 09-test-plan.md} 用例 27 的描述。
     *
     * @param id      需求标识
     * @param request 流转请求（只有 {@code version}）
     * @return 变更后的详情
     */
    @Operation(summary = "重新提交需求")
    @RequiresPermission("requirement:submit")
    @PostMapping("/{id}/resubmit")
    public Result<RequirementDetailResponse> resubmit(
            @PathVariable long id, @Valid @RequestBody TransitionRequest request) {
        transitionService.resubmit(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 开始开发（{@code APPROVED → IN_PROGRESS}）。
     *
     * @param id      需求标识
     * @param request 流转请求（只有 {@code version}）
     * @return 变更后的详情
     */
    @Operation(summary = "开始开发需求")
    @RequiresPermission("requirement:update")
    @PostMapping("/{id}/start")
    public Result<RequirementDetailResponse> start(
            @PathVariable long id, @Valid @RequestBody TransitionRequest request) {
        transitionService.start(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 完成需求（{@code IN_PROGRESS → DONE}）。
     *
     * <p><strong>直接子需求必须全部终态</strong>（契约 §4.6）：未完成时返回 409
     * {@code REQUIREMENT_CHILDREN_NOT_DONE}。契约原本希望错误响应带
     * {@code data.notDoneChildren}，但 Core 的 {@code Result.failure} 把
     * {@code data} 硬编码为 {@code null}（缺口 O-16），因此「哪几个没完成」
     * 改为一次独立读接口 {@code GET /requirements/{id}/unfinished-children}。
     *
     * @param id      需求标识
     * @param request 流转请求（只有 {@code version}）
     * @return 变更后的详情
     */
    @Operation(summary = "完成需求")
    @RequiresPermission("requirement:update")
    @PostMapping("/{id}/complete")
    public Result<RequirementDetailResponse> complete(
            @PathVariable long id, @Valid @RequestBody TransitionRequest request) {
        transitionService.complete(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 重开需求（<strong>高危</strong>，需二次确认）。
     *
     * <p>重开会<strong>清空 {@code completedAt}</strong>——它是「完成」这一历史事实的
     * 撤销，因此 {@code confirmed} 必须显式为 {@code true}（契约 §4.6）。
     *
     * @param id      需求标识
     * @param request 重开请求
     * @return 变更后的详情
     */
    @Operation(summary = "重开需求")
    @RequiresPermission("requirement:update")
    @PostMapping("/{id}/reopen")
    public Result<RequirementDetailResponse> reopen(
            @PathVariable long id, @Valid @RequestBody ReopenRequirementRequest request) {
        transitionService.reopen(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 取消需求（<strong>高危</strong>，需二次确认，支持级联）。
     *
     * <p>{@code cascadeCancel = false}（默认）时子需求保持原状态，它们仍可被推进
     * ——「需求树是范围分解，不是执行单元」（契约 §4.7）。
     * {@code true} 时同事务内把未终态的后代一并取消，逐条写变更记录与审计。
     *
     * <p><strong>级联是逐条走聚合方法而不是批量更新</strong>：库层
     * {@code ck_requirement_cancelled_reason} 要求取消时理由非空，
     * 而批量更新无法为每条需求带上不同的上下文。逐条调用也让「谁取消了哪一条」
     * 在变更记录里各有一行。
     *
     * @param id      需求标识
     * @param request 取消请求
     * @return 取消结果（含级联数量）
     */
    @Operation(summary = "取消需求")
    @RequiresPermission("requirement:cancel")
    @PostMapping("/{id}/cancel")
    public Result<RequirementCancelResponse> cancel(
            @PathVariable long id, @Valid @RequestBody CancelRequirementRequest request) {
        return Result.success(
                RequirementCancelResponse.from(
                        transitionService.cancel(id, request.toCommand())));
    }
}
