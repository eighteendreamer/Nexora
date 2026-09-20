package com.nexora.project.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.time.LocalDate;

/**
 * 时间区间（起止日期都必填，且 {@code start <= end}）。
 *
 * <p>用于迭代的时间盒：库层 {@code start_date} / {@code end_date} 都是 {@code NOT NULL}，
 * 因此这里要求两个组件都非空，与库层口径一致。
 *
 * <p><strong>为什么不用于项目的计划起止日期</strong>：项目的 {@code startDate} /
 * {@code targetDate} 都可空（创建时可能还没排期），且项目聚合的
 * {@code ck_project_date_order} 只在「两者都有值」时才校验。用一个「都必填」的
 * 值对象去承载「可以都为空」的语义，只能靠再包一层 {@code Optional}——
 * 那是把「可空」这件事藏起来，而不是表达它。因此项目聚合保留两个可空字段并自行校验。
 *
 * <p><strong>刻意不提供「区间是否重叠」的判定</strong>：迭代时间**不要求不重叠**
 * （决策 D26）——真实团队会并行多个时间盒（如「冲刺」与「维护窗口」），
 * 「禁止重叠」是产品偏好而非领域规则。提供重叠判定只会诱导调用方去用它。
 *
 * @param start 起始日期（含）
 * @param end   结束日期（含）
 */
public record DateRange(LocalDate start, LocalDate end) {

    /**
     * 构造时间区间并校验。
     *
     * @param start 起始日期
     * @param end   结束日期
     * @throws NexoraException 任一为空，或 {@code start > end}
     */
    public DateRange {
        if (start == null || end == null) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_DATE_INVALID, "迭代起止日期都不能为空");
        }
        if (start.isAfter(end)) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_DATE_INVALID,
                    "迭代起始日期不能晚于结束日期：" + start + " / " + end);
        }
    }
}
