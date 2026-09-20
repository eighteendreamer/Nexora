package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目成员（聚合根：参与关系）。
 *
 * <p>它承载三层信息：① 谁在项目里、什么项目角色（业务语义）；
 * ② 部门归属快照（部门级数据范围的过滤依据）；③ 账号关联（{@code SELF} 数据范围与「我的项目」）。
 *
 * <p><strong>为什么成员锚定员工（{@code employeeId}）而不是账号（{@code userId}）</strong>：
 * M02 的离职事件载荷是 {@code employeeId}，且它的契约明确写着「M06 Project 回收项目成员」。
 * 若成员表只存 {@code userId}，离职流程会变成
 * 「{@code employeeId} → 调 M02 取 {@code userId} → 但离职员工的账号可能已被停用 / 变更
 * → 找不到成员行 → 成员永远留在项目里（静默失效）」。锚定 {@code employeeId} 就没有这个问题
 * ——事件里的标识与成员表的主标识是同一个。
 *
 * <p><strong>代价与缓解</strong>：{@code userId} 需要额外维护（员工建账号 / 换账号时同步）。
 * 它只在「按当前登录用户查我的项目」这一条路径上使用；若为空，回退为按 {@code employeeId} 查。
 *
 * <p><strong>部门快照的语义是「当前归属」而不是「加入时归属」</strong>（决策 D49）：
 * 数据范围问的是「<strong>现在</strong>本部门有哪些项目」。用加入时归属会让调离后的原部门
 * 仍能看见他参与的项目（越权），而新部门看不见（该看而看不到）。
 * 这与 M05 的「审计记录冻结部门归属」<strong>方向相反</strong>——同一个「部门」概念，
 * 在「历史记录」与「访问控制」两个场景下的正确语义相反。
 *
 * @param id         主键，未持久化时为 {@code null}
 * @param tenantId   租户标识
 * @param projectId  所属项目
 * @param employeeId 员工标识（成员身份锚定在这里）
 * @param userId     关联账号标识，可为 {@code null}（员工尚未建账号）
 * @param role       项目内角色
 * @param status     成员状态
 * @param department 加入时 / 当前的部门快照，可为 {@code null}
 *                   （M02 的部门快照同时给出主部门标识与物化路径，两者缺一即视为
 *                   无快照，见 {@link DepartmentRef} 的类注释）
 * @param joinedAt   加入时间
 * @param leftAt     离开时间；{@code status = INACTIVE} 时必有
 * @param leftReason 离开原因；{@code status = INACTIVE} 时必有
 * @param createdAt  创建时间
 * @param createdBy  创建人
 * @param updatedAt  更新时间
 * @param updatedBy  更新人
 */
