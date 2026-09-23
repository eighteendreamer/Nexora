package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 单条工时（{@code (0, 24]}，精度 2 位）。
 *
 * <p><strong>为什么单条上限 24 小时</strong>：一天只有 24 小时
 * （{@code 02-domain-model.md} §6.2）。库层写 {@code CHECK (hours > 0 AND hours <= 24)}，
 * 领域层再校验一次——<strong>库层是兜底，不是唯一防线</strong>
 * （库层拒绝会变成 500，领域层拒绝是 400）。
 *
 * <p><strong>为什么与 {@link EstimatedHours} 不是同一个值对象</strong>：
 * 预估是<strong>整个任务</strong>的工作量（上限 10000，可以很大），
 * 实际是<strong>一天一条</strong>的明细（一天不超过 24）。两者不是同一个量纲。
 *
 * <p>精度对齐库层 {@code numeric(5,2)}：构造时按 2 位小数<strong>四舍五入</strong>，
 * 于是「1.005 小时」在领域层与库层看到的是同一个值，不会出现
 * 「领域层校验通过、库层静默截断成 1.00」这种不一致。
 *
 * @param value 工时（已归一到 2 位小数）
 */
public record WorkHours(BigDecimal value) {

    /** 单条工时下限（不含）。 */
    public static final BigDecimal MIN_EXCLUSIVE = BigDecimal.ZERO;

    /** 单条工时上限（含）。 */
    public static final BigDecimal MAX_INCLUSIVE = new BigDecimal("24");

    /**
     * 构造工时并校验。
     *
     * @param value 原始工时
     * @throws NexoraException 为空、非正数或超过 24
     */
    public WorkHours {
        Objects.requireNonNull(value, "工时不可为空");
        BigDecimal normalized = value.setScale(2, RoundingMode.HALF_UP);
        if (normalized.compareTo(MIN_EXCLUSIVE) <= 0 || normalized.compareTo(MAX_INCLUSIVE) > 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_WORK_LOG_HOURS_INVALID,
                    "单条工时必须在 (0, 24] 之间，实际：" + value);
        }
        value = normalized;
    }
}
