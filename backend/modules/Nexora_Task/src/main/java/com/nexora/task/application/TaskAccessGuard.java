package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.project.api.VisibleProjects;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.service.TaskAccessPolicy;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import com.nexora.task.infrastructure.SystemFacadeAdapter;
import com.nexora.task.infrastructure.TaskSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 任务访问守卫：把「可见性 → 项目可写 → 项目角色」这三步的<strong>唯一实现</strong>
 * 收在一处。
 *
 * <p>执行顺序<strong>不可调换</strong>（{@code 05-permission-matrix.md} §6.2）：
 *
 * <pre>
 * ① 拦截器：@RequiresPermission("task:xxx")   无权限 → 403 FORBIDDEN          【能力】
 * ② 本类：按 (tenantId, id) + 可见性加载任务   不可见 → 404 TASK_NOT_FOUND      【可见性】
 * ③ 本类：M06 的 isProjectWritable            已归档 → 409 TASK_PROJECT_ARCHIVED 【状态】
 * ④ 本类：TaskAccessPolicy.requireAtLeast     不足   → 403 TASK_PERMISSION_DENIED 【身份】
 * ⑤ 持久化：带 version 条件更新               0 行   → 409 TASK_VERSION_CONFLICT  【并发】
 * </pre>
 *
 * <p><strong>② 必须在 ③④ 之前</strong>：不先确认可见性就返回 403 会泄露存在性。
 * <strong>③ 必须在 ④ 之前</strong>：归档项目下的写操作应统一返回
 * {@code TASK_PROJECT_ARCHIVED}，与调用者身份无关。
 *
 * <p><strong>可见性一律走 M06 的 {@code ProjectVisibilityFacade}</strong>，
 * 本类<strong>不自己写任何过滤逻辑</strong>：任务不存 {@code organization_id}，
 * 也拿不到 {@code project_member} 表，自行拼条件会产生两套可见性真相。
 * 本类只把 M06 的 {@code VisibleProjects}（{@code unrestricted} / {@code projectIds} /
 * {@code truncated}）加上「当前操作人的员工标识」翻译成领域层的 {@link TaskVisibility}。
 *
 * <p><strong>治理者规则（继承 M06 的决策 D78）</strong>：数据范围为 {@code ALL} 的
 * 调用方在项目内<strong>等同 {@code OWNER}</strong>，判定收在
 * {@link TaskAccessPolicy#canActAs(TaskActor, ProjectRole)} 里。
 * 本类只负责把「可见性是否不受限」翻译成治理者标记，并在治理者执行写操作时记
 * WARN 日志（§6.5 的「必须有告警」）。唯一的例外是四眼原则——治理者<strong>不豁免</strong>
 * 内控规则（{@code 01-module-design.md} §4.7），那由
 * {@code TaskVerificationPolicy} 在命令服务里判定。
 */
@Component
public class TaskAccessGuard {

    private static final Logger log = LoggerFactory.getLogger(TaskAccessGuard.class);

    private final TaskRepository taskRepository;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;
    private final RequirementFacadeAdapter requirementAdapter;
    private final CurrentOperatorResolver operatorResolver;
    private final TaskAccessPolicy accessPolicy;
    private final TaskSettings settings;

    /**
     * 构造守卫。
     *
     * @param taskRepository      任务仓储
     * @param projectAdapter      M06 适配器（可见性 / 项目可写 / 项目角色）
     * @param organizationAdapter M02 适配器（当前用户的员工身份）
     * @param systemAdapter       M04 适配器（降级记录的来源之一）
     * @param requirementAdapter  M07 适配器（降级记录的来源之一）
     * @param operatorResolver    当前操作人解析器
     * @param accessPolicy        任务访问策略（项目角色与治理者的唯一实现）
     * @param settings            本模块配置（可见项目取用上限）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskAccessGuard(
            TaskRepository taskRepository,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter,
            RequirementFacadeAdapter requirementAdapter,
            CurrentOperatorResolver operatorResolver,
            TaskAccessPolicy accessPolicy,
            TaskSettings settings) {
        this.taskRepository = taskRepository;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
        this.requirementAdapter = requirementAdapter;
        this.operatorResolver = operatorResolver;
        this.accessPolicy = accessPolicy;
        this.settings = settings;
    }

    /**
     * 当前租户标识。
     *
     * <p>租户一律来自服务端上下文，<strong>不接受客户端传入</strong>（契约 §1.2）。
     * 做成可传入的参数会让任何持有 {@code task:view} 的用户读到别的租户的任务，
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
     * 当前用户对应的员工标识。
     *
     * <p>解析不到时为空（例如平台管理员没有员工档案）。四眼原则在拿不到员工标识时
     * <strong>放行</strong>（{@code TaskVerificationPolicy} 的既定行为），
     * 因此这里返回空是「无法判定」而不是「不是同一个人」。
     *
     * @return 员工标识；组织模块不可用或无员工档案时为空
     */
    public Optional<Long> currentEmployeeId() {
        long userId = currentUserId();
        if (userId <= 0) {
            return Optional.empty();
        }
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId(), String.valueOf(userId))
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
            log.warn("无法解析当前用户标识，任务可见范围按「无」处理（租户 {}）", tenantId);
            return VisibleProjects.none();
        }
        return projectAdapter.visibleProjects(
                tenantId, userId, settings.visibleProjectLimit(tenantId));
    }

    /**
     * 解析当前用户的任务可见性（M06 的集合 → 领域层的条件载体）。
     *
     * <p><strong>不缓存</strong>：缓存会让「权限变更后旧范围继续生效」。
     *
     * @return 可见性条件
     */
    public TaskVisibility visibility() {
        Long selfEmployeeId = currentEmployeeId().orElse(null);
        VisibleProjects visible = visibleProjects();
        if (visible.unrestricted()) {
            return TaskVisibility.unrestricted(selfEmployeeId);
        }
        if (visible.truncated()) {
            return TaskVisibility.truncatedToSelf(selfEmployeeId);
        }
        return TaskVisibility.ofProjects(visible.projectIds(), selfEmployeeId);
    }

    /**
     * 当前用户是否为任务治理者（数据范围不受限）。
     *
     * @return 治理者返回 {@code true}
     */
    public boolean governor() {
        return visibleProjects().unrestricted();
    }

    /**
     * <strong>跨项目列表</strong>用的可见性：与 {@link #visibility()} 相同，额外在
     * 「可见项目被截断」时记一条降级。
     *
     * <h2>⚠️ 为什么单独开一个入口，而不是直接在 {@link #visibility()} 里记</h2>
     *
     * <p>「可见项目被截断」只在<strong>跨项目列表</strong>里改变结果的语义：
     * 列表被收窄成「与我相关的任务」，用户看到的条数变少。而<strong>详情</strong>走的是
     * 同一条 {@link #visibility()}（{@code findByIdVisible}），详情页并没有「列表被收窄」
     * 这回事 —— 在那里挂一条「本次列表只覆盖一部分项目」就是一句<strong>假话</strong>。
     *
     * <p>契约 {@code 04-api-contract.md} §1.7 把「截断」列为<strong>条件性</strong>降级，
     * 由读用例在解析出 {@code truncated} 之后追加；本方法是那个「读用例」的入口。
     *
     * <h2>⚠️ 2026-10-31 之前这里是断的</h2>
     *
     * <p>{@code ProjectFacadeAdapter#truncatedDegradation()} 早已存在，但
     * <strong>零调用方</strong>：本类的 {@link #degradations()} 注释写着「由读用例追加」，
     * 而没有任何读用例追加；{@code TaskQueryService#list} 的 Javadoc 甚至逐字写着
     * 「可见项目被截断时<strong>额外</strong>追加一条降级记录」，实现里却没有。
     * 于是前端那条「你可见的项目过多…」的提示<strong>永远不出现</strong>，
     * 而列表确实被收窄了 —— 用户看到的短列表与「系统里只有这些任务」不可区分。
     *
     * @return 可见性条件（{@code truncated = true} 时已记录降级）
     */
    public TaskVisibility listVisibility() {
        TaskVisibility visibility = visibility();
        if (visibility.truncated()) {
            // 用请求级收集器而不是改返回值：控制器拿到的仍是 PageSlice，
            // 降级由 degradations() → 适配器 merge 时一并取出（与运行期读失败同一条通道）
            DegradationCollector.record(projectAdapter.truncatedDegradation());
        }
        return visibility;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>只汇总四个依赖的「模块不可用」记录；「可见项目被截断」「标签 / 迭代不可解析」
     * 是<strong>条件性</strong>降级，由读用例在解析出 {@link TaskVisibility#truncated()}
     * 之后追加。
     *
     * <p>⚠️ 「可见项目被截断」的追加点是 {@link #listVisibility()}（跨项目任务池）。
     * 2026-10-31 之前这里只有这句注释、没有任何调用方 —— 见该方法的说明。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        List<Degradation> all = new ArrayList<>();
        all.addAll(projectAdapter.degradations());
        all.addAll(organizationAdapter.degradations());
        all.addAll(systemAdapter.degradations());
        all.addAll(requirementAdapter.degradations());
        return all;
    }

    /**
     * 按可见性加载任务；不可见或不存在时抛 404。
     *
     * <p>过滤条件进 SQL（{@code findByIdVisible}），<strong>不</strong>「先查全量再在
     * Java 里判断」——后者在两次调用之间会产生「项目被转走」的窗口，且极易漏写。
     *
     * <p><strong>M06 不可用时抛 503 而不是降级</strong>：单条读取无法「降级为空」——
     * 那会把「依赖挂了」伪装成「这条任务不存在」。而放行（返回数据）更糟：
     * 拿不到可见性就没有任何东西能证明调用方该看见它。失败方向必须指向更严。
     * （列表读取可以降级为空列表 + {@code degradations}，那是另一条路径。）
     *
     * @param taskId 任务标识
     * @return 任务
     * @throws NexoraException 项目模块不可用（503）／任务不存在或不可见（404）
     */
    public Task requireVisibleTask(long taskId) {
        projectAdapter.requireAvailable();
        return taskRepository
                .findByIdVisible(tenantId(), taskId, visibility())
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_NOT_FOUND, "任务不存在或无权访问：" + taskId));
    }

    /**
     * 写路径：按 ② → ③ → ④ 的顺序加载任务并校验。
     *
     * @param taskId   任务标识
     * @param required 要求的最低项目角色
     * @return 任务 + 访问上下文
     * @throws NexoraException 项目模块不可用（503）／不可见（404）／已归档（409）／角色不足（403）
     */
    public TaskAccess requireWritableTask(long taskId, ProjectRole required) {
        projectAdapter.requireAvailable();
        Task task = requireVisibleTask(taskId);
        projectAdapter.requireWritableProject(tenantId(), task.projectId());
        TaskActor actor = actorOf(task);
        accessPolicy.requireAtLeast(actor, required);
        if (actor.governor()) {
            // 治理者绕过项目角色是一处权力集中点：频繁出现说明「项目角色配置不合理」
            // 或「有人在越权巡视」，两者都值得被看见（§6.5）
            log.warn("治理者以隐式 OWNER 身份执行任务写操作：tenantId={} taskId={} "
                            + "operator={} 要求角色={}",
                    task.tenantId(), task.id(), operator(), required);
        }
        return new TaskAccess(task, actor);
    }

    /**
     * 构造调用方在某条任务上的访问上下文。
     *
     * @param task 任务
     * @return 访问上下文（实际角色 + 是否治理者）
     */
    public TaskActor actorOf(Task task) {
        Optional<Long> employeeId = currentEmployeeId();
        ProjectRole role = employeeId
                .flatMap(id -> projectAdapter.projectRoleOf(tenantId(), task.projectId(), id))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
        return TaskActor.of(operator(), employeeId.orElse(null), role, governor());
    }

    /**
     * 创建任务时的项目前置校验。
     *
     * <p>与 M07 不同，任务的 {@code projectId} <strong>必填</strong>
     * （{@code 01-module-design.md} §4.3：任务必然属于一个项目），
     * 因此这里没有「无项目草稿」的分支。
     *
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目不可见（404）／已归档（409）／角色不足（403）
     */
    public void requireProjectCreatable(long projectId) {
        projectAdapter.requireAvailable();
        long tenantId = tenantId();
        projectAdapter.requireVisibleProject(tenantId, projectId);
        projectAdapter.requireWritableProject(tenantId, projectId);
        accessPolicy.requireAtLeast(actorOfProject(projectId), ProjectRole.MEMBER);
    }

    /**
     * 项目内任务列表的可见性前置（一次判定，永不降级）。
     *
     * <p>与跨项目列表的差别（契约 §5）：项目已由 URL 指定，可见性判定只需要一次；
     * 不可见一律 404 {@code TASK_PROJECT_NOT_FOUND}，<strong>不</strong>返回空列表
     * ——空列表会让前端把「这个项目不归你」读成「这个项目还没有任务」。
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
                    TaskErrorCode.TASK_PROJECT_NOT_FOUND,
                    "项目不存在或无权访问：" + projectId);
        }
    }

    /**
     * 断言任务所属项目未归档（不含可见性与角色判定）。
     *
     * <p>供「只改了字段、不涉及状态流转」的写路径使用；调用方必须<strong>先</strong>
     * 完成可见性与角色判定，否则会退回「按身份给出不同错误语义」的老问题。
     *
     * @param task 任务
     * @throws NexoraException 项目模块不可用（503）／项目已归档（409）
     */
    public void requireProjectNotArchived(Task task) {
        projectAdapter.requireWritableProject(tenantId(), task.projectId());
    }

    /**
     * 构造调用方在某个项目内的访问上下文。
     *
     * @param projectId 项目标识
     * @return 访问上下文
     */
    public TaskActor actorOfProject(long projectId) {
        Optional<Long> employeeId = currentEmployeeId();
        ProjectRole role = employeeId
                .flatMap(id -> projectAdapter.projectRoleOf(tenantId(), projectId, id))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
        return TaskActor.of(operator(), employeeId.orElse(null), role, governor());
    }

    /**
     * 任务 + 访问上下文的组合。
     *
     * @param task  任务
     * @param actor 调用方在该任务上的身份
     */
    public record TaskAccess(Task task, TaskActor actor) {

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
