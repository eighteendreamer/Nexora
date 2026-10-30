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
 * {@link WorkHours} 的单元测试（{@code 09-test-plan.md} 用例 79–83）。
 *
 * <h2>⚠️ 为什么值得单独测（这个 record 只有 4 行，但错法都很安静）</h2>
 * <ul>
 *   <li><strong>边界开闭搞反</strong>—— 把 {@code <= 24} 写成 {@code < 24}，
 *       或把 {@code > 0} 写成 {@code >= 0}：{@code 24} 小时的一天被拒、{@code 0} 小时的「工时」
 *       被接受。前者是用户报「填 24 存不进去」，后者是<strong>静默脏数据</strong>
 *       （库层 {@code ck_task_work_log_hours} 会兜住，但那时报的是 500 不是 400）；</li>
 *   <li><strong>归一与校验的<u>顺序</u></strong>—— 先 {@code setScale(2)} 再校验，
 *       于是 {@code 0.004} 归零后被拒、{@code 24.004} 归一后正好等于上限被接受。
 *       顺序反过来（先校验再归一）这三个用例全部改变结论；</li>
 *   <li><strong>四舍五入方向</strong>—— 写成 {@code RoundingMode.DOWN}（截断）会让
 *       {@code 1.009} 变成 {@code 1.00}，与库层 {@code numeric(5,2)} 的 HALF_UP
 *       不一致，同一笔工时在领域层与库层读到两个值。</li>
 * </ul>
 *
 * <p>⚠️ 与 {@link EstimatedHours} <strong>不是同一个值对象</strong>：那个是整任务的预估
 * （上限 10000），这个是「一天一条」的明细（上限 24）。两者量纲不同，测试也分开。
 */
class WorkHoursTest {

    @ParameterizedTest(name = "拒绝 {0}")
    @ValueSource(strings = {"0", "-1", "-0.01", "24.01", "25", "100"})
    @DisplayName("79/82/83 区间 (0, 24] 之外一律拒绝")
    void 拒绝区间外(String raw) {
        assertRejected(new BigDecimal(raw));
    }

    @ParameterizedTest(name = "接受 {0}")
    @ValueSource(strings = {"0.01", "1", "12.5", "23.99", "24"})
    @DisplayName("80/81 区间内接受，且 24 是**闭**边界（一天最多 24 小时）")
    void 接受区间内(String raw) {
        assertThat(new WorkHours(new BigDecimal(raw)).value())
                .isEqualByComparingTo(new BigDecimal(raw));
    }

    @Test
    @DisplayName("⚠️ 归一在校验<u>之前</u>：0.004 归零后必须被拒（不能靠「> 0」漏过）")
    void 极小正数归零后被拒() {
        // 0.004 四舍五入到 2 位是 0.00 —— 若先校验原始值（> 0 成立）就会放进库，
        // 而库层 numeric(5,2) 存成 0.00，再被 ck_task_work_log_hours 拒绝 → 500。
        assertRejected(new BigDecimal("0.004"));
    }

    @Test
    @DisplayName("⚠️ 归一在校验<u>之前</u>：24.004 归一到 24.00 应被接受（不是「超上限」）")
    void 归一后恰好等于上限被接受() {
        assertThat(new WorkHours(new BigDecimal("24.004")).value())
                .isEqualByComparingTo(new BigDecimal("24.00"));
    }

    @Test
    @DisplayName("⚠️ 归一在校验<u>之前</u>：24.005 归一到 24.01 必须被拒")
    void 归一后超过上限被拒() {
        assertRejected(new BigDecimal("24.005"));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"1.005, 1.01", "1.004, 1.00", "1.009, 1.01"})
    @DisplayName("精度按 HALF_UP 归一（与库层 numeric(5,2) 一致，不截断）")
    void 精度四舍五入(String raw, String expected) {
        assertThat(new WorkHours(new BigDecimal(raw)).value())
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("为空 → 构造即失败（不留到运行期 NPE）")
    void 为空被拒() {
        assertThatThrownBy(() -> new WorkHours(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("工时");
    }

    /** 断言被 {@code TASK_WORK_LOG_HOURS_INVALID} 拒绝。 */
    private static void assertRejected(BigDecimal raw) {
        assertThatThrownBy(() -> new WorkHours(raw))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_WORK_LOG_HOURS_INVALID);
    }
}
