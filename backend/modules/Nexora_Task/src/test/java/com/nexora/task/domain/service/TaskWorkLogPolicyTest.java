package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.WorkHours;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link TaskWorkLogPolicy} 的单元测试（{@code 09-test-plan.md} 用例 93–95）。
 *
 * <h2>⚠️ 为什么这三条只能在领域层测</h2>
 * <ul>
 *   <li><strong>「日期不能晚于今天」没有库层兜底</strong>：CHECK 里若写 {@code CURRENT_DATE}
 *       会变成非 IMMUTABLE 表达式，{@code pg_dump} 恢复时失败或产生不一致数据
 *       （{@code 03-database-design.md} §5.3 Q10）。所以<strong>本类就是唯一防线</strong>，
 *       漏了就是脏数据进库，不会有人报错；</li>
 *   <li><strong>{@code today} 由调用方传入</strong>（纯函数）：这让「明天/今天/昨天」
 *       三个用例可以确定性断言，不依赖真实时钟，也不会在跨零点时偶发失败；</li>
 *   <li><strong>配置上限只能更严</strong>：{@code ck_task_work_log_hours} 写死 24，
 *       若配置成 30 而库层不认，失败会推迟到<strong>插入时</strong>（数据库异常 → 500），
 *       而不是在这里（400）。</li>
 * </ul>
 */
class TaskWorkLogPolicyTest {

    /** 固定的「今天」，让所有日期断言与真实时钟无关。 */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    /** 默认策略（上限 24）。 */
    private final TaskWorkLogPolicy policy = new TaskWorkLogPolicy();

    @Test
    @DisplayName("93 工作日是明天 → TASK_WORK_LOG_DATE_IN_FUTURE")
    void 未来日期被拒() {
        assertRejected(TaskErrorCode.TASK_WORK_LOG_DATE_IN_FUTURE, TODAY.plusDays(1));
    }

    @Test
    @DisplayName("93b 后天/明年同样被拒（不是只判 +1 天）")
    void 更远的未来也被拒() {
        assertRejected(TaskErrorCode.TASK_WORK_LOG_DATE_IN_FUTURE, TODAY.plusDays(2));
        assertRejected(TaskErrorCode.TASK_WORK_LOG_DATE_IN_FUTURE, TODAY.plusYears(1));
    }

    @Test
    @DisplayName("94 工作日是今天 → 允许（边界含）")
    void 今天允许() {
        // 「今天」是最容易写错的一侧：写成 !workDate.isBefore(today) 就会把今天也拒掉，
        // 而「今天刚干完的活」恰恰是最常登记的场景。
        assertThatCode(() -> policy.requireValid(hours("1"), TODAY, TODAY))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("94b 工作日是昨天 → 允许（补录是正常需求）")
    void 过去允许() {
        assertThatCode(() -> policy.requireValid(hours("8"), TODAY.minusDays(1), TODAY))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("95 登记人不在职 → TASK_ASSIGNEE_NOT_FOUND")
    void 不在职被拒() {
        // 复用 TASK_ASSIGNEE_NOT_FOUND（不是新造一个 WORK_LOG_EMPLOYEE_*）：
        // 前端对「人不可用」只有一套文案，两个码会让它漏配一条。
        assertThatThrownBy(() -> policy.requireActiveEmployee(false, 42L))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("42")
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND);
    }

    @Test
    @DisplayName("95b 在职 → 允许")
    void 在职允许() {
        assertThatCode(() -> policy.requireActiveEmployee(true, 42L)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 配置上限真的生效：策略 8 小时 → 工时 9 被拒")
    void 配置上限生效() {
        // 若 requireValid 忘了读 maxHoursPerEntry（直接和常量 24 比），这条会绿得莫名其妙。
        TaskWorkLogPolicy strict = new TaskWorkLogPolicy(new BigDecimal("8"));
        assertThatThrownBy(() -> strict.requireValid(hours("9"), TODAY, TODAY))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_WORK_LOG_HOURS_INVALID);
        // 恰好 8 是闭边界
        assertThatCode(() -> strict.requireValid(hours("8"), TODAY, TODAY))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("⚠️ 上限 24 是闭边界（24 放行、24.01 连值对象都构造不出来）")
    void 上限闭边界() {
        assertThatCode(() -> policy.requireValid(hours("24"), TODAY, TODAY))
                .doesNotThrowAnyException();
        assertThat(policy.maxHoursPerEntry()).isEqualByComparingTo("24");
    }

    @ParameterizedTest(name = "拒绝 {0}")
    @ValueSource(strings = {"0", "-1", "24.01", "30"})
    @DisplayName("⚠️ 构造期就拒绝越界的配置（不能只更严一半：0 与 >24 都不行）")
    void 配置越界被拒(String maxHours) {
        // 允许配 0 等于「任何工时都不合法」；允许配 30 则与库层 CHECK 的 24 脱钩，
        // 失败会推迟到插入时变成 500。
        assertThatThrownBy(() -> new TaskWorkLogPolicy(new BigDecimal(maxHours)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("(0, 24]");
    }

    @Test
    @DisplayName("默认构造的上限是 24（与库层 CHECK 一致）")
    void 默认上限是二十四() {
        assertThat(new TaskWorkLogPolicy().maxHoursPerEntry()).isEqualByComparingTo("24");
        assertThat(TaskWorkLogPolicy.DEFAULT_MAX_HOURS_PER_ENTRY).isEqualByComparingTo("24");
    }

    @Test
    @DisplayName("必填参数为空 → 立即 NPE（不留到运行期）")
    void 必填参数为空被拒() {
        assertThatThrownBy(() -> policy.requireValid(null, TODAY, TODAY))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("工时");
        assertThatThrownBy(() -> policy.requireValid(hours("1"), null, TODAY))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("工作日期");
        assertThatThrownBy(() -> policy.requireValid(hours("1"), TODAY, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("今天");
        assertThatThrownBy(() -> new TaskWorkLogPolicy(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("单条工时上限");
    }

    /** 造一个工时值对象。 */
    private static WorkHours hours(String value) {
        return new WorkHours(new BigDecimal(value));
    }

    /** 断言日期被 {@code TASK_WORK_LOG_DATE_IN_FUTURE} 拒绝（工时用合法的 1 小时）。 */
    private void assertRejected(TaskErrorCode expected, LocalDate workDate) {
        assertThatThrownBy(() -> policy.requireValid(hours("1"), workDate, TODAY))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(expected);
    }
}
