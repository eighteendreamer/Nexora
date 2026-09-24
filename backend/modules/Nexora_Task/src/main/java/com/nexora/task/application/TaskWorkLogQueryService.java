package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.application.query.TaskWorkLogListView;
import com.nexora.task.application.query.TaskWorkLogView;
import com.nexora.task.domain.model.TaskWorkLog;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.infrastructure.TaskSettings;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务工时读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。
 *
 * <p><strong>{@code totalHours} 是服务端算的求和</strong>：前端不需要自己加，
 * 它也是详情接口 {@code actualHours} 的来源（派生值不落列，
 * {@code 02-domain-model.md} §6.4）。因此本类用<strong>两次仓储调用</strong>
 * （分页明细 + 求和）而不是「把本页明细加一遍」——后者算的是
 * 「本页合计」而不是「全部合计」，在分页时是错的。
 */
@Service
public class TaskWorkLogQueryService {

    private final TaskAccessGuard guard;
    private final TaskWorkLogRepository workLogRepository;
    private final TaskSettings settings;

    /**
     * 构造服务。
     *
     * @param guard             任务访问守卫
     * @param workLogRepository 工时仓储
     * @param settings          本模块配置（每页条数上限）
     */
    public TaskWorkLogQueryService(
            TaskAccessGuard guard,
            TaskWorkLogRepository workLogRepository,
            TaskSettings settings) {
        this.guard = guard;
        this.workLogRepository = workLogRepository;
        this.settings = settings;
    }

    /**
     * 工时明细列表（含全部合计）。
     *
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 工时列表读模型
     * @throws NexoraException 项目模块不可用（503）／任务不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public TaskWorkLogListView list(long taskId, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTask(taskId);
        TaskPaging.requirePage(pageNumber, pageSize, settings.listPageSizeMax(tenantId));

        PageSlice<TaskWorkLog> slice =
                workLogRepository.listByTask(tenantId, taskId, pageNumber, pageSize);
        List<TaskWorkLogView> views = new ArrayList<>(slice.items().size());
        for (TaskWorkLog workLog : slice.items()) {
            views.add(toView(workLog));
        }
        BigDecimal totalHours = workLogRepository.sumByTask(tenantId, taskId);
        return new TaskWorkLogListView(views, slice.total(), totalHours);
    }

    /**
     * 工时视图（供命令服务复用，保证两处形状一致）。
     *
     * @param workLog 工时明细
     * @return 工时视图
     */
    static TaskWorkLogView toView(TaskWorkLog workLog) {
        return new TaskWorkLogView(
                workLog.id(),
                workLog.employeeId(),
                workLog.workDate(),
                workLog.hours().value(),
                workLog.note(),
                workLog.createdAt(),
                workLog.version());
    }
}
