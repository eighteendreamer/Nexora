package com.nexora.task.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.task.application.query.TaskChangeLogView;
import com.nexora.task.domain.model.TaskChangeLog;
import com.nexora.task.domain.repository.TaskChangeLogRepository;
import com.nexora.task.infrastructure.TaskSettings;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务变更记录读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。写入口在
 * {@link TaskWriteSupport#appendChangeLog}——它是本模块唯一写变更记录的地方
 * （「同一规则只能有一个可信实现」）。
 *
 * <p><strong>受任务可见性约束</strong>：看不见任务 → 看不见它的变更记录。
 * 因此入口先走 {@code requireVisibleTask}（M06 不可用 → 503，不可见 → 404），
 * 而不是「查不到就返回空列表」——后者会让「这条任务不归你」与
 * 「这条任务没有任何变更」无法区分。
 *
 * <p><strong>{@code changeType} 筛选当前不支持</strong>：仓储的
 * {@code listByTask} 没有该维度，而<strong>在内存里过滤一页数据</strong>
 * 会让 {@code total} 与条目数不一致（{@code total} 是未过滤的总数）——
 * 「筛了但没筛干净」比「明确不支持」更难排查。因此提供该参数时显式拒绝（400），
 * 与 M07 的 {@code RequirementChangeLogQueryService} 同一取舍。
 *
 * <p><strong>{@code oldValue} / {@code newValue} 的内容禁令</strong>
 * （{@code 02-domain-model.md} §7.3）：<strong>不含任务描述正文、评论正文、
 * 自定义字段值、{@code storageKey}</strong>。因此前端不能靠变更记录
 * 「还原历史版本」——这是刻意的（长文本与敏感值不进变更记录）。
 */
@Service
public class TaskChangeLogQueryService {

    private final TaskAccessGuard guard;
    private final TaskChangeLogRepository changeLogRepository;
    private final TaskSettings settings;

    /**
     * 构造服务。
     *
     * @param guard               任务访问守卫
     * @param changeLogRepository 变更记录仓储
     * @param settings            本模块配置（每页条数上限）
     */
    public TaskChangeLogQueryService(
            TaskAccessGuard guard,
            TaskChangeLogRepository changeLogRepository,
            TaskSettings settings) {
        this.guard = guard;
        this.changeLogRepository = changeLogRepository;
        this.settings = settings;
    }

    /**
     * 变更记录分页（最新的在前，固定 {@code changed_at DESC, id DESC}）。
     *
     * @param taskId     任务标识
     * @param changeType 变更分类筛选（当前不支持），可为 {@code null}
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限来自配置）
     * @return 变更记录分页
     * @throws NexoraException 项目模块不可用（503）／任务不可见（404）／
     *                         {@code changeType} 不受支持或分页参数越界（400）
     */
    @Transactional(readOnly = true)
    public PageSlice<TaskChangeLogView> changeLogs(
            long taskId, String changeType, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTask(taskId);
        if (changeType != null && !changeType.isBlank()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录暂不支持按 changeType 筛选（仓储接口没有该维度），"
                            + "请拉取全部分页后在前端过滤");
        }
        TaskPaging.requirePage(pageNumber, pageSize, settings.listPageSizeMax(tenantId));

        PageSlice<TaskChangeLog> slice =
                changeLogRepository.listByTask(tenantId, taskId, pageNumber, pageSize);
        List<TaskChangeLogView> views = new ArrayList<>(slice.items().size());
        for (TaskChangeLog log : slice.items()) {
            views.add(new TaskChangeLogView(
                    log.id(),
                    log.changeType().name(),
                    log.fieldName(),
                    log.oldValue(),
                    log.newValue(),
                    log.operatorId(),
                    log.operatorEmployeeId(),
                    log.asRole().name(),
                    log.changedAt()));
        }
        return new PageSlice<>(views, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }
}
