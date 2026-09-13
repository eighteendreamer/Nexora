package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.TeamCreatedEvent;
import com.nexora.organization.domain.event.TeamDisabledEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 团队聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §4。<strong>团队是扁平的，不构成树</strong>
 * （设计决策 D10）：团队的本质是「为某个目标聚在一起的人」，层级化会与部门树
 * 职责重叠，反而让「这个人在哪个组织单元」变得含糊。需要嵌套协作时用
 * 多个团队 + 项目（M06）表达。
 */
public class Team {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private final TeamCode code;
    private TeamName name;
    private String description;
    private TeamStatus status;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Team(
            Long id,
            Long tenantId,
            Long organizationId,
            TeamCode code,
            TeamName name,
            String description,
            TeamStatus status,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.code = Objects.requireNonNull(code, "团队编码不能为空");
        this.name = Objects.requireNonNull(name, "团队名称不能为空");
        this.description = description;
        this.status = Objects.requireNonNull(status, "团队状态不能为空");
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建团队。创建后初始状态为 {@link TeamStatus#ACTIVE}。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param code           团队编码，企业内唯一
     * @param name           团队名称
     * @param description    描述，可为 {@code null}
     * @param operatorId     操作人
     * @return 新建的团队聚合
     */
    public static Team create(
            Long tenantId,
            Long organizationId,
            TeamCode code,
            TeamName name,
            String description,
            String operatorId) {
        Instant now = Instant.now();
        Team team = new Team(
                null,
                tenantId,
                organizationId,
                code,
                name,
                description,
                TeamStatus.ACTIVE,
                now,
                operatorId,
                now,
                operatorId);
        team.domainEvents.add(TeamCreatedEvent.of(tenantId, organizationId, 0L));
        return team;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param code           团队编码
     * @param name           团队名称
     * @param description    描述，可为 {@code null}
     * @param status         状态
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的团队聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Team rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            TeamCode code,
            TeamName name,
            String description,
            TeamStatus status,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new Team(
                id,
                tenantId,
                organizationId,
                code,
                name,
                description,
                status,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改团队名称与描述。编码不可修改。事件契约未定义团队更新事件，故仅留审计。
     *
     * @param newName       新名称
     * @param newDescription 新描述，可为 {@code null}
     * @param operatorId    操作人
     */
    public void update(TeamName newName, String newDescription, String operatorId) {
        Objects.requireNonNull(newName, "团队名称不能为空");
        if (this.name.value().equals(newName.value())
                && Objects.equals(this.description, newDescription)) {
            return;
        }
        this.name = newName;
        this.description = newDescription;
        touch(operatorId);
    }

    /**
     * 停用团队。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param reason     停用原因，仅入审计
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        if (status != TeamStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "团队 " + code.value() + " 当前状态为 " + status + "，无法重复停用");
        }
        this.status = TeamStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(TeamDisabledEvent.of(tenantId, organizationId, requireId()));
    }

    /**
     * 断言团队处于可用状态，否则拒绝挂人。
     *
     * @param action 被拒绝的动作描述
     * @throws NexoraException 团队已停用
     */
    public void assertActive(String action) {
        if (status != TeamStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "团队 " + code.value() + " 已停用，无法执行：" + action);
        }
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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实团队标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof TeamCreatedEvent created && created.teamId() == 0L) {
                domainEvents.set(
                        i,
                        TeamCreatedEvent.of(
                                created.tenantId(), created.organizationId(), id));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("团队尚未持久化，无法产生带标识的领域事件");
        }
        return id;
    }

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

    public TeamCode getCode() {
        return code;
    }

    public TeamName getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public TeamStatus getStatus() {
        return status;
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
