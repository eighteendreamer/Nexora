package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.MoveRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementMoveResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementUnfinishedChildResponse;
import com.nexora.requirement.application.RequirementHierarchyQueryService;
import com.nexora.requirement.application.RequirementMoveCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求层级接口（移动 / 未完成子需求）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5 与 §4.6，权限点见
 * {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>为什么树视图不在这个类</strong>：树的路径是
 * {@code /api/v1/projects/{projectId}/requirements/tree}，它挂在项目下而不是需求下，
 * 与项目内列表同属一组（见 {@link RequirementProjectController}）。
 * 把两个不同的 URL 前缀放进同一个控制器会让「这个类的权限前缀是什么」
 * 无法从注解上一眼看出来。
 *
 * <p><strong>移动是唯一能改变 {@code path} 与 {@code depth} 的动作</strong>：
 * 它同时改自身的物化路径与整棵子树的路径前缀，因此是高危操作。
 * 领域层保证「路径前缀更新」与「自身父指针更新」在同一次仓储调用里完成，
 * 不留下「父改了、子树没改」的中间态。
 */
@Tag(name = "需求层级", description = "需求树的移动与层级约束查询")
@RestController
@RequestMapping("/api/v1/requirements")
public class RequirementHierarchyController {

    private final RequirementMoveCommandService moveService;
    private final RequirementHierarchyQueryService hierarchyQueryService;

    /**
     * 构造控制器。
     *
     * @param moveService          移动写用例
     * @param hierarchyQueryService 层级读用例
     */
    public RequirementHierarchyController(
            RequirementMoveCommandService moveService,
            RequirementHierarchyQueryService hierarchyQueryService) {
        this.moveService = moveService;
        this.hierarchyQueryService = hierarchyQueryService;
    }

    /**
     * 移动需求（改父，<strong>高危</strong>，需二次确认）。
     *
     * <p><strong>{@code newParentId} 的「传 null」与「不传」必须能区分</strong>
     * （契约 §3.5）：前者是「提升为根」，后者是「没说清楚」（400）。
     * 请求体用显式的 {@code parentProvided} 标志表达——猜错会把一棵子树挪到根下，
     * 而用户以为自己只是改了个名字。
     *
     * <p><strong>跨项目移动一律拒绝</strong>：需求的 {@code projectId} 不随父变化，
     * 让子需求跟着父走会让「这条需求属于哪个项目」出现两个答案
     * （{@code 02-domain-model.md} §2.7 的 D 系列决策）。
     *
     * <p>响应里的 {@code affectedDescendants} 是<strong>实际被改写的后代条数</strong>
     * ——它让前端能如实告诉用户「这次操作影响了多少条需求」。
     *
     * @param id      需求标识
     * @param request 移动请求
     * @return 移动结果
     */
    @Operation(summary = "移动需求")
    @RequiresPermission("requirement:move")
    @PostMapping("/{id}/move")
    public Result<RequirementMoveResponse> move(
            @PathVariable long id, @Valid @RequestBody MoveRequirementRequest request) {
        return Result.success(
                RequirementMoveResponse.from(moveService.move(id, request.toCommand())));
    }

    /**
     * 未终态的直接子需求。
     *
     * <p>它是契约 §4.6 的<strong>建议改法</strong>：{@code complete} 失败时错误响应
     * 本应带 {@code data.notDoneChildren}，但 Core 的 {@code Result.failure} 把
     * {@code data} 硬编码为 {@code null}（缺口 O-16）。因此「哪几个子需求没完成」
     * 改为一次独立的读接口——不动 Core、不滥用 {@code success} 语义。
     *
     * <p>全部完成或没有子需求时返回<strong>空数组</strong>而不是 404：
     * 「没有未完成的子需求」是一个合法结果。
     *
     * @param id 需求标识
     * @return 未终态子需求列表
     */
    @Operation(summary = "查询未完成的子需求")
    @RequiresPermission("requirement:view")
    @GetMapping("/{id}/unfinished-children")
    public Result<List<RequirementUnfinishedChildResponse>> unfinishedChildren(
            @PathVariable long id) {
        return Result.success(
                hierarchyQueryService.unfinishedChildren(id).stream()
                        .map(RequirementUnfinishedChildResponse::from)
                        .toList());
    }
}
