package com.nexora.requirement.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.application.query.RequirementTreeNodeView;
import com.nexora.requirement.application.query.RequirementTreeView;
import com.nexora.requirement.application.query.RequirementUnfinishedChildView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementQuery;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.infrastructure.RequirementSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求层级读用例（树视图 / 未终态子需求）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.1 与 §4.6 的建议改法。
 *
 * <p><strong>为什么与列表 / 详情分开</strong>：树是本模块唯一<strong>不按页返回</strong>
 * 的读接口，它自己有一套数据量保护（节点数上限）与组装逻辑（嵌套结构）。
 * 把它塞进 {@link RequirementQueryService} 会让那个类同时承担
 * 「分页查询」与「整树加载 + 内存组装」两种形状——而两者的失败模式完全不同
 * （前者是慢查询，后者是响应体积爆炸）。
 *
 * <p><strong>节点数保护（决策 D69）</strong>：一次返回 5000 个节点的嵌套结构会产生
 * 几 MB 的响应。超过 {@code requirement.tree.node-limit} 时<strong>降级为只返回顶层</strong>
 * （{@code maxDepth = 0}）并追加一条降级记录——「请逐层展开」比超时友好得多。
 *
 * <p><strong>未终态子需求是本类的一部分而不是 {@code complete} 的附属</strong>：
 * 它回答的是「这棵子树还有哪些没落地」，与树视图共用同一套层级语义。
 * 契约 §4.6 原本希望把它放在 {@code complete} 的错误响应里（{@code data.notDoneChildren}），
 * 但 Core 的 {@code Result.failure} 把 {@code data} 硬编码为 {@code null}（缺口 O-16），
 * 因此改为一次独立的读接口。
 */
@Service
public class RequirementHierarchyQueryService {

    /** 逐页加载项目节点时的页大小（仓储查询对象的上限是 100）。 */
    private static final int TREE_LOAD_PAGE_SIZE = 100;

    /**
     * 节点数上限的兜底值。
     *
     * <p>只在配置被显式设成 {@code 0} 或负数时使用：那会让树<strong>永远只剩顶层</strong>，
     * 而这是一个没有任何提示的功能失效。正常路径下阈值来自
     * {@code requirement.tree.node-limit}（{@code RequirementSettings} 已在配置项
     * 缺失时回落到同一个默认值）。
     */
    private static final int FALLBACK_TREE_NODE_LIMIT = 2000;

    /**
     * 降级来源标识：<strong>本模块自己</strong>。
     *
     * <p>节点数保护是 M07 自己的上限，不是外部依赖故障。用 {@code requirement}
     * 而不是借用 {@code project}：后者会让前端把「树太大」与「项目模块不可用」
     * 聚合成同一组提示。
     */
    private static final String DEPENDENCY_SELF = "requirement";

