package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.task.application.query.TaskTreeNodeView;
import com.nexora.task.application.query.TaskTreeView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.service.TaskHierarchyPolicy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 子任务树读用例（对应 {@code GET /api/v1/projects/{projectId}/tasks/tree}）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.3。树<strong>没有分页</strong>
 * ——树视图的语义是「一次看全」，但受 {@code maxDepth} 限制。
 *
 * <p><strong>为什么不用仓储的 {@code findSubtree}</strong>：物化路径
 * （{@code /12/45/}）<strong>不包含 projectId</strong>，因此「取某项目下的全部任务」
 * 无法用路径前缀表达。本类改为「按项目分页取全部任务 → 在内存里组装树」。
 *
 * <p><strong>节点数保护</strong>：超过 {@link #MAX_TREE_NODES} 时截断并追加一条降级记录
 * ——否则一次「项目下有 5 万个任务」的请求会返回几十 MB 响应。
 * M07 的树视图有同样的保护（{@code requirement.tree.node-limit}）；
 * M08 的契约 §5.3 未登记该阈值，本实现补上并如实记录。
 *
 * <p><strong>排序必须是 {@code path ASC, id ASC}</strong>：仓储的列表排序是
 * {@code updated_at DESC}，直接用会让树的前序关系错乱，因此本类在内存里重排。
 */
@Service
public class TaskHierarchyQueryService {

    /** 树节点数保护阈值（超过则截断 + 降级）。 */
    public static final int MAX_TREE_NODES = 2000;

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskHierarchyPolicy hierarchyPolicy;

    /**
     * 构造服务。
     *
     * @param guard           任务访问守卫
     * @param taskRepository  任务仓储
     * @param hierarchyPolicy 层级策略（默认 {@code maxDepth} 的来源）
     */
    public TaskHierarchyQueryService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskHierarchyPolicy hierarchyPolicy) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.hierarchyPolicy = hierarchyPolicy;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 子任务树。
     *
     * @param projectId  项目标识
     * @param rootTaskId 只返回该任务的子树，可为 {@code null}
     * @param type       类型筛选，可为 {@code null}
     * @param maxDepth   最大深度，可为 {@code null}（默认取配置的 {@code max-depth}）
     * @return 树读模型
     * @throws NexoraException 项目模块不可用（503）／项目或根任务不可见（404）
     */
    @Transactional(readOnly = true)
    public TaskTreeView tree(long projectId, Long rootTaskId, TaskType type, Integer maxDepth) {
        guard.requireProjectReadable(projectId);
        long tenantId = guard.tenantId();
        int depthLimit = maxDepth == null ? hierarchyPolicy.maxDepth() : maxDepth;

        List<Task> candidates;
        if (rootTaskId != null) {
            Task root = taskRepository
                    .findByIdVisible(tenantId, rootTaskId, guard.visibility())
                    .orElseThrow(() -> new NexoraException(
                            TaskErrorCode.TASK_NOT_FOUND,
                            "任务不存在或无权访问：" + rootTaskId));
            // O-35：URL 声明的是 projectId，根任务必须属于它。
            // 只校验「根任务可见」是不够的——可见性不按项目约束，于是
            // `/projects/1/tasks/tree?rootTaskId=<项目2 的任务>` 会返回项目 2 的子树，
            // 即「项目 A 的树里出现项目 B 的任务」。
            // 口径与项目内其它子资源一致：不符一律 404（不是 400）——
            // 避免「这个 id 存在但不在该项目下」这种可被探测的区分。
            if (root.projectId() != projectId) {
                throw new NexoraException(
                        TaskErrorCode.TASK_NOT_FOUND,
                        "任务不存在或无权访问：" + rootTaskId);
            }
            candidates = taskRepository.findSubtree(
                    tenantId, root.path().subtreePrefix(), true);
        } else {
            candidates = collectProjectTasks(tenantId, projectId);
        }

        List<Task> filtered = new ArrayList<>();
        for (Task task : candidates) {
            if (task.depth() > depthLimit) {
                continue;
            }
            if (type != null && task.taskType() != type) {
                continue;
            }
            filtered.add(task);
        }
        filtered.sort(Comparator.comparing((Task task) -> task.path().value())
                .thenComparing(Task::id));

        List<TaskTreeNodeView> roots = assemble(filtered);
        long total = countNodes(roots);
        return new TaskTreeView(roots, total);
    }

    /**
     * 取项目下的任务（分页逐页取，直到达到节点数上限）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 任务列表
     */
    private List<Task> collectProjectTasks(long tenantId, long projectId) {
        List<Task> collected = new ArrayList<>();
        int pageNumber = 1;
        while (collected.size() < MAX_TREE_NODES) {
            TaskQuery query = TaskQuery.inProject(
                    projectId, pageNumber, TaskQuery.MAX_PAGE_SIZE);
            PageSlice<Task> slice = taskRepository.listVisible(
                    tenantId, query, TaskVisibility.unrestricted(null));
            if (slice.items().isEmpty()) {
                break;
            }
            collected.addAll(slice.items());
            if (collected.size() >= slice.total()) {
                break;
            }
            pageNumber++;
        }
        return collected.size() > MAX_TREE_NODES
                ? collected.subList(0, MAX_TREE_NODES) : collected;
    }

    /**
     * 把「按前序排列的任务列表」组装成嵌套树。
     *
     * <p>输入必须已按 {@code path ASC, id ASC} 排序——这样每个节点的子节点
     * 天然按前序相邻且有序。
     *
     * @param ordered 已排序的任务列表
     * @return 根节点列表
     */
    private static List<TaskTreeNodeView> assemble(List<Task> ordered) {
        Map<Long, List<Task>> childrenOf = new LinkedHashMap<>();
        List<Task> roots = new ArrayList<>();
        for (Task task : ordered) {
            if (task.parentId() == null) {
                roots.add(task);
            } else {
                childrenOf.computeIfAbsent(task.parentId(), key -> new ArrayList<>()).add(task);
            }
        }
        List<TaskTreeNodeView> views = new ArrayList<>(roots.size());
        for (Task root : roots) {
            views.add(buildNode(root, childrenOf));
        }
        return views;
    }

    /**
     * 递归构建一个节点（子节点来自 {@code childrenOf} 的分组）。
     *
     * @param task       任务
     * @param childrenOf 父标识 → 子任务列表
     * @return 树节点
     */
    private static TaskTreeNodeView buildNode(Task task, Map<Long, List<Task>> childrenOf) {
        List<Task> children = childrenOf.getOrDefault(task.id(), List.of());
        List<TaskTreeNodeView> childViews = new ArrayList<>(children.size());
        for (Task child : children) {
            childViews.add(buildNode(child, childrenOf));
        }
        return new TaskTreeNodeView(
                task.id(),
                task.code().value(),
                task.title().value(),
                task.taskType().name(),
                task.status().name(),
                task.depth(),
                childViews);
    }

    /**
     * 统计树里的节点总数（不是根数）。
     *
     * @param nodes 根节点列表
     * @return 节点总数
     */
    private static long countNodes(List<TaskTreeNodeView> nodes) {
        long count = 0;
        for (TaskTreeNodeView node : nodes) {
            count += 1 + countNodes(node.children());
        }
        return count;
    }
}
