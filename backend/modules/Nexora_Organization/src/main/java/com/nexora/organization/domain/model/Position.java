package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.PositionCreatedEvent;
import com.nexora.organization.domain.event.PositionDisabledEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 岗位聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §5。岗位是 HR 概念（「高级后端工程师」），
 * 角色是权限概念（「项目管理员」）：前者归本模块，后者归 M03 IAM，
 * 两者<strong>不建立强制映射</strong>（设计决策 D11）——现实中同岗位的人权限常常不同。
 */
public class Position {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private final PositionCode code;
    private PositionName name;
    private Integer level;
    private String description;
    private PositionStatus status;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Position(
            Long id,
            Long tenantId,
            Long organizationId,
            PositionCode code,
            PositionName name,
            Integer level,
            String description,
            PositionStatus status,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.code = Objects.requireNonNull(code, "岗位编码不能为空");
        this.name = Objects.requireNonNull(name, "岗位名称不能为空");
        this.level = level;
        this.description = description;
        this.status = Objects.requireNonNull(status, "岗位状态不能为空");
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建岗位。创建后初始状态为 {@link PositionStatus#ACTIVE}。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param code           岗位编码，企业内唯一
     * @param name           岗位名称
     * @param level          职级，可为 {@code null}
     * @param description    描述，可为 {@code null}
     * @param operatorId     操作人
     * @return 新建的岗位聚合
     */
    public static Position create(
            Long tenantId,
            Long organizationId,
            PositionCode code,
            PositionName name,
            Integer level,
            String description,
            String operatorId) {
        Instant now = Instant.now();
        Position position = new Position(
                null,
                tenantId,
                organizationId,
                code,
                name,
                level,
                description,
                PositionStatus.ACTIVE,
                now,
                operatorId,
                now,
                operatorId);
        position.domainEvents.add(PositionCreatedEvent.of(tenantId, organizationId, 0L));
        return position;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param code           岗位编码
     * @param name           岗位名称
     * @param level          职级，可为 {@code null}
     * @param description    描述，可为 {@code null}
     * @param status         状态
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的岗位聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Position rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            PositionCode code,
            PositionName name,
            Integer level,
            String description,
            PositionStatus status,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new Position(
                id,
                tenantId,
                organizationId,
                code,
                name,
                level,
                description,
                status,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改岗位名称、职级与描述。编码不可修改。事件契约未定义岗位更新事件，故仅留审计。
     *
     * @param newName        新名称
     * @param newLevel       新职级，可为 {@code null}
     * @param newDescription 新描述，可为 {@code null}
     * @param operatorId     操作人
     */
    public void update(
            PositionName newName, Integer newLevel, String newDescription, String operatorId) {
        Objects.requireNonNull(newName, "岗位名称不能为空");
        if (this.name.value().equals(newName.value())
                && Objects.equals(this.level, newLevel)
                && Objects.equals(this.description, newDescription)) {
            return;
        }
        this.name = newName;
        this.level = newLevel;
        this.description = newDescription;
        touch(operatorId);
    }

    /**
     * 停用岗位。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param reason     停用原因，仅入审计
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        if (status != PositionStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "岗位 " + code.value() + " 当前状态为 " + status + "，无法重复停用");
        }
        this.status = PositionStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(PositionDisabledEvent.of(tenantId, organizationId, requireId()));
    }

    /**
     * 断言岗位处于可用状态，否则拒绝挂人。
     *
     * @param action 被拒绝的动作描述
     * @throws NexoraException 岗位已停用
     */
    public void assertActive(String action) {
        if (status != PositionStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "岗位 " + code.value() + " 已停用，无法执行：" + action);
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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实岗位标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof PositionCreatedEvent created && created.positionId() == 0L) {
                domainEvents.set(
                        i,
                        PositionCreatedEvent.of(
                                created.tenantId(), created.organizationId(), id));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("岗位尚未持久化，无法产生带标识的领域事件");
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

    public PositionCode getCode() {
        return code;
    }

    public PositionName getName() {
        return name;
    }

    public Integer getLevel() {
        return level;
    }

    public String getDescription() {
        return description;
    }

    public PositionStatus getStatus() {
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
