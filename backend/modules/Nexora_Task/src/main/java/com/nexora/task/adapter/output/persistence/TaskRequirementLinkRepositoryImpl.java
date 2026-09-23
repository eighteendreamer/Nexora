package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskRequirementLinkEntityTableDef.TASK_REQUIREMENT_LINK_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.task.adapter.output.persistence.entity.TaskRequirementLinkEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskRequirementLinkMapper;
import com.nexora.task.domain.model.ReplaceResult;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Repository;

/**
 * 任务 ↔ 需求关联仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}。
 *
 * <p><strong>「整体替换」的算法</strong>：先读当前集合，再算两个差集，
 * 然后删「被摘掉的」、插「新挂上的」。保留首次挂上的时间与人
 * （{@code created_at} / {@code created_by}）——关联是「挂上 / 摘掉」，
 * 没有「修改」这个动作。
 *
 * <p><strong>差集用 {@link LinkedHashSet} 计算</strong>：入参可能有重复
 * （客户端传了两次同一个 id），而库层 {@code uk_task_requirement_link} 会拒绝
 * 重复行——去重必须在插入前完成。用 {@code LinkedHashSet} 而不是 {@code HashSet}
 * 是为了让差集的顺序稳定（事件载荷与变更记录的可读性都受益）。
 *
 * <p><strong>id 列表查询走实体再映射</strong>：这两个表的行数很小
 * （单任务最多 20 条关联），因此不需要为「只取一列」单独做投影——
 * 用实体列表映射到 id 更直观，也避免依赖「单列结果映射到标量」这一行为。
 */
@Repository
public class TaskRequirementLinkRepositoryImpl implements TaskRequirementLinkRepository {

    private final TaskRequirementLinkMapper taskRequirementLinkMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskRequirementLinkMapper 关联 Mapper
     */
    public TaskRequirementLinkRepositoryImpl(
            TaskRequirementLinkMapper taskRequirementLinkMapper) {
        this.taskRequirementLinkMapper = taskRequirementLinkMapper;
    }

    @Override
    public List<Long> requirementIdsOf(long tenantId, long taskId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_REQUIREMENT_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_REQUIREMENT_LINK_ENTITY.TASK_ID.eq(taskId))
                // 按挂载时间升序：与变更记录、事件载荷里的顺序一致
                .orderBy(TASK_REQUIREMENT_LINK_ENTITY.CREATED_AT.asc(),
                        TASK_REQUIREMENT_LINK_ENTITY.ID.asc());
        return taskRequirementLinkMapper.selectListByQuery(wrapper).stream()
                .map(TaskRequirementLinkEntity::getRequirementId)
                .toList();
    }

    @Override
    public ReplaceResult replace(
            long tenantId, long taskId, List<Long> requirementIds, String operator) {
        List<Long> current = requirementIdsOf(tenantId, taskId);
        Set<Long> currentSet = new LinkedHashSet<>(current);
        Set<Long> targetSet = requirementIds == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(requirementIds);
        // 差集：removed = 当前 − 目标；added = 目标 − 当前。
        // 顺序取自 current / targetSet，因此是稳定的
        List<Long> removed = current.stream().filter(id -> !targetSet.contains(id)).toList();
        List<Long> added = targetSet.stream().filter(id -> !currentSet.contains(id)).toList();

        if (!removed.isEmpty()) {
            taskRequirementLinkMapper.deleteByQuery(QueryWrapper.create()
                    .where(TASK_REQUIREMENT_LINK_ENTITY.TENANT_ID.eq(tenantId))
                    .and(TASK_REQUIREMENT_LINK_ENTITY.TASK_ID.eq(taskId))
                    .and(TASK_REQUIREMENT_LINK_ENTITY.REQUIREMENT_ID.in(removed)));
        }
        if (!added.isEmpty()) {
            Instant now = Instant.now();
            List<TaskRequirementLinkEntity> rows = new ArrayList<>(added.size());
            for (Long requirementId : added) {
                TaskRequirementLinkEntity entity = new TaskRequirementLinkEntity();
                entity.setTenantId(tenantId);
                entity.setTaskId(taskId);
                entity.setRequirementId(requirementId);
                entity.setCreatedAt(now);
                entity.setCreatedBy(operator);
                rows.add(entity);
            }
            // 逐条 insert：需要拿到各自生成的 id，且行数很小
            for (TaskRequirementLinkEntity row : rows) {
                taskRequirementLinkMapper.insert(row);
            }
        }
        return new ReplaceResult(removed, added);
    }

    @Override
    public List<Long> taskIdsOfRequirement(long tenantId, long requirementId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_REQUIREMENT_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_REQUIREMENT_LINK_ENTITY.REQUIREMENT_ID.eq(requirementId))
                .orderBy(TASK_REQUIREMENT_LINK_ENTITY.ID.asc());
        return taskRequirementLinkMapper.selectListByQuery(wrapper).stream()
                .map(TaskRequirementLinkEntity::getTaskId)
                .toList();
    }
}
