package com.nexora.organization.domain.model;

import com.nexora.organization.domain.event.EmployeeTeamChangedEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 员工-团队关系聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §8。不变式
 * 「{@code (tenantId, employeeId, teamId)} 唯一」由数据库唯一约束兜底。
 *
 * <p>{@code teamRole} 是<strong>自由文本</strong>的团队内角色描述，
 * 不是权限角色——权限仍归 M03 IAM（实施文档 §13）。
 */
public class EmployeeTeam {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private final Long employeeId;
    private final Long teamId;
    private String teamRole;
    private LocalDate joinedAt;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private EmployeeTeam(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long teamId,
            String teamRole,
            LocalDate joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.employeeId = Objects.requireNonNull(employeeId, "员工标识不能为空");
        this.teamId = Objects.requireNonNull(teamId, "团队标识不能为空");
        this.teamRole = teamRole;
        this.joinedAt = joinedAt;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 建立员工与团队的归属关系。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @param teamRole       团队内角色描述，可为 {@code null}
     * @param joinedAt       加入日期，可为 {@code null}
     * @param operatorId     操作人
     * @return 新建的关系聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static EmployeeTeam create(
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long teamId,
            String teamRole,
            LocalDate joinedAt,
            String operatorId) {
        Instant now = Instant.now();
        EmployeeTeam relation = new EmployeeTeam(
                null,
                tenantId,
                organizationId,
                employeeId,
                teamId,
                teamRole,
                joinedAt,
                now,
                operatorId,
                now,
                operatorId);
        relation.domainEvents.add(EmployeeTeamChangedEvent.of(
                tenantId, organizationId, employeeId, teamId, RelationChangeAction.ADD));
        return relation;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @param teamRole       团队内角色描述，可为 {@code null}
     * @param joinedAt       加入日期，可为 {@code null}
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的关系聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static EmployeeTeam rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long teamId,
            String teamRole,
            LocalDate joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new EmployeeTeam(
                id,
                tenantId,
                organizationId,
                employeeId,
                teamId,
                teamRole,
                joinedAt,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 调整团队内角色描述。
     *
     * @param newTeamRole 新角色描述，可为 {@code null}
     * @param operatorId  操作人
     */
    public void changeTeamRole(String newTeamRole, String operatorId) {
        if (Objects.equals(this.teamRole, newTeamRole)) {
            return;
        }
        this.teamRole = newTeamRole;
        touch(operatorId);
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 不可变的领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。持久化后由仓储调用。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
    }

    /**
     * 构造「已移除」事件。关系被删除后聚合本身已不存在，
     * 因此由应用服务在删除成功后直接发布该事件。
     *
     * @return 员工团队归属移除事件
     */
    public EmployeeTeamChangedEvent removedEvent() {
        return EmployeeTeamChangedEvent.of(
                tenantId, organizationId, employeeId, teamId, RelationChangeAction.REMOVE);
    }

    // ---------------------------------------------------------------- 内部

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }

    // ---------------------------------------------------------------- 访问器

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public Long getOrganizationId() {
        return organizationId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public Long getTeamId() {
        return teamId;
    }

    public String getTeamRole() {
        return teamRole;
    }

    public LocalDate getJoinedAt() {
        return joinedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}
