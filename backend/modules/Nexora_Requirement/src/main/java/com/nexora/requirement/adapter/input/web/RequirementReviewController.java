package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.ApproveRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.RejectRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementDetailResponse;
import com.nexora.requirement.application.RequirementQueryService;
import com.nexora.requirement.application.RequirementReviewCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求评审接口（批准 / 驳回）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>四眼原则（{@code 02-domain-model.md} §3.5）</strong>：提交人<strong>不能</strong>
 * 批准或驳回自己提交的需求。这条判定在应用层（{@code RequirementReviewCommandService}），
 * 且在执行聚合方法<strong>之前</strong>完成——若放在聚合里，
 * 一次「先批准再抛异常」的失败会留下已变更的内存状态。
 *
 * <p><strong>唯一的例外是治理者代批</strong>：需要
 * ① 显式传 {@code asGovernor = true}；② 二次确认；③ 调用方确实是治理者；
 * ④ 项目角色足够——四条全部满足才放行。契约明确「不提供自动判断」：
 * 显式传参让「我知道我在绕过四眼原则」成为一个有意识的操作。
 *
 * <p><strong>驳回理由不进审计明细</strong>：它可能含对个人的评价，而审计表是长期保留的。
 * 审计只记「填了理由」这个事实；理由本身落在需求行与变更记录里，
 * 受需求可见性约束。
 */
@Tag(name = "需求评审", description = "需求的批准与驳回（含治理者代批通道）")
@RestController
@RequestMapping("/api/v1/requirements")
public class RequirementReviewController {

    private final RequirementReviewCommandService reviewService;
    private final RequirementQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param reviewService 评审写用例
     * @param queryService  需求读用例（用于回读详情）
     */
    public RequirementReviewController(
            RequirementReviewCommandService reviewService, RequirementQueryService queryService) {
        this.reviewService = reviewService;
        this.queryService = queryService;
    }

    /**
     * 批准需求（<strong>高危</strong>，含治理者代批通道）。
     *
     * <p>{@code SUBMITTED} 与 {@code REVIEWING} 都可以直接批准
     * （{@code 01-module-design.md} §4.3.3 的例外一）：{@code start-review} 是可选动作，
     * 强制它会让「一个人评审的小团队」多一步无意义的点击。
     *
     * <p>响应里的 {@code asGovernor} 反映<strong>本次</strong>是否以治理者身份代批，
     * 与 {@code myRole} 一起由后端给出——前端不得自行推断。
     *
     * @param id      需求标识
     * @param request 批准请求
     * @return 变更后的详情
     */
    @Operation(summary = "批准需求")
    @RequiresPermission("requirement:approve")
    @PostMapping("/{id}/approve")
    public Result<RequirementDetailResponse> approve(
            @PathVariable long id, @Valid @RequestBody ApproveRequirementRequest request) {
        reviewService.approve(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 驳回需求。
     *
     * <p><strong>理由必填</strong>：库层 {@code ck_requirement_reject_reason} 要求
     * {@code REJECTED} 时理由非空。没有理由的驳回对提交者而言是不可行动的
     * ——他不知道自己该改什么。
     *
     * <p>驳回后状态为 {@code REJECTED}，提交者改完可以 {@code resubmit}
     * （权限点复用 {@code requirement:submit}）。
     *
     * @param id      需求标识
     * @param request 驳回请求
     * @return 变更后的详情
     */
    @Operation(summary = "驳回需求")
    @RequiresPermission("requirement:reject")
    @PostMapping("/{id}/reject")
    public Result<RequirementDetailResponse> reject(
            @PathVariable long id, @Valid @RequestBody RejectRequirementRequest request) {
        reviewService.reject(id, request.toCommand());
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }
}
