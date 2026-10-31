package com.nexora.requirement.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.project.api.VisibleProjects;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementAccessPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 需求访问守卫：把「可见性 → 项目可写 → 项目角色」这三步的<strong>唯一实现</strong>
 * 收在一处。
 *
 * <p>执行顺序<strong>不可调换</strong>（{@code 05-permission-matrix.md} §6.2，
 * 与 M06 的 {@code ProjectAccessGuard} 同构）：
 *
 * <pre>
 * ① 拦截器：@RequiresPermission("requirement:xxx")   无权限 → 403 FORBIDDEN        【能力】
 * ② 本类：按 (tenantId, id) + 可见性加载需求          不可见 → 404 REQUIREMENT_NOT_FOUND 【可见性】
 * ③ 本类：M06 的 isProjectWritable                    已归档 → 409 PROJECT_ARCHIVED 【状态】
 * ④ 本类：RequirementAccessPolicy.requireAtLeast      不足   → 403 ROLE_INSUFFICIENT 【身份】
 * ⑤ 持久化：带 version 条件更新                       0 行   → 409 CONCURRENT_MODIFICATION 【并发】
 * </pre>
 *
 * <p><strong>② 必须在 ③④ 之前</strong>：不先确认可见性就返回 403 会泄露存在性
 * （返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举需求数量与 id 空间）。
 * <strong>③ 必须在 ④ 之前</strong>：归档项目下的写操作应统一返回
 * {@code REQUIREMENT_PROJECT_ARCHIVED}，与调用者身份无关。
 *
 * <p><strong>可见性一律走 M06 的 {@code ProjectVisibilityFacade}</strong>
 * （决策 D2），本类<strong>不自己写任何过滤逻辑</strong>：需求不存 {@code organization_id}，
 * 也拿不到 {@code project_member} 表，自行拼条件会产生两套可见性真相。
 * 本类只把 M06 的 {@code VisibleProjects}（{@code unrestricted} / {@code projectIds} /
 * {@code truncated}）加上「当前操作人的两个标识」翻译成领域层的
 * {@link RequirementVisibility}。
 *
 * <p><strong>「无项目草稿」的角色规则</strong>（契约未定义，本实现补齐）：
 * 需求在 {@code DRAFT} 时可以没有项目（§3.1），此时没有「项目角色」可言。
 * 本类把<strong>创建者</strong>视作该草稿的 {@code OWNER}——
 * 否则「创建者改不了自己的草稿」（{@code NONE} 连 {@code MEMBER} 都不满足），
 * 而这条失败<strong>不会有人报障</strong>（用户只会以为功能没做）。
 * 非创建者、非治理者在这类草稿上仍是 {@code NONE}（403）；
 * 而这类草稿本来就只有创建者与治理者看得见（可见性分支 B/C 的
 * {@code created_by} 分支），两个判定方向一致。
 *
 * <p><strong>治理者规则（继承 M06 的决策 D78）</strong>：数据范围为 {@code ALL} 的
 * 调用方在项目内<strong>等同 {@code OWNER}</strong>，判定收在
 * {@link RequirementAccessPolicy#canActAs(RequirementActor, ProjectRole)} 里。
 * 本类只负责把「可见性是否不受限」翻译成治理者标记，并在治理者执行写操作时记
 * WARN 日志（§6.5 的「必须有告警」）。唯一的例外是四眼原则——治理者<strong>不豁免</strong>
 * 内控规则（{@code 01-module-design.md} §4.7），那由
 * {@code RequirementReviewPolicy} 在命令服务里判定。
 */
@Component
public class RequirementAccessGuard {

    private static final Logger log = LoggerFactory.getLogger(RequirementAccessGuard.class);

    private final RequirementRepository requirementRepository;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;
    private final CurrentOperatorResolver operatorResolver;
    private final RequirementAccessPolicy accessPolicy;
    private final RequirementSettings settings;

    /**
     * 构造守卫。
     *
     * @param requirementRepository 需求仓储
     * @param projectAdapter        M06 适配器（可见性 / 项目可写 / 项目角色）
     * @param organizationAdapter   M02 适配器（当前用户的员工身份）
     * @param systemAdapter         M04 适配器（降级记录的来源之一）
     * @param operatorResolver      当前操作人解析器
     * @param accessPolicy          需求访问策略（项目角色与治理者的唯一实现）
     * @param settings              本模块配置（可见项目取用上限）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementAccessGuard(
            RequirementRepository requirementRepository,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter,
            CurrentOperatorResolver operatorResolver,
            RequirementAccessPolicy accessPolicy,
            RequirementSettings settings) {
        this.requirementRepository = requirementRepository;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
        this.operatorResolver = operatorResolver;
        this.accessPolicy = accessPolicy;
        this.settings = settings;
    }

    /**
     * 当前租户标识。
     *
     * <p>租户一律来自服务端上下文，<strong>不接受客户端传入</strong>（契约 §1.2）。
     * 做成可传入的参数会让任何持有 {@code requirement:view} 的用户读到别的租户的需求，
     * 而这类越权不会报错，只会静默串数据。
     *
     * @return 租户标识
     * @throws NexoraException 缺少租户上下文
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人标识（审计与变更记录用）。
     *
     * @return 操作人；未登录时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }

    /**
     * 当前登录用户的主键。
     *
     * <p>解析不到（未登录 / 标识非数字）时返回 {@code 0}：{@code 0} 会让可见性解析
     * 走「拿不到用户 → 不可见」的失败方向，而不是拿一个假标识去查。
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
     * 当前用户的账号标识（{@code SELF} 可见性分支用）。
     *
     * @return 账号标识；不可用时为空
     */
    public Optional<String> currentUserIdValue() {
        long userId = currentUserId();
        return userId > 0 ? Optional.of(String.valueOf(userId)) : Optional.empty();
    }

    /**
     * 当前用户对应的员工标识。
     *
     * <p>解析不到时为空（例如平台管理员没有员工档案）。四眼原则在拿不到员工标识时
     * <strong>放行</strong>（{@code RequirementReviewPolicy} 的既定行为），
     * 因此这里返回空是「无法判定」而不是「不是同一个人」。
     *
     * @return 员工标识；组织模块不可用或无员工档案时为空
     */
    public Optional<Long> currentEmployeeId() {
        Optional<String> userId = currentUserIdValue();
        if (userId.isEmpty()) {
            return Optional.empty();
        }
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId(), userId.get())
                .map(employee -> employee.id());
    }

    /**
     * 当前用户对应的员工标识（<strong>写路径用</strong>，不可用即 503）。
     *
     * <p>与 {@link #currentEmployeeId()} 的差别只有失败方向：写路径需要用它来判定
     * 项目角色、记录创建人，<strong>拿不到答案就不能猜</strong>——猜成「没有员工档案」
     * 会让一次依赖故障变成一条 403 权限拒绝，或者更糟：
     * 一条 {@code created_by_employee_id = null} 的需求（四眼原则对它永久失效）。
     *
     * @return 员工标识；当前用户没有员工档案时为空
     * @throws NexoraException 组织模块不可用（503）
     */
    public Optional<Long> requireCurrentEmployeeId() {
        Optional<String> userId = currentUserIdValue();
        if (userId.isEmpty()) {
            return Optional.empty();
        }
        return organizationAdapter.requireEmployeeByUserId(tenantId(), userId.get())
                .map(employee -> employee.id());
    }

    /**
     * 当前用户的可见项目集合（M06 的原始形态）。
     *
     * @return 可见项目集合；用户标识不可用或 M06 不可用时为 {@code none()}
     */
    public VisibleProjects visibleProjects() {
        long tenantId = tenantId();
        long userId = currentUserId();
        if (userId <= 0) {
            log.warn("无法解析当前用户标识，需求可见范围按「无」处理（租户 {}）", tenantId);
            return VisibleProjects.none();
        }
        return projectAdapter.visibleProjects(
                tenantId, userId, settings.visibleProjectLimit(tenantId));
    }

    /**
     * 解析当前用户的需求可见性（M06 的集合 → 领域层的条件载体）。
     *
     * <p><strong>不缓存</strong>：缓存会让「权限变更后旧范围继续生效」
     * （与 M06 的 §7.5 规则 3 一致）。
     *
     * @return 可见性条件
     */
    public RequirementVisibility visibility() {
        String selfUserId = currentUserIdValue().orElse(null);
        Long selfEmployeeId = currentEmployeeId().orElse(null);
        VisibleProjects visible = visibleProjects();
        if (visible.unrestricted()) {
            return RequirementVisibility.unrestricted(selfUserId, selfEmployeeId);
        }
        if (visible.truncated()) {
            return RequirementVisibility.truncatedToSelf(selfUserId, selfEmployeeId);
        }
        return RequirementVisibility.ofProjects(visible.projectIds(), selfUserId, selfEmployeeId);
    }

    /**
     * 当前用户是否为需求治理者（数据范围不受限）。
     *
     * @return 治理者返回 {@code true}
     */
    public boolean governor() {
        return visibleProjects().unrestricted();
    }

    /**
     * <strong>跨项目需求池</strong>用的可见性：与 {@link #visibility()} 相同，额外在
     * 「可见项目被截断」时记一条降级。
     *
     * <h2>⚠️ 为什么单独开一个入口，而不是直接在 {@link #visibility()} 里记</h2>
     *
     * <p>「可见项目被截断」只在<strong>跨项目列表</strong>里改变结果语义：列表被收窄成
     * 「与我相关的需求」，用户看到的条数变少。而<strong>项目内列表</strong>
     * （{@code projectRequirements}）与<strong>详情</strong>走的是同一条
     * {@link #visibility()}，它们<strong>不受</strong> {@code visible-project.limit}
     * 影响（项目由 URL 指定）—— 在那里挂「本次列表只覆盖一部分」就是一句假话。
     *
     * <h2>⚠️ 2026-10-31 之前这里是断的</h2>
     *
     * <p>{@link #degradations()} 的注释写着「由读用例在解析出
     * {@link RequirementVisibility#truncated()} 之后追加
     * （{@link ProjectFacadeAdapter#truncatedDegradation()}）」——
     * 而那个方法在本模块<strong>只有一个调用点</strong>：
     * {@code RequirementHierarchyQueryService#treeDegradations}（**需求树节点数超限**，
     * 与「可见项目过多」是两件事）。需求池列表<strong>没有任何提示</strong>，
     * 于是「列表变短」与「系统里只有这些需求」在界面上完全一样。
     *
     * <p><strong>2026-11-01（O-67）两个问题都收了</strong>：
     * ① 本方法成为 {@code truncatedDegradation()} 的唯一调用点（跨项目列表）；
     * ② 需求树改用它自己的 {@code TREE_TRUNCATED}，不再借用「可见项目过多」那个 impact
     * —— 两处截断的下一步动作不同（「用项目筛选器」vs「逐层展开」）。
     *
     * <p>⚠️ 与 M08 的差别：M08 在截断时把可见性收窄成「与我相关的任务」，
     * 本模块同样是 {@code truncatedToSelf}，因此说「与我相关」<strong>是对的</strong>。
     *
     * @return 可见性条件（{@code truncated = true} 时已记录降级）
     */
    public RequirementVisibility listVisibility() {
        RequirementVisibility visibility = visibility();
        if (visibility.truncated()) {
            DegradationCollector.record(projectAdapter.truncatedDegradation());
        }
        return visibility;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>只汇总三个依赖的「模块不可用」记录；「可见项目被截断」是一条
     * <strong>条件性</strong>降级，由读用例在解析出 {@link RequirementVisibility#truncated()}
     * 之后追加（{@link ProjectFacadeAdapter#truncatedDegradation()}）。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.7 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        List<Degradation> all = new ArrayList<>();
        all.addAll(projectAdapter.degradations());
        all.addAll(organizationAdapter.degradations());
        all.addAll(systemAdapter.degradations());
        return all;
    }

    /**
     * 按可见性加载需求；不可见或不存在时抛 404。
     *
     * <p>过滤条件进 SQL（{@code findByIdVisible}），<strong>不</strong>「先查全量再在
     * Java 里判断」——后者在两次调用之间会产生「项目被转走」的窗口，且极易漏写。
     *
     * <p><strong>M06 不可用时抛 503 而不是降级</strong>：单条读取无法「降级为空」——
     * 那会把「依赖挂了」伪装成「这条需求不存在」。而放行（返回数据）更糟：
     * 拿不到可见性就没有任何东西能证明调用方该看见它。失败方向必须指向更严。
     * （列表读取可以降级为空列表 + {@code degradations}，那是另一条路径。）
     *
     * @param requirementId 需求标识
     * @return 需求
     * @throws NexoraException 项目模块不可用（503）／需求不存在或不可见（404）
     */
    public Requirement requireVisibleRequirement(long requirementId) {
        projectAdapter.requireAvailable();
        return requirementRepository
                .findByIdVisible(tenantId(), requirementId, visibility())
                .orElseThrow(() -> new NexoraException(
                        RequirementErrorCode.REQUIREMENT_NOT_FOUND,
                        "需求不存在或无权访问：" + requirementId));
    }

    /**
     * 写路径：按 ② → ③ → ④ 的顺序加载需求并校验。
     *
     * @param requirementId 需求标识
     * @param required      要求的最低项目角色
     * @return 需求 + 访问上下文
     * @throws NexoraException 项目模块不可用（503）／不可见（404）／已归档（409）／角色不足（403）
     */
    public RequirementAccess requireWritableRequirement(long requirementId, ProjectRole required) {
        projectAdapter.requireAvailable();
        Requirement requirement = requireVisibleRequirement(requirementId);
        if (requirement.projectId() != null) {
            projectAdapter.requireWritableProject(tenantId(), requirement.projectId());
        }
        RequirementActor actor = requireActorOf(requirement);
        accessPolicy.requireAtLeast(actor, required);
        if (actor.governor()) {
            // 治理者绕过项目角色是一处权力集中点：频繁出现说明「项目角色配置不合理」
            // 或「有人在越权巡视」，两者都值得被看见（§6.5）
            log.warn("治理者以隐式 OWNER 身份执行需求写操作：tenantId={} requirementId={} "
                            + "operator={} 要求角色={}",
                    requirement.tenantId(), requirement.id(), operator(), required);
        }
        return new RequirementAccess(requirement, actor);
    }

    /**
     * 写路径专用的访问上下文：<strong>拿不到角色就报 503，不谎报 403</strong>。
     *
     * <p><strong>为什么需要它（2026-10-28 修复的真实缺陷）</strong>：
     * {@link #actorOf} 用<strong>读路径</strong>的
     * {@code findEmployeeByUserIdQuietly} 解析员工标识。M02 运行期故障时该方法
     * 降级为空，项目角色随之退化为 {@code NONE}，于是
     * {@code requireAtLeast(NONE, MEMBER)} 抛
     * {@code REQUIREMENT_PROJECT_ROLE_INSUFFICIENT}（403）。
     *
     * <p>那是<strong>两个方向的错</strong>：契约 {@code 04-api-contract.md} §1.7.2
     * 要求写路径的 M02 故障返回 {@code REQUIREMENT_ORGANIZATION_UNAVAILABLE}（503）；
     * 而 403 会把用户引向「我没有权限，去找管理员加角色」，
     * 真相却是「组织模块挂了，谁都得等」。
     *
     * <p><strong>与决策 D63 的关系（易混点）</strong>：D63 的「放行」只针对
     * <strong>负责人在职校验</strong>（{@code RequirementCommandService#update}）。
     * 项目角色解析是另一条依赖——拿不到「我是谁」就<strong>无法</strong>判定角色，
     * 此时既不能放行（会变成越权），也不该谎报 403。
     *
     * <p><strong>三个不需要 M02 的分支照旧放行</strong>：
     * <ol>
     *   <li>治理者（数据范围 {@code ALL}）：角色无关紧要，判定恒通过；</li>
     *   <li>无项目草稿：角色来自 {@code created_by}（账号标识），不查员工；</li>
     *   <li>员工<strong>没有档案</strong>（门面返回空 {@code Optional}）：那是「确实不是成员」，
     *       仍是 403——只有门面<strong>抛异常</strong>才算「模块不可用」。</li>
     * </ol>
     *
     * @param requirement 需求
     * @return 访问上下文
     * @throws NexoraException 组织模块不可用（503）
     */
    public RequirementActor requireActorOf(Requirement requirement) {
        boolean governor = governor();
        if (requirement.projectId() == null) {
            // 无项目草稿的角色只由 created_by 决定，不需要员工标识
            return actorOf(requirement);
        }
        Optional<Long> employeeId = governor
                ? currentEmployeeId()
                : requireCurrentEmployeeId();
        ProjectRole role = employeeId
                .flatMap(id -> projectAdapter.projectRoleOf(
                        tenantId(), requirement.projectId(), id))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
        return RequirementActor.of(operator(), employeeId.orElse(null), role, governor);
    }

    /**
     * 构造调用方在某条需求上的访问上下文（<strong>读路径用</strong>：审计、展示）。
     *
     * <p>⚠️ <strong>不要用它做写授权</strong>：它按读路径解析员工标识，
     * M02 故障时会静默退化为 {@code NONE}，把「依赖挂了」变成 403。
     * 写路径请用 {@link #requireActorOf(Requirement)}。
     *
     * @param requirement 需求
     * @return 访问上下文（实际角色 + 是否治理者）
     */
    public RequirementActor actorOf(Requirement requirement) {
        Optional<Long> employeeId = currentEmployeeId();
        boolean governor = governor();
        ProjectRole role;
        if (requirement.projectId() == null) {
            role = isCreatedByCurrentUser(requirement) ? ProjectRole.OWNER : ProjectRole.NONE;
        } else {
            role = employeeId
                    .flatMap(id -> projectAdapter.projectRoleOf(
                            tenantId(), requirement.projectId(), id))
                    .map(ProjectRole::fromContractValue)
                    .orElse(ProjectRole.NONE);
        }
        return RequirementActor.of(operator(), employeeId.orElse(null), role, governor);
    }

    /**
     * 创建需求时的项目前置校验（可空项目）。
     *
     * <p>{@code projectId} 为 {@code null} 时<strong>直接放行</strong>：契约 §3.1 允许
     * 无项目的草稿，此时没有可校验的项目，也没有项目角色可言。
     *
     * @param projectId 项目标识，可为 {@code null}
     * @throws NexoraException 项目模块不可用（503）／项目不可见（404）／已归档（409）／角色不足（403）
     */
    public void requireProjectCreatable(Long projectId) {
        if (projectId == null) {
            return;
        }
        projectAdapter.requireAvailable();
        long tenantId = tenantId();
        projectAdapter.requireVisibleProject(tenantId, projectId);
        projectAdapter.requireWritableProject(tenantId, projectId);
        accessPolicy.requireAtLeast(requireActorOfProject(projectId), ProjectRole.MEMBER);
    }

    /**
     * 构造调用方在某个项目内的访问上下文（<strong>写路径用</strong>）。
     *
     * <p>与 {@link #actorOfProject} 的差别只有失败方向，理由同
     * {@link #requireActorOf(Requirement)}：项目内的写操作必须先知道「我的角色」，
     * 而角色要靠员工标识解析；解析不出来时应当报 503 而不是 403。
     *
     * <p>治理者不需要角色（判定恒通过），因此不为他引入这条硬依赖。
     *
     * @param projectId 项目标识
     * @return 访问上下文
     * @throws NexoraException 组织模块不可用（503）
     */
    public RequirementActor requireActorOfProject(long projectId) {
        boolean governor = governor();
        Optional<Long> employeeId = governor
                ? currentEmployeeId()
                : requireCurrentEmployeeId();
        ProjectRole role = employeeId
                .flatMap(id -> projectAdapter.projectRoleOf(tenantId(), projectId, id))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
        return RequirementActor.of(operator(), employeeId.orElse(null), role, governor);
    }

    /**
     * 项目内需求列表的可见性前置（一次判定，永不降级）。
     *
     * <p>与跨项目列表的差别（契约 §5）：项目已由 URL 指定，可见性判定只需要一次；
     * 不可见一律 404 {@code REQUIREMENT_PROJECT_NOT_FOUND}，<strong>不</strong>返回空列表
     * ——空列表会让前端把「这个项目不归你」读成「这个项目还没有需求」。
     *
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）
     */
    public void requireProjectReadable(long projectId) {
        projectAdapter.requireAvailable();
        long userId = currentUserId();
        if (userId <= 0
                || !projectAdapter.isProjectVisible(tenantId(), userId, projectId)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_NOT_FOUND,
                    "项目不存在或无权访问：" + projectId);
        }
    }

    /**
     * 断言需求所属项目未归档（不含可见性与角色判定）。
     *
     * <p>供「只改了字段、不涉及状态流转」的写路径使用；调用方必须<strong>先</strong>
     * 完成可见性与角色判定，否则会退回「按身份给出不同错误语义」的老问题。
     *
     * @param requirement 需求
     * @throws NexoraException 项目模块不可用（503）／项目已归档（409）
     */
    public void requireProjectNotArchived(Requirement requirement) {
        if (requirement.projectId() == null) {
            return;
        }
        projectAdapter.requireWritableProject(tenantId(), requirement.projectId());
    }

    /**
     * 构造调用方在某个项目内的访问上下文（<strong>读路径用</strong>）。
     *
     * <p>⚠️ 写路径请用 {@link #requireActorOfProject(long)}，理由同
     * {@link #actorOf(Requirement)}。
     *
     * @param projectId 项目标识
     * @return 访问上下文
     */
    public RequirementActor actorOfProject(long projectId) {
        Optional<Long> employeeId = currentEmployeeId();
        ProjectRole role = employeeId
                .flatMap(id -> projectAdapter.projectRoleOf(tenantId(), projectId, id))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
        return RequirementActor.of(operator(), employeeId.orElse(null), role, governor());
    }

    /**
     * 判定某条无项目草稿的创建者是否为当前用户。
     *
     * <p>比对的是<strong>账号标识</strong>（{@code created_by}）而不是员工标识：
     * 草稿的创建者可能没有员工档案（平台管理员代建），用员工标识比对会漏判。
     *
     * @param requirement 需求
     * @return 是当前用户创建的返回 {@code true}
     */
    private boolean isCreatedByCurrentUser(Requirement requirement) {
        String operator = operator();
        return operator != null
                && !CurrentOperatorResolver.ANONYMOUS.equals(operator)
                && operator.equals(requirement.createdBy());
    }

    /**
     * 需求 + 访问上下文的组合。
     *
     * @param requirement 需求
     * @param actor       调用方在该需求上的身份
     */
    public record RequirementAccess(Requirement requirement, RequirementActor actor) {

        /**
         * 审计与变更记录用的身份名（{@code GOVERNOR} / {@code OWNER} / …）。
         *
         * @return 身份名
         */
        public String auditRole() {
            return actor.auditRoleName();
        }
    }
}
