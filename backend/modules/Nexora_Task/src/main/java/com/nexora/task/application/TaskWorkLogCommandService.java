package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.AddTaskWorkLogCommand;
import com.nexora.task.application.command.DeleteTaskWorkLogCommand;
import com.nexora.task.application.command.UpdateTaskWorkLogCommand;
import com.nexora.task.application.query.TaskWorkLogView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskWorkLogRecordedEvent;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskWorkLog;
import com.nexora.task.domain.model.WorkHours;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.domain.service.TaskWorkLogPolicy;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务工时写用例：登记 / 修改 / 删除。
 *
 * <p>对应 {@code 04-api-contract.md} §9.1 / §9.3。
 *
 * <p><strong>{@code employeeId} 允许不是当前用户</strong>：组长可以代记下属工时
 * （权限点是 {@code task:worklog}，不是「只能记自己的」）。代记是真实需求，
 * 而「只能记自己的」会让每个组长都要有一个下属的账号。
 *
 * <p><strong>三条不变式全部在领域层</strong>（{@link TaskWorkLogPolicy} 是唯一实现）：
 * 单条工时上限、日期不晚于今天、登记人是本租户在职员工。
 * 本类只负责「把跨模块的在职状态查出来」并「把失败翻译成异常」。
 * 「今天」由本类取（{@code LocalDate.now()}）——策略保持纯函数才能穷举测试。
 */
@Service
public class TaskWorkLogCommandService {

    private final TaskAccessGuard guard;
    private final TaskWorkLogRepository workLogRepository;
    private final TaskWriteSupport writeSupport;
    private final TaskWorkLogPolicy workLogPolicy;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               任务访问守卫
     * @param workLogRepository   工时仓储
     * @param writeSupport        写用例公共动作
     * @param workLogPolicy       工时策略（三条不变式的唯一实现）
     * @param organizationAdapter M02 适配器（登记人在职校验）
     */
    public TaskWorkLogCommandService(
            TaskAccessGuard guard,
            TaskWorkLogRepository workLogRepository,
            TaskWriteSupport writeSupport,
            TaskWorkLogPolicy workLogPolicy,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.workLogRepository = workLogRepository;
        this.writeSupport = writeSupport;
        this.workLogPolicy = workLogPolicy;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 登记工时。
     *
     * @param taskId  任务标识
     * @param command 登记命令
     * @return 工时视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         登记人不存在或已离职（404）／工时或日期非法（400）
     */
    @Transactional
    public TaskWorkLogView add(long taskId, AddTaskWorkLogCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();

        if (command.employeeId() == null) {
            throw new NexoraException(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND, "工时登记人不能为空");
        }
        long employeeId = command.employeeId();
        // ⚠️ 必须走写路径的 requireEmployee（组织模块不可用 / 调用失败 → 503）。
        //    原来用 findEmployeeQuietly(...).orElse(false)：那是**读**路径的失败方向，
        //    「组织模块读不到」被翻译成「工时登记人不存在」（404），
        //    用户会去改一个本来正确的 employeeId。
        //    「查到了但已离职」仍是 404（由 TaskWorkLogPolicy 判），两者不能混。
        boolean active = organizationAdapter.requireEmployee(tenantId, employeeId)
                .map(employee -> !organizationAdapter.isResigned(employee))
                .orElse(false);
        workLogPolicy.requireActiveEmployee(active, employeeId);

        WorkHours hours = new WorkHours(command.hours());
        LocalDate workDate = command.workDate();
        workLogPolicy.requireValid(hours, workDate, LocalDate.now());

        TaskWorkLog saved = workLogRepository.insert(TaskWorkLog.create(
                tenantId, taskId, employeeId, workDate, hours, command.note(), guard.operator()));
        writeSupport.publish(List.of(new TaskWorkLogRecordedEvent(
                tenantId, task.id(), task.projectId(), employeeId, workDate,
                hours.value(), Instant.now())));
        writeSupport.audit(taskId, "task.worklog.add", false,
                "asRole=" + access.auditRole()
                        + "; workLogId=" + saved.id()
                        + "; employeeId=" + employeeId
                        + "; workDate=" + workDate);
        return TaskWorkLogQueryService.toView(saved);
    }

    /**
     * 修改工时（日期 / 小时数 / 备注）。
     *
     * @param taskId    任务标识
     * @param workLogId 工时标识
     * @param command   修改命令
     * @return 修改后的工时视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         工时不存在或不属于该任务（404）／版本缺失或冲突（400/409）／
     *                         工时或日期非法（400）
     */
    @Transactional
    public TaskWorkLogView update(
            long taskId, long workLogId, UpdateTaskWorkLogCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);

        TaskWorkLog workLog = requireWorkLog(tenantId, taskId, workLogId);
        requireVersion(workLog, command.version());

        WorkHours hours = new WorkHours(command.hours());
        LocalDate workDate = command.workDate();
        workLogPolicy.requireValid(hours, workDate, LocalDate.now());

        TaskWorkLog updated =
                workLog.update(workDate, hours, command.note(), guard.operator(), Instant.now());
        if (!workLogRepository.update(updated, command.version())) {
            throw writeSupport.concurrent();
        }
        writeSupport.audit(taskId, "task.worklog.update", false,
                "asRole=" + access.auditRole()
                        + "; workLogId=" + workLogId
                        + "; workDate=" + workDate);
        return TaskWorkLogQueryService.toView(updated);
    }

    /**
     * 删除工时（<strong>高危</strong>，需二次确认）。
     *
     * @param taskId    任务标识
     * @param workLogId 工时标识
     * @param command   删除命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未二次确认（428）／工时不存在或不属于该任务（404）
     */
    @Transactional
    public void delete(long taskId, long workLogId, DeleteTaskWorkLogCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        CommandSupport.requireConfirmed(command.confirmed(), "删除工时");

        requireWorkLog(tenantId, taskId, workLogId);
        if (workLogRepository.delete(tenantId, workLogId) == 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_WORK_LOG_NOT_FOUND, "工时记录不存在：" + workLogId);
        }
        writeSupport.audit(taskId, "task.worklog.delete", true,
                "asRole=" + access.auditRole() + "; workLogId=" + workLogId);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 按 (tenantId, id) 加载工时并断言它属于该任务。
     *
     * @param tenantId  租户标识
     * @param taskId    任务标识
     * @param workLogId 工时标识
     * @return 工时明细
     * @throws NexoraException 工时不存在或不属于该任务（404）
     */
    private TaskWorkLog requireWorkLog(long tenantId, long taskId, long workLogId) {
        return workLogRepository.findById(tenantId, workLogId)
                .filter(found -> found.taskId() == taskId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_WORK_LOG_NOT_FOUND,
                        "工时记录不存在或不属于该任务：" + workLogId));
    }

    /**
     * 校验工时的乐观锁版本。
     *
     * @param workLog 工时明细
     * @param version 请求携带的版本
     * @throws NexoraException 缺失（400）／不匹配（409）
     */
    private void requireVersion(TaskWorkLog workLog, Long version) {
        if (version == null) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERSION_MISSING, "写请求必须携带版本号（乐观锁）");
        }
        if (workLog.version() != version) {
            throw writeSupport.concurrent();
        }
    }
}
