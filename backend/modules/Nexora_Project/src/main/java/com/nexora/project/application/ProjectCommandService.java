package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.project.application.command.CreateProjectCommand;
import com.nexora.project.application.command.TransferLeadCommand;
import com.nexora.project.application.command.UpdateProjectCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectArchivedEvent;
import com.nexora.project.domain.event.ProjectCreatedEvent;
import com.nexora.project.domain.event.ProjectLeadChangedEvent;
import com.nexora.project.domain.event.ProjectUnarchivedEvent;
import com.nexora.project.domain.event.ProjectUpdatedEvent;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectCodePolicy;
import com.nexora.project.domain.service.ProjectLifecyclePolicy;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目主聚合写用例（创建 / 更新 / 转移负责人 / 归档 / 恢复归档）。
 *
 * <p>对应 {@code 04-api-contract.md} §2，审计动作与高危标记见
 * {@code 01-module-design.md} §10。
 *
 * <p><strong>三处硬约束在本类里的落地方式</strong>：
 *
 * <table border="1">
 *   <caption>横切约束</caption>
 *   <tr><th>约束</th><th>落地</th></tr>
 *   <tr><td>租户一律来自 {@code TenantContext}</td>
 *       <td>命令对象<strong>不含</strong> {@code tenantId}，租户由
 *           {@link ProjectAccessGuard#tenantId()} 取</td></tr>
 *   <tr><td>可见性 → 归档 → 角色 → 乐观锁 的顺序</td>
 *       <td>一律走 {@link ProjectAccessGuard}，本类不自己拼条件</td></tr>
 *   <tr><td>审计调用点在持久化之后</td>
 *       <td>先 {@code update(...)} 再 {@code audit(...)}，避免「审计说改了、实际没改」</td></tr>
 * </table>
 *
 * <p><strong>归档刻意不做任何数据变更</strong>（决策 D25）：不关迭代、不动成员。
 * 「归档时把进行中的迭代自动关闭」看起来贴心，但它会让归档这个动作带上
 * 不可见的副作用，而恢复归档时无法还原（迭代已经关了，不知道原来哪个是进行中）。
 */
@Service
public class ProjectCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectAccessGuard guard;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final ProjectCodePolicy codePolicy;
    private final ProjectLifecyclePolicy lifecyclePolicy;
    private final ProjectCustomFieldService customFieldService;
    private final ProjectOwnershipManager ownershipManager;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard                项目访问守卫
     * @param projectRepository    项目仓储
     * @param memberRepository     成员仓储
     * @param codePolicy           编码策略（归一 + 查重）
     * @param lifecyclePolicy      生命周期策略（归档状态与乐观锁前置检查）
     * @param customFieldService   自定义字段用例（创建时的同一事务校验）
     * @param ownershipManager     负责人关系管理器（隐式入组 / 提升 / 降级）
     * @param organizationAdapter  M02 适配器
     * @param auditPublisher       审计发布器
     * @param eventPublisher       领域事件发布器
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectCommandService(
            ProjectAccessGuard guard,
            ProjectRepository projectRepository,
            ProjectMemberRepository memberRepository,
            ProjectCodePolicy codePolicy,
            ProjectLifecyclePolicy lifecyclePolicy,
            ProjectCustomFieldService customFieldService,
            ProjectOwnershipManager ownershipManager,
            OrganizationFacadeAdapter organizationAdapter,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.projectRepository = projectRepository;
        this.memberRepository = memberRepository;
        this.codePolicy = codePolicy;
        this.lifecyclePolicy = lifecyclePolicy;
        this.customFieldService = customFieldService;
        this.ownershipManager = ownershipManager;
        this.organizationAdapter = organizationAdapter;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 创建项目。
     *
     * <p>行为约定（§2.1）：① 创建者自动成为 {@code OWNER} 成员（解析不到员工时跳过，
     * 项目仍创建成功）；② 给出的负责人也自动成为 {@code OWNER}；③ 自定义字段与项目
     * <strong>同一事务</strong>——失败则项目不创建；④ 审计 {@code project.create}。
     *
     * @param command 创建命令
     * @return 新项目标识
     * @throws NexoraException 归属企业非法 / 编码重复 / 负责人非法 / 自定义字段不合法
     */
    @Transactional
    public long create(CreateProjectCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        String operator = guard.operator();

        long organizationId = requireOrganization(command.organizationId());
        // 写路径需要真实校验：拿不到企业状态就不能放行（§4.6.3）
        guard.requireOrganizationAvailable();
        OrganizationSnapshot organization = organizationAdapter
                .requireOrganization(tenantId, organizationId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_ORGANIZATION_NOT_FOUND,
                        "归属企业不存在或不属于本租户：" + organizationId));
        if (!organization.active()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_DISABLED,
                    "归属企业已停用，不能在其下创建项目：" + organizationId);
        }
        guard.requireCreatableOrganization(organizationId);

        ProjectCode code = codePolicy.parse(command.code());
        codePolicy.requireUnique(tenantId, code, null);
        ProjectName name = new ProjectName(command.name());

        Long leadEmployeeId = command.leadEmployeeId();
        if (leadEmployeeId != null) {
            guard.requireActiveEmployee(leadEmployeeId);
        }
        // 自定义字段先校验：契约 §2.1 要求「不能出现项目建好了但字段报错」
        customFieldService.validateValues(organizationId, command.customFields());

        Project project = Project.create(
                tenantId, organizationId, code, name, command.description(),
                leadEmployeeId, command.startDate(), command.targetDate(),
                command.projectType(), command.healthStatus(), command.repoUrl(), operator);
        Project saved = projectRepository.save(project);

        // 取值与项目**同一事务**（契约 §2.1）：写入失败时项目一并回滚。
        // 必须等 save 之后才写——取值表按 entityId 关联，项目 id 此刻才存在。
        // 未带取值时**不调用**：空取值在替换语义下表示「清空全部」，
        // 对刚创建的项目做一次「清空」既无意义，又会在写入门面缺失时
        // 让「不使用自定义字段」的租户连项目都建不了
        if (command.customFields() != null && !command.customFields().isEmpty()) {
            customFieldService.writeValues(saved.id(), command.customFields());
        }

        ownershipManager.enrollOnCreate(
                tenantId, saved, leadEmployeeId, guard.currentEmployeeId(), operator);

        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "project.create",
                String.valueOf(saved.id()),
                false,
                "创建项目 code=" + saved.code().value() + ", name=" + saved.name().value());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectCreatedEvent(
                        tenantId,
                        saved.id(),
                        saved.organizationId(),
                        saved.code().value(),
                        saved.leadEmployeeId(),
                        Instant.now())));
        return saved.id();
    }

    /**
     * 更新项目基本信息（局部更新，含「通过 {@code leadEmployeeId} 转移负责人」）。
     *
     * <p>{@code leadEmployeeId} 变更<strong>等价于转移负责人</strong>（§2.4）：
     * 需要二次确认 + 高危审计，并把新负责人提升为 {@code OWNER}。
     *
     * @param projectId 项目标识
     * @param command   更新命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 版本不匹配 / 未确认
     */
    @Transactional
    public void update(long projectId, UpdateProjectCommand command) {
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "更新项目必须提供 version（乐观锁）");
        }
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        Project project = access.project();
        lifecyclePolicy.requireVersionMatch(project, command.version());
        String operator = guard.operator();

        List<String> changedFields = new ArrayList<>();
        ProjectName newName = command.name() == null ? project.name() : new ProjectName(command.name());
        if (!newName.equals(project.name())) {
            changedFields.add("name");
        }
        String newDescription =
                command.description() == null ? project.description() : command.description();
        if (!Objects.equals(newDescription, project.description())) {
            changedFields.add("description");
        }
        LocalDate newStart =
                command.startDate() == null ? project.startDate() : command.startDate();
        if (!Objects.equals(newStart, project.startDate())) {
            changedFields.add("startDate");
        }
        LocalDate newTarget =
                command.targetDate() == null ? project.targetDate() : command.targetDate();
        if (!Objects.equals(newTarget, project.targetDate())) {
            changedFields.add("targetDate");
        }
        String newProjectType = command.projectType() == null
                ? project.projectType() : command.projectType().trim().toUpperCase();
        if (!Objects.equals(newProjectType, project.projectType())) {
            changedFields.add("projectType");
        }
        String newHealthStatus = command.healthStatus() == null
                ? project.healthStatus() : command.healthStatus().trim().toUpperCase();
        if (!Objects.equals(newHealthStatus, project.healthStatus())) {
            changedFields.add("healthStatus");
        }
        String newRepoUrl = command.repoUrl() == null
                ? project.repoUrl() : (command.repoUrl().isBlank() ? null : command.repoUrl().trim());
        if (!Objects.equals(newRepoUrl, project.repoUrl())) {
            changedFields.add("repoUrl");
        }

        Project updated = project.updateBasicInfo(
                newName, newDescription, newStart, newTarget,
                newProjectType, newHealthStatus, newRepoUrl, operator);

        boolean leadChanged = command.leadEmployeeId() != null
                && !command.leadEmployeeId().equals(project.leadEmployeeId());
        Long oldLead = project.leadEmployeeId();
        if (leadChanged) {
            CommandSupport.requireConfirmed(
                    Boolean.TRUE.equals(command.confirmed()), "转移项目负责人");
            Long newLeadEmployeeId = command.leadEmployeeId();
            guard.requireActiveMember(projectId, newLeadEmployeeId);
            updated = updated.changeLead(newLeadEmployeeId, operator);
            changedFields.add("leadEmployeeId");
            ownershipManager.promoteToOwner(tenantId(), projectId, newLeadEmployeeId, operator);
        }

        if (changedFields.isEmpty()) {
            // 空更新不落库、不审计、不发事件：让版本号凭空 +1 会让客户端的乐观锁
            // 在下一次提交时莫名冲突，而审计里出现一条「改了 0 个字段」的记录也没有意义
            return;
        }
        if (!projectRepository.update(updated, command.version())) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION,
                    "项目已被他人修改，请刷新后重试");
        }

        String detail = "changedFields=" + changedFields + ", asRole=" + access.auditRole();
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.update",
                String.valueOf(projectId), false, detail);
        if (leadChanged) {
            // 独立的动作名与高危标记：与「改个名字」共用一条审计会让排查时无法区分（决策 D66）
            CommandSupport.audit(
                    auditPublisher, RESOURCE_TYPE, "project.transfer-lead",
                    String.valueOf(projectId), true,
                    "oldLead=" + oldLead + ", newLead=" + command.leadEmployeeId()
                            + ", asRole=" + access.auditRole());
        }
        CommandSupport.publish(
                eventPublisher, List.of(new ProjectUpdatedEvent(tenantId(), projectId, changedFields, Instant.now())));
        if (leadChanged) {
            CommandSupport.publish(
                    eventPublisher,
                    List.of(new ProjectLeadChangedEvent(
                            tenantId(), projectId, oldLead, command.leadEmployeeId(), Instant.now())));
        }
    }

    /**
     * 转移负责人（独立高危接口）。
     *
     * <p>前置：新负责人必须是该项目的 {@code ACTIVE} 成员（§2.5）——「把项目交给一个
     * 不在项目里的人」是一个可疑的操作，先加成员再转移。
     *
     * <p>顺序<strong>先提升新负责人、再降级原负责人</strong>：这样
     * {@code countActiveOwnersForUpdate} 的结果已经含新负责人，
     * 「降级后仍有负责人」的判定不会被自己的操作误伤。
     *
     * @param projectId 项目标识
     * @param command   转移命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 未确认 / 新负责人不是成员 /
     *                         原负责人是唯一负责人
     */
    @Transactional
    public void transferLead(long projectId, TransferLeadCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        Project project = access.project();
        CommandSupport.requireConfirmed(command.confirmed(), "转移项目负责人");
        Long newLeadEmployeeId = command.newLeadEmployeeId();
        if (newLeadEmployeeId == null) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_LEAD_NOT_FOUND, "必须指定新的负责人");
        }
        guard.requireActiveMember(projectId, newLeadEmployeeId);
        String operator = guard.operator();
        Long oldLead = project.leadEmployeeId();

        ownershipManager.promoteToOwner(tenantId(), projectId, newLeadEmployeeId, operator);

        if (!command.keepOldLeadAsOwner()
                && oldLead != null
                && !oldLead.equals(newLeadEmployeeId)) {
            demoteOldLead(project, oldLead, operator);
        }

        Project updated = project.changeLead(newLeadEmployeeId, operator);
        if (!projectRepository.update(updated, project.version())) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION,
                    "项目已被他人修改，请刷新后重试");
        }

        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.transfer-lead",
                String.valueOf(projectId), true,
                "oldLead=" + oldLead + ", newLead=" + newLeadEmployeeId
                        + ", keepOldLeadAsOwner=" + command.keepOldLeadAsOwner()
                        + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectLeadChangedEvent(
                        tenantId(), projectId, oldLead, newLeadEmployeeId, Instant.now())));
    }

    /**
     * 归档项目（高危，需二次确认）。
     *
     * <p>已归档时返回 {@code PROJECT_ARCHIVED}（409）——<strong>不是 403</strong>（决策 D83）：
     * 调用者确实有权限，只是对象状态不允许。返回 403 会让前端提示「权限不足」，
     * 把用户引去找管理员。
     *
     * @param projectId 项目标识
     * @param confirmed 二次确认位
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 未确认
     */
    @Transactional
    public void archive(long projectId, boolean confirmed) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        CommandSupport.requireConfirmed(confirmed, "归档项目");
        Project project = access.project();
        Project archived = project.archive(guard.operator());
        if (!projectRepository.update(archived, project.version())) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION,
                    "项目已被他人修改，请刷新后重试");
        }
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.archive",
                String.valueOf(projectId), true,
                "归档项目 code=" + project.code().value() + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectArchivedEvent(tenantId(), projectId, Instant.now())));
    }

    /**
     * 恢复归档（<strong>不</strong>需要二次确认）。
     *
     * <p>恢复无破坏性：它只是把只读改回可写（决策 D69）。给它加确认是噪音，
     * 而噪音会让用户对真正的确认弹窗脱敏。
     *
     * <p>状态判定顺序与归档不同（要求<strong>已归档</strong>），因此这里显式按
     * 「可见性 → 状态 → 角色」走，而不是复用 {@code requireWritableProject}。
     *
     * @param projectId 项目标识
     * @throws NexoraException 不可见 / 未归档 / 角色不足
     */
    @Transactional
    public void unarchive(long projectId) {
        Project project = guard.requireVisibleProject(projectId);
        lifecyclePolicy.requireUnarchivable(project);
        ProjectAccessGuard.ProjectAccess access = new ProjectAccessGuard.ProjectAccess(
                project, guard.requireProjectRole(projectId, ProjectRole.OWNER));
        Project restored = project.unarchive(guard.operator());
        if (!projectRepository.update(restored, project.version())) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION,
                    "项目已被他人修改，请刷新后重试");
        }
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.unarchive",
                String.valueOf(projectId), false,
                "恢复归档 code=" + project.code().value() + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectUnarchivedEvent(tenantId(), projectId, Instant.now())));
    }

    /**
     * 把原负责人降为 {@code MEMBER}。
     *
     * <p>「不能把最后一个负责人降级」在<strong>带行锁的同一事务内</strong>判定：
     * 「先查后写」在并发下会让两个请求都读到「当前 2 个」而各降一个，
     * 结果是 0 个负责人且不报错。因此「带锁计数 → 判定 → 降级」三步都在本方法里，
     * 而不是把计数留给调用方。
     *
     * <p>原负责人不是 {@code ACTIVE} 的 {@code OWNER} 时<strong>静默返回</strong>：
     * 他可能已被移除，或本来就是 {@code MEMBER}——两种情况下「降级」都是空操作，
     * 报错会让一次合法的转移负责人因为历史数据而失败。
     *
     * @param project    项目
     * @param employeeId 原负责人员工标识
     * @param operator   操作人
     */
    private void demoteOldLead(Project project, long employeeId, String operator) {
        long tenantId = tenantId();
        Optional<ProjectMember> oldLead = memberRepository
                .find(tenantId, project.id(), employeeId)
                .filter(ProjectMember::isActiveOwner);
        if (oldLead.isEmpty()) {
            return;
        }
        long activeOwnerCount = memberRepository.countActiveOwnersForUpdate(tenantId, project.id());
        guard.requireNotLastOwner(project, oldLead.get(), activeOwnerCount);
        ownershipManager.demoteToMember(
                tenantId, project.id(), oldLead.get(), operator, "transfer-lead");
    }

    /**
     * 校验归属企业标识。
     *
     * @param organizationId 企业标识
     * @return 企业标识
     * @throws NexoraException 未指定或非正数
     */
    private long requireOrganization(Long organizationId) {
        if (organizationId == null || organizationId <= 0) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_REQUIRED, "必须指定项目归属企业");
        }
        return organizationId;
    }

    /**
     * 当前租户标识。
     *
     * @return 租户标识
     */
    private long tenantId() {
        return guard.tenantId();
    }
}
