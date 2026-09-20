package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目迭代（聚合根：时间盒）。
 *
 * <pre>
 * PLANNED ──▶ ACTIVE ──▶ COMPLETED
 *    ▲           │
 *    └───────────┘   （ACTIVE 可回退为 PLANNED，仅当尚未关闭）
 * </pre>
 *
 * <p><strong>「同一项目同时只有一个 {@code ACTIVE} 迭代」不由本聚合保证</strong>：
 * 它是跨行约束，用库层的部分唯一索引 {@code uk_project_cycle_active} 强制。
 * 应用层「先查后写」在并发下会漏——两个请求同时查到「当前 0 个 ACTIVE」，
 * 于是各自激活一个，产生两个 {@code ACTIVE} 迭代且<strong>不报错</strong>。
 * 库层索引的失败会明确映射为 {@code PROJECT_CYCLE_STATE_INVALID}（409）。
 *
 * <p><strong>迭代时间不要求不重叠</strong>（决策 D26）：真实团队会并行多个时间盒
 * （如「冲刺」与「维护窗口」）。「禁止重叠」是产品偏好而非领域规则，
 * 因此不用 {@code EXCLUDE USING gist} 强制，只在界面上提示。
 *
 * <p><strong>关闭迭代不搬运未完成任务</strong>（决策 D27）：那需要读 M08 的数据
 * （依赖方向禁止）、需要猜测「哪个是下一个迭代」，且是一次不可见的批量数据变更
 * ——一次点击改了上百条任务，用户很难察觉与回滚。
 *
 * @param id        主键，未持久化时为 {@code null}
 * @param tenantId  租户标识
 * @param projectId 所属项目
 * @param name      迭代名，长度 ≤ 128
 * @param goal      迭代目标，可为 {@code null}，长度 ≤ 2000
 * @param status    迭代状态
 * @param dateRange 时间盒（起止都必填）
 * @param closedAt  关闭时间；{@code status = COMPLETED} 时必有
 * @param createdAt 创建时间
 * @param createdBy 创建人
 * @param updatedAt 更新时间
 * @param updatedBy 更新人
 */
