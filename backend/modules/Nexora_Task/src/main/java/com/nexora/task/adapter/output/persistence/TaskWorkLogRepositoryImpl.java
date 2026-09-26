package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskWorkLogEntityTableDef.TASK_WORK_LOG_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.adapter.output.persistence.entity.TaskWorkLogEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskWorkLogMapper;
import com.nexora.task.domain.model.TaskWorkLog;
import com.nexora.task.domain.model.WorkHours;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 工时明细仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}。
 *
 * <p><strong>工时<strong>可改可删</strong></strong>（与只追加的变更记录相反），
 * 因此有 {@link #update} / {@link #delete} 与乐观锁。
 *
 * <p><strong>{@link #sumByTask} 是派生值，不落列</strong>：落列就要维护
 * （工时增删改时同步更新），而同步会漏——「漏了」的表现是「工时数字对不上」，
 * 不会报错。派生值用查询算，永远一致。{@code SUM} 在零行时返回 {@code NULL}，
 * 因此这里把 {@code null} 归一到 {@code BigDecimal.ZERO}——否则调用方要自己判空，
 * 而「忘了判空」会以 NPE 的形式出现在一个只读接口上。
 */
@Repository
public class TaskWorkLogRepositoryImpl implements TaskWorkLogRepository {

    private final TaskWorkLogMapper taskWorkLogMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskWorkLogMapper 工时 Mapper
     */
    public TaskWorkLogRepositoryImpl(TaskWorkLogMapper taskWorkLogMapper) {
        this.taskWorkLogMapper = taskWorkLogMapper;
    }

    @Override
    public TaskWorkLog insert(TaskWorkLog workLog) {
        TaskWorkLogEntity entity = toEntity(workLog);
        taskWorkLogMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public boolean update(TaskWorkLog workLog, long expectedVersion) {
        if (workLog.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的工时行，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带工时标识（id 不能为空）");
        }
        TaskWorkLogEntity entity = toEntity(workLog);
        // 版本由领域对象负责递增（TaskWorkLog.update），仓储只负责把新版本写下去。
        // O-36：这里原本是 entity.setVersion(expectedVersion + 1)，与
        // TaskWorkLog.update 的「沿用旧版本」叠在一起，导致
        // 「库里的 version 是 1、接口响应里的是 0」。递增只能有一处定义。
        entity.setVersion(workLog.version());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_WORK_LOG_ENTITY.ID.eq(workLog.id()))
                .and(TASK_WORK_LOG_ENTITY.TENANT_ID.eq(workLog.tenantId()))
                .and(TASK_WORK_LOG_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：note 允许被清空（传 null 表示清空备注）
        return taskWorkLogMapper.updateByQuery(entity, false, wrapper) > 0;
    }

    @Override
    public int delete(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_WORK_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_WORK_LOG_ENTITY.ID.eq(id));
        return taskWorkLogMapper.deleteByQuery(wrapper);
    }

    @Override
    public Optional<TaskWorkLog> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_WORK_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_WORK_LOG_ENTITY.ID.eq(id));
        return Optional.ofNullable(taskWorkLogMapper.selectOneByQuery(wrapper))
                .map(TaskWorkLogRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<TaskWorkLog> listByTask(
            long tenantId, long taskId, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_WORK_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_WORK_LOG_ENTITY.TASK_ID.eq(taskId))
                // 最近的工时在前；id 参与排序是为了给同一 work_date 的多条一个稳定顺序
                .orderBy(TASK_WORK_LOG_ENTITY.WORK_DATE.desc(),
                        TASK_WORK_LOG_ENTITY.ID.desc());
        // paginate 的 count 查询会自动去掉 ORDER BY（MyBatis-Flex 默认开启
        // optimizeCountQuery），因此这里带排序是安全的
        Page<TaskWorkLogEntity> page =
                taskWorkLogMapper.paginate(pageNumber, pageSize, wrapper);
        List<TaskWorkLog> items = page.getRecords().stream()
                .map(TaskWorkLogRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(items, page.getTotalRow(), pageNumber, pageSize);
    }

    @Override
    public BigDecimal sumByTask(long tenantId, long taskId) {
        // SUM 只对 hours 一列聚合；不带 ORDER BY（聚合查询没有排序的意义）
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.sum(TASK_WORK_LOG_ENTITY.HOURS))
                .where(TASK_WORK_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_WORK_LOG_ENTITY.TASK_ID.eq(taskId));
        BigDecimal sum = taskWorkLogMapper.selectObjectByQueryAs(wrapper, BigDecimal.class);
        // 零行时 SUM 返回 NULL——归一到 0，否则调用方要自己判空
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private static TaskWorkLogEntity toEntity(TaskWorkLog workLog) {
        TaskWorkLogEntity entity = new TaskWorkLogEntity();
        entity.setId(workLog.id());
        entity.setTenantId(workLog.tenantId());
        entity.setTaskId(workLog.taskId());
        entity.setEmployeeId(workLog.employeeId());
        entity.setWorkDate(workLog.workDate());
        entity.setHours(workLog.hours().value());
        entity.setNote(workLog.note());
        entity.setVersion(workLog.version());
        entity.setCreatedAt(workLog.createdAt());
        entity.setCreatedBy(workLog.createdBy());
        entity.setUpdatedAt(workLog.updatedAt());
        entity.setUpdatedBy(workLog.updatedBy());
        return entity;
    }

    private static TaskWorkLog toDomain(TaskWorkLogEntity entity) {
        return new TaskWorkLog(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTaskId() == null ? 0L : entity.getTaskId(),
                entity.getEmployeeId() == null ? 0L : entity.getEmployeeId(),
                entity.getWorkDate(),
                new WorkHours(entity.getHours()),
                entity.getNote(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
