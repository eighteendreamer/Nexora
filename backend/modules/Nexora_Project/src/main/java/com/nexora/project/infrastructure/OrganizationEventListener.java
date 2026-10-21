package com.nexora.project.infrastructure;

import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.domain.event.DepartmentMovedEvent;
import com.nexora.organization.domain.event.EmployeeDepartmentChangedEvent;
import com.nexora.organization.domain.event.EmployeeDisabledEvent;
import com.nexora.organization.domain.event.EmployeeResignedEvent;
import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * M02（组织）事件的订阅者 —— <b>修 {@code O-37}：快照不刷新导致的静默越权/漏见</b>。
 *
 * <h2>⚠️⚠️ 它解决什么</h2>
 * <p>M06 把部门路径存成<b>快照</b>（{@code project_member.department_path}），用于项目可见性的子树过滤。
 * 而本模块的两个刷新方法（{@code refreshDepartmentPathByPrefix}、
 * {@code refreshDepartmentSnapshotByEmployee}）与批量停用（{@code deactivateByEmployee}）
 * <b>全仓零调用方</b> → 后果都不报错、只表现为「列表内容不对」：
 *
 * <table border="1">
 *   <caption>三个入口各自修的是什么</caption>
 *   <tr><th>事件</th><th>动作</th><th>不做的后果</th></tr>
 *   <tr><td>{@code DepartmentMoved}</td><td>按旧前缀重写整棵子树</td>
 *       <td>移动后按<b>旧路径</b>过滤 → 整棵子树的人<b>漏见</b>项目</td></tr>
 *   <tr><td>{@code EmployeeDepartmentChanged}</td><td>覆盖该员工在所有项目的快照</td>
 *       <td>换部门后仍按<b>原部门</b>过滤 → <b>越权可见</b>原部门的项目</td></tr>
 *   <tr><td>{@code EmployeeResigned} / {@code EmployeeDisabled}</td><td>回收全部成员身份</td>
 *       <td>离职者仍算项目成员 → <b>越权可见</b></td></tr>
 * </table>
 *
 * <h2>⚠️ 为什么只操作仓储、不调命令服务</h2>
 * <p>决策 <b>D89</b>（见 {@code ProjectMemberRepository} 的类注释）：命令服务会走审计
 * （读 {@code TenantContext} 这个 ThreadLocal）与业务前置校验，而订阅方
 * <b>不在用户请求上下文里</b> —— 硬调会把审计落到「未解析租户 0」，且把「离职」当成
 * 「用户主动移除」去校验。
 *
 * <h2>⚠️ 为什么另外三个部门事件<b>不订阅</b></h2>
 * <p>{@code Created}（新部门还没有成员）、{@code Disabled}（成员仍属于它，可见性不该变）、
 * {@code LeaderChanged}（不改路径也不改归属）—— 都不需要动快照。
 * ⚠️ 订阅一个事件然后什么都不做是「假接线」（{@code MEMORY.md} 4.13），所以宁可不订阅，理由写在这里。
 *
 * <h2>⚠️ 为什么用 {@link ApplicationModuleListener}</h2>
 * <p>它默认在发布方事务<b>提交后</b>执行 —— 那时部门的 {@code path} 与员工的
 * {@code primary_department} 都已落库，本监听器读到的才是<b>新值</b>
 * （在提交前读会拿到旧值，算出 oldPrefix == newPrefix，静默什么都不做）。
 */
