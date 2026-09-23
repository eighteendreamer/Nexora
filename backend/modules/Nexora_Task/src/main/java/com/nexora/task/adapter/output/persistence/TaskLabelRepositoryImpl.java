package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskLabelEntityTableDef.TASK_LABEL_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.task.adapter.output.persistence.entity.TaskLabelEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskLabelMapper;
import com.nexora.task.domain.model.ReplaceResult;
import com.nexora.task.domain.repository.TaskLabelRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Repository;

/**
 * 任务 ↔ 项目标签关联仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}。
 *
 * <p><strong>标签的定义在 M06</strong>（{@code project.project_label}），
 * M08 只存 {@code label_id}。本仓储<strong>不校验标签是否属于项目</strong>
 * ——那是 {@code TaskLinkPolicy} 的职责（它接收 M06 给出的标签集合），
 * 仓储只负责「存 / 取 / 替换」。
 *
 * <p><strong>为什么不建到 {@code project.project_label} 的外键</strong>（跨模块）：
 * 标签被 M06 删除后本表会留下孤儿行 → <strong>读时容错</strong>
 * （显示「标签已删除」），巡检 SQL 见 {@code 03-database-design.md} §11.3。
 *
 * <p>「整体替换」的算法与 {@link TaskRequirementLinkRepositoryImpl} 相同：
 * 读当前集合 → 算差集 → 删被摘掉的、插新挂上的。
 */
@Repository
public class TaskLabelRepositoryImpl implements TaskLabelRepository {

    private final TaskLabelMapper taskLabelMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskLabelMapper 标签关联 Mapper
     */
    public TaskLabelRepositoryImpl(TaskLabelMapper taskLabelMapper) {
        this.taskLabelMapper = taskLabelMapper;
    }

    @Override
    public List<Long> labelIdsOf(long tenantId, long taskId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_LABEL_ENTITY.TASK_ID.eq(taskId))
                .orderBy(TASK_LABEL_ENTITY.CREATED_AT.asc(), TASK_LABEL_ENTITY.ID.asc());
        return taskLabelMapper.selectListByQuery(wrapper).stream()
                .map(TaskLabelEntity::getLabelId)
                .toList();
    }

    @Override
    public ReplaceResult replace(
            long tenantId, long taskId, List<Long> labelIds, String operator) {
        List<Long> current = labelIdsOf(tenantId, taskId);
        Set<Long> currentSet = new LinkedHashSet<>(current);
        // 入参去重必须在插入前完成：uk_task_label 会拒绝重复行
        Set<Long> targetSet = labelIds == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(labelIds);
        List<Long> removed = current.stream().filter(id -> !targetSet.contains(id)).toList();
        List<Long> added = targetSet.stream().filter(id -> !currentSet.contains(id)).toList();

        if (!removed.isEmpty()) {
            taskLabelMapper.deleteByQuery(QueryWrapper.create()
                    .where(TASK_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                    .and(TASK_LABEL_ENTITY.TASK_ID.eq(taskId))
                    .and(TASK_LABEL_ENTITY.LABEL_ID.in(removed)));
        }
        if (!added.isEmpty()) {
            Instant now = Instant.now();
            List<TaskLabelEntity> rows = new ArrayList<>(added.size());
            for (Long labelId : added) {
                TaskLabelEntity entity = new TaskLabelEntity();
                entity.setTenantId(tenantId);
                entity.setTaskId(taskId);
                entity.setLabelId(labelId);
                entity.setCreatedAt(now);
                entity.setCreatedBy(operator);
                rows.add(entity);
            }
            for (TaskLabelEntity row : rows) {
                taskLabelMapper.insert(row);
            }
        }
        return new ReplaceResult(removed, added);
    }

    @Override
    public List<Long> taskIdsOfLabel(long tenantId, long labelId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_LABEL_ENTITY.LABEL_ID.eq(labelId))
                .orderBy(TASK_LABEL_ENTITY.ID.asc());
        return taskLabelMapper.selectListByQuery(wrapper).stream()
                .map(TaskLabelEntity::getTaskId)
                .toList();
    }
}