public record ProjectMember(
        Long id,
        long tenantId,
        long projectId,
        long employeeId,
        String userId,
        ProjectRole role,
        MemberStatus status,
        DepartmentRef department,
        Instant joinedAt,
        Instant leftAt,
        MemberLeftReason leftReason,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /**
     * 构造成员并校验不变式。
     *
     * @throws NexoraException 员工标识非正数，或状态与离开字段不一致
     */
    public ProjectMember {
        Objects.requireNonNull(role, "项目角色不能为空");
        Objects.requireNonNull(status, "成员状态不能为空");
        if (employeeId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "员工标识必须为正数，实际：" + employeeId);
        }
        if ((status == MemberStatus.INACTIVE) != (leftAt != null)) {
            // 与库层 ck_project_member_left_consistency 同一语义：两个字段必须一致
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "成员状态与离开时间必须同时成立或同时不成立，当前 status=" + status
                            + "、leftAt=" + leftAt);
        }
        if (status == MemberStatus.INACTIVE && leftReason == null) {
            // 与库层 ck_project_member_left_reason 同一语义：离开必须留下原因
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "INACTIVE 成员必须记录离开原因");
        }
    }

    /**
     * 新成员加入项目（{@code ACTIVE}）。
     *
     * <p>「项目已归档时不允许新增成员」由应用层在调用本方法前用
     * {@code ProjectLifecyclePolicy.requireWritable} 拦住；「成员数上限」同理
     * （上限值来自配置，属应用层职责）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @param userId     账号标识，可为 {@code null}
     * @param role       项目角色
     * @param department 部门快照，可为 {@code null}
     * @param operator   操作人
     * @return 新成员
     */
    public static ProjectMember join(
            long tenantId,
            long projectId,
            long employeeId,
            String userId,
            ProjectRole role,
            DepartmentRef department,
            String operator) {
        Instant now = Instant.now();
        return new ProjectMember(
                null, tenantId, projectId, employeeId, userId, role, MemberStatus.ACTIVE,
                department, now, null, null, now, operator, now, operator);
    }

    /**
     * 移除成员（置 {@code INACTIVE}，<strong>不删行</strong>）。
     *
     * <p>「不能移除最后一个 {@code ACTIVE OWNER}」不在这里判定：它需要跨行统计，
     * 由 {@code ProjectMembershipPolicy.requireNotLastOwner} 在<strong>带行锁的同一事务内</strong>完成。
     *
     * @param reason   离开原因
     * @param leftAt   离开时间（离职场景由 M02 的事件时间给出，而不是 {@code now()}）
     * @param operator 操作人
     * @return 移除后的成员
     * @throws NexoraException 成员已是 {@code INACTIVE}
     */
    public ProjectMember remove(MemberLeftReason reason, Instant leftAt, String operator) {
        if (status == MemberStatus.INACTIVE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "成员已是 INACTIVE 状态，不能重复移除");
        }
        return new ProjectMember(
                id, tenantId, projectId, employeeId, userId, role, MemberStatus.INACTIVE,
                department, joinedAt, leftAt == null ? Instant.now() : leftAt, reason,
                createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 变更项目角色。
     *
     * <p>「不能把最后一个 {@code ACTIVE OWNER} 降级」由 {@code ProjectMembershipPolicy} 判定。
     *
     * @param newRole  新角色
     * @param operator 操作人
     * @return 变更后的成员
     * @throws NexoraException 成员已 {@code INACTIVE}（{@code INACTIVE} 不参与角色变更，需先重新加入）
     */
    public ProjectMember changeRole(ProjectRole newRole, String operator) {
        requireActive("变更角色");
        return new ProjectMember(
                id, tenantId, projectId, employeeId, userId, newRole, status,
                department, joinedAt, leftAt, leftReason, createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 刷新部门快照（由 M02 的部门变更 / 部门移动事件驱动）。
     *
     * <p><strong>不按事件类型分支</strong>（决策 D99）：无论 {@code ADD} / {@code REMOVE} /
     * {@code SET_PRIMARY}，一律以「当前的主部门」为准重算快照。三种变更三种逻辑，
     * 必然漏一种。
     *
     * <p>对 {@code INACTIVE} 成员也照常刷新：不需要，但<strong>保留更新是无害的</strong>，
     * 而刻意跳过会增加一个分支——少一个分支比少一次写入重要。
     *
     * @param newDepartment 新的部门快照，可为 {@code null}
     * @param operator      操作人（系统派生动作传 {@code system}）
     * @return 刷新后的成员
     */
    public ProjectMember refreshDepartment(DepartmentRef newDepartment, String operator) {
        return new ProjectMember(
                id, tenantId, projectId, employeeId, userId, role, status,
                newDepartment, joinedAt, leftAt, leftReason, createdAt, createdBy,
                Instant.now(), operator);
    }

    /**
     * 重新加入（复用同一行，清空离开字段）。
     *
     * <p>{@code joinedAt} 会更新为新的加入时间：<strong>旧的加入时间不保留</strong>——
     * 成员列表只关心当前状态，而「他曾经加入过两次」这件事由审计记录承载。
     *
     * @param newRole    新角色
     * @param newUserId  账号标识，可为 {@code null}
     * @param department 部门快照，可为 {@code null}
     * @param operator   操作人
     * @return 重新加入后的成员
     */
    public ProjectMember rejoin(
            ProjectRole newRole, String newUserId, DepartmentRef department, String operator) {
        Instant now = Instant.now();
        return new ProjectMember(
                id, tenantId, projectId, employeeId, newUserId, newRole, MemberStatus.ACTIVE,
                department, now, null, null, createdAt, createdBy, now, operator);
    }

    /**
     * 是否为 {@code ACTIVE} 成员。
     *
     * <p>{@code INACTIVE} 成员<strong>不参与任何权限判定</strong>（领域不变式 4）。
     *
     * @return {@code ACTIVE} 返回 {@code true}
     */
    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    /**
     * 是否为 {@code ACTIVE} 的负责人。
     *
     * @return {@code ACTIVE} 且角色为 {@code OWNER} 时返回 {@code true}
     */
    public boolean isActiveOwner() {
        return isActive() && role == ProjectRole.OWNER;
    }

    /**
     * 断言成员处于 {@code ACTIVE}。
     *
     * @param action 动作名（用于错误信息）
     */
    private void requireActive(String action) {
        if (status != MemberStatus.ACTIVE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "INACTIVE 成员不能执行「" + action + "」，需先重新加入");
        }
    }
}