@Component("projectOrganizationEventListener")
public class OrganizationEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrganizationEventListener.class);

    private final OrganizationQueryFacade organizationQueryFacade;

    private final ProjectMemberRepository projectMemberRepository;

    /**
     * 构造。
     *
     * @param organizationQueryFacade M02 的只读门面（取部门路径 / 员工主部门）
     * @param projectMemberRepository 项目成员仓储（改快照 / 回收成员）
     */
    public OrganizationEventListener(
            OrganizationQueryFacade organizationQueryFacade,
            ProjectMemberRepository projectMemberRepository) {
        this.organizationQueryFacade = organizationQueryFacade;
        this.projectMemberRepository = projectMemberRepository;
    }

    // ------------------------------------------------------------ 部门

    /**
     * 部门移动 → 按旧前缀把整棵子树的快照重写成新前缀。
     *
     * <h2>⚠️ 旧路径是<b>算</b>出来的，不是从事件里读的</h2>
     * <p>{@link DepartmentMovedEvent} 只带 {@code oldParentId} / {@code newParentId}，<b>不带路径</b>。
     * 部门路径 = {@code 父路径 + 自己的 id + "/"} → 旧路径 = {@code path(oldParentId) + id + "/"}，
     * 新路径直接读部门当前（已提交）的 {@code path}。
     *
     * @param event 事件
     */
    @ApplicationModuleListener
    public void onDepartmentMoved(DepartmentMovedEvent event) {
        Optional<DepartmentSnapshot> current = organizationQueryFacade.findDepartment(
                event.tenantId(), event.departmentId());
        if (current.isEmpty()) {
            log.warn("部门移动事件找不到部门，跳过快照刷新：tenant={} department={}",
                    event.tenantId(), event.departmentId());
            return;
        }
        String newPrefix = current.get().path();
        String oldPrefix = oldPathOf(event, current.get());
        if (oldPrefix.equals(newPrefix)) {
            // ⚠️ 相等说明「读到的是旧值」或「移到了同一个父」—— 两种情况都不该写库
            log.warn("部门移动前后路径相同，跳过：tenant={} department={} path={}",
                    event.tenantId(), event.departmentId(), newPrefix);
            return;
        }
        int affected = projectMemberRepository.refreshDepartmentPathByPrefix(
                event.tenantId(), oldPrefix, newPrefix);
        if (affected == 0) {
            // ⚠️ 0 行有两种可能：① 这棵子树确实没有项目成员（正常）；② 算出来的旧前缀不对
            //    （例如旧父部门在同一次移动中也被移动过）—— 后者会让快照**静默停在旧值**。
            //    两种都留 WARN：运维看到这条才知道「这次移动没有刷新任何快照」。
            log.warn("部门移动后没有匹配到任何成员快照（子树无成员，或旧前缀不准确）："
                            + "tenant={} department={} oldPrefix={} newPrefix={}",
                    event.tenantId(), event.departmentId(), oldPrefix, newPrefix);
            return;
        }
        log.info("部门移动后已刷新项目成员快照：tenant={} department={} {} -> {}（{} 行）",
                event.tenantId(), event.departmentId(), oldPrefix, newPrefix, affected);
    }

    /**
     * 算旧路径：{@code 旧父路径 + 自己 id + "/"}。
     *
     * <p>⚠️ {@code oldParentId} 为 {@code null} 表示它原来是<b>根部门</b> → 旧路径是 {@code /id/}。
     *
     * @param event   事件
     * @param current 部门当前快照（用于兜底与日志）
     * @return 旧路径前缀（带尾斜杠）
     */
    private String oldPathOf(DepartmentMovedEvent event, DepartmentSnapshot current) {
        String self = "/" + event.departmentId() + "/";
        if (event.oldParentId() == null) {
            return self;
        }
        return organizationQueryFacade.findDepartment(event.tenantId(), event.oldParentId())
                .map(parent -> parent.path() + event.departmentId() + "/")
                // 旧父部门查不到（被删？）：退回「按当前路径不刷新」——
                // ⚠️ 宁可不改，也不要用一个猜出来的前缀去改（前缀错会误改别的部门）
                .orElseGet(() -> {
                    log.warn("部门移动事件找不到旧父部门，跳过快照刷新：tenant={} department={} oldParent={}",
                            event.tenantId(), event.departmentId(), event.oldParentId());
                    return current.path();
                });
    }

    // ------------------------------------------------------------ 员工

    /**
     * 员工换部门 → 覆盖他在<b>所有项目</b>里的部门快照。
     *
     * <h2>⚠️ 为什么是「覆盖写」而不是「按旧值改新值」</h2>
     * <p>事件里只有 {@code departmentId} 与 {@code action}，<b>没有旧部门</b>。
     * 而员工的主部门是 M02 的权威数据 → 直接读当前值覆盖，天然幂等
     * （重复投递结果相同），也不会因为「漏了某次换部门」而漂移。
     *
     * <p>⚠️ {@code action} 不参与判断：新增/移除关系之后，员工的主部门都可能变，
     * 都以「M02 现在说他是哪个部门」为准。
     *
     * @param event 事件
     */
    @ApplicationModuleListener
    public void onEmployeeDepartmentChanged(EmployeeDepartmentChangedEvent event) {
        Optional<EmployeeSnapshot> employee = organizationQueryFacade.findEmployee(
                event.tenantId(), event.employeeId());
        if (employee.isEmpty()) {
            log.warn("员工换部门事件找不到员工，跳过快照刷新：tenant={} employee={}",
                    event.tenantId(), event.employeeId());
            return;
        }
        Long departmentId = employee.get().primaryDepartmentId();
        String departmentPath = employee.get().primaryDepartmentPath();
        int affected = projectMemberRepository.refreshDepartmentSnapshotByEmployee(
                event.tenantId(), event.employeeId(), departmentId, departmentPath);
        log.info("员工换部门后已刷新项目成员快照：tenant={} employee={} department={} path={}（{} 行）",
                event.tenantId(), event.employeeId(), departmentId, departmentPath, affected);
    }

    /**
     * 员工离职 → 回收他在<b>所有项目</b>里的成员身份。
     *
     * <p>⚠️ {@code leftAt} 用事件给出的离职日期，<b>不用 {@code now()}</b> ——
     * 事件可能延迟投递，用 {@code now()} 会让「离开时间」随投递时间漂移。
     *
     * @param event 事件
     */
    @ApplicationModuleListener
    public void onEmployeeResigned(EmployeeResignedEvent event) {
        Instant leftAt = event.resignedAt() == null
                ? event.occurredAt()
                : event.resignedAt().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
        deactivate(event.tenantId(), event.employeeId(), MemberLeftReason.RESIGNED, leftAt, "离职");
    }

    /**
     * 员工被禁用 → 回收他在<b>所有项目</b>里的成员身份。
     *
     * <p>⚠️ 与离职分开处理：两者的 {@code MemberLeftReason} 不同，
     * 后续治理（能不能重新加入）依赖这个区分。
     *
     * @param event 事件
     */
    @ApplicationModuleListener
    public void onEmployeeDisabled(EmployeeDisabledEvent event) {
        deactivate(event.tenantId(), event.employeeId(),
                MemberLeftReason.DISABLED, event.occurredAt(), "被禁用");
    }

    /**
     * 回收某员工的全部成员身份，并在「项目因此没有负责人」时记 WARN。
     *
     * <h2>⚠️ 为什么不拒绝</h2>
     * <p>离职/禁用<b>不可拒绝</b>（仓储契约已写明）：这里只统计并记 WARN，
     * 由治理者的规则提供接管路径。若在订阅方抛异常，事件会被反复重投，
     * 而「员工已经离职」这个事实不会改变。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @param reason     离开原因
     * @param leftAt     离开时间
     * @param why        中文说明（仅日志）
     */
    private void deactivate(
            long tenantId, long employeeId, MemberLeftReason reason, Instant leftAt, String why) {
        // 先取「原本是负责人的项目」——回收之后就查不出来了（状态已变 INACTIVE）
        List<Long> ownerProjectIds = projectMemberRepository
                .findByEmployee(tenantId, employeeId, MemberStatus.ACTIVE).stream()
                .filter(member -> member.role() == ProjectRole.OWNER)
                .map(ProjectMember::projectId)
                .toList();

        int affected = projectMemberRepository.deactivateByEmployee(
                tenantId, employeeId, reason, leftAt);
        log.info("员工{}后已回收项目成员身份：tenant={} employee={}（{} 行）",
                why, tenantId, employeeId, affected);

        for (Long projectId : ownerProjectIds) {
            if (projectMemberRepository.countActiveOwnersForUpdate(tenantId, projectId) == 0) {
                log.warn("员工{}后项目已没有负责人，需要治理者接管：tenant={} project={} employee={}",
                        why, tenantId, projectId, employeeId);
            }
        }
    }
}
