package com.nexora.requirement.adapter.output.persistence;

import static com.nexora.requirement.adapter.output.persistence.entity.table.RequirementChangeLogEntityTableDef.REQUIREMENT_CHANGE_LOG_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementChangeLogEntity;
import com.nexora.requirement.adapter.output.persistence.mapper.RequirementChangeLogMapper;
import com.nexora.requirement.domain.model.ChangeSet;
import com.nexora.requirement.domain.model.ChangeType;
import com.nexora.requirement.domain.model.RequirementChangeLog;
import com.nexora.requirement.domain.repository.RequirementChangeLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 需求变更记录仓储实现（MyBatis-Flex）。
 *
 * <p><strong>本类里没有任何 {@code updateByQuery} / {@code deleteByQuery} 调用</strong>
 * ——「只追加、不可变」这条纪律靠「类里没有这些调用」而不是靠注释维持，
 * 与 M05 的 {@code AuditLogRepositoryImpl} 同一做法。
 *
 * <p><strong>{@link #append} 会先构造领域对象再落库</strong>：{@code RequirementChangeLog}
 * 的构造器校验「字段名与变更类型双向蕴含」「{@code as_role} 在允许集合内」
 * 「值长度 ≤ 512」三条规则。若某个写路径绕过了 {@code RequirementAccessPolicy}
 * 而带上 {@code as_role = NONE}，这里会以<strong>清晰的领域错误</strong>暴露，
 * 而不是撞上库层 {@code ck_requirement_change_log_as_role} 后报「约束违反」。
 */
@Repository
public class RequirementChangeLogRepositoryImpl implements RequirementChangeLogRepository {

    private final RequirementChangeLogMapper requirementChangeLogMapper;

    /**
     * 构造仓储实现。
     *
     * @param requirementChangeLogMapper 变更记录 Mapper
     */
    public RequirementChangeLogRepositoryImpl(
            RequirementChangeLogMapper requirementChangeLogMapper) {
        this.requirementChangeLogMapper = requirementChangeLogMapper;
    }

    @Override
    public int append(
            long tenantId,
            long requirementId,
            ChangeSet changeSet,
            String operatorId,
            Long operatorEmployeeId,
            String asRole,
            Instant at) {
        if (changeSet == null || changeSet.isEmpty()) {
            // **必须先判空**：否则每次「打开详情页再保存」都会产生一堆空记录，
            // 而变更记录表是本模块增长最快的表（03-database-design.md §10.1）
            return 0;
        }
        int written = 0;
        for (ChangeSet.FieldChange change : changeSet.changes()) {
            // 分类由 RequirementChangeLog.changeTypeOf 决定（决策 D36 的单一映射点）：
            // 只有 FIELD 携带 field_name，其余三种必须为空
            ChangeType changeType = RequirementChangeLog.changeTypeOf(change.fieldName());
            RequirementChangeLog log = RequirementChangeLog.append(
                    tenantId,
                    requirementId,
                    changeType,
                    changeType.carriesFieldName() ? change.fieldName() : null,
                    change.oldValue(),
                    change.newValue(),
                    operatorId,
                    operatorEmployeeId,
                    asRole,
                    at);
            requirementChangeLogMapper.insert(toEntity(log));
            written++;
        }
        return written;
    }

    @Override
    public PageSlice<RequirementChangeLog> listByRequirement(
            long tenantId, long requirementId, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_CHANGE_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_CHANGE_LOG_ENTITY.REQUIREMENT_ID.eq(requirementId))
                // 最新的在前；id 参与排序是为了给同一 changed_at 的多条记录一个稳定顺序
                .orderBy(REQUIREMENT_CHANGE_LOG_ENTITY.CHANGED_AT.desc(),
                        REQUIREMENT_CHANGE_LOG_ENTITY.ID.desc());
        Page<RequirementChangeLogEntity> page =
                requirementChangeLogMapper.paginate(pageNumber, pageSize, wrapper);
        List<RequirementChangeLog> logs = page.getRecords().stream()
                .map(RequirementChangeLogRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(logs, page.getTotalRow(), pageNumber, pageSize);
    }

    private static RequirementChangeLogEntity toEntity(RequirementChangeLog log) {
        RequirementChangeLogEntity entity = new RequirementChangeLogEntity();
        entity.setId(log.id());
        entity.setTenantId(log.tenantId());
        entity.setRequirementId(log.requirementId());
        entity.setChangeType(log.changeType().name());
        entity.setFieldName(log.fieldName());
        entity.setOldValue(log.oldValue());
        entity.setNewValue(log.newValue());
        entity.setOperatorId(log.operatorId());
        entity.setOperatorEmployeeId(log.operatorEmployeeId());
        entity.setAsRole(log.asRole());
        entity.setChangedAt(log.changedAt());
        return entity;
    }

    private static RequirementChangeLog toDomain(RequirementChangeLogEntity entity) {
        return new RequirementChangeLog(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getRequirementId() == null ? 0L : entity.getRequirementId(),
                ChangeType.valueOf(entity.getChangeType()),
                entity.getFieldName(),
                entity.getOldValue(),
                entity.getNewValue(),
                entity.getOperatorId(),
                entity.getOperatorEmployeeId(),
                entity.getAsRole(),
                entity.getChangedAt());
    }
}
