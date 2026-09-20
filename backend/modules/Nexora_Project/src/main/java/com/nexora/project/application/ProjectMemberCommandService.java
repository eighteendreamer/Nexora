package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.project.application.command.AddProjectMembersCommand;
import com.nexora.project.application.command.ChangeMemberRoleCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectMemberAddedEvent;
import com.nexora.project.domain.event.ProjectMemberRemovedEvent;
import com.nexora.project.domain.event.ProjectMemberRoleChangedEvent;
import com.nexora.project.domain.model.DepartmentRef;
import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import com.nexora.project.infrastructure.ProjectSettings;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目成员写用例（添加 / 变更角色 / 移除）。
 *
 * <p>对应 {@code 04-api-contract.md} §3，审计与高危标记见
 * {@code 01-module-design.md} §10。
 *
 * <p><strong>两处容易写错的地方</strong>：
 *
 * <table border="1">
 *   <caption>语义陷阱</caption>
 *   <tr><th>点</th><th>为什么</th></tr>
 *   <tr><td>批量添加<strong>整批失败</strong>（决策 D63）</td>
 *       <td>尽力而为会留下「加了 3 个、失败 2 个」这种需要人工核对的中间状态。
 *           整批失败（同一事务）让人修正输入后重试，语义清晰</td></tr>
 *   <tr><td>「最后一个负责人」判定<strong>必须带行锁</strong></td>
 *       <td>并发场景下两个请求同时移除仅有的两个负责人，「先查后写」会让两个请求
 *           都读到「当前 2 个」，于是各移除一个，结果是 0 个负责人且<strong>不报错</strong></td></tr>
 * </table>
 *
 * <p><strong>移除成员不做任何跨模块副作用</strong>（§3.4）：不动该成员在 M07/M08 里
 * 已指派的工作。那需要 M06 依赖 M08（禁止），且「转给谁」是猜测。
 * 正确的做法是 M08 在自己的成员变更视图里提示「有 N 个任务待重新指派」。
 *
 * <p><strong>移除是「置 {@code INACTIVE}」而不是删行</strong>（决策见
 * {@code 03-database-design.md} §3.4）：删行会让「这个人曾经在项目里」无从追溯，
 * 而审计里的 {@code project.member.remove} 与库里的 {@code INACTIVE} 行应当一一对应。
 */