public record ProjectCycle(
        Long id,
        long tenantId,
        long projectId,
        String name,
        String goal,
        CycleStatus status,
        DateRange dateRange,
        Instant closedAt,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 迭代名最大长度，与库层 {@code project_cycle.name varchar(128)} 一致。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 迭代目标最大长度，与库层 {@code project_cycle.goal varchar(2000)} 一致。 */
    public static final int MAX_GOAL_LENGTH = 2000;

    /**
     * 构造迭代并校验不变式。
     *
     * @throws NexoraException 名称为空或超长、目标超长，或状态与关闭时间不一致
     */
    public ProjectCycle {
        Objects.requireNonNull(status, "迭代状态不能为空");
        Objects.requireNonNull(dateRange, "迭代时间盒不能为空");
        assertName(name);
        if (goal != null && goal.length() > MAX_GOAL_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "迭代目标长度不能超过 " + MAX_GOAL_LENGTH + "，实际：" + goal.length());
        }
        if ((status == CycleStatus.COMPLETED) != (closedAt != null)) {
            // 与库层 ck_project_cycle_closed_consistency 同一语义
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "迭代状态与关闭时间必须同时成立或同时不成立，当前 status=" + status
                            + "、closedAt=" + closedAt);
        }
    }

    /**
     * 新建迭代（{@code PLANNED}）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param name      迭代名
     * @param goal      迭代目标，可为 {@code null}
     * @param dateRange 时间盒
     * @param operator  操作人
     * @return 新迭代
     */
    public static ProjectCycle plan(
            long tenantId,
            long projectId,
            String name,
            String goal,
            DateRange dateRange,
            String operator) {
        Instant now = Instant.now();
        return new ProjectCycle(
                null, tenantId, projectId, name, goal, CycleStatus.PLANNED, dateRange,
                null, now, operator, now, operator);
    }

    /**
     * 激活迭代（{@code PLANNED → ACTIVE}）。
     *
     * <p>「同项目已有 {@code ACTIVE} 迭代」由库层部分唯一索引拒绝，应用层把它
     * 映射为 {@code PROJECT_CYCLE_STATE_INVALID}。
     *
     * @param operator 操作人
     * @return 激活后的迭代
     * @throws NexoraException 当前状态不是 {@code PLANNED}
     */
    public ProjectCycle activate(String operator) {
        requireStatus(CycleStatus.PLANNED, "激活");
        return withStatus(CycleStatus.ACTIVE, null, operator);
    }

    /**
     * 关闭迭代（{@code ACTIVE → COMPLETED}，终态）。
     *
     * <p>只改自己的状态，<strong>不搬运未完成任务</strong>（决策 D27）。
     * 「该迭代下还有 N 个未完成项」的提示由 M08 在它自己的关闭流程里统计。
     *
     * @param operator 操作人
     * @return 关闭后的迭代
     * @throws NexoraException 当前状态不是 {@code ACTIVE}
     */
    public ProjectCycle complete(String operator) {
        requireStatus(CycleStatus.ACTIVE, "关闭");
        return withStatus(CycleStatus.COMPLETED, Instant.now(), operator);
    }

    /**
     * 回退为已计划（{@code ACTIVE → PLANNED}）。
     *
     * <p>允许回退是刻意的：迭代被误激活是常见操作，而回退不改变任何业务数据。
     * 但 {@code COMPLETED} 不可回退——迭代一旦关闭，「这一段时间盒结束了」是既成事实，
     * 允许重开会让 M08 的迭代看板跟着摇摆。
     *
     * @param operator 操作人
     * @return 回退后的迭代
     * @throws NexoraException 当前状态不是 {@code ACTIVE}
     */
    public ProjectCycle reopen(String operator) {
        requireStatus(CycleStatus.ACTIVE, "回退为已计划");
        return withStatus(CycleStatus.PLANNED, null, operator);
    }

    /**
     * 更新基本信息（名称 / 目标 / 时间盒）。
     *
     * <p>{@code COMPLETED} 的迭代不可修改（{@code 04-api-contract.md} §4）：已关闭的
     * 时间盒是历史事实，改它会让「关闭时的目标是什么」无从追溯。
     *
     * @param newName      新名称
     * @param newGoal      新目标，可为 {@code null}
     * @param newDateRange 新时间盒
     * @param operator     操作人
     * @return 变更后的迭代
     * @throws NexoraException 迭代已关闭
     */
    public ProjectCycle updateBasicInfo(
            String newName, String newGoal, DateRange newDateRange, String operator) {
        if (status.terminal()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_STATE_INVALID, "已关闭的迭代不可修改");
        }
        return new ProjectCycle(
                id, tenantId, projectId, newName, newGoal, status, newDateRange,
                closedAt, createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 是否为终态（已关闭）。
     *
     * @return {@code COMPLETED} 返回 {@code true}
     */
    public boolean isClosed() {
        return status.terminal();
    }

    private void requireStatus(CycleStatus expected, String action) {
        if (status != expected) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_STATE_INVALID,
                    "迭代状态为 " + status + "，不允许执行「" + action + "」（要求 " + expected + "）");
        }
    }

    private ProjectCycle withStatus(CycleStatus next, Instant nextClosedAt, String operator) {
        return new ProjectCycle(
                id, tenantId, projectId, name, goal, next, dateRange,
                nextClosedAt, createdAt, createdBy, Instant.now(), operator);
    }

    private static void assertName(String name) {
        String trimmed = name == null ? null : name.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "迭代名称不能为空");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "迭代名称长度不能超过 " + MAX_NAME_LENGTH + "，实际：" + trimmed.length());
        }
    }
}
