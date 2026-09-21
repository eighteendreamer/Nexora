package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.AddRequirementCommentRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementCommentResponse;
import com.nexora.requirement.application.RequirementCommentCommandService;
import com.nexora.requirement.application.RequirementCommentQueryService;
import com.nexora.requirement.application.query.RequirementCommentView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求评论接口。
 *
 * <p>对应 {@code 04-api-contract.md} §6，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>评论是协作痕迹，不是需求的字段</strong>（决策 D66）：{@code DONE} /
 * {@code CANCELLED} 的需求<strong>仍然可以评论</strong>——「这条需求取消了，
 * 但我们讨论一下为什么」是合理场景。受终态限制的是需求本身的属性
 * （字段更新、移动、状态流转、自定义字段）。
 *
 * <p><strong>只支持一级回复</strong>（{@code 02-domain-model.md} §4.3）：
 * {@code parentCommentId} 必须指向一个<strong>顶层</strong>评论，否则 400。
 * 无限层级会让「按时间倒序展示」与「折叠」都失去明确的语义。
 *
 * <p><strong>分页单位与 {@code total} 的语义偏差</strong>：契约 §6.1 期望分页单位是
 * <strong>顶层评论</strong>、{@code total} 是顶层评论数。当前实现按仓储的能力
 * 对<strong>全部未删除评论</strong>分页（{@code total} 因此是评论总数），
 * 顶层评论与其回复在应用层重新组装。偏差已在
 * {@code RequirementCommentQueryService} 的类注释里说明——
 * 修它需要改动持久化层的查询，超出本轮范围。
 *
 * <p><strong>删除是软删除且不需要二次确认</strong>（契约 §6.3）：它可由运维从库里
 * 恢复，且「谁能删」已被收窄到「作者本人 或 ≥ {@code OWNER} 或治理者」。
 * 审计记 {@code requirement.comment.delete}，<strong>含被删评论的标识但不含内容</strong>
 * ——内容可能含敏感信息，而审计表长期保留。
 */
@Tag(name = "需求评论", description = "需求的评论列表、添加与删除")
@RestController
@RequestMapping("/api/v1/requirements/{id}/comments")
public class RequirementCommentController {

    private final RequirementCommentQueryService queryService;
    private final RequirementCommentCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   评论读用例
     * @param commandService 评论写用例
     */
    public RequirementCommentController(
            RequirementCommentQueryService queryService,
            RequirementCommentCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 评论列表（顶层评论内联其一级回复）。
     *
     * <p>{@code deleted: true} 的评论内容为 {@code null}，前端显示为
     * 「该评论已删除」占位——软删除的目的是让回复的上下文不断裂，
     * 而不是隐藏「这里曾经有过一条评论」这个事实。
     *
     * <p>{@code authorName} 在 M02 不可用时为 {@code null}，
     * 同时响应里带 {@code degradations}，前端显示 {@code #<authorId>}。
     *
     * @param id         需求标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 200）
     * @return 分页结果
     */
    @Operation(summary = "查询评论列表")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<PageResult<RequirementCommentResponse>> list(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<RequirementCommentView> slice =
                queryService.list(id, pageNumber, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(RequirementCommentResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }

    /**
     * 添加评论。
     *
     * <p>响应 {@code 201} 且是单条评论（{@code replies: []}）——前端把它插入列表顶部
     * 即可，不需要重新拉整个列表。
     *
     * @param id      需求标识
     * @param request 添加评论请求
     * @return 新评论
     */
    @Operation(summary = "添加评论")
    @RequiresPermission("requirement:comment")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<RequirementCommentResponse> add(
            @PathVariable long id, @Valid @RequestBody AddRequirementCommentRequest request) {
        return Result.success(
                RequirementCommentResponse.from(
                        commandService.add(id, request.toCommand())));
    }

    /**
     * 删除评论（软删除，{@code 204}）。
     *
     * <p><strong>权限点与角色判定是两件事</strong>：{@code requirement:comment:delete}
     * 决定「能不能用这个接口」，「作者本人 或 ≥ {@code OWNER} 或治理者」
     * 决定「这一条能不能删」。后者需要读库，在应用层完成
     * （{@code RequirementCommentCommandService}）。
     *
     * @param id        需求标识
     * @param commentId 评论标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除评论")
    @RequiresPermission("requirement:comment:delete")
    @DeleteMapping("/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long commentId) {
        commandService.delete(id, commentId);
        return Result.success();
    }
}
