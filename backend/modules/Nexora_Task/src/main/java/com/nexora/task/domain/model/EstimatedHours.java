package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 任务预估工时（{@code [0, 10000]}，精度 2 位）。
 *
 * <p>与库层 {@code task.estimated_hours numeric(7,2)} 及
 * {@code ck_task_estimated_hours} 一致。
 *
 * <p><strong>为什么上限是 10000 而不是 24</strong>（与 {@link WorkHours} 的区别）：
 * 预估是<strong>整个任务</strong>的工作量（一个史诗级任务可以很大），
 * 实际是<strong>一天一条</strong>的明细（一天不超过 24）。
 * <strong>两者不是同一个量纲，因此不是同一个值对象</strong>
 * （{@code 02-domain-model.md} §2.2.6）。
 *
 * <p><strong>{@code 0} 是合法值</strong>：预估为 0 表示「不需要工作量」
 * （例如一个纯记录性的任务），它是<strong>已填写</strong>与「未填写（{@code null}）」
 * 的区别——聚合里 {@code estimatedHours} 可空，用 {@code null} 表达未填写。
 *
 * @param value 预估工时（已归一到 2 位小数）
 */
public record EstimatedHours(BigDecimal value) {

    /** 预估工时下限（含）。 */
    public static final BigDecimal MIN_INCLUSIVE = BigDecimal.ZERO;

    /** 预估工时上限（含）。 */
    public static final BigDecimal MAX_INCLUSIVE = new BigDecimal("10000");

    /**
     * 构造预估工时并校验。
     *
     * @param value 原始预估工时
     * @throws NexoraException 为空、负数或超过 10000
     */
    public EstimatedHours {
        Objects.requireNonNull(value, "预估工时不可为空");
        BigDecimal normalized = value.setScale(2, RoundingMode.HALF_UP);
        if (normalized.compareTo(MIN_INCLUSIVE) < 0 || normalized.compareTo(MAX_INCLUSIVE) > 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ESTIMATED_HOURS_INVALID,
                    "预估工时必须在 [0, 10000] 之间，实际：" + value);
        }
        value = normalized;
    }
}
