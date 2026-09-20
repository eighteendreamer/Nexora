package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.project.domain.event.ProjectMemberRoleChangedEvent;
import com.nexora.project.domain.model.DepartmentRef;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 项目负责人关系的<strong>唯一</strong>变更点：隐式入组、提升为 {@code OWNER}、降级为 {@code MEMBER}。
 *
 * <p>从 {@link ProjectCommandService} 抽出的原因有两条：
 *
 * <table border="1">
 *   <caption>抽出理由</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>同一规则多套实现会静默走偏</td>
 *       <td>「入组 / 提升 / 降级」各带一条审计与一个事件。散落在多个命令服务里时，
 *           漏掉事件<strong>不会报错</strong>——只会表现为「M08 的看板不知道负责人换了」</td></tr>
 *   <tr><td>行数门禁</td>
 *       <td>{@code *Service.java} 有 500 行上限，本类不匹配该模式，因此可以承载
 *           这些「有 javadoc 的短方法」</td></tr>
 * </table>
 *
 * <p><strong>{@code uk_project_member} 不允许同一员工在项目里有两条记录</strong>：
 * 因此「重新加入」复用同一行（{@link ProjectMember#rejoin}），而不是插一条新记录——
 * 插新记录会被唯一约束拦住，表现为一个与业务语义无关的 500。
 *
 * <p><strong>本类不做角色足不足的判定</strong>：那是 {@link ProjectAccessGuard} 的职责
 * （「先可见性、再状态、后角色」的顺序不可调换）。本类只负责「变更 + 审计 + 事件」。
 */
@Component
public class ProjectOwnershipManager {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectMemberRepository memberRepository;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造负责人关系管理器。
     *
     * @param memberRepository    成员仓储
     * @param organizationAdapter M02 适配器（解析员工的账号标识）
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    public ProjectOwnershipManager(
            ProjectMemberRepository memberRepository,
            OrganizationFacadeAdapter organizationAdapter,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.memberRepository = memberRepository;
        this.organizationAdapter = organizationAdapter;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 创建项目时把创建者与指定的负责人隐式加入为 {@code OWNER}。
     *
     * <p>创建者不自动加入会导致「刚建的项目自己改不了设置」——他需要
     * {@code project:update} 权限点 + 项目角色，而角色来自成员表（契约 §2.1）。
     * 解析不到员工时（如平台管理员没有员工档案）<strong>不报错</strong>：
     * 项目仍创建成功。
     *
     * <p><strong>刻意不为这次隐式入组写审计或事件</strong>：它是创建这个动作的一部分，
     * 已由 {@code project.create} 与 {@code ProjectCreatedEvent} 覆盖；
     * 再补两条会让「谁建了这个项目」在审计里出现三次。
     *
     * @param tenantId       租户标识
     * @param project        已创建的项目
     * @param leadEmployeeId 指定的负责人，可为 {@code null}
     * @param creatorEmployeeId 创建者对应的员工，可为空
     * @param operator       操作人
     */
    public void enrollOnCreate(
            long tenantId,
            Project project,
            Long leadEmployeeId,
            Optional<Long> creatorEmployeeId,
            String operator) {
        if (leadEmployeeId != null) {
            enroll(tenantId, project.id(), leadEmployeeId, ProjectRole.OWNER, operator);
        }
        if (creatorEmployeeId.isPresent()
                && !creatorEmployeeId.get().equals(leadEmployeeId)) {
            enroll(tenantId, project.id(), creatorEmployeeId.get(), ProjectRole.OWNER, operator);
        }
    }

    /**
     * 把成员提升为 {@code OWNER}（已是 {@code OWNER} 或非成员时静默跳过）。
     *
     * <p>跳过而不是报错：调用方（更新项目、转移负责人）已经校验过前置条件，
     * 这里只是「确保他是负责人」。重复提升是幂等的。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @param operator   操作人
     */
    public void promoteToOwner(long tenantId, long projectId, long employeeId, String operator) {
        memberRepository.find(tenantId, projectId, employeeId)
                .filter(ProjectMember::isActive)
                .filter(member -> member.role() != ProjectRole.OWNER)
                .ifPresent(member -> changeRole(
                        tenantId, projectId, member, ProjectRole.OWNER, operator, "transfer-lead"));
    }

    /**
     * 把成员降级为 {@code MEMBER}。
     *
     * <p><strong>调用方必须已经完成「不能降级最后一个负责人」的带锁判定</strong>
     * （{@link ProjectAccessGuard#requireNotLastOwner}）：本类只做变更，不做并发保护——
     * 「先查后写」在并发下会让两个请求各降一个，结果是 0 个负责人且不报错。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param member     目标成员（须是 {@code ACTIVE} 的 {@code OWNER}）
     * @param operator   操作人
     * @param cause      变更原因（写入审计明细，便于排查「为什么他被降级了」）
     */
    public void demoteToMember(
            long tenantId, long projectId, ProjectMember member, String operator, String cause) {
        changeRole(tenantId, projectId, member, ProjectRole.MEMBER, operator, cause);
    }

    /**
     * 查成员记录（含 {@code INACTIVE}）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @return 成员记录，不存在时为空
     */
    public Optional<ProjectMember> findMember(long tenantId, long projectId, long employeeId) {
        return memberRepository.find(tenantId, projectId, employeeId);
    }

    /**
     * 变更成员角色：落库 + 高危审计 + 领域事件。
     *
     * <p>三件事绑在一起是为了让「角色变了」在任何入口下都同时产生审计与事件。
     * 拆开调用时最容易漏的是事件——而漏掉事件的后果不在本模块显现
     * （M08 的成员看板会继续显示旧角色），因此更难被发现。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param member    目标成员
     * @param role      新角色
     * @param operator  操作人
     * @param cause     变更原因
     */
    private void changeRole(
            long tenantId,
            long projectId,
            ProjectMember member,
            ProjectRole role,
            String operator,
            String cause) {
        ProjectRole previous = member.role();
        memberRepository.save(member.changeRole(role, operator));
        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "project.member.role-change",
                String.valueOf(projectId),
                true,
                "employeeId=" + member.employeeId() + ", from=" + previous
                        + ", to=" + role + ", cause=" + cause);
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectMemberRoleChangedEvent(
                        tenantId,
                        projectId,
                        member.employeeId(),
                        previous.name(),
                        role.name(),
                        Instant.now())));
    }

    /**
     * 建立成员关系（已存在 {@code INACTIVE} 记录时复用同一行重新加入）。
     *
     * <p><strong>隐式入组也要填部门快照</strong>：创建者 / 负责人是<strong>先入组</strong>的成员，
     * 若这里不填，他们参与的项目在 {@code DEPARTMENT} / {@code DEPARTMENT_AND_SUB}
     * 数据范围下<strong>永远查不到</strong>——而这个漏洞不会报错，只会表现为
     * 「负责人自己在部门视图里看不到自己的项目」。快照与 {@link
     * ProjectMemberCommandService} 的显式入组取自同一处（M02 员工主部门）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @param role       项目角色
     * @param operator   操作人
     */
    private void enroll(
            long tenantId, long projectId, long employeeId, ProjectRole role, String operator) {
        Optional<EmployeeSnapshot> employee =
                organizationAdapter.findEmployeeQuietly(tenantId, employeeId);
        String userId = employee.map(EmployeeSnapshot::userId).orElse(null);
        DepartmentRef department = employee
                .map(snapshot -> DepartmentRef.of(
                        snapshot.primaryDepartmentId(), snapshot.primaryDepartmentPath()))
                .orElse(null);
        Optional<ProjectMember> existing = memberRepository.find(tenantId, projectId, employeeId);
        if (existing.isPresent() && existing.get().isActive()) {
            return;
        }
        if (existing.isPresent()) {
            // uk_project_member 不允许同一员工在项目里有两条记录，因此复用同一行
            memberRepository.save(existing.get().rejoin(role, userId, department, operator));
            return;
        }
        memberRepository.save(
                ProjectMember.join(tenantId, projectId, employeeId, userId, role, department, operator));
    }
}
