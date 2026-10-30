package com.nexora.task.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link EstimatedHours} 的单元测试（{@code 09-test-plan.md} 用例 84–86）。
 *
 * <h2>⚠️ 与 {@link WorkHours} 的三处<u>刻意不同</u>（照抄会全错）</h2>
 * <ul>
 *   <li><strong>下限是闭区间</strong>：{@code 0} 合法（预估 0 = 「不需要工作量」，
 *       与「未填写 = {@code null}」是两件事），而工时 {@code 0} 必须拒绝；</li>
 *   <li><strong>上限是 10000 不是 24</strong>：预估是整个任务的工作量，实际是一天的明细；</li>
 *   <li><strong>错误码不同</strong>：{@code TASK_ESTIMATED_HOURS_INVALID}
 *       vs {@code TASK_WORK_LOG_HOURS_INVALID}（前端要据此给出不同的字段级提示）。</li>
 * </ul>
 *
 * <h2>⚠️ 本测试<u>测不到</u>的一处（缺陷已修，但缝还在）</h2>
 * <p>本测试只证明<strong>领域层放行 10000</strong>，它<strong>不知道列宽</strong>。
 * 曾经库列 {@code project.task.estimated_hours} 是 {@code numeric(6,2)}（最大 9999.99），
 * 与 {@code ck_task_estimated_hours} 的 {@code <= 10000} 矛盾 ——
 * {@code select 10000::numeric(6,2)} 在 PostgreSQL 直接 {@code numeric field overflow}，
 * 于是「领域层通过、库层炸」表现为 500。已由迁移 <strong>V803</strong> 加宽为
 * {@code numeric(7,2)}，真正的回归测试是
 * {@code TaskPersistenceIntegrationTest#预估工时上限可落库}（修复前红）。
 *
 * <p>教训：<strong>上限含一万</strong>通过，不等于这个值存得进库。
 * 值对象的单测边界与库层容量是两件事，后者只能靠集成测试守。
 */
class EstimatedHoursTest {

    @ParameterizedTest(name = "拒绝 {0}")
    @ValueSource(strings = {"-1", "-0.01", "10000.01", "10001", "99999"})
    @DisplayName("86 区间 [0, 10000] 之外一律拒绝")
    void 拒绝区间外(String raw) {
        assertRejected(new BigDecimal(raw));
    }

    @ParameterizedTest(name = "接受 {0}")
    @ValueSource(strings = {"0", "0.01", "8.5", "9999.99", "10000"})
    @DisplayName("84/85 区间内接受，且 0 与 10000 都是**闭**边界")
    void 接受区间内(String raw) {
        assertThat(new EstimatedHours(new BigDecimal(raw)).value())
                .isEqualByComparingTo(new BigDecimal(raw));
    }

    @Test
    @DisplayName("84 预估 0 合法 —— 它是「不需要工作量」，与「未填写」是两件事")
    void 零是合法值() {
        // 聚合里 estimatedHours 可空：null = 未填写，0 = 已填写且为零。
        // 若把 0 也拒掉，用户就<u>无法表达</u>「这个任务不需要预估」。
        assertThat(new EstimatedHours(BigDecimal.ZERO).value()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("85 上限含一万（10000 放行，10000.01 拒绝）")
    void 上限含一万() {
        assertThat(new EstimatedHours(new BigDecimal("10000")).value())
                .isEqualByComparingTo(new BigDecimal("10000.00"));
        assertRejected(new BigDecimal("10000.01"));
    }

    @Test
    @DisplayName("⚠️ 归一在校验<u>之前</u>：10000.004 归一到 10000.00 应被接受")
    void 归一后恰好等于上限被接受() {
        assertThat(new EstimatedHours(new BigDecimal("10000.004")).value())
                .isEqualByComparingTo(new BigDecimal("10000.00"));
    }

    @Test
    @DisplayName("⚠️ 归一在校验<u>之前</u>：10000.005 归一到 10000.01 必须被拒")
    void 归一后超过上限被拒() {
        assertRejected(new BigDecimal("10000.005"));
    }

    @Test
    @DisplayName("⚠️ 已知取舍：-0.004 归零后<u>被接受</u>（记录现状，不是背书）")
    void 极小负值归零后被接受() {
        // 归一在校验之前：-0.004 → -0.00，compareTo(ZERO) == 0，不满足「< 0」→ 放行。
        // 落库是 0.00，不会产生脏数据，故不改实现；此处钉住行为，避免将来
        // 有人「顺手」把顺序调换却以为只是重构。
        assertThat(new EstimatedHours(new BigDecimal("-0.004")).value())
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"1.005, 1.01", "1.004, 1.00", "8.505, 8.51"})
    @DisplayName("精度按 HALF_UP 归一（与库层 numeric 一致，不截断）")
    void 精度四舍五入(String raw, String expected) {
        assertThat(new EstimatedHours(new BigDecimal(raw)).value())
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("为空 → 构造即失败（null 才是「未填写」的表达，不是 0）")
    void 为空被拒() {
        assertThatThrownBy(() -> new EstimatedHours(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("预估工时");
    }

    /** 断言被 {@code TASK_ESTIMATED_HOURS_INVALID} 拒绝。 */
    private static void assertRejected(BigDecimal raw) {
        assertThatThrownBy(() -> new EstimatedHours(raw))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_ESTIMATED_HOURS_INVALID);
    }
}
