package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.DepartmentCreatedEvent;
import com.nexora.organization.domain.event.DepartmentDisabledEvent;
import com.nexora.organization.domain.event.DepartmentLeaderChangedEvent;
import com.nexora.organization.domain.event.DepartmentMovedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 部门聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §3。部门树采用「邻接表 + 物化路径」：
 * {@code parentId} 表达直接上下级，{@code path} 使「查子树」退化为一次前缀匹配，
 * 把递归成本从读路径转移到低频的写路径（{@code 01-module-design.md} §7）。
 *
 * <p><strong>path 与 parentId 必须强一致</strong>：两者不一致时查子树会静默少数据
 * （不报错，只是结果不对），这类问题极难发现，因此把 path 纳入聚合由不变式强制。
 * 由于不变式需要父节点信息，{@code path} / {@code level} 由领域服务
 * {@code DepartmentTreeService} 计算后传入，聚合只负责校验与落值。
 */
public class Department {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private Long parentId;
    private DepartmentPath path;
    private int level;
    private final DepartmentCode code;
    private DepartmentName name;
    private Long leaderEmployeeId;
    private int sortOrder;
    private DepartmentStatus status;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Department(
            Long id,
            Long tenantId,
            Long organizationId,
            Long parentId,
            DepartmentPath path,
            int level,
            DepartmentCode code,
            DepartmentName name,
            Long leaderEmployeeId,
            int sortOrder,
            DepartmentStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.parentId = parentId;
        this.path = Objects.requireNonNull(path, "部门路径不能为空");
        this.level = level;
        this.code = Objects.requireNonNull(code, "部门编码不能为空");
        this.name = Objects.requireNonNull(name, "部门名称不能为空");
        this.leaderEmployeeId = leaderEmployeeId;
        this.sortOrder = sortOrder;
        this.status = Objects.requireNonNull(status, "部门状态不能为空");
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建部门。
     *
     * <p><strong>两阶段写入</strong>：物化路径包含自身主键，而主键由数据库生成，
     * 因此创建时先落占位路径 {@code /0/}，插入回填主键后由
     * {@link #finalizePath(DepartmentPath)} 补全为真实路径。两次写入在同一事务内
     * 完成，占位值对其它事务不可见。这样做的代价是一次额外 UPDATE，收益是
     * 路径拼接规则仍然只有 {@code DepartmentTreeService} 一处实现。
     *
     * @param tenantId         所属租户标识
     * @param organizationId   所属企业标识
     * @param parentId         上级部门标识，{@code null} 表示根部门
     * @param level            层级，根为 1
     * @param code             部门编码，企业内唯一
     * @param name             部门名称
     * @param leaderEmployeeId 部门负责人标识，可为 {@code null}
     * @param sortOrder        同级排序
     * @param operatorId       操作人
     * @return 新建的部门聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Department create(
            Long tenantId,
            Long organizationId,
            Long parentId,
            int level,
            DepartmentCode code,
            DepartmentName name,
            Long leaderEmployeeId,
            int sortOrder,
            String operatorId) {
        assertRootConsistency(parentId, level);
        Instant now = Instant.now();
        Department department = new Department(
                null,
                tenantId,
                organizationId,
                parentId,
                DepartmentPath.root(0L),
                level,
                code,
                name,
                leaderEmployeeId,
                sortOrder,
                DepartmentStatus.ACTIVE,
                0L,
                now,
                operatorId,
                now,
                operatorId);
        department.domainEvents.add(
                DepartmentCreatedEvent.of(tenantId, organizationId, 0L, parentId));
        return department;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id               主键
     * @param tenantId         所属租户标识
     * @param organizationId   所属企业标识
     * @param parentId         上级部门标识，可为 {@code null}
     * @param path             物化路径
     * @param level            层级
     * @param code             部门编码
     * @param name             部门名称
     * @param leaderEmployeeId 部门负责人标识，可为 {@code null}
     * @param sortOrder        同级排序
     * @param status           状态
     * @param version          乐观锁版本
     * @param createdAt        创建时间
     * @param createdBy        创建人
     * @param updatedAt        更新时间
     * @param updatedBy        更新人
     * @return 恢复后的部门聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Department rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            Long parentId,
            DepartmentPath path,
            int level,
            DepartmentCode code,
            DepartmentName name,
            Long leaderEmployeeId,
            int sortOrder,
            DepartmentStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new Department(
                id,
                tenantId,
                organizationId,
                parentId,
                path,
                level,
                code,
                name,
                leaderEmployeeId,
                sortOrder,
                status,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 补全物化路径。仅在持久化回填主键后调用一次。
     *
     * @param path 由 {@code DepartmentTreeService} 依据父节点计算出的真实路径
     * @throws NexoraException 路径与自身主键不一致
     */
    public void finalizePath(DepartmentPath path) {
        Objects.requireNonNull(path, "部门路径不能为空");
        long departmentId = requireId();
        if (!path.value().endsWith("/" + departmentId + "/")) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "路径 " + path.value() + " 与部门主键 " + departmentId + " 不一致");
        }
        this.path = path;
    }

    /**
     * 重命名部门。事件契约未定义部门改名事件，故仅留审计。
     *
     * @param newName    新名称
     * @param operatorId 操作人
     */
    public void rename(DepartmentName newName, String operatorId) {
        Objects.requireNonNull(newName, "部门名称不能为空");
        if (this.name.value().equals(newName.value())) {
            return;
        }
        this.name = newName;
        touch(operatorId);
    }

    /**
     * 变更部门负责人。{@code null} 表示清除负责人。
     *
     * @param newLeaderId 新负责人标识，可为 {@code null}
     * @param operatorId  操作人
     */
    public void changeLeader(Long newLeaderId, String operatorId) {
        if (Objects.equals(this.leaderEmployeeId, newLeaderId)) {
            return;
        }
        Long oldLeaderId = this.leaderEmployeeId;
        this.leaderEmployeeId = newLeaderId;
        touch(operatorId);
        domainEvents.add(DepartmentLeaderChangedEvent.of(
                tenantId, organizationId, requireId(), oldLeaderId, newLeaderId));
    }

    /**
     * 调整同级排序。
     *
     * @param newSortOrder 新排序值
     * @param operatorId   操作人
     */
    public void changeSortOrder(int newSortOrder, String operatorId) {
        if (this.sortOrder == newSortOrder) {
            return;
        }
        this.sortOrder = newSortOrder;
        touch(operatorId);
    }

    /**
     * 移动部门到新的上级之下。
     *
     * <p>只负责校验与落值：新的 {@code path} / {@code level} 由
     * {@code DepartmentTreeService} 计算（不变式需要父节点信息），
     * 子树重建亦由该领域服务完成。
     *
     * @param newParentId 新上级部门标识，{@code null} 表示移动到根层级
     * @param newPath     新物化路径
     * @param newLevel    新层级
     * @param operatorId  操作人
     * @throws NexoraException 移动到自身之下，或路径/层级与上级不匹配
     */
    public void moveTo(Long newParentId, DepartmentPath newPath, int newLevel, String operatorId) {
        Objects.requireNonNull(newPath, "部门路径不能为空");
        long departmentId = requireId();
        if (newParentId != null && newParentId == departmentId) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_CYCLE,
                    "部门 " + departmentId + " 不能移动到自身之下");
        }
        assertRootConsistency(newParentId, newLevel);
        if (!newPath.value().endsWith("/" + departmentId + "/")) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "路径 " + newPath.value() + " 与部门主键 " + departmentId + " 不一致");
        }
        Long oldParentId = this.parentId;
        this.parentId = newParentId;
        this.path = newPath;
        this.level = newLevel;
        touch(operatorId);
        domainEvents.add(DepartmentMovedEvent.of(
                tenantId, organizationId, departmentId, oldParentId, newParentId));
    }

    /**
     * 重建子树成员的路径与层级。由 {@code DepartmentTreeService} 在移动部门时调用。
     *
     * <p>刻意不产生事件：{@code DepartmentMovedEvent} 由被移动的部门发出一次即可，
     * 子树成员的移动是同一业务动作的派生结果。
     *
     * @param newPath    重建后的路径
     * @param newLevel   重建后的层级
     * @param operatorId 操作人
     */
    public void relocateSubtree(DepartmentPath newPath, int newLevel, String operatorId) {
        this.path = Objects.requireNonNull(newPath, "部门路径不能为空");
        this.level = newLevel;
        touch(operatorId);
    }

    /**
     * 停用部门。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * <p>停用不级联：存在下级或仍有在职员工时由应用层拒绝，如何处置由使用者决定
     * （设计决策 D25）。
     *
     * @param reason     停用原因
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        if (status != DepartmentStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "部门 " + code.value() + " 当前状态为 " + status + "，无法重复停用");
        }
        this.status = DepartmentStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(DepartmentDisabledEvent.of(
                tenantId, organizationId, requireId(), reason == null ? "" : reason.trim()));
    }

    /**
     * 断言部门处于可用状态，否则拒绝在其下新增下级或挂人。
     *
     * @param action 被拒绝的动作描述
     * @throws NexoraException 部门已停用
     */
    public void assertActive(String action) {
        if (status != DepartmentStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "部门 " + code.value() + " 已停用，无法执行：" + action);
        }
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 是否为根部门。
     *
     * @return 无上级返回 {@code true}
     */
    public boolean isRoot() {
        return parentId == null;
    }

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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实部门标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof DepartmentCreatedEvent created && created.departmentId() == 0L) {
                domainEvents.set(
                        i,
                        DepartmentCreatedEvent.of(
                                created.tenantId(),
                                created.organizationId(),
                                id,
                                created.parentId()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private static void assertRootConsistency(Long parentId, int level) {
        if (parentId == null && level != 1) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "根部门的层级必须为 1，实际为 " + level);
        }
        if (parentId != null && level < 2) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "非根部门的层级必须大于 1，实际为 " + level);
        }
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("部门尚未持久化，无法产生带标识的领域事件");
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

    public Long getParentId() {
        return parentId;
    }

    public DepartmentPath getPath() {
        return path;
    }

    public int getLevel() {
        return level;
    }

    public DepartmentCode getCode() {
        return code;
    }

    public DepartmentName getName() {
        return name;
    }

    public Long getLeaderEmployeeId() {
        return leaderEmployeeId;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public DepartmentStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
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
