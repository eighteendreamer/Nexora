package com.nexora.requirement.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.requirement.application.query.RequirementCustomFieldView;
import com.nexora.requirement.application.query.RequirementDetailView;
import com.nexora.requirement.application.query.RequirementSummaryView;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;
import com.nexora.requirement.domain.model.RequirementQuery;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementPriorityValidator;
import com.nexora.requirement.domain.service.RequirementReviewPolicy;
import com.nexora.requirement.domain.service.RequirementStatusPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求列表与详情读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 / §3.3 / §5。树的读用例在
 * {@link RequirementHierarchyQueryService}，变更记录的读用例在
 * {@link RequirementChangeLogQueryService}。
 *
 * <p><strong>可见性一律走 {@link RequirementAccessGuard} 与仓储的
 * {@code findByIdVisible} / {@code listVisible}</strong>，本类<strong>不自己写任何
 * 过滤逻辑</strong>：过滤条件进 SQL 而不是在 Java 里 {@code if (!visible)}——
 * 后者会让分页的 {@code total} 与条目数不一致（{@code total} 会是全量），
 * 并在两次调用之间产生「项目被转走」的窗口。
 *
 * <p><strong>读接口不要项目角色</strong>（契约 §12 注脚 1）：可见性已经由 M06 的
 * 数据范围决定，再要求 {@code ≥ VIEWER} 会产生「列表里看得见、点进去 403」——
 * 自相矛盾。因此本类只调 {@code requireVisibleRequirement}，不调
 * {@code requireWritableRequirement}。
 *
 * <p><strong>降级分两条路，语义不同</strong>（契约 §1.7）：
 *
 * <table border="1">
 *   <caption>两条降级路径</caption>
 *   <tr><th>入口</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>需求池列表（{@code GET /api/v1/requirements}）</td>
 *       <td><strong>空列表</strong> + {@code degradations}</td>
 *       <td>跨项目列表本来就可能是空集，「拿不到可见范围 → 什么都看不见」
 *           是一个合法的结果，且降级方向指向「看得少」</td></tr>
 *   <tr><td>详情 / 项目内列表</td>
 *       <td><strong>抛 503</strong></td>
 *       <td>单条读取无法「降级为空」——那会把「依赖挂了」伪装成「这条需求不存在」；
 *           项目内列表的项目已由 URL 指定，返回空列表会让前端把
 *           「这个项目不归你」读成「这个项目还没有需求」</td></tr>
 * </table>
 *
 * <p><strong>列表页批量聚合</strong>：{@code projectName} / {@code ownerName} /
 * {@code childCount} / {@code commentCount} 统一按页内 ID 集合一次批量解析或
 * {@code GROUP BY} 聚合，避免 N+1 查询。
 */
