package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 工时明细（独立聚合，<strong>可改可删</strong>）。
 *
 * <p><strong>为什么是独立聚合</strong>（{@code 02-domain-model.md} §1.1）：它是本模块
 * 唯一「按人按天」的数据，是 M13 报表的输入，有自己的权限点（{@code task:worklog}）
 * 与不变式（单日上限 24 小时）。
 *
 * <p><strong>{@code version} 不可省</strong>：工时<strong>可改可删</strong>
 * （与只追加的变更记录相反），因此需要乐观锁。库层
 * {@code ck_task_work_log_version_non_negative} 兜底。
 *
 * <p><strong>{@code workDate <= 今天} 不在本类校验</strong>
 * （{@code 02-domain-model.md} §6.2）：本类无法知道「今天」（需要时钟），
 * 而库层用 {@code CHECK ... CURRENT_DATE} 是<strong>非 IMMUTABLE 表达式</strong>
 * （{@code pg_dump} 恢复时会失败）。因此这条不变式由
 * {@link com.nexora.task.domain.service.TaskWorkLogPolicy} 承担——
 * 它接收 {@code today} 作为参数，保持纯函数。
 *
 * <p><strong>允许同一人同一天同一任务多条</strong>（决策 D24）：
 * 「上午修 A、下午修 B」需要两条；报表按 {@code SUM(hours)} 汇总，不受影响。
 * 库层<strong>刻意不加</strong> {@code UNIQUE (task_id, employee_id, work_date)}。
 *
 * <p><strong>「实际工时」是派生值，不落列</strong>：
 * {@code actualHours(task) = SUM(task_work_log.hours WHERE task_id = task.id)}。
 * 落列就要维护（工时增删改时同步更新），而同步会漏——「漏了」的表现是
 * 「工时数字对不上」，不会报错。
 *
 * @param id         主键，未持久化时为 {@code null}
 * @param tenantId   租户标识
 * @param taskId     所属任务
 * @param employeeId 员工标识（<strong>谁</strong>；必须是本租户在职员工）
 * @param workDate   工作日期（<strong>哪天</strong>；不晚于今天，由策略校验）
 * @param hours      工时（<strong>几小时</strong>，{@code (0, 24]}）
 * @param note       备注，可为 {@code null}，≤ 500
 * @param version    乐观锁版本（加载时的值）
 * @param createdAt  创建时间
 * @param createdBy  创建人账号标识，可为 {@code null}
 * @param updatedAt  更新时间
 * @param updatedBy  更新人账号标识，可为 {@code null}
 */
public record TaskWorkLog(
        Long id,
        long tenantId,
        long taskId,
        long employeeId,
        LocalDate workDate,
        WorkHours hours,
        String note,
        long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 备注最大长度，与库层 {@code task_work_log.note varchar(500)} 一致。 */
    public static final int MAX_NOTE_LENGTH = 500;

    /**
     * 构造工时明细并校验不变式。
     *
     * @throws NexoraException 必填字段缺失、标识非正或备注超长
     */
    public TaskWorkLog {
        Objects.requireNonNull(workDate, "工作日期不能为空");
        Objects.requireNonNull(hours, "工时不能为空");
        if (tenantId <= 0 || taskId <= 0 || employeeId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "工时明细必须归属某个租户、任务与员工：tenantId=" + tenantId
                            + "、taskId=" + taskId + "、employeeId=" + employeeId);
        }
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "工时备注长度不能超过 " + MAX_NOTE_LENGTH + "，实际：" + note.length());
        }
    }

    /**
     * 登记一条工时。
     *
     * @param tenantId   租户标识
     * @param taskId     所属任务
     * @param employeeId 员工标识
     * @param workDate   工作日期
     * @param hours      工时
     * @param note       备注，可为 {@code null}
     * @param createdBy  创建人账号标识，可为 {@code null}
     * @return 新工时明细
     */
    public static TaskWorkLog create(
            long tenantId,
            long taskId,
            long employeeId,
            LocalDate workDate,
            WorkHours hours,
            String note,
            String createdBy) {
        Instant now = Instant.now();
        return new TaskWorkLog(
                null, tenantId, taskId, employeeId, workDate, hours, note, 0L,
                now, createdBy, now, createdBy);
    }

    /**
     * 修改工时（日期 / 小时数 / 备注）。
     *
     * <p><strong>返回的实例已递增 {@code version}</strong>（O-36）。
     * 「谁负责递增」只有这一处定义：方法内自增，调用方直接把它交给仓储即可。
     * 之所以要这么做——调用方（命令服务）会把返回对象直接映射成响应，
     * 若这里沿用旧版本号，响应就会带一个<strong>已经过期的 version</strong>，
     * 拿着它再改一次必然 {@code TASK_VERSION_CONFLICT}（乐观锁冲突），
     * 而那种 409 会让用户以为「有人同时在改」，排查方向完全错位。
     *
     * <p>仓储<strong>不得</strong>再自增：两次自增会让库里的版本跳号，
     * 而响应与库仍不一致（只是这一次变成了「响应比库小 1」）。
     *
     * @param newWorkDate 新工作日期
     * @param newHours    新工时
     * @param newNote     新备注，可为 {@code null}
     * @param operator    操作人账号标识
     * @param now         操作时间
     * @return 变更后的工时明细（{@code version} 已 +1）
     * @throws NexoraException 字段非法
     */
    public TaskWorkLog update(
            LocalDate newWorkDate, WorkHours newHours, String newNote, String operator, Instant now) {
        return new TaskWorkLog(
                id, tenantId, taskId, employeeId, newWorkDate, newHours, newNote, version + 1,
                createdAt, createdBy, now, operator);
    }
}
