package com.nexora.project.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.application.query.ProjectDetailView;
import com.nexora.project.application.query.ProjectDocLinkView;
import com.nexora.project.application.query.ProjectListView;
import com.nexora.project.application.query.ProjectMemberView;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import com.nexora.project.infrastructure.ProjectSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目读用例（列表 / 我的项目 / 详情）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.2 / §2.3 / §3.5。
 *
 * <p><strong>可见性一律走 {@link ProjectAccessGuard} → 仓储的 {@code findByIdVisible} /
 * {@code query}</strong>，本类<strong>不自己写任何过滤逻辑</strong>：
 * 「同一规则只能有一个可信实现」。过滤条件进 SQL 而不是在 Java 里
 * {@code if (!visible)} —— 后者会让分页的 {@code total} 与条目数不一致
 * （{@code total} 会是全量），并在两次调用之间产生「项目被转走」的窗口。
 *
 * <p><strong>读操作不要求项目角色</strong>（§6.4）：可见性已经由数据范围决定，
 * 再要求 {@code ≥ VIEWER} 会产生「列表里看得见，点进去 403」——自相矛盾。
 *
 * <p><strong>降级</strong>（§4.6.3）：组织模块不可用时，企业名与员工姓名返回
 * {@code null} 并记 WARN，而不是让列表整体失败。契约 §1.6 要求这种降级
 * <strong>必须在响应里可见</strong>——否则 {@code organizationName} 为 {@code null} 时
 * 前端无从区分「企业没填名」与「组织模块挂了」。降级记录由
 * {@link #degradations()} 给出，由控制器放进 {@code Result}（响应级，见
 * {@code com.nexora.core.common.response.Result} 的类注释）。
 *
 * <p><strong>派生计数与名称批量解析</strong>：{@code memberCount} / {@code cycleCount} /
 * {@code milestoneCount} 与企业/负责人名称统一按页内 ID 集合批量聚合查询，避免 N+1。
 */
@Service
public class ProjectQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final ProjectCycleRepository cycleRepository;
    private final ProjectMilestoneRepository milestoneRepository;
    private final ProjectDocLinkRepository docLinkRepository;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final ProjectCustomFieldService customFieldService;
    private final ProjectSettings settings;

    /**
     * 构造服务。
     *
     * @param guard                 项目访问守卫
     * @param projectRepository     项目仓储
     * @param memberRepository      成员仓储
     * @param cycleRepository       迭代仓储
     * @param milestoneRepository   里程碑仓储
     * @param docLinkRepository     文档链接仓储
     * @param organizationAdapter   M02 适配器（企业名 / 员工名解析）
     * @param customFieldService    自定义字段用例（详情页合并定义与取值）
     * @param settings              本模块配置（分页默认值与上限）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectQueryService(
            ProjectAccessGuard guard,
            ProjectRepository projectRepository,
            ProjectMemberRepository memberRepository,
            ProjectCycleRepository cycleRepository,
            ProjectMilestoneRepository milestoneRepository,
            ProjectDocLinkRepository docLinkRepository,
            OrganizationFacadeAdapter organizationAdapter,
            ProjectCustomFieldService customFieldService,
            ProjectSettings settings) {
        this.guard = guard;
        this.projectRepository = projectRepository;
        this.memberRepository = memberRepository;
        this.cycleRepository = cycleRepository;
        this.milestoneRepository = milestoneRepository;
        this.docLinkRepository = docLinkRepository;
        this.organizationAdapter = organizationAdapter;
        this.customFieldService = customFieldService;
        this.settings = settings;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>判定依据是<strong>组织门面是否可用</strong>，而不是「某个名字解析不出来」：
     * 名字解析不到有两种原因——① 模块不可用；② 该企业 / 员工确实不存在或被删除。
     * 只有前者是降级，后者是正常结果（名称本来就没有）。
     * 用「解析结果为空」当降级信号会让列表里出现一条根本不存在的「降级提示」。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.6 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。降级文案的定义在适配器里
     * （「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录；组织模块可用时为空列表
     */
    public List<Degradation> degradations() {
        return organizationAdapter.degradations();
    }

    /**
     * 项目列表。
     *
     * <p>{@code organizationId} 的角色是<strong>收窄条件</strong>（契约 §1.4）：
     * 与数据范围<strong>取交集</strong>——若它不在可见范围内，返回空列表而不是 403
     * （避免探测企业是否存在）。
     *
     * @param organizationId   归属企业筛选，可为 {@code null}
     * @param status           状态筛选，可为 {@code null}（默认只返回 {@code ACTIVE}）
     * @param memberEmployeeId 成员筛选（「他参与了哪些项目」），可为 {@code null}
     * @param leadEmployeeId   负责人筛选；<strong>当前不支持</strong>（见下）
     * @param keyword          关键字（匹配编码或名称），可为 {@code null}
     * @param page             页码
     * @param pageSize         每页条数
     * @return 分页结果
     * @throws NexoraException 分页参数非法，或使用了暂不支持的筛选参数
     */
    @Transactional(readOnly = true)
    public PageSlice<ProjectListView> list(
            Long organizationId,
            String status,
            Long memberEmployeeId,
            Long leadEmployeeId,
            String keyword,
            int page,
            int pageSize) {
        long tenantId = guard.tenantId();
        ProjectVisibility visibility = guard.visibility();
        int effectivePageSize = Math.min(
                pageSize <= 0 ? settings.listPageSizeDefault(tenantId) : pageSize,
                settings.listPageSizeMax(tenantId));
        int effectivePage = Math.max(page, 1);

        if (leadEmployeeId != null) {
            // 仓储的查询条件对象（ProjectQuery）只有 keyword / organizationId / status
            // 三个维度，负责人不是项目表的可筛选列（lead_employee_id 在项目表上，但
            // 领域查询对象没有暴露它，而领域层本次不允许改动）。
            // 静默忽略这个参数会让用户以为「筛过了」，因此显式拒绝。
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "暂不支持按负责人筛选项目（当前查询模型未暴露该维度），请改用成员筛选或关键字");
        }

        ProjectQuery query = new ProjectQuery(
                keyword,
                organizationId,
                statusOf(status),
                effectivePage,
                effectivePageSize);

        if (memberEmployeeId != null) {
            return listByMember(tenantId, memberEmployeeId, query, visibility);
        }

        List<Project> projects = projectRepository.query(tenantId, query, visibility);
        long total = projectRepository.count(tenantId, query, visibility);
        return new PageSlice<>(
                toViews(tenantId, projects), total, effectivePage, effectivePageSize);
    }

    /**
     * 「我的项目」：当前登录用户作为 {@code ACTIVE} 成员参与的项目。
     *
     * <p>按 {@code user_id} 查成员表，<strong>不受数据范围收窄</strong>（§3.5）：
     * 自己参与的项目必然可见。它也是最常用的入口（首页 / 侧栏），
     * 因此做成独立接口而不是 {@code GET /projects?scope=mine}——
     * 后者会让列表接口承担两种语义，且多一次数据范围解析。
     *
     * <p>无账号 / 无员工档案时返回<strong>空列表</strong>（不报错）：
     * 平台管理员可能没有员工档案，这不是错误。
     *
     * @return 项目列表（按最近活跃排序）
     */
    @Transactional(readOnly = true)
    public List<ProjectListView> myProjects() {
        long tenantId = guard.tenantId();
        Optional<String> userId = guard.currentUserIdValue();
        if (userId.isEmpty()) {
            return List.of();
        }
        List<ProjectMember> memberships =
                memberRepository.findByUser(tenantId, userId.get(), MemberStatus.ACTIVE);
        Set<Long> projectIds = new LinkedHashSet<>();
        Map<Long, ProjectRole> roles = new HashMap<>();
        for (ProjectMember member : memberships) {
            projectIds.add(member.projectId());
            roles.put(member.projectId(), member.role());
        }
        List<Project> projects = new ArrayList<>();
        for (Long projectId : projectIds) {
            projectRepository.findByIdVisible(tenantId, projectId, ProjectVisibility.all())
                    .ifPresent(projects::add);
        }
        projects.sort(Comparator.comparing(Project::updatedAt).reversed());
        return toViews(tenantId, projects, roles);
    }

    /**
     * 项目详情。
     *
     * <p>响应里带<strong>治理者标记</strong>（{@code governor}，决策 D78）：数据范围为
     * {@code ALL} 的调用方在项目内等同 {@code OWNER}，后端据此放行写操作，
     * 前端也必须能拿到同一个事实——否则界面会挡住后端允许的操作，
     * 且没有任何错误信息（缺陷 O-25）。
     *
     * <p>标记取自 {@link ProjectAccessGuard#governor()}（与写路径同一判定），
     * <strong>不在这里重新推导</strong>（AGENTS.md：同一规则只能有一个可信实现）。
     *
     * @param projectId       项目标识
     * @param includeInactive 是否包含 {@code INACTIVE} 成员（「历史成员」视角）
     * @return 详情读模型
     * @throws NexoraException 项目不存在或不在可见范围内
     */
    @Transactional(readOnly = true)
    public ProjectDetailView detail(long projectId, boolean includeInactive) {
        long tenantId = guard.tenantId();
        Project project = guard.requireReadableProject(projectId);
        Map<Long, ProjectRole> roles = new HashMap<>();
        roles.put(projectId, guard.actualRoleOf(projectId));
        ProjectListView item = toViews(tenantId, List.of(project), roles).get(0);
        List<ProjectMemberView> members = memberRepository
                .findByProject(tenantId, projectId, includeInactive ? null : MemberStatus.ACTIVE)
                .stream()
                .map(member -> toMemberView(tenantId, project.organizationId(), member))
                .toList();
        List<ProjectDocLinkView> docLinks =
                docLinkRepository.findByProject(tenantId, projectId).stream()
                        .map(ProjectDocLinkView::of)
                        .toList();
        return new ProjectDetailView(
                item,
                customFieldService.list(projectId),
                members,
                docLinks,
                project.version(),
                // 治理者标记（决策 D78）：复用 ProjectAccessGuard 的既有判定，
                // 不在这里另写一套。前端靠它判断写操作按钮是否可用（缺陷 O-25）。
                guard.governor());
    }

    /**
     * 把项目聚合批量转成读模型。
     *
     * @param tenantId 租户标识
     * @param projects 项目列表
     * @return 读模型列表
     */
    private List<ProjectListView> toViews(long tenantId, List<Project> projects) {
        return toViews(tenantId, projects, null);
    }

    /**
     * 把项目聚合批量转成读模型（可指定已知的项目角色）。
     *
     * @param tenantId   租户标识
     * @param projects   项目列表
     * @param knownRoles 已知的项目角色映射，可为 {@code null}（此时逐个解析）
     * @return 读模型列表
     */
    private List<ProjectListView> toViews(
            long tenantId, List<Project> projects, Map<Long, ProjectRole> knownRoles) {
        if (projects.isEmpty()) {
            return List.of();
        }
        Map<Long, ProjectRole> roles = knownRoles != null ? knownRoles : guard.actualRoles();
        Set<Long> projectIds = new LinkedHashSet<>(projects.size());
        Set<Long> orgIds = new LinkedHashSet<>();
        Set<Long> leadIds = new LinkedHashSet<>();
        for (Project project : projects) {
            projectIds.add(project.id());
            orgIds.add(project.organizationId());
            if (project.leadEmployeeId() != null) {
                leadIds.add(project.leadEmployeeId());
            }
        }
        Map<Long, String> orgNames = organizationAdapter.findOrganizationNamesQuietly(tenantId, orgIds);
        Map<Long, String> leadNames = organizationAdapter.findEmployeeNamesQuietly(tenantId, leadIds);
        Map<Long, Long> memberCounts =
                memberRepository.countByProjects(tenantId, projectIds, MemberStatus.ACTIVE);
        Map<Long, Long> cycleCounts = cycleRepository.countByProjects(tenantId, projectIds);
        Map<Long, Long> milestoneCounts = milestoneRepository.countByProjects(tenantId, projectIds);
        boolean governor = guard.governor();
        List<ProjectListView> views = new ArrayList<>(projects.size());
        for (Project project : projects) {
            long pid = project.id();
            views.add(ProjectListView.of(
                    project,
                    orgNames.get(project.organizationId()),
                    project.leadEmployeeId() == null ? null : leadNames.get(project.leadEmployeeId()),
                    memberCounts.getOrDefault(pid, 0L),
                    cycleCounts.getOrDefault(pid, 0L),
                    milestoneCounts.getOrDefault(pid, 0L),
                    roles.get(pid),
                    governor));
        }
        return views;
    }

    /**
     * 把成员聚合转成读模型。
     *
     * <p>部门名按<strong>项目归属企业</strong>解析，因此需要 {@code organizationId}：
     * 拿全租户的部门列表匹配会把「同名部门」张冠李戴。
     *
     * @param tenantId       租户标识
     * @param organizationId 项目归属企业标识
     * @param member         成员
     * @return 读模型
     */
    private ProjectMemberView toMemberView(
            long tenantId, long organizationId, ProjectMember member) {
        Long departmentId = member.department() == null ? null : member.department().departmentId();
        return new ProjectMemberView(
                member.id(),
                member.employeeId(),
                resolveEmployeeName(tenantId, member.employeeId()),
                member.userId(),
                member.role().name(),
                departmentId,
                resolveDepartmentName(tenantId, organizationId, departmentId),
                member.status().name(),
                member.joinedAt(),
                member.leftAt(),
                member.leftReason() == null ? null : member.leftReason().name());
    }

    /**
     * 解析员工姓名（组织模块不可用时为 {@code null} 并记 WARN）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识，可为 {@code null}
     * @return 姓名，解析不到时为 {@code null}
     */
    private String resolveEmployeeName(long tenantId, Long employeeId) {
        if (employeeId == null) {
            return null;
        }
        return organizationAdapter.findEmployeeQuietly(tenantId, employeeId)
                .map(employee -> employee.name())
                .orElse(null);
    }

    /**
     * 解析部门名。
     *
     * <p>按<strong>项目归属企业</strong>的部门列表匹配：M02 的门面没有
     * 「按部门标识查部门」的方法，而项目所属企业是唯一有意义的范围——
     * 拿全租户的部门去匹配会把「同名部门」张冠李戴。
     *
     * <p>部门快照为 {@code null} 时直接返回 {@code null}（不查库）。
     *
     * @param tenantId       租户标识
     * @param organizationId 项目归属企业标识
     * @param departmentId   部门标识，可为 {@code null}
     * @return 部门名，解析不到时为 {@code null}
     */
    private String resolveDepartmentName(long tenantId, long organizationId, Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        return organizationAdapter.listDepartmentsQuietly(tenantId, organizationId).stream()
                .filter(department -> department.id() == departmentId)
                .map(department -> department.name())
                .findFirst()
                .orElse(null);
    }

    /**
     * 按成员筛选项目（内存交集，候选集有界）。
     *
     * <p>为什么在内存里做：仓储的查询条件对象没有「成员」维度，而
     * {@code ProjectMemberRepository.findByEmployee} 能给出<strong>有界的</strong>候选集
     * （某员工参与的项目数，远小于项目总数）。因此先取候选、再逐个按可见性加载、
     * 再按关键字 / 企业 / 状态过滤、最后分页——{@code total} 与实际条目数始终一致。
     *
     * <p>这与契约 §3.1 的 {@code keyword} 内存过滤同一取舍（决策 D60）：
     * 用有界的候选集换「不破坏分页一致性」。
     *
     * @param tenantId         租户标识
     * @param memberEmployeeId 员工标识
     * @param query            查询条件（分页已在其中）
     * @param visibility       可见性条件
     * @return 分页结果
     */
    private PageSlice<ProjectListView> listByMember(
            long tenantId,
            long memberEmployeeId,
            ProjectQuery query,
            ProjectVisibility visibility) {
        List<Project> candidates = new ArrayList<>();
        for (ProjectMember member :
                memberRepository.findByEmployee(tenantId, memberEmployeeId, MemberStatus.ACTIVE)) {
            projectRepository.findByIdVisible(tenantId, member.projectId(), visibility)
                    .filter(project -> matches(project, query))
                    .ifPresent(candidates::add);
        }
        candidates.sort(Comparator.comparing(Project::updatedAt).reversed());
        long total = candidates.size();
        int from = Math.min(query.offset(), candidates.size());
        int to = Math.min(from + query.pageSize(), candidates.size());
        List<Project> pageItems = new ArrayList<>(candidates.subList(from, to));
        return new PageSlice<>(
                toViews(tenantId, pageItems), total, query.pageNumber(), query.pageSize());
    }

    /**
     * 判定项目是否满足关键字 / 企业 / 状态条件。
     *
     * @param project 项目
     * @param query   查询条件
     * @return 满足返回 {@code true}
     */
    private boolean matches(Project project, ProjectQuery query) {
        if (query.organizationId() != null
                && project.organizationId() != query.organizationId()) {
            return false;
        }
        if (query.status() != null && project.status() != query.status()) {
            return false;
        }
        if (query.keyword() != null) {
            String keyword = query.keyword().toUpperCase(Locale.ROOT);
            boolean hit = project.code().value().toUpperCase(Locale.ROOT).contains(keyword)
                    || project.name().value().toUpperCase(Locale.ROOT).contains(keyword);
            if (!hit) {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析状态参数。
     *
     * <p>默认只返回 {@code ACTIVE}（§2.2）：归档项目是「已结束」的，把它们混在默认列表里
     * 会让用户以为项目还在推进。要看到它们必须显式传 {@code status=ARCHIVED} 或 {@code ALL}。
     *
     * @param status 状态字符串，可为 {@code null}
     * @return 状态枚举；{@code ALL} 或空白返回 {@code null}（不过滤）
     * @throws NexoraException 状态值非法
     */
    private ProjectStatus statusOf(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return ProjectStatus.ACTIVE;
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return ProjectStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "项目状态非法：" + status, ex);
        }
    }
}