@Service
public class RequirementQueryService {

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementCommentRepository commentRepository;
    private final RequirementStatusPolicy statusPolicy;
    /**
     * 四眼原则的**唯一实现**（决策 D99 的 {@code canReview} 由它推导，不另写一遍判定）。
     */
    private final RequirementReviewPolicy reviewPolicy;
    private final RequirementCustomFieldService customFieldService;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储
     * @param commentRepository     评论仓储（列表页的评论数来自它的分页 total）
     * @param statusPolicy          状态策略（详情页的 {@code allowedActions} 唯一来源）
     * @param customFieldService    自定义字段用例（详情页合并定义与取值）
     * @param projectAdapter        M06 适配器（项目名、可见性、降级记录）
     * @param organizationAdapter   M02 适配器（负责人 / 创建者姓名）
     * @param systemAdapter         M04 适配器（优先级标签）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementQueryService(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementCommentRepository commentRepository,
            RequirementStatusPolicy statusPolicy,
            RequirementReviewPolicy reviewPolicy,
            RequirementCustomFieldService customFieldService,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.commentRepository = commentRepository;
        this.statusPolicy = statusPolicy;
        this.reviewPolicy = reviewPolicy;
        this.customFieldService = customFieldService;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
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

    /**
     * 需求池列表（跨项目）。
     *
     * <p>对应契约 §3.2。可见性走 M06 的 {@code ProjectVisibilityFacade} 三分支；
     * 可见项目被截断（{@code truncated}）时<strong>额外</strong>追加一条降级记录
     * ——它表达的是「范围被收窄」而不是「模块挂了」，两者混在一起会让前端无法区分
     * 该显示错误条还是「按项目筛选」的引导。
     *
     * @param statuses        状态筛选，可为 {@code null}
     * @param types           类型筛选，可为 {@code null}
     * @param priorities      优先级筛选，可为 {@code null}
     * @param ownerEmployeeId 负责人筛选，可为 {@code null}
     * @param projectId       项目筛选，可为 {@code null}
     * @param keyword         标题关键字，可为 {@code null}
     * @param dueBefore       截止日期上界，可为 {@code null}
     * @param dueAfter        截止日期下界，可为 {@code null}
     * @param mine            只看「我提的 + 我负责的」
     * @param pageNumber      页码，从 1 开始
     * @param pageSize        每页条数（上限 100）
     * @return 需求分页
     * @throws NexoraException 分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<RequirementSummaryView> list(
            List<RequirementStatus> statuses,
            List<RequirementType> types,
            List<String> priorities,
            Long ownerEmployeeId,
            Long projectId,
            String keyword,
            LocalDate dueBefore,
            LocalDate dueAfter,
            boolean mine,
            int pageNumber,
            int pageSize) {
        long tenantId = guard.tenantId();
        RequirementQuery query = new RequirementQuery(
                statuses, types, priorities, ownerEmployeeId, projectId, keyword,
                dueBefore, dueAfter, mine, pageNumber, pageSize);
        if (!projectAdapter.available()) {
            // 读降级：拿不到可见范围时返回空列表（方向指向「看得少」），
            // 而不是抛 503——跨项目列表「空」是一个合法结果，且契约 §1.7 明确
            // 把它登记为一条降级路径
            return new PageSlice<>(List.of(), 0L, pageNumber, pageSize);
        }
        // ⚠️ 用 listVisibility() 而不是 visibility()：可见项目被截断时它会记一条降级。
        //    2026-11-01（O-67）之后 truncatedDegradation() 的调用点只剩这一个 ——
        //    需求树改用它自己的 TREE_TRUNCATED，两处截断不再共用一句文案。
        return page(tenantId, query, guard.listVisibility());
    }

    /**
     * 项目内需求列表（本模块最热路径）。
     *
     * <p>对应契约 §5。与需求池列表的关键差异：项目已由 URL 指定，可见性
     * <strong>一次判定</strong>且<strong>永不降级</strong>——不可见一律 404
     * {@code REQUIREMENT_PROJECT_NOT_FOUND}，不返回空列表（空列表会让前端把
     * 「这个项目不归你」读成「这个项目还没有需求」）。
     *
     * <p>它也是<strong>唯一不受 {@code requirement.visible-project.limit} 影响的
     * 路径</strong>：可见性条件退化为 {@code project_id = ?}，不需要枚举可见项目。
     *
     * @param projectId       项目标识
     * @param statuses        状态筛选，可为 {@code null}
     * @param types           类型筛选，可为 {@code null}
     * @param priorities      优先级筛选，可为 {@code null}
     * @param ownerEmployeeId 负责人筛选，可为 {@code null}
     * @param keyword         标题关键字，可为 {@code null}
     * @param dueBefore       截止日期上界，可为 {@code null}
     * @param dueAfter        截止日期下界，可为 {@code null}
     * @param mine            只看「我提的 + 我负责的」
     * @param pageNumber      页码，从 1 开始
     * @param pageSize        每页条数（上限 100）
     * @return 需求分页
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<RequirementSummaryView> projectRequirements(
            long projectId,
            List<RequirementStatus> statuses,
            List<RequirementType> types,
            List<String> priorities,
            Long ownerEmployeeId,
            String keyword,
            LocalDate dueBefore,
            LocalDate dueAfter,
            boolean mine,
            int pageNumber,
            int pageSize) {
        guard.requireProjectReadable(projectId);
        RequirementQuery query = new RequirementQuery(
                statuses, types, priorities, ownerEmployeeId, projectId, keyword,
                dueBefore, dueAfter, mine, pageNumber, pageSize);
        return page(guard.tenantId(), query, guard.visibility());
    }

    /**
     * 需求详情。
     *
     * <p>对应契约 §3.3。几个字段的来源必须固定：
     *
     * <table border="1">
     *   <caption>字段来源</caption>
     *   <tr><th>字段</th><th>来源</th><th>不可用时</th></tr>
     *   <tr><td>{@code priorityLabel}</td><td>M04 字典</td><td>{@code null} + 降级记录</td></tr>
     *   <tr><td>{@code projectName}</td><td>M06</td><td>{@code null}（M06 不可用则整体 503）</td></tr>
     *   <tr><td>{@code ownerName} / {@code createdByName}</td><td>M02</td>
     *       <td>{@code null} + 降级记录（前端显示 {@code #<id>}）</td></tr>
     *   <tr><td>{@code customFields} + {@code customFieldDefinitions}</td><td>M04</td>
     *       <td>两者都为空 + 降级记录（前端不渲染该区域）</td></tr>
     *   <tr><td>{@code allowedActions}</td><td>{@link RequirementStatusPolicy}</td>
     *       <td>永不可为空——它不依赖任何外部模块</td></tr>
     *   <tr><td>{@code myRole} / {@code asGovernor}</td><td>M06</td>
     *       <td>M06 不可用则整体 503（拿不到角色就没有可信的 {@code myRole}）</td></tr>
     * </table>
     *
     * @param requirementId 需求标识
     * @return 详情读模型
     * @throws NexoraException 项目模块不可用（503）／需求不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public RequirementDetailView detail(long requirementId) {
        long tenantId = guard.tenantId();
        Requirement requirement = guard.requireVisibleRequirement(requirementId);
        RequirementActor actor = guard.actorOf(requirement);

        String projectName = requirement.projectId() == null
                ? null
                : projectAdapter.findProjectQuietly(tenantId, requirement.projectId())
                        .map(snapshot -> snapshot.name())
                        .orElse(null);
        String priority = requirement.priority() == null
                ? null
                : requirement.priority().code();
        String priorityLabel = priority == null
                ? null
                : systemAdapter.dictionaryLabel(
                        tenantId, RequirementPriorityValidator.DICTIONARY_TYPE, priority)
                        .orElse(null);
        RequirementCustomFieldView customFields = customFieldService.list(requirementId);

        return new RequirementDetailView(
                requirement.id(),
                requirement.code().value(),
                requirement.title().value(),
                requirement.description(),
                requirement.status().name(),
                requirement.requirementType().name(),
                priority,
                priorityLabel,
                requirement.projectId(),
                projectName,
                requirement.parentId(),
                requirement.path().value(),
                requirement.depth(),
                requirement.ownerEmployeeId(),
                nameOfEmployee(tenantId, requirement.ownerEmployeeId()),
                requirement.dueDate(),
                requirement.createdBy(),
                requirement.createdByEmployeeId(),
                nameOfEmployee(tenantId, requirement.createdByEmployeeId()),
                requirement.submittedAt(),
                requirement.approvedAt(),
                requirement.rejectReason(),
                requirement.completedAt(),
                requirement.cancelledAt(),
                requirement.cancelledReason(),
                customFields.values(),
                customFields.definitions(),
                allowedActions(requirement),
                actor.projectRole().name(),
                actor.governor(),
                // ⚠️ 决策 D99：由**四眼原则的唯一实现**推导，不在控制器/前端各写一遍
                //    （`isSelfReview` 就是「创建者 == 当前员工」，取反即可评审）。
                !reviewPolicy.isSelfReview(requirement, actor),
                requirement.version(),
                requirement.createdAt(),
                requirement.updatedAt(),
                requirement.acceptanceCriteria(),
                requirement.storyPoints());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 执行一次可见性分页查询并补齐展示字段。
     *
     * @param tenantId   租户标识
     * @param query      查询条件
     * @param visibility 可见性条件
     * @return 需求分页
     */
    private PageSlice<RequirementSummaryView> page(
            long tenantId, RequirementQuery query, RequirementVisibility visibility) {
        PageSlice<Requirement> slice = requirementRepository.listVisible(tenantId, query, visibility);
        List<Requirement> items = slice.items();
        if (items.isEmpty()) {
            return new PageSlice<>(List.of(), slice.total(), slice.pageNumber(), slice.pageSize());
        }
        Set<Long> requirementIds = new LinkedHashSet<>(items.size());
        Set<Long> projectIds = new LinkedHashSet<>();
        Set<Long> ownerIds = new LinkedHashSet<>();
        for (Requirement requirement : items) {
            requirementIds.add(requirement.id());
            if (requirement.projectId() != null) {
                projectIds.add(requirement.projectId());
            }
            if (requirement.ownerEmployeeId() != null) {
                ownerIds.add(requirement.ownerEmployeeId());
            }
        }
        // 项目名、负责人姓名、子需求数、评论数均一次批量查询（消除 N+1）
        Map<Long, String> projectNames = projectAdapter.projectNames(tenantId, projectIds);
        Map<Long, String> ownerNames = organizationAdapter.findEmployeeNamesQuietly(tenantId, ownerIds);
        Map<Long, Integer> childCounts =
                requirementRepository.countChildrenByParents(tenantId, requirementIds);
        Map<Long, Long> commentCounts =
                commentRepository.countByRequirements(tenantId, requirementIds);
        List<RequirementSummaryView> views = new ArrayList<>(items.size());
        for (Requirement requirement : items) {
            long reqId = requirement.id();
            views.add(new RequirementSummaryView(
                    reqId,
                    requirement.code().value(),
                    requirement.title().value(),
                    requirement.status().name(),
                    requirement.requirementType().name(),
                    requirement.priority() == null ? null : requirement.priority().code(),
                    requirement.projectId(),
                    requirement.projectId() == null
                            ? null : projectNames.get(requirement.projectId()),
                    requirement.ownerEmployeeId(),
                    requirement.ownerEmployeeId() == null
                            ? null : ownerNames.get(requirement.ownerEmployeeId()),
                    requirement.dueDate(),
                    childCounts.getOrDefault(reqId, 0),
                    commentCounts.getOrDefault(reqId, 0L),
                    requirement.updatedAt()));
        }
        return new PageSlice<>(views, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 解析员工姓名（读路径，不可用时返回 {@code null}）。
     *
     * <p>返回 {@code null} 而不是 {@code "#" + id}：占位文案属于展示层，
     * 后端给出 {@code null} + 降级记录，前端才有「显示占位」还是「留空」的选择权。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识，可为 {@code null}
     * @return 姓名；不可用或不存在时为 {@code null}
     */
    private String nameOfEmployee(long tenantId, Long employeeId) {
        return organizationAdapter.findEmployeeQuietly(tenantId, employeeId)
                .map(EmployeeSnapshot::name)
                .orElse(null);
    }

    /**
     * 详情页的允许动作清单（稳定顺序）。
     *
     * @param requirement 需求
     * @return 动作名列表
     */
    private List<String> allowedActions(Requirement requirement) {
        return statusPolicy.allowedActions(requirement.status()).stream()
                .sorted(Comparator.naturalOrder())
                .toList();
    }
}
