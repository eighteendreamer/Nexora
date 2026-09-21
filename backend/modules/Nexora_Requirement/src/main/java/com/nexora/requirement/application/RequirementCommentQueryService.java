package com.nexora.requirement.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.requirement.application.query.RequirementCommentView;
import com.nexora.requirement.domain.model.RequirementComment;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求评论读用例（列表）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。写用例在
 * {@link RequirementCommentCommandService}。
 *
 * <p><strong>分页单位与 {@code total} 的语义（与契约存在偏差，已如实记录）</strong>：
 * 契约 §6.1 要求「分页的单位是<strong>顶层评论</strong>，{@code total} 是顶层评论数」。
 * 而持久化层的 {@code listByRequirement} 按 {@code COALESCE(parent_comment_id, id)}
 * 分组排序后<strong>对全部未删除评论</strong>分页，返回的 {@code total} 是
 * 未删除评论总数。仓储接口不在本轮可改动范围内，因此本类：
 *
 * <ol>
 *   <li>按仓储的分页结果组装嵌套结构——同一分组（顶层 + 其回复）因排序相邻，
 *       正常情况下会落在同一页里；</li>
 *   <li>{@code total} <strong>沿用仓储的值</strong>（未删除评论总数），
 *       而不是顶层评论数。</li>
 * </ol>
 *
 * <p>两个偏差都会在汇报里列出。若评审要求严格对齐契约，需要在仓储接口上增加
 * 「只对顶层评论分页」的维度（属持久化层变更）。
 *
 * <p><strong>已删除的评论不出现在列表里</strong>：仓储的列表方法带
 * {@code deleted_at IS NULL}，因此 {@code deleted} 字段恒为 {@code false}。
 * 契约 §6.1 的「{@code deleted: true} 时 {@code content} 为 {@code null}」
 * 在当前实现下不可达——保留该字段是为了让契约形状稳定（前端不必改渲染逻辑）。
 *
 * <p><strong>作者姓名的解析会去重</strong>：同一页里同一个作者的评论只查一次 M02，
 * 而不是逐条查。M02 未提供批量接口，这是把 N 降到「不同作者数」的做法。
 */
@Service
public class RequirementCommentQueryService {

    /** 每页条数上限（契约 §6.1）。 */
    private static final int MAX_PAGE_SIZE = 200;

    private final RequirementAccessGuard guard;
    private final RequirementCommentRepository commentRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               需求访问守卫
     * @param commentRepository   评论仓储
     * @param organizationAdapter M02 适配器（作者姓名）
     */
    public RequirementCommentQueryService(
            RequirementAccessGuard guard,
            RequirementCommentRepository commentRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.commentRepository = commentRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 评论列表（顶层评论内联其一级回复）。
     *
     * @param requirementId 需求标识
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数（上限 200）
     * @return 评论分页
     * @throws NexoraException 项目模块不可用（503）／需求不可见（404）／分页参数越界（400）
     */
    @Transactional(readOnly = true)
    public PageSlice<RequirementCommentView> list(
            long requirementId, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireVisibleRequirement(requirementId);
        if (pageNumber < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "评论列表的每页条数必须在 1.." + MAX_PAGE_SIZE + " 之间：" + pageSize);
        }
        PageSlice<RequirementComment> slice =
                commentRepository.listByRequirement(tenantId, requirementId, pageNumber, pageSize);
        Map<String, String> authorNames = new HashMap<>();
        List<RequirementCommentView> topLevel = new ArrayList<>();
        Map<Long, List<RequirementCommentView>> repliesByParent = new HashMap<>();
        for (RequirementComment comment : slice.items()) {
            RequirementCommentView view = toView(tenantId, comment, authorNames, List.of());
            if (comment.isTopLevel()) {
                topLevel.add(view);
            } else {
                repliesByParent
                        .computeIfAbsent(comment.parentCommentId(), key -> new ArrayList<>())
                        .add(view);
            }
        }
        List<RequirementCommentView> views = new ArrayList<>(topLevel.size());
        for (RequirementCommentView view : topLevel) {
            views.add(new RequirementCommentView(
                    view.id(),
                    view.content(),
                    view.parentCommentId(),
                    view.authorId(),
                    view.authorName(),
                    view.deleted(),
                    view.createdAt(),
                    repliesByParent.getOrDefault(view.id(), List.of())));
        }
        return new PageSlice<>(views, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 把一条评论转成读模型。
     *
     * @param tenantId    租户标识
     * @param comment     评论
     * @param authorNames 作者姓名缓存（同一请求内复用）
     * @param replies     内联回复
     * @return 读模型
     */
    private RequirementCommentView toView(
            long tenantId,
            RequirementComment comment,
            Map<String, String> authorNames,
            List<RequirementCommentView> replies) {
        String authorId = comment.createdBy();
        String authorName = authorNames.computeIfAbsent(authorId, key -> nameOfUser(tenantId, key));
        // 软删除的评论不进入列表（仓储已过滤），因此 content 保留原值
        return new RequirementCommentView(
                comment.id(),
                comment.content().value(),
                comment.parentCommentId(),
                authorId,
                authorName,
                comment.isDeleted(),
                comment.createdAt(),
                replies);
    }

    /**
     * 按账号解析员工姓名（读路径，不可用时返回 {@code null}）。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识，可为 {@code null}
     * @return 姓名；不可用或不存在时为 {@code null}
     */
    private String nameOfUser(long tenantId, String userId) {
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId, userId)
                .map(EmployeeSnapshot::name)
                .orElse(null);
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.7 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。降级文案的定义在适配器里
     * （「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }
}
