package com.nexora.task.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.WorkHours;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 工时规则的<strong>唯一实现</strong>（上限 / 未来日期 / 员工在职）。
 *
 * <p><strong>三条不变式</strong>（{@code 02-domain-model.md} §6.2）：
 *
 * <table border="1">
 *   <caption>工时不变式与强制位置</caption>
 *   <tr><th>#</th><th>不变式</th><th>强制在哪</th><th>为什么</th></tr>
 *   <tr><td>1</td><td>{@code hours ∈ (0, 24]}</td>
 *       <td>{@link WorkHours} 值对象 + 库层 {@code CHECK}</td>
 *       <td>一天只有 24 小时</td></tr>
 *   <tr><td>2</td><td>{@code workDate <= 今天}</td>
 *       <td><strong>本类</strong></td>
 *       <td>CHECK 里的 {@code CURRENT_DATE} 是<strong>非 IMMUTABLE</strong> 表达式，
 *           {@code pg_dump} 恢复时会失败或产生不一致数据
 *           （{@code 03-database-design.md} §5.3 的 Q10）</td></tr>
 *   <tr><td>3</td><td>{@code employeeId} 是本租户在职员工</td>
 *       <td>本类（在职状态由调用方传入）</td>
 *       <td>跨模块（M02）</td></tr>
 * </table>
 *
 * <p><strong>为什么 {@code today} 由调用方传入而不是本类取 {@code LocalDate.now()}</strong>：
 * 本类必须是<strong>纯函数</strong>——可穷举测试的前提是纯函数
 * （{@code 02-domain-model.md} §10 的「七个服务的共同特征」）。
 * 取「今天」是一次 IO 语义（依赖时钟），把它留在应用层，
 * 领域层就能用固定的 {@code today} 做确定性断言。
 *
 * <p><strong>配置项 {@code nexora.task.worklog.max-hours-per-entry}（默认 24）</strong>
 * 与库层 {@code ck_task_work_log_hours} <strong>耦合</strong>：CHECK 是写死的 24，
 * 因此配置<strong>只能更严</strong>（≤ 24）。配置写大而库层不认时，失败会发生在
 * <strong>插入时</strong>（一个数据库异常），而不是在这里（一个 400）。
 */
public class TaskWorkLogPolicy {

    /** 默认单条工时上限（与库层 {@code ck_task_work_log_hours} 一致）。 */
    public static final BigDecimal DEFAULT_MAX_HOURS_PER_ENTRY = new BigDecimal("24");

    private final BigDecimal maxHoursPerEntry;

    /**
     * 用配置值构造策略。
     *
     * @param maxHoursPerEntry 单条工时上限（必须 ∈ {@code (0, 24]}）
     */
    public TaskWorkLogPolicy(BigDecimal maxHoursPerEntry) {
        Objects.requireNonNull(maxHoursPerEntry, "单条工时上限不能为空");
        if (maxHoursPerEntry.compareTo(BigDecimal.ZERO) <= 0
                || maxHoursPerEntry.compareTo(DEFAULT_MAX_HOURS_PER_ENTRY) > 0) {
            throw new IllegalArgumentException(
                    "单条工时上限必须在 (0, 24] 之间（库层 CHECK 写死 24，配置只能更严）："
                            + maxHoursPerEntry);
        }
        this.maxHoursPerEntry = maxHoursPerEntry;
    }

    /**
     * 默认构造（{@code maxHoursPerEntry = 24}）。
     */
    public TaskWorkLogPolicy() {
        this(DEFAULT_MAX_HOURS_PER_ENTRY);
    }

    /**
     * 校验工时与日期。
     *
     * @param hours    工时（值对象已保证 {@code (0, 24]}）
     * @param workDate 工作日期
     * @param today    今天（由调用方传入，保持纯函数）
     * @throws NexoraException 工时超过配置上限，或日期晚于今天
     */
    public void requireValid(WorkHours hours, LocalDate workDate, LocalDate today) {
        Objects.requireNonNull(hours, "工时不能为空");
        Objects.requireNonNull(workDate, "工作日期不能为空");
        Objects.requireNonNull(today, "今天不能为空");
        if (hours.value().compareTo(maxHoursPerEntry) > 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_WORK_LOG_HOURS_INVALID,
                    "单条工时不能超过 " + maxHoursPerEntry + " 小时，实际：" + hours.value());
        }
        if (workDate.isAfter(today)) {
            // 这条只能在领域层：库层用 CURRENT_DATE 会破坏 pg_dump 的可重现性
            throw new NexoraException(
                    TaskErrorCode.TASK_WORK_LOG_DATE_IN_FUTURE,
                    "工时日期不能晚于今天（" + today + "），实际：" + workDate);
        }
    }

    /**
     * 校验员工在职。
     *
     * @param employeeActive 员工是否在职（由 M02 的 Facade 给出）
     * @param employeeId     员工标识（供错误信息）
     * @throws NexoraException 员工不在职
     */
    public void requireActiveEmployee(boolean employeeActive, long employeeId) {
        if (!employeeActive) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND,
                    "工时登记人必须是本租户在职员工：employeeId=" + employeeId);
        }
    }

    /**
     * 单条工时上限。
     *
     * @return 上限
     */
    public BigDecimal maxHoursPerEntry() {
        return maxHoursPerEntry;
    }
}