@Service
public class ProjectMemberCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectAccessGuard guard;
    private final ProjectMemberRepository memberRepository;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final ProjectSettings settings;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard               项目访问守卫
     * @param memberRepository    成员仓储
     * @param organizationAdapter M02 适配器（员工存在性与在职校验）
     * @param settings            本模块配置（成员上限）
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    public ProjectMemberCommandService(
            ProjectAccessGuard guard,
            ProjectMemberRepository memberRepository,
            OrganizationFacadeAdapter organizationAdapter,
            ProjectSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.memberRepository = memberRepository;
        this.organizationAdapter = organizationAdapter;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 批量添加成员（整批成功或整批失败）。
     *
     * <p><strong>每条成员一条审计</strong>（§3.2）：审计要能回答「谁被加进来了」，
     * 一批一条会让这个问题无法回答。
     *
     * @param projectId 项目标识
     * @param command   添加命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 员工非法 / 重复 / 超上限
     */
    @Transactional
    public void addMembers(long projectId, AddProjectMembersCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        List<Long> employeeIds = command.employeeIds();
        if (employeeIds.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "成员列表不能为空");
        }
        long tenantId = tenantId();
        String operator = guard.operator();

        long activeCount = memberRepository.countByProject(tenantId, projectId, MemberStatus.ACTIVE);
        int limit = settings.memberMaxCount(tenantId);
        if (activeCount + employeeIds.size() > limit) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_MEMBER_LIMIT_EXCEEDED,
                    "项目成员数将超过上限 " + limit + "（当前 " + activeCount
                            + "，本次新增 " + employeeIds.size() + "）");
        }

        List<Long> added = new ArrayList<>();
        for (Long employeeId : employeeIds) {
            if (employeeId == null || employeeId <= 0) {
                throw new NexoraException(
                        ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_NOT_FOUND,
                        "员工标识非法：" + employeeId);
            }
            addOne(tenantId, projectId, employeeId, command.role(), operator);
            added.add(employeeId);
        }

        for (Long employeeId : added) {
            CommandSupport.audit(
                    auditPublisher, RESOURCE_TYPE, "project.member.add",
                    String.valueOf(projectId), false,
                    "employeeId=" + employeeId + ", role=" + command.role()
                            + ", asRole=" + access.auditRole());
            CommandSupport.publish(
                    eventPublisher,
                    List.of(new ProjectMemberAddedEvent(
                            tenantId, projectId, employeeId, command.role().name(), Instant.now())));
        }
    }

    /**
     * 变更成员项目角色。
     *
     * <p>目标是 {@code INACTIVE} 成员时返回 {@code PROJECT_MEMBER_NOT_FOUND}：
     * {@code INACTIVE} 不参与角色变更，需先重新加入（§3.3）。
     *
     * @param projectId 项目标识
     * @param memberId  成员记录标识
     * @param command   变更命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 成员不存在 / 降级最后一个负责人
     */
    @Transactional
    public void changeRole(long projectId, long memberId, ChangeMemberRoleCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        if (command.role() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "项目角色不能为空");
        }
        long tenantId = tenantId();
        ProjectMember member = requireMember(projectId, memberId);
        if (member.role() == command.role()) {
            // 「变更」成一个相同的值不产生任何业务效果，也没有审计价值
            return;
        }
        if (member.isActiveOwner()) {
            long activeOwnerCount = memberRepository.countActiveOwnersForUpdate(tenantId, projectId);
            guard.requireNotLastOwner(access.project(), member, activeOwnerCount);
        }
        memberRepository.save(member.changeRole(command.role(), guard.operator()));

        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.member.role-change",
                String.valueOf(projectId), true,
                "employeeId=" + member.employeeId() + ", from=" + member.role()
                        + ", to=" + command.role() + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectMemberRoleChangedEvent(
                        tenantId, projectId, member.employeeId(),
                        member.role().name(), command.role().name(), Instant.now())));
    }

    /**
     * 移除成员（高危，需二次确认）。
     *
     * @param projectId 项目标识
     * @param memberId  成员记录标识
     * @param confirmed 二次确认位
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 成员不存在 / 移除最后一个负责人 / 未确认
     */
    @Transactional
    public void removeMember(long projectId, long memberId, boolean confirmed) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.OWNER);
        CommandSupport.requireConfirmed(confirmed, "移除项目成员");
        long tenantId = tenantId();
        ProjectMember member = requireMember(projectId, memberId);
        if (member.isActiveOwner()) {
            long activeOwnerCount = memberRepository.countActiveOwnersForUpdate(tenantId, projectId);
            guard.requireNotLastOwner(access.project(), member, activeOwnerCount);
        }
        ProjectRole removedRole = member.role();
        memberRepository.save(
                member.remove(MemberLeftReason.REMOVED, Instant.now(), guard.operator()));

        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.member.remove",
                String.valueOf(projectId), true,
                "employeeId=" + member.employeeId() + ", role=" + removedRole
                        + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectMemberRemovedEvent(
                        tenantId, projectId, member.employeeId(), "MANUAL", Instant.now())));
    }

    /**
     * 添加单个成员（已存在 {@code INACTIVE} 记录时复用同一行重新加入）。
     *
     * <p><strong>同时填充部门快照</strong>（决策 D49 的落地处）：部门级数据范围
     * （{@code DEPARTMENT} / {@code DEPARTMENT_AND_SUB}）按
     * {@code project_member.department_id / department_path} 过滤，这两个列只有在
     * 「成员进入项目」时才有机会写入——漏填不会报错，只会让该成员参与的项目
     * <strong>永远不出现在任何部门范围里</strong>。快照取自 M02 的员工主部门
     * （{@code primaryDepartmentId} 与 {@code primaryDepartmentPath} 配套）；
     * 路径拿不到时 {@link DepartmentRef#of} 返回 {@code null}，两列一起为 {@code NULL}
     * （库层 {@code ck_project_member_department_pair} 要求同生同灭）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @param role       项目角色
     * @param operator   操作人
     * @throws NexoraException 员工不存在 / 已离职 / 已是成员
     */
    private void addOne(
            long tenantId, long projectId, long employeeId, ProjectRole role, String operator) {
        EmployeeSnapshot employee = guard.requireEmployee(employeeId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_NOT_FOUND,
                        "员工不存在或不属于本租户：" + employeeId));
        if (!employee.active()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_MEMBER_EMPLOYEE_INACTIVE,
                    "员工已离职或已禁用，不可加入项目：" + employeeId);
        }
        DepartmentRef department =
                DepartmentRef.of(employee.primaryDepartmentId(), employee.primaryDepartmentPath());
        Optional<ProjectMember> existing = memberRepository.find(tenantId, projectId, employeeId);
        if (existing.isPresent() && existing.get().isActive()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_MEMBER_DUPLICATE,
                    "该员工已是项目成员：" + employeeId);
        }
        if (existing.isPresent()) {
            // uk_project_member 不允许同一员工在项目里有两条记录，因此复用同一行
            memberRepository.save(
                    existing.get().rejoin(role, employee.userId(), department, operator));
            return;
        }
        memberRepository.save(ProjectMember.join(
                tenantId, projectId, employeeId, employee.userId(), role, department, operator));
    }

    /**
     * 按成员记录标识取 {@code ACTIVE} 成员。
     *
     * <p>按<strong>成员记录标识</strong>而不是员工标识定位：接口路径里的
     * {@code {memberId}} 与响应里的 {@code id} 是同一个东西。成员上限 500，
     * 在内存里定位一条记录是可接受的代价（与 §3.1 的 {@code keyword} 过滤同一取舍）。
     *
     * @param projectId 项目标识
     * @param memberId  成员记录标识
     * @return 成员
     * @throws NexoraException 成员不存在或已 {@code INACTIVE}
     */
    private ProjectMember requireMember(long projectId, long memberId) {
        return memberRepository.findByProject(tenantId(), projectId, MemberStatus.ACTIVE).stream()
                .filter(member -> member.id() != null && member.id() == memberId)
                .findFirst()
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_MEMBER_NOT_FOUND,
                        "项目成员不存在或已离开：" + memberId));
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
