package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.application.query.TaskCommentListView;
import com.nexora.task.application.query.TaskCommentView;
import com.nexora.task.domain.model.TaskComment;
import com.nexora.task.domain.repository.TaskCommentRepository;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import com.nexora.task.infrastructure.TaskSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务评论读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 *
 * <p><strong>分组规则</strong>：仓储已经按 {@code COALESCE(parent_comment_id, id)} 排序，
 * 因此「顶层评论 + 它的回复」在同一页里自然相邻；本类只把它们组装成
 * {@link TaskCommentView} 的树形（一层）。<strong>不重新排序</strong>——
 * 排序是仓储的职责，在应用层再排一次会产生两处排序真相。
 *
 * <p><strong>分页边界</strong>：分页作用在<strong>行</strong>上（顶层与回复混在一起），
 * 因此一页可能从「某个顶层评论的回复」开始。这时那条回复的父评论不在本页，
 * 本类把它<strong>当成顶层条目返回</strong>（{@code parentCommentId} 仍非空，
 * 前端可以据此识别）——<strong>而不是丢弃</strong>：静默丢行会让
 * 「总数 6 条却只渲染出 5 条」。
 *
 * <p><strong>已知的 N+1</strong>：评论表<strong>不存</strong>
 * {@code author_employee_id}（{@code 03-database-design.md} 的建表语句只有
 * {@code created_by}），因此 {@code authorEmployeeId} 需要按账号向 M02 反查。
 * 本类按 {@code created_by} <strong>去重后</strong>查询，代价 = 本页不同作者数；
 * 这是「不改库表」约束下的既定取舍，如实登记。
 */
@Service
public class TaskCommentQueryService {

    private final TaskAccessGuard guard;
    private final TaskCommentRepository commentRepository;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final TaskSettings settings;

    /**
     * 构造服务。
     *
     * @param guard               任务访问守卫
     * @param commentRepository   评论仓储
     * @param organizationAdapter M02 适配器（按账号反查员工标识）
     * @param settings            本模块配置（每页条数上限）
     */
    public TaskCommentQueryService(
            TaskAccessGuard guard,
            TaskCommentRepository commentRepository,
            OrganizationFacadeAdapter organizationAdapter,
            TaskSettings settings) {
        this.guard = guard;
        this.commentRepository = commentRepository;
        this.organizationAdapter = organizationAdapter;
        this.settings = settings;
    }

    /**
     * 任务评论列表（按顶层评论分组）。
     *
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 评论列表读模型
     * @throws NexoraException 项目模块不可用（503）／任务不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public TaskCommentListView list(long taskId, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTask(taskId);
        TaskPaging.requirePage(pageNumber, pageSize, settings.listPageSizeMax(tenantId));

        PageSlice<TaskComment> slice =
                commentRepository.listByTask(tenantId, taskId, pageNumber, pageSize);
        List<TaskComment> comments = slice.items();
        if (comments.isEmpty()) {
            return new TaskCommentListView(List.of(), slice.total());
        }

        Map<String, Long> employeeByUserId = resolveAuthors(tenantId, comments);
        Map<Long, List<TaskCommentView>> repliesByParent = new LinkedHashMap<>();
        List<TaskCommentView> roots = new ArrayList<>();
        Map<Long, TaskCommentView> rootById = new HashMap<>();

        // 第一遍：顶层评论（父为空）先落地，保证顺序稳定
        for (TaskComment comment : comments) {
            if (comment.parentCommentId() == null) {
                TaskCommentView view = toView(comment, employeeByUserId, List.of());
                rootById.put(comment.id(), view);
                roots.add(view);
            }
        }
        // 第二遍：回复挂到父下；父不在本页时，回复自己作为顶层条目返回（不丢行）
        for (TaskComment comment : comments) {
            Long parentId = comment.parentCommentId();
            if (parentId == null) {
                continue;
            }
            if (rootById.containsKey(parentId)) {
                repliesByParent
                        .computeIfAbsent(parentId, key -> new ArrayList<>())
                        .add(toView(comment, employeeByUserId, List.of()));
            } else {
                roots.add(toView(comment, employeeByUserId, List.of()));
            }
        }

        List<TaskCommentView> items = new ArrayList<>(roots.size());
        for (TaskCommentView root : roots) {
            List<TaskCommentView> replies =
                    repliesByParent.getOrDefault(root.id(), List.of());
            items.add(new TaskCommentView(
                    root.id(), root.content(), root.parentCommentId(), root.authorEmployeeId(),
                    root.authorId(), root.createdAt(), root.deletedAt(), List.copyOf(replies)));
        }
        return new TaskCommentListView(items, slice.total());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 按账号批量反查员工标识（按账号去重）。
     *
     * @param tenantId 租户标识
     * @param comments 本页评论
     * @return 账号 → 员工标识
     */
    private Map<String, Long> resolveAuthors(long tenantId, List<TaskComment> comments) {
        Map<String, Long> resolved = new HashMap<>();
        for (TaskComment comment : comments) {
            String userId = comment.createdBy();
            if (userId == null || resolved.containsKey(userId)) {
                continue;
            }
            resolved.put(userId, organizationAdapter
                    .findEmployeeByUserIdQuietly(tenantId, userId)
                    .map(employee -> employee.id())
                    .orElse(null));
        }
        return resolved;
    }

    /**
     * 构造单条评论视图。
     *
     * <p>已软删除的评论 {@code content} 返回 {@code null}（前端显示「该评论已删除」）——
     * 这就是契约 §6.1 的「占位行」。仓储<strong>会</strong>把软删除的行查出来
     * （{@code TaskCommentRepository.listByTask} 不排除它们），因此这条分支是
     * <strong>活的</strong>：删掉一条评论后，它仍以占位形式出现，它的回复也仍有父可比对，
     * 讨论上下文不会断裂。
     *
     * <p>{@code content} 的清空只在这里做一次（仓储只负责取行）——避免
     * 「同一规则两处实现」。
     *
     * @param comment         评论
     * @param employeeByUserId 账号 → 员工标识
     * @param replies         一级回复
     * @return 评论视图
     */
    private static TaskCommentView toView(
            TaskComment comment,
            Map<String, Long> employeeByUserId,
            List<TaskCommentView> replies) {
        return new TaskCommentView(
                comment.id(),
                comment.isDeleted() ? null : comment.content().value(),
                comment.parentCommentId(),
                employeeByUserId.get(comment.createdBy()),
                comment.createdBy(),
                comment.createdAt(),
                comment.deletedAt(),
                replies);
    }
}
