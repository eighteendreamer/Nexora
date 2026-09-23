package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskChangeLogEntityTableDef.TASK_CHANGE_LOG_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.adapter.output.persistence.entity.TaskChangeLogEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskChangeLogMapper;
import com.nexora.task.domain.model.AsRole;
import com.nexora.task.domain.model.ChangeSet;
import com.nexora.task.domain.model.ChangeType;
import com.nexora.task.domain.model.TaskChangeLog;
import com.nexora.task.domain.repository.TaskChangeLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 任务变更记录仓储实现（MyBatis-Flex）。
 *
 * <p><strong>本类里没有任何 {@code updateByQuery} / {@code deleteByQuery} 调用</strong>
 * ——「只追加、不可变」这条纪律靠「类里没有这些调用」而不是靠注释维持，
 * 与 M05 的 {@code AuditLogRepositoryImpl}、M07 的
 * {@code RequirementChangeLogRepositoryImpl} 同一做法。
 *
 * <p><strong>{@link #append} 会先构造领域对象再落库</strong>：{@code TaskChangeLog}
 * 的构造器校验「字段名与变更类型双向蕴含」「身份名非空」「值长度 ≤ 512」三条规则。
 * 若某个写路径绕过了 {@code TaskAccessPolicy} 而带上非法身份名，这里会以
 * <strong>清晰的领域错误</strong>暴露，而不是撞上库层
 * {@code ck_task_change_log_as_role} 后报「约束违反」。
 */
@Repository
public class TaskChangeLogRepositoryImpl implements TaskChangeLogRepository {

    private final TaskChangeLogMapper taskChangeLogMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskChangeLogMapper 变更记录 Mapper
     */
    public TaskChangeLogRepositoryImpl(TaskChangeLogMapper taskChangeLogMapper) {
        this.taskChangeLogMapper = taskChangeLogMapper;
    }

    @Override
    public int append(
            long tenantId,
            long taskId,
            ChangeSet changeSet,
            String operatorId,
            Long operatorEmployeeId,
            AsRole asRole,
            Instant at) {
        if (changeSet == null || changeSet.isEmpty()) {
            // **必须先判空**：否则每次「打开详情页再保存」都会产生一堆空记录，
            // 而变更记录表是本模块增长最快的表（03-database-design.md §10.2）
            return 0;
        }
        int written = 0;
        for (ChangeSet.FieldChange change : changeSet.changes()) {
            // 分类由 TaskChangeLog.changeTypeOf 决定（单一映射点）：
            // 只有 FIELD 携带 field_name，其余三种必须为空
            ChangeType changeType = TaskChangeLog.changeTypeOf(change.fieldName());
            TaskChangeLog log = TaskChangeLog.append(
                    tenantId,
                    taskId,
                    changeType,
                    changeType.carriesFieldName() ? change.fieldName() : null,
                    change.oldValue(),
                    change.newValue(),
                    operatorId,
                    operatorEmployeeId,
                    asRole,
                    at);
            taskChangeLogMapper.insert(toEntity(log));
            written++;
        }
        return written;
    }

    @Override
    public PageSlice<TaskChangeLog> listByTask(
            long tenantId, long taskId, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_CHANGE_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_CHANGE_LOG_ENTITY.TASK_ID.eq(taskId))
                // 最新的在前；id 参与排序是为了给同一 changed_at 的多条记录一个稳定顺序
                .orderBy(TASK_CHANGE_LOG_ENTITY.CHANGED_AT.desc(),
                        TASK_CHANGE_LOG_ENTITY.ID.desc());
        Page<TaskChangeLogEntity> page =
                taskChangeLogMapper.paginate(pageNumber, pageSize, wrapper);
        List<TaskChangeLog> logs = page.getRecords().stream()
                .map(TaskChangeLogRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(logs, page.getTotalRow(), pageNumber, pageSize);
    }

    private static TaskChangeLogEntity toEntity(TaskChangeLog log) {
        TaskChangeLogEntity entity = new TaskChangeLogEntity();
        entity.setId(log.id());
        entity.setTenantId(log.tenantId());
        entity.setTaskId(log.taskId());
        entity.setChangeType(log.changeType().name());
        entity.setFieldName(log.fieldName());
        entity.setOldValue(log.oldValue());
        entity.setNewValue(log.newValue());
        entity.setOperatorId(log.operatorId());
        entity.setOperatorEmployeeId(log.operatorEmployeeId());
        entity.setAsRole(log.asRole().name());
        entity.setChangedAt(log.changedAt());
        return entity;
    }

    private static TaskChangeLog toDomain(TaskChangeLogEntity entity) {
        return new TaskChangeLog(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTaskId() == null ? 0L : entity.getTaskId(),
                ChangeType.valueOf(entity.getChangeType()),
                entity.getFieldName(),
                entity.getOldValue(),
                entity.getNewValue(),
                entity.getOperatorId(),
                entity.getOperatorEmployeeId(),
                AsRole.valueOf(entity.getAsRole()),
                entity.getChangedAt());
    }
}
