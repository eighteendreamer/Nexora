package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.ProjectMember;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 项目成员仓储。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>（与 M04 / M05 的约定一致）：
 * 不提供「不带租户查全部」的重载，避免调用方静默写出跨租户查询。
 *
 * <p><strong>「至少一个 {@code ACTIVE OWNER}」是本仓储唯一需要带锁的方法</strong>：
 * {@link #countActiveOwnersForUpdate} 必须在事务内调用，且与成员变更<strong>同一事务</strong>。
 * 否则会出现：
 *
 * <pre>
 * 并发场景：两个请求同时移除仅有的两个负责人
 *   请求 A：查当前 OWNER 数 = 2 → 允许移除 B
 *   请求 B：查当前 OWNER 数 = 2 → 允许移除 A
 *   结果：0 个负责人（不变式被破坏，且不报错）
 * </pre>
 *
 * <p><strong>订阅方（M02 事件）只操作本仓储，不调用命令服务</strong>（决策 D89）：
 * 命令服务会走审计（读 {@code TenantContext} 这个 ThreadLocal）与业务前置校验，
 * 而订阅方不在用户请求上下文里。因此 {@link #deactivateByEmployee} 这类
 * 「系统派生动作」的入口在本仓储上是必需的，而不是「顺便加的」。
 */
public interface ProjectMemberRepository {

    /**
     * 查某项目的成员（可按状态过滤）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param status    成员状态筛选，可为 {@code null} 表示不过滤
     * @return 成员列表（按角色等级 + 加入时间排序）
     */
    List<ProjectMember> findByProject(long tenantId, long projectId, MemberStatus status);

    /**
     * 查某员工在某项目内的成员记录（含 {@code INACTIVE}）。
     *
     * <p>返回 {@code INACTIVE} 的记录是有意的：调用方可能需要「重新加入」而不是新建，
     * 而 {@code uk_project_member} 也不允许同一员工在项目里有两条记录。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @return 成员记录，不存在时为空
     */
    Optional<ProjectMember> find(long tenantId, long projectId, long employeeId);

    /**
     * 「我参与的项目」：按账号标识查。
     *
     * <p>账号标识为空（员工尚未建账号）的成员不会命中——此时「我的项目」由
     * {@code SELF} 可见性里的 {@code created_by} 分支兜底。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
     * @param status   成员状态筛选，可为 {@code null}
     * @return 成员记录列表
     */
    List<ProjectMember> findByUser(long tenantId, String userId, MemberStatus status);

    /**
     * 「我负责的项目」/「某员工在哪些项目」：按员工标识查。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @param status     成员状态筛选，可为 {@code null}
     * @return 成员记录列表
     */
    List<ProjectMember> findByEmployee(long tenantId, long employeeId, MemberStatus status);

    /**
     * 统计某项目的 {@code ACTIVE} 负责人数量，<strong>带行锁</strong>。
     *
     * <p>「最后一个负责人不可移除 / 不可降级」的判定与写入必须在同一事务内，
     * 且查询带行锁（{@code SELECT ... FOR UPDATE}）——这是不变式 2 在并发下成立的唯一手段。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return {@code ACTIVE} 且角色为 {@code OWNER} 的成员数
     */
    long countActiveOwnersForUpdate(long tenantId, long projectId);

    /**
     * 统计某项目的成员数（用于成员上限判定）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param status    成员状态筛选，可为 {@code null}
     * @return 成员数
     */
    long countByProject(long tenantId, long projectId, MemberStatus status);

    /**
     * 按项目批量统计成员数（单次 {@code GROUP BY project_id}，消除项目列表 N+1）。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合，为空时返回空映射
     * @param status     成员状态筛选，可为 {@code null}
     * @return 项目标识 → 成员数（无成员的项目不出现在映射中）
     */
    Map<Long, Long> countByProjects(
            long tenantId, Collection<Long> projectIds, MemberStatus status);

    /**
     * 保存成员（不存在则插入，存在则更新）。
     *
     * @param member 成员
     * @return 保存后的成员
     */
    ProjectMember save(ProjectMember member);

    /**
     * 批量回收某员工在<strong>所有项目</strong>里的成员身份（离职场景）。
     *
     * <p>幂等：只更新 {@code ACTIVE} 的行，重复投递第二次影响 0 行。
     * 员工不在任何项目时影响 0 行——<strong>不是错误</strong>，大部分员工不参与项目。
     *
     * <p>「某项目因此失去最后一个负责人」<strong>不在这里拒绝</strong>（离职不可拒绝）：
     * 调用方（订阅方）统计后记 WARN 日志 + 指标，由治理者规则提供接管路径。
     *
     * <h2>⚠️ 本方法<strong>不发</strong> {@code ProjectMemberRemovedEvent}（2026-10-21 核实）</h2>
     * <p>单条移除（{@code ProjectMemberCommandService.removeMember}）会发该事件，
     * 而本方法是一次批量 UPDATE —— <b>刻意不发</b>，理由两条：
     * <ol>
     *   <li>该事件目前<b>零订阅方</b>（全仓只有发布点与自身定义）。按
     *       {@code MEMORY.md} 4.13，事件的判据是「订阅方存在」，没有消费者就不该为它付出代价；</li>
     *   <li>批量路径的调用方<b>不在用户请求上下文里</b>（见上方 D89），
     *       逐条发事件会把「一次离职」变成 N 个事件，而 N 个事件的订阅方
     *       多半还需要自己再去查库才能拼出全貌。</li>
     * </ol>
     * <p>⚠️ <b>触发条件</b>：一旦出现第一个订阅方，
     * {@code ProjectMemberRemovedEventCoverageTest} 会<b>立刻变红</b>，
     * 逼着做决定「批量回收要不要也发」—— 而不是让它静默漏发。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @param reason     离开原因（离职场景传 {@code RESIGNED}）
     * @param leftAt     离开时间（用 M02 事件给出的离职时间，而不是 {@code now()}）
     * @return 受影响的行数
     */
    int deactivateByEmployee(
            long tenantId, long employeeId, MemberLeftReason reason, Instant leftAt);

    /**
     * 按（项目, 员工）刷新部门快照。
     *
     * @param tenantId     租户标识
     * @param projectId    项目标识
     * @param employeeId   员工标识
     * @param departmentId 部门标识，可为 {@code null}（清空快照）
     * @param departmentPath 部门物化路径，可为 {@code null}
     * @return 受影响的行数
     */
    int refreshDepartmentSnapshot(
            long tenantId, long projectId, long employeeId,
            Long departmentId, String departmentPath);

    /**
     * 按员工刷新其在<strong>所有项目</strong>里的部门快照（员工换部门时）。
     *
     * <p>幂等：覆盖写，后写覆盖前写。含 {@code INACTIVE} 成员——
     * 刻意跳过会增加一个分支，而「少一个分支比少一次写入重要」。
     *
     * @param tenantId     租户标识
     * @param employeeId   员工标识
     * @param departmentId 部门标识，可为 {@code null}
     * @param departmentPath 部门物化路径，可为 {@code null}
     * @return 受影响的行数
     */
    int refreshDepartmentSnapshotByEmployee(
            long tenantId, long employeeId, Long departmentId, String departmentPath);

    /**
     * 按部门前缀替换路径快照（部门移动时，影响整棵子树）。
     *
     * <p><strong>匹配串与替换串都必须以 {@code /} 结尾且锚定前缀</strong>：
     * 用 {@code '/1/5' → '/3/5'} 会把 {@code '/1/50/'} 改成 {@code '/3/50/'}——
     * 误改且不报错。这是本模块最容易写错的一处（{@code 03-database-design.md} §7.1）。
     *
     * <p>幂等：第二次投递找不到旧前缀，影响 0 行。
     *
     * @param tenantId  租户标识
     * @param oldPrefix 旧路径前缀，必须以 {@code /} 结尾
     * @param newPrefix 新路径前缀，必须以 {@code /} 结尾
     * @return 受影响的行数
     */
    int refreshDepartmentPathByPrefix(long tenantId, String oldPrefix, String newPrefix);
}