    /**
     * 降级影响标识：需求树节点数超过上限，本次只返回顶层（O-67）。
     *
     * <p><strong>为什么不复用 {@code VISIBLE_SCOPE_TRUNCATED}</strong>：那个 impact 的
     * 语义是「<em>可见项目</em>过多，列表已收窄为与我相关」，用户的下一步动作是
     * <strong>用项目筛选器指定一个项目</strong>；而本 impact 的下一步动作是
     * <strong>逐层展开</strong>——需求树页面本身已经在一个项目内，「按项目筛选」没有指涉对象。
     * 两者共用一句文案时，系统会对用户<strong>说一件没有发生的事</strong>。
     */
    private static final String IMPACT_TREE_TRUNCATED = "TREE_TRUNCATED";

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementSettings settings;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储
     * @param settings              本模块配置（树的节点数上限、默认最大深度）
     */
    public RequirementHierarchyQueryService(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementSettings settings) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.settings = settings;
    }

    /**
     * 项目内需求树（嵌套结构）。
     *
     * <p>对应契约 §5.1。三处刻意的取舍：
     *
     * <ol>
     *   <li><strong>返回嵌套而不是平铺</strong>：前端渲染树需要嵌套；返回平铺会让
     *       组装逻辑在多个页面重复一遍；</li>
     *   <li><strong>不是 {@code PageSlice}</strong>：树不能分页（分页会切断父子关系），
     *       用 {@code { items, total }}，{@code total} 是<strong>加载到的节点总数</strong>
     *       （不受 {@code maxDepth} 影响，前端据此判断「树里还有没展开的东西」）；</li>
     *   <li><strong>节点数保护</strong>（决策 D69）：加载到的节点数超过
     *       {@code requirement.tree.node-limit} 时降级为只返回顶层并追加降级记录。</li>
     * </ol>
     *
     * <p>{@code rootId} 提供时只返回该子树（走物化路径前缀查询，一次 SQL）；
     * 未提供时逐页加载项目内全部需求（受节点上限约束，最多
     * {@code nodeLimit / 100 + 1} 次查询）。
     *
     * @param projectId 项目标识
     * @param rootId    子树根标识，可为 {@code null}
     * @param maxDepth  最大展开深度，可为 {@code null}（用配置值）
     * @return 树读模型
     * @throws NexoraException 项目模块不可用（503）／项目或需求不可见（404）／
     *                         {@code maxDepth} 为负（400）
     */
    @Transactional(readOnly = true)
    public RequirementTreeView tree(long projectId, Long rootId, Integer maxDepth) {
        long tenantId = guard.tenantId();
        guard.requireProjectReadable(projectId);
        int nodeLimit = nodeLimit(tenantId);

        List<Requirement> nodes;
        if (rootId != null) {
            Requirement root = guard.requireVisibleRequirement(rootId);
            // O-35：URL 声明的是 projectId，子树根必须属于它。
            // 只靠 requireVisibleRequirement 是不够的——可见性判定不按项目约束，
            // 于是 `/projects/1/requirements/tree?rootId=<项目2 的需求>` 会返回项目 2 的子树。
            // 口径与「不可见一律 404」一致：不符也返回 404，不区分
            // 「不存在」与「存在但不在该项目下」。
            // 用 Objects.equals 而非 !=：草稿的 projectId 可为 null，
            // 而 null != projectId 恒为真——那是「不相等」的正确判定，不该走拆箱。
            if (!Objects.equals(root.projectId(), projectId)) {
                throw new NexoraException(
                        RequirementErrorCode.REQUIREMENT_NOT_FOUND,
                        "需求不存在或无权访问：" + rootId);
            }
            nodes = requirementRepository.findSubtree(tenantId, root.subtreePrefix(), true);
        } else {
            nodes = loadProjectNodes(tenantId, projectId, nodeLimit);
        }

        boolean tooLarge = nodes.size() > nodeLimit;
        List<Requirement> effective = tooLarge ? topLevelOnly(nodes) : nodes;
        int depth = tooLarge
                ? 0
                : (maxDepth != null ? maxDepth : settings.treeMaxDepth(tenantId));
        if (depth < 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "maxDepth 不能为负数：" + maxDepth);
        }
        return new RequirementTreeView(
                buildForest(effective, depth, 0), nodes.size(), tooLarge);
    }

    /**
     * 树的节点数保护造成的降级记录（未触发时为空列表）。
     *
     * <p>与 {@code RequirementQueryService#degradations()} 分开返回：节点数保护
     * <strong>不</strong>是「依赖不可用」，而是「本次响应被主动收窄」，
     * 两者的前端表现不同（前者是错误条，后者是「请逐层展开」的引导）。
     *
     * <p><strong>O-67</strong>：这里发的是 {@link #IMPACT_TREE_TRUNCATED}，
     * <strong>不再</strong>借用 {@code ProjectFacadeAdapter#truncatedDegradation()}
     * —— 那个的语义是「可见项目过多」，与「树太大」是两件事，
     * 共用会让需求树页面显示「你可见的项目过多」这句没发生的话。
     *
     * @param tree 树读模型，可为 {@code null}
     * @return 降级记录；未触发节点数保护时为空列表
     */
    public List<Degradation> treeDegradations(RequirementTreeView tree) {
        return tree != null && tree.truncated()
                ? List.of(Degradation.of(
                        DEPENDENCY_SELF,
                        IMPACT_TREE_TRUNCATED,
                        "需求树节点过多，本次只返回顶层节点（顶层的子需求数仍然准确）。"
                                + "请逐层展开查看，或用更深一层的子树接口按需加载。"))
                : List.of();
    }

    /**
     * 未终态的直接子需求。
     *
     * <p>对应契约 §4.6 的<strong>建议改法</strong>：{@code complete} 失败时
     * 错误响应本应带 {@code data.notDoneChildren}，但 Core 的
     * {@code Result.failure(NexoraError, String)} 把 {@code data} 硬编码为
     * {@code null}（缺口 O-16，{@code 10-open-questions.md} §6 E4 已查证）。
     * 因此「哪几个子需求没完成」改为一次独立的读接口——
     * <strong>不动 Core、不滥用 {@code success} 语义</strong>，前端仍能拿到结构化列表。
     *
     * @param requirementId 需求标识
     * @return 未终态子需求列表（全部完成或没有子需求时返回空列表）
     * @throws NexoraException 项目模块不可用（503）／需求不可见（404）
     */
    @Transactional(readOnly = true)
    public List<RequirementUnfinishedChildView> unfinishedChildren(long requirementId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleRequirement(requirementId);
        return requirementRepository.findNotDoneChildren(tenantId, requirementId).stream()
                .map(child -> new RequirementUnfinishedChildView(
                        child.id(),
                        child.code().value(),
                        child.title().value(),
                        child.status().name()))
                .toList();
    }

    /**
     * 逐页加载项目内全部需求（受节点上限约束）。
     *
     * <p>为什么不用一次查询：仓储的查询对象把每页条数钉在 1..100，
     * 而树需要拿到整个项目的节点。逐页加载是唯一不改动持久化层的做法，
     * 且循环次数被 {@code nodeLimit} 封顶（默认 2000 → 最多 21 次查询）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param nodeLimit 节点数上限
     * @return 节点列表（可能超过上限，用于让调用方判定「已截断」）
     */
    private List<Requirement> loadProjectNodes(long tenantId, long projectId, int nodeLimit) {
        List<Requirement> nodes = new ArrayList<>();
        RequirementVisibility visibility = guard.visibility();
        int page = 1;
        while (nodes.size() <= nodeLimit) {
            PageSlice<Requirement> slice = requirementRepository.listVisible(
                    tenantId,
                    RequirementQuery.inProject(projectId, page, TREE_LOAD_PAGE_SIZE),
                    visibility);
            nodes.addAll(slice.items());
            if (slice.items().size() < TREE_LOAD_PAGE_SIZE || nodes.size() >= slice.total()) {
                break;
            }
            page++;
        }
        return nodes;
    }

    /**
     * 只保留顶层节点（{@code parentId} 为空）。
     *
     * @param nodes 全部节点
     * @return 顶层节点
     */
    private List<Requirement> topLevelOnly(List<Requirement> nodes) {
        return nodes.stream().filter(node -> node.parentId() == null).toList();
    }

    /**
     * 把节点列表组装成森林。
     *
     * <p>{@code parentId} 指向的父节点<strong>不在集合里</strong>时把该节点当作根：
     * 它出现在「只返回子树」或「节点被截断」的场景里，把它丢掉会让树静默少几棵——
     * 而用户只会以为「需求不见了」。
     *
     * @param nodes        节点列表
     * @param maxDepth     最大展开深度（0 表示只返回顶层）
     * @param currentDepth 当前层深度
     * @return 该层的节点列表
     */
    private List<RequirementTreeNodeView> buildForest(
            List<Requirement> nodes, int maxDepth, int currentDepth) {
        Map<Long, List<Requirement>> childrenByParent = new LinkedHashMap<>();
        Set<Long> presentIds = new LinkedHashSet<>();
        for (Requirement node : nodes) {
            presentIds.add(node.id());
        }
        for (Requirement node : nodes) {
            if (node.parentId() != null && presentIds.contains(node.parentId())) {
                childrenByParent
                        .computeIfAbsent(node.parentId(), key -> new ArrayList<>())
                        .add(node);
            }
        }
        List<RequirementTreeNodeView> forest = new ArrayList<>();
        for (Requirement node : nodes) {
            if (node.parentId() == null || !presentIds.contains(node.parentId())) {
                forest.add(toNode(node, childrenByParent, maxDepth, currentDepth));
            }
        }
        return forest;
    }

    /**
     * 把单个节点转成读模型（按 {@code maxDepth} 递归展开子节点）。
     *
     * @param node             节点
     * @param childrenByParent 父标识 → 子节点
     * @param maxDepth         最大展开深度
     * @param currentDepth     当前层深度
     * @return 节点读模型
     */
    private RequirementTreeNodeView toNode(
            Requirement node,
            Map<Long, List<Requirement>> childrenByParent,
            int maxDepth,
            int currentDepth) {
        List<RequirementTreeNodeView> children = List.of();
        if (currentDepth < maxDepth) {
            List<Requirement> raw = childrenByParent.getOrDefault(node.id(), List.of());
            List<RequirementTreeNodeView> built = new ArrayList<>(raw.size());
            for (Requirement child : raw) {
                built.add(toNode(child, childrenByParent, maxDepth, currentDepth + 1));
            }
            children = built;
        }
        return new RequirementTreeNodeView(
                node.id(),
                node.code().value(),
                node.title().value(),
                node.requirementType().name(),
                node.status().name(),
                node.priority() == null ? null : node.priority().code(),
                node.depth(),
                requirementRepository.countChildren(guard.tenantId(), node.id()),
                children);
    }

    /**
     * 取树的节点数上限。
     *
     * <p>配置缺失或非正数时回落编译期默认值——「上限为 0」会让树永远只剩顶层，
     * 而这是一个没有任何提示的功能失效。
     *
     * @param tenantId 租户标识
     * @return 节点数上限
     */
    private int nodeLimit(long tenantId) {
        int configured = settings.treeNodeLimit(tenantId);
        return configured > 0 ? configured : FALLBACK_TREE_NODE_LIMIT;
    }
}
