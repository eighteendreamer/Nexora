package com.nexora.project.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectAccessContext;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectLifecyclePolicy;
import com.nexora.project.domain.service.ProjectMembershipPolicy;
import com.nexora.project.domain.service.ProjectVisibilityResolver;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 项目访问守卫：把「可见性 → 归档状态 → 项目角色」这三步的<strong>唯一实现</strong>收在一处。
 *
 * <p>执行顺序<strong>不可调换</strong>（{@code 05-permission-matrix.md} §6.2）：
 *
 * <pre>
 * ① 拦截器：@RequiresPermission("project:xxx")     无权限 → 403 FORBIDDEN      【能力】
 * ② 本类：按 (tenantId, id) + 可见性加载项目        不可见 → 404 PROJECT_NOT_FOUND 【可见性】
 * ③ 本类：ProjectLifecyclePolicy.requireWritable   已归档 → 409 PROJECT_ARCHIVED  【状态】
 * ④ 本类：ProjectMembershipPolicy.requireAtLeast   不足   → 403 PROJECT_ROLE_INSUFFICIENT 【身份】
 * ⑤ 持久化：带 version 条件更新                     0 行   → 409 PROJECT_CONCURRENT_MODIFICATION 【并发】
 * </pre>
 *
 * <p><strong>② 必须在 ③④ 之前</strong>：不先确认可见性就返回 403 会泄露存在性
 * （决策 D58——返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举项目数量与 id 空间）。
 * <strong>③ 必须在 ④ 之前</strong>：归档项目的写操作应统一返回
 * {@code PROJECT_ARCHIVED}，与调用者身份无关；若先判角色，一个 {@code VIEWER}
 * 在归档项目上会收到「角色不足」而不是「项目已归档」——同一个人在不同项目上
 * 收到不同的错误语义，前端无法统一处理。
 *
 * <p><strong>为什么不让每个命令服务自己拼这三步</strong>：那是「同一规则多套实现」，
 * 而漏掉其中一步<strong>不会报错</strong>——只会表现为「某个入口忘了拦」。
 * 尤其是可见性：忘记带上它，用户就能读到不该读的项目。
 *
 * <p><strong>可见性一律走 {@link ProjectVisibilityResolver}</strong>，
 * 本类不自己写任何过滤逻辑：数据范围 → 查询条件的映射只有那一个可信实现。
 *
 * <p><strong>治理者规则（决策 D78）</strong>：数据范围为 {@code ALL} 的调用方
 * 在项目内<strong>等同 {@code OWNER}</strong>，判定收在
 * {@link ProjectAccessContext#canActAs(ProjectRole)} 里。本类只负责把
 * 「可见性是否不受限」翻译成治理者标记——不这样做会有两处死锁：
 * 租户管理员看得见项目却改不了、且加不进自己；唯一负责人离职后项目永久冻结。
 * 治理者执行写操作时记 WARN 日志（§6.5 的「必须有告警」）。
 */
@Component
public class ProjectAccessGuard {

    private static final Logger log = LoggerFactory.getLogger(ProjectAccessGuard.class);

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;
    private final CurrentOperatorResolver operatorResolver;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final ProjectVisibilityResolver visibilityResolver;
    private final ProjectMembershipPolicy membershipPolicy;
    private final ProjectLifecyclePolicy lifecyclePolicy;

    /**
     * 构造守卫。
     *
     * @param projectRepository       项目仓储
     * @param memberRepository        成员仓储
     * @param iamQueryFacadeProvider  M03 查询门面（可选依赖，缺失时数据范围不可解析 → 不可见）
     * @param operatorResolver        当前操作人解析器
     * @param organizationAdapter     M02 适配器（解析当前用户的员工身份）
     * @param visibilityResolver      可见性解析器（数据范围 → 查询条件）
     * @param membershipPolicy        项目角色策略（角色语义的唯一实现）
     * @param lifecyclePolicy         生命周期策略（归档状态判定）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectAccessGuard(
            ProjectRepository projectRepository,
            ProjectMemberRepository memberRepository,
            ObjectProvider<IamQueryFacade> iamQueryFacadeProvider,
            CurrentOperatorResolver operatorResolver,
            OrganizationFacadeAdapter organizationAdapter,
            ProjectVisibilityResolver visibilityResolver,
            ProjectMembershipPolicy membershipPolicy,
            ProjectLifecyclePolicy lifecyclePolicy) {
        this.projectRepository = projectRepository;
        this.memberRepository = memberRepository;
        this.iamQueryFacadeProvider = iamQueryFacadeProvider;
        this.operatorResolver = operatorResolver;
        this.organizationAdapter = organizationAdapter;
        this.visibilityResolver = visibilityResolver;
        this.membershipPolicy = membershipPolicy;
        this.lifecyclePolicy = lifecyclePolicy;
    }

    /**
     * 当前租户标识。
     *
     * <p>租户一律来自服务端上下文，<strong>不接受客户端传入</strong>（契约 §1.2）。
     *
     * @return 租户标识
     * @throws NexoraException 缺少租户上下文
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人标识（审计用）。
     *
     * @return 操作人；未登录时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }

    /**
     * 当前登录用户的主键。
     *
     * <p>解析不到（未登录 / 标识非数字）时返回 {@code 0}：{@code 0} 会让数据范围解析
     * 走「拿不到范围 → 不可见」的失败方向，而不是拿一个假标识去查。
     *
     * @return 用户主键；不可用时返回 {@code 0}
     */
    public long currentUserId() {
        String operator = operator();
        if (operator == null || CurrentOperatorResolver.ANONYMOUS.equals(operator)) {
            return 0L;
        }
        try {
            return Long.parseLong(operator.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    /**
     * 当前用户的账号标识（{@code SELF} 数据范围与成员查找用）。
     *
     * @return 账号标识；不可用时为空
     */
    public Optional<String> currentUserIdValue() {
        long userId = currentUserId();
        return userId > 0 ? Optional.of(String.valueOf(userId)) : Optional.empty();
    }

    /**
     * 解析当前用户的项目可见性。
     *
     * <p>数据范围来自 M03；<strong>不缓存</strong>（§7.5 规则 3）：缓存会让
     * 「权限变更后旧范围继续生效」。
     *
     * <p><strong>为什么在这里查部门路径</strong>：{@code DEPARTMENT_AND_SUB} 的完整语义是
     * 「成员所属部门在指定部门的<strong>子树</strong>内」，而 M03 的快照只给部门标识、
     * 不给路径（子树展开明确留给消费方）。部门标识推不出路径（父链只能向 M02 查），
     * 因此由本类把每个根部门的物化路径查好后传给
     * {@link ProjectVisibilityResolver}——后者保持纯函数，规则可以只靠单测覆盖。
     *
     * <p>查询走 {@code findDepartmentQuietly}（读降级）：拿不到路径的根部门在解析器里
     * 退化为「按直接部门 id」过滤，方向仍是可见性收窄，不会因为 M02 抖动就让
     * 所有部门级用户看到一个没有提示的空列表。
     *
     * @return 可见性条件
     */
    public ProjectVisibility visibility() {
        return visibilityOf(tenantId(), currentUserId());
    }

    /**
     * 解析指定主体（而非当前登录用户）的项目可见性。
     *
     * <p>供 {@code ProjectVisibilityFacade} 使用：跨模块调用方带着显式的
     * {@code tenantId + userId} 来问「他能看到哪些项目」，而本方法把
     * 「取数据范围 → 查部门路径 → 交给解析器」这条链路<strong>原样复用</strong>，
     * 使门面与 {@link #visibility()}（项目列表用的那条）走的是同一实现——
     * 「同一规则只能有一个可信实现」。
     *
     * <p>两者唯一的差别是主体的来源：{@link #visibility()} 取服务端上下文里的
     * 当前用户，本方法取调用方给出的显式主体。规则本身不因来源而变。
     *
     * <p>数据范围来自 M03；<strong>不缓存</strong>（§7.5 规则 3）。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识（{@code SELF} 数据范围的账号标识来源）
     * @return 可见性条件
     */
    public ProjectVisibility visibilityOf(long tenantId, long userId) {
        IamQueryFacade facade = iamQueryFacadeProvider.getIfAvailable();
        DataScopeSnapshot scope = null;
        if (facade != null) {
            // 项目接口上企业上下文恒为 0（§2.1）：OrganizationContextInterceptor 只匹配
            // /api/v1/organizations/{id}/... 路径，因此这里显式传 0，不假装有企业上下文
            scope = facade.resolveDataScope(tenantId, userId, 0L).orElse(null);
        } else {
            log.warn("IAM 查询门面不可用，数据范围无法解析，按最小可见范围处理（租户 {}）", tenantId);
        }
        return visibilityResolver.resolve(tenantId, userId, scope, departmentPathsOf(tenantId, scope));
    }

    /**
     * 查数据范围里各根部门的物化路径（部门标识 → 路径）。
     *
     * <p>只在 {@code DEPARTMENT_AND_SUB} 下才有意义，但这里<strong>不做类型分支</strong>：
     * 分支会让「将来 M03 换了取值方式」时多一处需要同步修改的判定，而其余模式下
     * 快照的部门列表为空，本方法自然返回空映射，代价只是一次空循环。
     *
     * <p>缺项的部门不放进映射——解析器把「缺项」读成「路径不可得」并退化为按 id 过滤；
     * 放进一个 {@code null} 值反而会让「有没有查过」与「查到了空」混为一谈。
     *
     * @param tenantId 租户标识
     * @param scope    数据范围快照，可为 {@code null}
     * @return 部门标识 → 物化路径；无部门或全部查不到时为空映射
     */
    private Map<Long, String> departmentPathsOf(long tenantId, DataScopeSnapshot scope) {
        if (scope == null || scope.departmentIds().isEmpty()) {
            return Map.of();
        }
        Map<Long, String> paths = new LinkedHashMap<>();
        for (Long departmentId : scope.departmentIds()) {
            if (departmentId == null) {
                continue;
            }
            organizationAdapter.findDepartmentQuietly(tenantId, departmentId)
                    .map(DepartmentSnapshot::path)
                    .filter(path -> path != null && !path.isBlank())
                    .ifPresent(path -> paths.put(departmentId, path));
        }
        return paths;
    }

    /**
     * 当前用户是否为项目治理者（数据范围不受限）。
     *
     * @return 治理者返回 {@code true}
     */
    public boolean governor() {
        return visibility().unrestricted();
    }

    /**
     * 按可见性加载项目；不可见或不存在时抛 404。
     *
     * <p>过滤条件进 SQL（{@code findByIdVisible}），<strong>不</strong>「先查全量再在
     * Java 里判断」——后者在两次调用之间会产生「项目被转走」的窗口，且极易漏写。
     *
     * @param projectId 项目标识
     * @return 项目
     * @throws NexoraException 项目不存在或不在可见范围内
     */
    public Project requireVisibleProject(long projectId) {
        return projectRepository
                .findByIdVisible(tenantId(), projectId, visibility())
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_NOT_FOUND,
                        "项目不存在或无权访问：" + projectId));
    }

    /**
     * 读路径：加载可见项目（只做第 ② 步）。
     *
     * <p>读操作<strong>不要求项目角色</strong>（§6.4）：可见性已经由数据范围决定，
     * 再要求 {@code ≥ VIEWER} 会产生「列表里看得见，点进去 403」——自相矛盾。
     *
     * @param projectId 项目标识
     * @return 项目
     * @throws NexoraException 项目不存在或不在可见范围内
     */
    public Project requireReadableProject(long projectId) {
        return requireVisibleProject(projectId);
    }

    /**
     * 写路径：按 ② → ③ → ④ 的顺序加载项目并校验。
     *
     * @param projectId 项目标识
     * @param required  要求的最低项目角色
     * @return 项目 + 访问上下文
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）
     */
    public ProjectAccess requireWritableProject(long projectId, ProjectRole required) {
        Project project = requireVisibleProject(projectId);
        lifecyclePolicy.requireWritable(project);
        ProjectAccessContext context = accessContextOf(project.id());
        membershipPolicy.requireAtLeast(context, required);
        if (context.governor()) {
            // 治理者绕过项目角色是一处权力集中点：频繁出现说明「项目角色配置不合理」
            // 或「有人在越权巡视」，两者都值得被看见（§6.5）
            log.warn("治理者以隐式 OWNER 身份执行项目写操作：tenantId={} projectId={} operator={} 要求角色={}",
                    project.tenantId(), project.id(), operator(), required);
        }
        return new ProjectAccess(project, context);
    }

    /**
     * 构造调用方在指定项目内的访问上下文。
     *
     * @param projectId 项目标识
     * @return 访问上下文（实际角色 + 是否治理者）
     */
    public ProjectAccessContext accessContextOf(long projectId) {
        return ProjectAccessContext.of(actualRoleOf(projectId), governor());
    }

    /**
     * 只校验项目角色（第 ④ 步）。
     *
     * <p>供「状态判定与普通写不同」的用例使用——目前只有<strong>恢复归档</strong>：
     * 它要求项目<strong>已归档</strong>，因此不能走
     * {@link #requireWritableProject(long, ProjectRole)}（那会要求未归档）。
     *
     * <p>调用方仍须<strong>先</strong>做可见性（404）与状态判定（409），
     * 否则会退回「按身份给出不同错误语义」的老问题。
     *
     * @param projectId 项目标识
     * @param required  要求的最低项目角色
     * @return 访问上下文
     * @throws NexoraException 角色不足
     */
    public ProjectAccessContext requireProjectRole(long projectId, ProjectRole required) {
        ProjectAccessContext context = accessContextOf(projectId);
        membershipPolicy.requireAtLeast(context, required);
        if (context.governor()) {
            log.warn("治理者以隐式 OWNER 身份执行项目写操作：tenantId={} projectId={} operator={} 要求角色={}",
                    tenantId(), projectId, operator(), required);
        }
        return context;
    }

    /**
     * 当前用户在指定项目内的实际项目角色。
     *
     * <p>只按 {@code user_id} 查成员表：成员身份锚定员工，而账号是它的一个可空属性。
     * 账号为空的成员（员工尚未建账号）不可能等于「当前登录用户」，因此不会命中——
     * 这类成员的可见性由 {@code SELF} 数据范围里的 {@code created_by} 分支兜底。
     *
     * @param projectId 项目标识
     * @return 项目角色；不是成员或成员已 {@code INACTIVE} 时为空
     */
    public ProjectRole actualRoleOf(long projectId) {
        return actualRoles().get(projectId);
    }

    /**
     * 一次查询当前用户在租户内全部 {@code ACTIVE} 项目角色（消除列表页 N+1）。
     *
     * @return 项目标识 → 项目角色
     */
    public Map<Long, ProjectRole> actualRoles() {
        Optional<String> userId = currentUserIdValue();
        if (userId.isEmpty()) {
            return Map.of();
        }
        Map<Long, ProjectRole> roles = new LinkedHashMap<>();
        for (ProjectMember member : memberRepository.findByUser(
                tenantId(), userId.get(), MemberStatus.ACTIVE)) {
            roles.putIfAbsent(member.projectId(), member.role());
        }
        return roles;
    }

    /**
     * 查成员记录（含 {@code INACTIVE}）。
     *
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @return 成员记录，不存在时为空
     */
    public Optional<ProjectMember> findMember(long projectId, long employeeId) {
        return memberRepository.find(tenantId(), projectId, employeeId);
    }

    /**
     * 当前用户对应的员工标识。
     *
     * <p>用于「创建者自动成为 {@code OWNER} 成员」（§2.1）：解析不到员工时
     * （如平台管理员没有员工档案）<strong>不自动加成员</strong>，但项目仍创建成功。
     *
     * @return 员工标识；组织模块不可用或无员工档案时为空
     */
    public Optional<Long> currentEmployeeId() {
        Optional<String> userId = currentUserIdValue();
        if (userId.isEmpty()) {
            return Optional.empty();
        }
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId(), userId.get())
                .map(EmployeeSnapshot::id);
    }

    /**
     * 查某员工在本租户内的员工快照（写路径用，组织模块不可用时抛 503）。
     *
     * @param employeeId 员工标识
     * @return 员工快照，不存在时为空
     * @throws NexoraException 组织模块不可用
     */
    public Optional<EmployeeSnapshot> requireEmployee(long employeeId) {
        return organizationAdapter.requireEmployee(tenantId(), employeeId);
    }

    /**
     * 断言组织模块可用（写路径的前置）。
     *
     * @throws NexoraException 组织模块不可用
     */
    public void requireOrganizationAvailable() {
        organizationAdapter.requireAvailable();
    }

    /**
     * 断言员工存在且在职（写路径的前置）。
     *
     * <p>与 {@link #requireEmployee(long)} 的区别：后者把「拿不到快照」交给调用方判断
     * （它还要区分「不存在」与「模块不可用」），本方法直接把两种失败翻译成业务错误码——
     * 适合「员工必须可用」的场景（设为负责人、加入成员）。
     *
     * @param employeeId 员工标识
     * @return 员工快照
     * @throws NexoraException 员工不存在或不属于本租户（404）／已离职或已禁用（409）
     */
    public EmployeeSnapshot requireActiveEmployee(long employeeId) {
        EmployeeSnapshot employee = requireEmployee(employeeId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_NOT_FOUND,
                        "员工不存在或不属于本租户：" + employeeId));
        if (!employee.active()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE,
                    employeeInactiveMessage(employee));
        }
        return employee;
    }

    /**
     * 构造「员工当前状态不可加入项目」的错误文案（O-22）。
     *
     * <p>{@link EmployeeSnapshot#status()} 携带 M02 的具体状态
     * （{@code PENDING} / {@code ACTIVE} / {@code RESIGNED} / {@code DISABLED}），
     * 因此文案直接带上它。原先只凭 {@code active()} 布尔判定，把三种「非在职」
     * 原因一律说成「已离职或已禁用」，而<strong>最常见的原因恰恰是「待入职」</strong>
     * （{@code PENDING}，新建员工的默认状态）——排查者会去翻离职 / 禁用记录，
     * 方向被引偏。
     *
     * <p>带上<strong>原始状态值</strong>而不是只给中文：排查者据此可直接对照库里的
     * {@code employee.status}，不必再从「离职 / 禁用」两条线索里猜。
     *
     * @param employee 员工快照（状态非在职）
     * @return 错误文案
     */
    static String employeeInactiveMessage(EmployeeSnapshot employee) {
        String status = employee.status() == null || employee.status().isBlank()
                ? "UNKNOWN" : employee.status();
        return "员工当前状态为 " + status + "（" + employeeStatusLabel(status)
                + "），不可加入项目：" + employee.id();
    }

    /**
     * 员工状态的中文说明（未知状态原样返回状态值）。
     *
     * @param status M02 的员工状态取值
     * @return 中文说明
     */
    private static String employeeStatusLabel(String status) {
        return switch (status) {
            case "PENDING" -> "待入职";
            case "ACTIVE" -> "在职";
            case "RESIGNED" -> "已离职";
            case "DISABLED" -> "已禁用";
            case "UNKNOWN" -> "未知";
            default -> status;
        };
    }

    /**
     * 断言员工是该项目的 {@code ACTIVE} 成员。
     *
     * <p>用于「把项目交给一个不在项目里的人」这类操作：契约 §2.5 要求先加成员再转移，
     * 因此这里返回 {@code PROJECT_LEAD_NOT_FOUND} 而不是「成员不存在」——
     * 站在调用方的角度，他要指定的就是负责人。
     *
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @throws NexoraException 不是成员或成员已 {@code INACTIVE}（404）
     */
    public void requireActiveMember(long projectId, long employeeId) {
        boolean active = memberRepository.find(tenantId(), projectId, employeeId)
                .filter(ProjectMember::isActive)
                .isPresent();
        if (!active) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_LEAD_NOT_FOUND,
                    "指定的负责人不存在或不在该项目成员中：" + employeeId);
        }
    }

    /**
     * 断言归属企业落在当前用户的企业可见范围内（决策 D65）。
     *
     * <p><strong>这条容易被漏</strong>：若只校验「企业存在」，一个数据范围是
     * 「本企业」的用户可以创建<strong>别的企业的</strong>项目——虽然他自己看不到
     * （列表被过滤），但<strong>那个企业的人会看到</strong>，等于「任何人都能往别的
     * 企业注入数据」。这是<strong>写入侧的越权</strong>，比读取侧更隐蔽
     * （读取侧至少还有过滤兜底）。
     *
     * <p><strong>已知限制</strong>：判定只能覆盖 {@code ALL} 与 {@code ORGANIZATION}
     * 两种数据范围——{@code DEPARTMENT} / {@code SELF} 模式下，M03 的快照里
     * 根本没有「可见企业集合」这个信息（M02 也没有「当前用户可见企业列表」接口，
     * 见 {@code 10-open-questions.md} Q9）。这两种模式下本方法放行，
     * 并在文档里记为待补能力，而不是伪造一个判定。
     *
     * @param organizationId 企业标识
     * @throws NexoraException 企业不在可见范围内（404，不泄露企业是否存在）
     */
    public void requireCreatableOrganization(long organizationId) {
        ProjectVisibility visibility = visibility();
        switch (visibility.mode()) {
            case ALL -> {
                // 不受限，放行
            }
            case ORGANIZATION -> {
                if (!visibility.organizationIds().contains(organizationId)) {
                    throw new NexoraException(
                            ProjectErrorCode.PROJECT_ORGANIZATION_NOT_FOUND,
                            "归属企业不在当前用户可见的企业范围内：" + organizationId);
                }
            }
            case NONE -> throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_NOT_FOUND,
                    "当前用户的数据范围不允许创建项目");
            default -> {
                // DEPARTMENT / DEPARTMENT_PATH / SELF：快照里没有「可见企业」这一维，
                // 无法判定（M03 未提供该取值语义，M02 无「可见企业列表」接口）。
                // 刻意不伪造判定——伪造会给出「看起来拦住了」的假象
            }
        }
    }

    /**
     * 查某员工所在的所有项目成员记录（{@code ACTIVE}）。
     *
     * @param employeeId 员工标识
     * @return 成员记录列表
     */
    public List<ProjectMember> membershipsOfEmployee(long employeeId) {
        return memberRepository.findByEmployee(tenantId(), employeeId, MemberStatus.ACTIVE);
    }

    /**
     * 断言「移除 / 降级后仍有负责人」。
     *
     * <p><strong>必须在事务内、带锁判定</strong>：并发场景下两个请求同时移除仅有的两个
     * 负责人时，「先查后写」会让两个请求都读到「当前 2 个」，于是各移除一个，
     * 结果是 0 个负责人且<strong>不报错</strong>。
     *
     * @param project          项目
     * @param target           被移除 / 被降级的成员，可为 {@code null}
     * @param activeOwnerCount 当前 {@code ACTIVE} 负责人数量（带锁读出）
     */
    public void requireNotLastOwner(Project project, ProjectMember target, long activeOwnerCount) {
        membershipPolicy.requireNotLastOwner(project, target, activeOwnerCount);
    }

    /**
     * 项目 + 访问上下文的组合。
     *
     * @param project 项目
     * @param context 调用方在该项目内的身份
     */
    public record ProjectAccess(Project project, ProjectAccessContext context) {

        /**
         * 审计用的身份名（{@code GOVERNOR} / {@code OWNER} / …）。
         *
         * @return 身份名
         */
        public String auditRole() {
            return context.auditRoleName();
        }
    }
}
